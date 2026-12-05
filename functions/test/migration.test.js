import { test } from "node:test";
import assert from "node:assert/strict";
import { migrateLegacy } from "../src/migration.js";
const owner = { uid: "alice", email: "verified@example.com" };
test("legacy balances, ride states and exposed PINs cannot become payable active rides", () => {
  const r = migrateLegacy(
    "ride_requests/old",
    {
      passengerId: "fake",
      driverId: "fake",
      status: "EN_ROUTE",
      fareGmd: 1,
      paymentStatus: "paid",
      verificationPin: "1234",
    },
    owner,
    { uid: "driver1" },
  );
  assert.equal(r.data.status, "LEGACY_REVIEW");
  assert.equal(r.data.paymentStatus, "requires_review");
  assert.equal(r.data.verificationPin, undefined);
  assert.equal(r.data.passengerId, "alice");
});
test("legacy profile roles and claims are discarded, and email comes from verified auth", () => {
  const r = migrateLegacy(
    "users/old",
    {
      role: "ADMIN",
      admin: true,
      email: "attacker@example.com",
      name: "Profile",
    },
    owner,
  );
  assert.equal(r.destination, "users/alice");
  assert.equal(r.data.role, "PASSENGER");
  assert.equal(r.data.admin, undefined);
  assert.equal(r.data.email, owner.email);
});
test("old driver approvals are never imported as trusted approval", () => {
  const r = migrateLegacy(
    "driver_onboardings/old",
    { approvalStatus: "APPROVED", isVerified: true, role: "DRIVER" },
    owner,
  );
  assert.equal(r.data.approvalStatus, "PENDING");
  assert.equal(r.data.isVerified, false);
  assert.equal(r.data.role, undefined);
});
test("stale driver GPS is archived without creating a live location", () => {
  assert.equal(
    migrateLegacy(
      "driver_locations/old",
      { latitude: 13, longitude: -16 },
      null,
    ).destination,
    null,
  );
});
test("migration never guesses an unverified owner", () => {
  assert.throws(() =>
    migrateLegacy("users/old", { email: "alice@example.com" }, null),
  );
});
