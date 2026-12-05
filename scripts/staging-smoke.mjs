/** Explicit staging-only live transport checks; no rides, messages or payments are created. */
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";
import { randomUUID, randomBytes } from "node:crypto";
import assert from "node:assert/strict";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const { GoogleAuth } = require("google-auth-library");
const { request } = require("gaxios");
const {
  initializeApp,
  applicationDefault,
  deleteApp,
} = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldPath } = require("firebase-admin/firestore");
if (!process.argv.includes("--apply"))
  throw new Error(
    "Use --apply to create and then remove a staging-only test account and App Check debug token.",
  );
const project = "banjulway",
  appId = "1:70054013320:android:e3a90846ecbd66338f323d";
const config = JSON.parse(
  readFileSync(new URL("../app/google-services.json", import.meta.url)),
);
assert.equal(config.project_info.project_id, project);
const key = config.client.find((c) => c.client_info.mobilesdk_app_id === appId)
  ?.api_key[0].current_key;
assert.ok(key);
const app = initializeApp({
  projectId: project,
  credential: applicationDefault(),
});
const auth = getAuth(app),
  db = getFirestore(app, "waygodb");
const operator = await new GoogleAuth({
  scopes: ["https://www.googleapis.com/auth/cloud-platform"],
}).getClient();
const base = `https://firebaseappcheck.googleapis.com/v1/projects/70054013320/apps/${appId}`;
const uid = `security-smoke-${randomUUID()}`,
  password = randomBytes(32).toString("base64url");
let debugName,
  userCreated = false;
const passed = [];
async function http(options) {
  return request({ ...options, validateStatus: () => true });
}
async function privileged(url, method, data) {
  return (
    await operator.request({
      url,
      method,
      data,
      headers: { "x-goog-user-project": project },
    })
  ).data;
}
try {
  const token = randomUUID();
  debugName = (
    await privileged(`${base}/debugTokens`, "POST", {
      displayName: "Temporary WayGo staging smoke",
      token,
    })
  ).name;
  const exchange = await http({
    url: `${base}:exchangeDebugToken?key=${key}`,
    method: "POST",
    data: { debugToken: token },
  });
  assert.equal(exchange.status, 200, "App Check debug exchange");
  const appCheck = exchange.data.token;
  await auth.createUser({
    uid,
    email: `${uid}@example.invalid`,
    password,
    emailVerified: true,
  });
  userCreated = true;
  const login = await http({
    url: `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${key}`,
    method: "POST",
    data: {
      email: `${uid}@example.invalid`,
      password,
      returnSecureToken: true,
    },
  });
  assert.equal(login.status, 200, "Firebase test sign-in");
  const headers = {
    Authorization: `Bearer ${login.data.idToken}`,
    "X-Firebase-AppCheck": appCheck,
  };
  const url = "https://us-central1-banjulway.cloudfunctions.net/waygoApi";
  const anonymous = await http({
    url,
    method: "POST",
    data: { data: { action: "session", input: {} } },
  });
  assert.equal(anonymous.data.error?.status, "UNAUTHENTICATED");
  passed.push("anonymous request rejected");
  const session = await http({
    url,
    method: "POST",
    headers,
    data: { data: { action: "session", input: { role: "ADMIN" } } },
  });
  assert.equal(session.status, 200, "authenticated session");
  assert.equal(session.data.result.role, "PASSENGER");
  passed.push("verified Firebase identity and App Check accepted");
  const input = {
    pickupLocation: {
      name: "Smoke pickup",
      latitude: 13.44,
      longitude: -16.68,
    },
    destination: {
      name: "Smoke destination",
      latitude: 13.45,
      longitude: -16.6,
    },
    vehicleType: "CAR",
    paymentMethod: "CASH",
  };
  const quote = await http({
    url,
    method: "POST",
    headers,
    data: { data: { action: "quoteRide", input } },
  });
  assert.equal(quote.status, 200, "server fare quote");
  assert.equal(
    quote.data.result.pricingVersion,
    "staging-form-rates-2026-12-05",
  );
  assert.ok(quote.data.result.fareGmd >= 100);
  passed.push("approved cash tariff quoted by deployed backend");
  const denied = await http({
    url,
    method: "POST",
    headers,
    data: {
      data: {
        action: "reviewDriver",
        input: { uid, role: "ADMIN", status: "APPROVED" },
      },
    },
  });
  assert.equal(denied.data.error?.status, "PERMISSION_DENIED");
  passed.push("client administrator impersonation rejected");
  const write = await http({
    url: `https://firestore.googleapis.com/v1/projects/${project}/databases/waygodb/documents/ride_requests/${uid}`,
    method: "PATCH",
    headers,
    data: { fields: { passengerId: { stringValue: uid } } },
  });
  assert.equal(write.status, 403);
  passed.push("direct client ride creation rejected by deployed rules");
  console.log(
    JSON.stringify({ project, database: "waygodb", passed }, null, 2),
  );
} catch (error) {
  console.error(
    JSON.stringify({
      project,
      passed,
      error:
        error instanceof assert.AssertionError
          ? error.message
          : "Live smoke request failed",
      status: error.response?.status || null,
    }),
  );
  process.exitCode = 1;
} finally {
  // Exact fixture identifiers only; no collection-wide deletes.
  const cleanup = [];
  if (debugName)
    cleanup.push(
      privileged(
        `https://firebaseappcheck.googleapis.com/v1/${debugName}`,
        "DELETE",
      ),
    );
  if (userCreated) cleanup.push(auth.deleteUser(uid));
  const rateDocs = await db
    .collection("_rate_limits")
    .orderBy(FieldPath.documentId())
    .startAt(uid + "_")
    .endAt(uid + "_\uf8ff")
    .get();
  cleanup.push(...rateDocs.docs.map((d) => d.ref.delete()));
  const results = await Promise.allSettled(cleanup);
  if (results.some((r) => r.status === "rejected")) {
    console.error(
      "Fixture cleanup incomplete; inspect temporary staging smoke resources.",
    );
    process.exitCode = 1;
  }
  await deleteApp(app);
}
