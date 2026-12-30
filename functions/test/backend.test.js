import { test, before, beforeEach, after } from "node:test";
import assert from "node:assert/strict";
import { initializeApp, deleteApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { makeService } from "../src/service.js";
import { newRide, transition } from "../src/policy.js";
import { stripeEvent } from "../src/gateways.js";
import Stripe from "stripe";

const alice = {
  uid: "alice",
  role: "PASSENGER",
  verified: true,
  email: "alice@example.com",
};
const bob = { uid: "bob", role: "PASSENGER", verified: true };
const driver = { uid: "driver1", role: "DRIVER", verified: true };
const admin = { uid: "operator", role: "ADMIN", verified: true };
const input = {
  requestId: "ride1",
  pickupLocation: { name: "Pickup", latitude: 13.44, longitude: -16.68 },
  destination: { name: "Destination", latitude: 13.45, longitude: -16.6 },
  vehicleType: "CAR",
  paymentMethod: "STRIPE",
};
const pricing = {
  enabled: true,
  paymentMethods: ["CASH", "STRIPE"],
  version: "test-v1",
  vehicles: {
    CAR: { baseFare: 60, perKm: 22, perMinute: 3, minimumFare: 100 },
  },
};
let app, db, service, rawService, claims;
before(() => {
  assert.ok(
    process.env.FIRESTORE_EMULATOR_HOST,
    "Tests require a Firestore emulator",
  );
  app = initializeApp({ projectId: "demo-waygo-security" }, "backend-tests");
  db = getFirestore(app, "waygodb");
});
after(async () => {
  await db?.terminate();
  await deleteApp(app);
});
beforeEach(async () => {
  await fetch(
    `http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/demo-waygo-security/databases/waygodb/documents`,
    { method: "DELETE" },
  );
  claims = {};
  service = makeService({
    db,
    auth: {
      getUser: async () => ({ customClaims: {}, emailVerified: true }),
      setCustomUserClaims: async (uid, value) => {
        claims[uid] = value;
      },
      revokeRefreshTokens: async () => {},
    },
    gateways: {
      STRIPE: {
        create: async (p) => ({
          id: "cs_test_1",
          url: "https://checkout.stripe.com/test",
        }),
      },
    },
  });
  rawService = service;
  service = {
    ...rawService,
    call: async (actor, action, input = {}) => {
      if (action === "createRide" && actor?.verified) {
        const quote = await rawService.call(actor, "quoteRide", input);
        return rawService.call(actor, action, {
          ...input,
          confirmedFareGmd: quote.fareGmd,
          pricingVersion: quote.pricingVersion,
        });
      }
      return rawService.call(actor, action, input);
    },
  };
  await db.doc("configuration/pricing").set(pricing);
  await db.doc("driver_onboardings/driver1").set({
    approvalStatus: "APPROVED",
    name: "Driver",
    phone: "+2207000000",
    vehicleType: "CAR",
    vehiclePlate: "PLATE",
  });
  await db.doc("driver_locations/driver1").set({
    driverId: "driver1",
    latitude: 13.44,
    longitude: -16.68,
    isOnline: true,
    isAvailable: true,
    lastUpdated: Date.now(),
  });
});
const rejects = async (fn, code) => assert.rejects(fn, (e) => e.code === code);
async function completed() {
  const r = await service.call(alice, "createRide", input);
  await service.call(driver, "acceptRide", { requestId: r.requestId });
  await service.call(driver, "transitionRide", {
    requestId: r.requestId,
    status: "ARRIVED",
  });
  await service.call(driver, "transitionRide", {
    requestId: r.requestId,
    status: "EN_ROUTE",
    pin: r.verificationPin,
  });
  return service.call(driver, "transitionRide", {
    requestId: r.requestId,
    status: "COMPLETED",
  });
}
test("anonymous, unverified and unknown actions are rejected", async () => {
  await rejects(
    () => service.call(null, "createRide", input),
    "unauthenticated",
  );
  await rejects(
    () => service.call({ ...alice, verified: false }, "createRide", input),
    "permission-denied",
  );
  await rejects(
    () => service.call(alice, "__proto__", input),
    "invalid-argument",
  );
});
test("server ignores forged fare, owner, role, driver and payment state", async () => {
  const r = await service.call(alice, "createRide", {
    ...input,
    fareGmd: 1,
    passengerId: "bob",
    driverId: "attacker",
    paymentStatus: "paid",
    status: "COMPLETED",
  });
  assert.equal(r.passengerId, "alice");
  assert.equal(r.driverId, null);
  assert.equal(r.status, "REQUESTED");
  assert.equal(r.paymentStatus, "unpaid");
  assert.ok(r.fareGmd > 100);
  assert.equal((await db.doc("rides/ride1").get()).data().fareGmd, r.fareGmd);
  await rejects(
    () => service.call(bob, "createRide", input),
    "permission-denied",
  );
  const repeat = await service.call(alice, "createRide", input);
  assert.equal(repeat.verificationPin, r.verificationPin);
});
test("unsupported payment providers, invalid geography and unconfigured pricing fail closed", async () => {
  await db
    .doc("configuration/pricing")
    .update({ paymentMethods: ["CASH", "STRIPE", "UNSUPPORTED"] });
  await rejects(
    () =>
      service.call(alice, "quoteRide", {
        ...input,
        paymentMethod: "UNSUPPORTED",
      }),
    "invalid-argument",
  );
  await rejects(
    () =>
      service.call(alice, "beginCheckout", {
        requestId: "ride1",
        provider: "UNSUPPORTED",
      }),
    "invalid-argument",
  );
  await rejects(
    () =>
      service.call(alice, "createRide", {
        ...input,
        pickupLocation: { ...input.pickupLocation, latitude: NaN },
      }),
    "invalid-argument",
  );
  await db.doc("configuration/pricing").delete();
  await rejects(
    () => service.call(alice, "createRide", input),
    "failed-precondition",
  );
});
test("ride assignment is atomic under competing drivers", async () => {
  await service.call(alice, "createRide", input);
  await db
    .doc("driver_onboardings/driver2")
    .set({ approvalStatus: "APPROVED", name: "Driver2", vehicleType: "CAR" });
  await db.doc("driver_locations/driver2").set({
    latitude: 13.44,
    longitude: -16.68,
    isOnline: true,
    isAvailable: true,
    lastUpdated: Date.now(),
  });
  const results = await Promise.allSettled([
    service.call(driver, "acceptRide", { requestId: "ride1" }),
    service.call({ ...driver, uid: "driver2" }, "acceptRide", {
      requestId: "ride1",
    }),
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
});
test("self-assignment, unapproved drivers and stale positions cannot accept", async () => {
  await service.call(alice, "createRide", input);
  await rejects(
    () => service.call(alice, "acceptRide", { requestId: "ride1" }),
    "permission-denied",
  );
  await db
    .doc("driver_onboardings/driver1")
    .update({ approvalStatus: "REJECTED" });
  await rejects(
    () => service.call(driver, "acceptRide", { requestId: "ride1" }),
    "permission-denied",
  );
  await db
    .doc("driver_onboardings/driver1")
    .update({ approvalStatus: "APPROVED" });
  await db.doc("driver_locations/driver1").update({ lastUpdated: 0 });
  await rejects(
    () => service.call(driver, "acceptRide", { requestId: "ride1" }),
    "failed-precondition",
  );
});
test("PIN is private to the passenger and not present in ride or dispatch documents", async () => {
  const r = await service.call(alice, "createRide", input);
  for (const c of [
    "ride_requests",
    "rides",
    "active_ride_requests",
    "dispatch_requests",
  ])
    assert.equal(
      (await db.doc(`${c}/ride1`).get()).data().verificationPin,
      undefined,
    );
  await service.call(driver, "acceptRide", { requestId: "ride1" });
  assert.equal(
    (await service.call(driver, "getRide", { requestId: "ride1" }))
      .verificationPin,
    undefined,
  );
  assert.equal(
    (await service.call(alice, "getRide", { requestId: "ride1" }))
      .verificationPin,
    r.verificationPin,
  );
});
test("passengers cannot complete trips and drivers cannot skip states or bypass PIN", async () => {
  const r = await service.call(alice, "createRide", input);
  await service.call(driver, "acceptRide", { requestId: "ride1" });
  await rejects(
    () =>
      service.call(alice, "transitionRide", {
        requestId: "ride1",
        status: "ARRIVED",
      }),
    "permission-denied",
  );
  await rejects(
    () =>
      service.call(driver, "transitionRide", {
        requestId: "ride1",
        status: "COMPLETED",
      }),
    "failed-precondition",
  );
  await service.call(driver, "transitionRide", {
    requestId: "ride1",
    status: "ARRIVED",
  });
  await rejects(
    () =>
      service.call(driver, "transitionRide", {
        requestId: "ride1",
        status: "EN_ROUTE",
        pin: "0000",
      }),
    "permission-denied",
  );
  await service.call(driver, "transitionRide", {
    requestId: "ride1",
    status: "EN_ROUTE",
    pin: r.verificationPin,
  });
});
test("completed history, commission and availability are server-owned", async () => {
  const r = await completed();
  assert.equal(r.status, "COMPLETED");
  assert.equal(r.commissionGmd, Math.floor(r.fareGmd * 0.15));
  assert.equal(
    (await db.doc("trips_history/ride1").get()).data().passengerId,
    "alice",
  );
  assert.equal(
    (await db.doc("driver_locations/driver1").get()).data().activeRideId,
    null,
  );
});
test("driver cannot make itself available while assigned", async () => {
  await service.call(alice, "createRide", input);
  await service.call(driver, "acceptRide", { requestId: "ride1" });
  await service.call(driver, "updateLocation", {
    latitude: 13.44,
    longitude: -16.68,
    isOnline: true,
    isAvailable: true,
    activeRideId: null,
  });
  const d = (await db.doc("driver_locations/driver1").get()).data();
  assert.equal(d.activeRideId, "ride1");
  assert.equal(d.isAvailable, false);
});
test("nearby discovery and dispatch omit personal data and precise coordinates", async () => {
  await service.call(alice, "createRide", input);
  const feed = await service.call(driver, "availableRides", {});
  assert.equal(feed.rides.length, 1);
  for (const k of ["passengerId", "passengerPhone", "verificationPin"])
    assert.equal(feed.rides[0][k], undefined);
  const near = await service.call(alice, "nearbyDrivers", {
    latitude: 13.44,
    longitude: -16.68,
  });
  assert.equal(near.drivers.length, 1);
  assert.equal(near.drivers[0].driverPhone, undefined);
  await rejects(
    () => service.call(bob, "assignedLocation", { requestId: "ride1" }),
    "permission-denied",
  );
});
test("only admins can approve drivers; client input cannot create ADMIN", async () => {
  await rejects(
    () =>
      service.call(alice, "reviewDriver", {
        driverId: "driver1",
        status: "APPROVED",
      }),
    "permission-denied",
  );
  await service.call(alice, "submitOnboarding", {
    name: "Alice",
    phone: "+2207000000",
    vehicleType: "CAR",
    vehiclePlate: "PLATE",
    driverLicense: "LICENSE",
    role: "ADMIN",
    approvalStatus: "APPROVED",
  });
  assert.equal(
    (await db.doc("driver_onboardings/alice").get()).data().approvalStatus,
    "PENDING",
  );
  await service.call(admin, "reviewDriver", {
    driverId: "alice",
    status: "APPROVED",
  });
  assert.equal(claims.alice.role, "DRIVER");
});
test("checkout requires the ride passenger, completed status and matching provider", async () => {
  await service.call(alice, "createRide", input);
  await rejects(
    () =>
      service.call(alice, "beginCheckout", {
        requestId: "ride1",
        provider: "STRIPE",
      }),
    "failed-precondition",
  );
  await service.call(driver, "acceptRide", { requestId: "ride1" });
  await service.call(driver, "transitionRide", {
    requestId: "ride1",
    status: "CANCELLED",
  });
  await rejects(
    () =>
      service.call(alice, "beginCheckout", {
        requestId: "ride1",
        provider: "STRIPE",
      }),
    "failed-precondition",
  );
});
test("settlement checks amount, currency, reference and provider; duplicate webhook is idempotent", async () => {
  const r = await completed();
  await rejects(
    () =>
      service.call(bob, "beginCheckout", {
        requestId: "ride1",
        provider: "STRIPE",
      }),
    "permission-denied",
  );
  await service.call(alice, "beginCheckout", {
    requestId: "ride1",
    provider: "STRIPE",
    amountMinor: 1,
  });
  const p = (await db.doc("payments/ride1").get()).data();
  assert.equal(p.amountMinor, r.fareGmd * 100);
  const event = {
    reference: p.reference,
    status: "successful",
    amountMinor: p.amountMinor,
    currency: "GMD",
    providerId: "cs_test_1",
  };
  for (const patch of [
    { amountMinor: 1 },
    { currency: "USD" },
    { status: "failed" },
  ])
    await rejects(
      () => service.settlePayment("STRIPE", { ...event, ...patch }),
      "failed-precondition",
    );
  await rejects(
    () => service.settlePayment("UNSUPPORTED", event),
    "failed-precondition",
  );
  await service.settlePayment("STRIPE", event);
  assert.equal(
    (await service.call(alice, "paymentStatus", { requestId: "ride1" }))
      .paymentStatus,
    "paid",
  );
  assert.deepEqual(await service.settlePayment("STRIPE", event), {
    duplicate: true,
  });
});
test("Stripe signatures must be genuine; unpaid and unrelated events do not settle", () => {
  const key = "sk_test_dummy",
    secret = "whsec_unit_test",
    stripe = new Stripe(key);
  const payload = JSON.stringify({
    id: "evt_test",
    type: "checkout.session.completed",
    data: {
      object: {
        id: "cs_test_1",
        mode: "payment",
        payment_status: "paid",
        client_reference_id: "reference",
        amount_total: 10000,
        currency: "gmd",
      },
    },
  });
  const signature = stripe.webhooks.generateTestHeaderString({
    payload,
    secret,
  });
  assert.equal(
    stripeEvent(Buffer.from(payload), signature, key, secret).amountMinor,
    10000,
  );
  assert.throws(
    () => stripeEvent(Buffer.from(payload + " "), signature, key, secret),
    (e) => e.code === "permission-denied",
  );
});
test("rating requires the real completed passenger and is single-use", async () => {
  await completed();
  await rejects(
    () => service.call(bob, "rateRide", { requestId: "ride1", stars: 5 }),
    "permission-denied",
  );
  await service.call(alice, "rateRide", { requestId: "ride1", stars: 5 });
  await rejects(
    () => service.call(alice, "rateRide", { requestId: "ride1", stars: 1 }),
    "already-exists",
  );
});

test("concurrent passenger bookings cannot create two active rides", async () => {
  const results = await Promise.allSettled([
    service.call(alice, "createRide", input),
    service.call(alice, "createRide", { ...input, requestId: "ride2" }),
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
});
test("unpaid digital rides block new bookings until verified settlement", async () => {
  const r = await completed();
  await rejects(
    () => service.call(alice, "createRide", { ...input, requestId: "ride2" }),
    "failed-precondition",
  );
  await service.call(alice, "beginCheckout", {
    requestId: "ride1",
    provider: "STRIPE",
  });
  const p = (await db.doc("payments/ride1").get()).data();
  await service.settlePayment("STRIPE", {
    reference: p.reference,
    status: "successful",
    amountMinor: p.amountMinor,
    currency: "GMD",
    providerId: "cs_test_1",
  });
  assert.equal(
    (await service.call(alice, "createRide", { ...input, requestId: "ride2" }))
      .requestId,
    "ride2",
  );
});
test("payment settlement preserves a previously submitted rating", async () => {
  const ride = await completed();
  await service.call(alice, "rateRide", {
    requestId: "ride1",
    stars: 5,
    comment: "Safe ride",
  });
  await service.call(alice, "beginCheckout", {
    requestId: "ride1",
    provider: "STRIPE",
  });
  const p = (await db.doc("payments/ride1").get()).data();
  await service.settlePayment("STRIPE", {
    reference: p.reference,
    status: "successful",
    amountMinor: p.amountMinor,
    currency: "GMD",
    providerId: "cs_test_1",
  });
  const history = (await db.doc("trips_history/ride1").get()).data();
  assert.equal(history.rating, 5);
  assert.equal(history.reviewComment, "Safe ride");
  assert.equal(history.timestamp, ride.completedAt);
});
test("chat uses server identity and rejects spoofing, outsiders and duplicate message edits", async () => {
  await service.call(alice, "createRide", input);
  await service.call(driver, "acceptRide", { requestId: "ride1" });
  await service.call(alice, "sendMessage", {
    requestId: "ride1",
    messageId: "m1",
    message: "Hello",
    senderId: "driver1",
    senderRole: "ADMIN",
  });
  const message = (await db.doc("trip_chats/ride1/messages/m1").get()).data();
  assert.equal(message.senderId, "alice");
  assert.equal(message.senderRole, "PASSENGER");
  await rejects(
    () =>
      service.call(bob, "sendMessage", {
        requestId: "ride1",
        messageId: "m2",
        message: "Hello",
      }),
    "permission-denied",
  );
  await rejects(
    () =>
      service.call(alice, "sendMessage", {
        requestId: "ride1",
        messageId: "m1",
        message: "Changed",
      }),
    "permission-denied",
  );
});

test("booking cannot charge a fare the passenger has not confirmed", async () => {
  const quote = await rawService.call(alice, "quoteRide", input);
  await rejects(
    () =>
      rawService.call(alice, "createRide", {
        ...input,
        confirmedFareGmd: 1,
        pricingVersion: quote.pricingVersion,
      }),
    "failed-precondition",
  );
  await rejects(
    () =>
      rawService.call(alice, "createRide", {
        ...input,
        confirmedFareGmd: quote.fareGmd,
        pricingVersion: "stale",
      }),
    "failed-precondition",
  );
});

test("session enforces requested portal and current driver approval", async () => {
  assert.equal((await service.call(alice, "session", { portal: "PASSENGER" })).role, "PASSENGER");
  assert.equal((await service.call(driver, "session", { portal: "DRIVER" })).role, "DRIVER");
  await rejects(() => service.call(alice, "session", { portal: "DRIVER", role: "DRIVER" }), "permission-denied");
  await rejects(() => service.call(driver, "session", { portal: "PASSENGER" }), "permission-denied");
  await rejects(() => service.call(admin, "session", { portal: "PASSENGER" }), "permission-denied");
  await rejects(() => service.call(alice, "session", { portal: "ADMIN" }), "invalid-argument");
  for (const approvalStatus of ["PENDING", "REJECTED"]) {
    await db.doc("driver_onboardings/driver1").update({ approvalStatus });
    await rejects(() => service.call(driver, "session", { portal: "DRIVER" }), "permission-denied");
    await rejects(() => service.call(driver, "session"), "permission-denied");
  }
});
test("driver accounts cannot quote, book, pay or rate as passengers", async () => {
  for (const action of ["quoteRide", "createRide", "beginCheckout", "rateRide"]) {
    await rejects(() => service.call(driver, action, { ...input, role: "PASSENGER" }), "permission-denied");
  }
  assert.equal((await db.doc("ride_requests/ride1").get()).exists, false);
});
test("ride history cannot switch roles through an asDriver input", async () => {
  await rejects(() => service.call(alice, "listRides", { asDriver: true, role: "DRIVER" }), "permission-denied");
  await rejects(() => service.call(driver, "listRides", { asDriver: false }), "permission-denied");
  assert.deepEqual((await service.call(driver, "listRides", { asDriver: true })).rides, []);
  assert.deepEqual((await service.call(alice, "listRides")).rides, []);
});
test("passenger accounts cannot perform driver dispatch or telemetry operations", async () => {
  for (const action of ["acceptRide", "availableRides", "updateLocation"]) {
    await rejects(() => service.call(alice, action, { ...input, role: "DRIVER", driverId: "driver1" }), "permission-denied");
  }
});
