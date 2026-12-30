import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { initializeApp, deleteApp } from "firebase/app";
import {
  getAuth,
  connectAuthEmulator,
  createUserWithEmailAndPassword,
  signInWithEmailAndPassword,
} from "firebase/auth";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const {
  initializeApp: adminApp,
  deleteApp: deleteAdminApp,
} = require("firebase-admin/app");
const { getAuth: adminAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
let client, admin, auth, db, token, uid;
const endpoint =
  "http://127.0.0.1:5001/demo-waygo-security/us-central1/waygoApi";
async function call(action, input = {}, bearer) {
  const headers = { "Content-Type": "application/json" };
  if (bearer) headers.Authorization = `Bearer ${bearer}`;
  const response = await fetch(endpoint, {
    method: "POST",
    headers,
    body: JSON.stringify({ data: { action, input } }),
  });
  return response.json();
}
before(async () => {
  assert.ok(
    process.env.FIRESTORE_EMULATOR_HOST &&
      process.env.FIREBASE_AUTH_EMULATOR_HOST,
    "Requires auth, firestore and functions emulators",
  );
  admin = adminApp({ projectId: "demo-waygo-security" }, "callable-tests");
  db = getFirestore(admin,"waygodb");
  client = initializeApp(
    {
      projectId: "demo-waygo-security",
      apiKey: "demo-api-key",
      authDomain: "demo-waygo-security.firebaseapp.com",
    },
    "callable-client",
  );
  auth = getAuth(client);
  connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
  const user = await createUserWithEmailAndPassword(
    auth,
    `transport-${Date.now()}@example.com`,
    "Strong-test-password-2026",
  );
  uid = user.user.uid;
  token = await user.user.getIdToken();
});
after(async () => {
  await db?.terminate();
  await deleteApp(client);
  await deleteAdminApp(admin);
});
test("callable transport rejects missing, forged, unverified, disabled and revoked authentication", async () => {
  assert.ok((await call("listRides")).error);
  assert.ok((await call("listRides", {}, "forged.payload.signature")).error);
  assert.ok((await call("listRides", {}, token)).error);
  await adminAuth(admin).updateUser(uid, { emailVerified: true });
  await signInWithEmailAndPassword(
    auth,
    auth.currentUser.email,
    "Strong-test-password-2026",
  );
  token = await auth.currentUser.getIdToken(true);
  const ok = await call("listRides", {}, token);
  assert.ok(ok.result);
  assert.ok(Array.isArray(ok.result.rides));
  await new Promise((resolve) => setTimeout(resolve, 1100));
  await adminAuth(admin).revokeRefreshTokens(uid);
  assert.ok((await call("listRides", {}, token)).error);
  await signInWithEmailAndPassword(
    auth,
    auth.currentUser.email,
    "Strong-test-password-2026",
  );
  token = await auth.currentUser.getIdToken(true);
  await adminAuth(admin).updateUser(uid, { disabled: true });
  assert.ok((await call("listRides", {}, token)).error);
});
test("callable action cannot inject a custom admin role", async () => {
  await adminAuth(admin).updateUser(uid, { disabled: false });
  await signInWithEmailAndPassword(
    auth,
    auth.currentUser.email,
    "Strong-test-password-2026",
  );
  token = await auth.currentUser.getIdToken(true);
  const result = await call(
    "reviewDriver",
    { driverId: uid, status: "APPROVED", role: "ADMIN" },
    token,
  );
  assert.ok(result.error);
});

test("real email authentication keeps passenger and approved driver portals isolated", async () => {
  const fixtures = [];
  try {
    for (const role of ["PASSENGER", "DRIVER"]) {
      const user = await adminAuth(admin).createUser({ email: `portal-${role.toLowerCase()}-${Date.now()}@example.test`, password: "Portal-test-only-2026!", emailVerified: true });
      fixtures.push(user.uid);
      if (role === "DRIVER") {
        await adminAuth(admin).setCustomUserClaims(user.uid, { role: "DRIVER" });
        await db.doc(`driver_onboardings/${user.uid}`).set({ approvalStatus: "APPROVED" });
      }
      await assert.rejects(signInWithEmailAndPassword(auth, user.email, "wrong-password"));
      const signed = await signInWithEmailAndPassword(auth, user.email, "Portal-test-only-2026!");
      const bearer = await signed.user.getIdToken(true);
      const accepted = await call("session", { portal: role }, bearer);
      assert.equal(accepted.result.uid, user.uid);
      assert.equal(accepted.result.role, role);
      const other = role === "PASSENGER" ? "DRIVER" : "PASSENGER";
      assert.equal((await call("session", { portal: other, role: other }, bearer)).error.status, "PERMISSION_DENIED");
      assert.equal((await call("reviewDriver", { driverId: user.uid, status: "APPROVED" }, bearer)).error.status, "PERMISSION_DENIED");
      if (role === "DRIVER") {
        await db.doc(`driver_onboardings/${user.uid}`).update({ approvalStatus: "REJECTED" });
        assert.equal((await call("session", { portal: role }, bearer)).error.status, "PERMISSION_DENIED");
      }
    }
  } finally {
    for (const id of fixtures) {
      await adminAuth(admin).deleteUser(id);
      await db.doc(`driver_onboardings/${id}`).delete();
    }
  }
});
