/** Explicit staging-only live transport checks; temporary cash ride fixtures are removed after verification. */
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
const db = getFirestore(app, "waygodb");
const authBase = "https://identitytoolkit.googleapis.com/v1/projects/banjulway";
const operator = await new GoogleAuth({
  scopes: ["https://www.googleapis.com/auth/cloud-platform"],
}).getClient();
const base = `https://firebaseappcheck.googleapis.com/v1/projects/70054013320/apps/${appId}`;
const uid = `security-smoke-${randomUUID()}`,
  password = randomBytes(32).toString("base64url");
let debugName,
  userCreated = false,
  driverCreated = false;
const driverUid = `${uid}-driver`,
  rideId = `${uid}-ride`;
const passed = [];
let stage = "create App Check fixture";
async function http(options) {
  return request({ ...options, validateStatus: () => true });
}
async function privileged(url, method, data) {
  for (let attempt = 0; ; attempt++) {
    try {
      return (
        await operator.request({
          url,
          method,
          data,
          headers: { "x-goog-user-project": project },
        })
      ).data;
    } catch (error) {
      if (attempt >= 2 || (error.response && error.response.status < 500))
        throw error;
    }
  }
}

try {
  const token = randomUUID();
  debugName = (
    await privileged(`${base}/debugTokens`, "POST", {
      displayName: "Temporary WayGo staging smoke",
      token,
    })
  ).name;
  stage = "exchange App Check token";
  const exchange = await http({
    url: `${base}:exchangeDebugToken?key=${key}`,
    method: "POST",
    data: { debugToken: token },
  });
  assert.equal(exchange.status, 200, "App Check debug exchange");
  const appCheck = exchange.data.token;
  stage = "create auth fixture";
  await privileged(`${authBase}/accounts`, "POST", {
    localId: uid,
    email: `${uid}@example.invalid`,
    password,
    emailVerified: true,
  });
  userCreated = true;
  stage = "sign in fixture";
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
  stage = "call deployed endpoint";
  const anonymous = await http({
    url,
    method: "POST",
    data: { data: { action: "session", input: {} } },
  });
  assert.equal(anonymous.data.error?.status, "UNAUTHENTICATED");
  passed.push("anonymous request rejected");
  const noAppCheck = await http({
    url,
    method: "POST",
    headers: { Authorization: headers.Authorization },
    data: { data: { action: "session", input: {} } },
  });
  assert.equal(
    noAppCheck.data.error?.status,
    "UNAUTHENTICATED",
    "App Check is required even with valid sign-in",
  );
  passed.push("valid sign-in without App Check rejected");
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
  async function call(h, action, input = {}) {
    return http({
      url,
      method: "POST",
      headers: h,
      data: { data: { action, input } },
    });
  }
  await privileged(`${authBase}/accounts`, "POST", {
    localId: driverUid,
    email: `${driverUid}@example.invalid`,
    password,
    emailVerified: true,
  });
  driverCreated = true;
  await privileged(`${authBase}/accounts:update`, "POST", {
    localId: driverUid,
    customAttributes: JSON.stringify({ role: "DRIVER" }),
  });
  await db.doc(`driver_onboardings/${driverUid}`).set({
    approvalStatus: "APPROVED",
    name: "Staging smoke fixture",
    phone: "",
    vehicleType: "CAR",
    vehiclePlate: "SMOKE-QA",
  });
  const driverLogin = await http({
    url: `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${key}`,
    method: "POST",
    data: {
      email: `${driverUid}@example.invalid`,
      password,
      returnSecureToken: true,
    },
  });
  assert.equal(driverLogin.status, 200, "driver fixture sign-in");
  const driverHeaders = {
    Authorization: `Bearer ${driverLogin.data.idToken}`,
    "X-Firebase-AppCheck": appCheck,
  };
  const location = await call(driverHeaders, "updateLocation", {
    latitude: 13.44,
    longitude: -16.68,
    isOnline: true,
  });
  assert.equal(location.status, 200, "driver location");
  const booking = {
    ...input,
    requestId: rideId,
    confirmedFareGmd: quote.data.result.fareGmd,
    pricingVersion: quote.data.result.pricingVersion,
  };
  const forged = await call(headers, "createRide", {
    ...booking,
    confirmedFareGmd: 1,
  });
  assert.equal(forged.data.error?.status, "FAILED_PRECONDITION");
  const created = await call(headers, "createRide", booking);
  assert.equal(created.status, 200, "confirmed booking");
  const pin = created.data.result.verificationPin;
  assert.ok(pin, "passenger PIN");
  const accepted = await call(driverHeaders, "acceptRide", {
    requestId: rideId,
  });
  assert.equal(accepted.status, 200, "driver acceptance");
  assert.equal(accepted.data.result.verificationPin, undefined);
  const driverView = await call(driverHeaders, "getRide", {
    requestId: rideId,
  });
  assert.equal(driverView.data.result.verificationPin, undefined);
  const pinRead = await http({
    url: `https://firestore.googleapis.com/v1/projects/${project}/databases/waygodb/documents/ride_pins/${rideId}`,
    headers: driverHeaders,
  });
  assert.equal(pinRead.status, 403, "driver PIN privacy");
  assert.equal(
    (
      await call(driverHeaders, "transitionRide", {
        requestId: rideId,
        status: "ARRIVED",
      })
    ).status,
    200,
    "arrival",
  );
  const wrong = await call(driverHeaders, "transitionRide", {
    requestId: rideId,
    status: "EN_ROUTE",
    pin: "invalid",
  });
  assert.equal(wrong.data.error?.status, "PERMISSION_DENIED");
  assert.equal(
    (
      await call(driverHeaders, "transitionRide", {
        requestId: rideId,
        status: "EN_ROUTE",
        pin,
      })
    ).status,
    200,
    "PIN-confirmed transit",
  );
  assert.equal(
    (
      await call(driverHeaders, "transitionRide", {
        requestId: rideId,
        status: "COMPLETED",
      })
    ).status,
    200,
    "completion",
  );
  const history = (await db.doc(`trips_history/${rideId}`).get()).data();
  assert.equal(history.status, "COMPLETED");
  assert.equal(history.fareGmd, quote.data.result.fareGmd);
  assert.equal(
    (
      await call(headers, "rateRide", {
        requestId: rideId,
        stars: 5,
        comment: "Temporary staging QA fixture",
      })
    ).status,
    200,
    "passenger rating",
  );
  await privileged(`${authBase}/accounts:update`, "POST", {
    localId: uid,
    disableUser: true,
  });
  const disabled = await call(headers, "session");
  assert.equal(
    disabled.data.error?.status,
    "UNAUTHENTICATED",
    "disabled user's existing token rejected",
  );
  passed.push("disabled account's existing Firebase token rejected");
  passed.push(
    "live cash ride: confirmed fare, assignment, private PIN, wrong-PIN denial, transit, completion, history and rating",
  );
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
      reason: String(error.response?.data?.error?.message || "")
        .split(":")[0]
        .replace(/[^A-Za-z_ -]/g, "")
        .slice(0, 100),
      stage,
      code: error.code || null,
      causeCode: error.cause?.code || null,
      status: error.response?.status || null,
    }),
  );
  process.exitCode = 1;
} finally {
  // Exact fixture identifiers only; no collection-wide deletes.
  const cleanup = [];
  function schedule(...jobs) {
    cleanup.push(
      ...jobs.map((p) =>
        Promise.resolve(p).then(
          () => true,
          () => false,
        ),
      ),
    );
  }
  if (debugName)
    schedule(
      privileged(
        `https://firebaseappcheck.googleapis.com/v1/${debugName}`,
        "DELETE",
      ),
    );
  if (userCreated)
    schedule(
      privileged(`${authBase}/accounts:delete`, "POST", { localId: uid }),
    );
  if (driverCreated)
    schedule(
      privileged(`${authBase}/accounts:delete`, "POST", { localId: driverUid }),
    );
  for (const collection of [
    "ride_requests",
    "rides",
    "active_ride_requests",
    "dispatch_requests",
    "ride_pins",
    "trips_history",
  ])
    schedule(db.doc(`${collection}/${rideId}`).delete());
  schedule(
    db.doc(`trip_ratings/rating_${rideId}`).delete(),
    db.doc(`_passenger_state/${uid}`).delete(),
    db.doc(`driver_onboardings/${driverUid}`).delete(),
    db.doc(`driver_locations/${driverUid}`).delete(),
  );
  const rateDocs = await db
    .collection("_rate_limits")
    .orderBy(FieldPath.documentId())
    .startAt(uid)
    .endAt(uid + "\uf8ff")
    .get();
  schedule(...rateDocs.docs.map((d) => d.ref.delete()));
  const results = await Promise.allSettled(cleanup);
  if (results.some((r) => r.status === "rejected" || r.value !== true)) {
    console.error(
      "Fixture cleanup incomplete; inspect temporary staging smoke resources.",
    );
    process.exitCode = 1;
  }
  await deleteApp(app);
}
