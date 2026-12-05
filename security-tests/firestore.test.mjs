import { readFileSync } from "node:fs";
import { before, after, beforeEach, test } from "node:test";
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc } from "firebase/firestore";
let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-waygo-security",
    firestore: {
      rules: readFileSync(
        new URL("../firestore.rules", import.meta.url),
        "utf8",
      ),
      host: "127.0.0.1",
      port: 8080,
    },
  });
});
after(async () => {
  await env?.cleanup();
});
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const collection of [
      "ride_requests",
      "rides",
      "active_ride_requests",
      "trips_history",
    ]) {
      await setDoc(doc(db, collection, "trip1"), {
        passengerId: "alice",
        driverId: "driver1",
        status: "completed",
        fareGmd: 150,
      });
    }
    await setDoc(doc(db, "users/alice"), {
      uid: "alice",
      role: "PASSENGER",
      name: "Alice",
    });
    await setDoc(doc(db, "driver_locations/driver1"), {
      driverId: "driver1",
      latitude: 13,
      longitude: -16,
    });
    await setDoc(doc(db, "driver_onboardings/driver1"), {
      approvalStatus: "PENDING",
      name: "Driver",
    });
    await setDoc(doc(db, "trip_chats/trip1/messages/m1"), {
      tripId: "trip1",
      senderId: "alice",
      message: "Hello",
      isRead: false,
    });
  });
});
const db = (uid, claims = {}) =>
  env.authenticatedContext(uid, claims).firestore();
const pending = () => ({
  passengerId: "alice",
  driverId: null,
  status: "pending",
  pickupLat: 13,
  pickupLng: -16,
  dropoffLat: 14,
  dropoffLng: -17,
  fareGmd: 150,
});
for (const collection of [
  "ride_requests",
  "rides",
  "active_ride_requests",
  "users",
  "driver_locations",
  "driver_onboardings",
  "trips_history",
  "trip_ratings",
]) {
  test(`anonymous cannot read/write ${collection}`, async () => {
    const ref = doc(
      env.unauthenticatedContext().firestore(),
      collection,
      "trip1",
    );
    await assertFails(getDoc(ref));
    await assertFails(setDoc(ref, pending()));
    await assertFails(deleteDoc(ref));
  });
}
test("owners and assigned drivers can read rides; unrelated users and admin-like emails cannot", async () => {
  await assertSucceeds(getDoc(doc(db("alice"), "ride_requests/trip1")));
  await assertSucceeds(
    getDoc(doc(db("driver1", { role: "DRIVER" }), "ride_requests/trip1")),
  );
  for (const email of [
    "admin@attacker.com",
    "support@waygo.gm",
    "alice@example.com",
  ]) {
    await assertFails(
      getDoc(
        doc(
          db("mallory", { email, email_verified: true }),
          "ride_requests/trip1",
        ),
      ),
    );
  }
  await assertSucceeds(
    getDoc(doc(db("operator", { role: "ADMIN" }), "ride_requests/trip1")),
  );
});
test("ride creation is server-only, including otherwise valid requests and admin clients", async () => {
  for (const context of [db("alice"), db("operator", { role: "ADMIN" })]) {
    await assertFails(setDoc(doc(context, "ride_requests/new"), pending()));
  }
});
test("clients cannot alter fare, assignment, completed history, or self-approve onboarding", async () => {
  for (const patch of [
    { fareGmd: 1 },
    { driverId: "mallory" },
    { passengerId: "mallory" },
    { status: "pending" },
  ]) {
    await assertFails(
      updateDoc(doc(db("alice"), "ride_requests/trip1"), patch),
    );
  }
  await assertFails(setDoc(doc(db("alice"), "trips_history/fake"), pending()));
  await assertFails(
    updateDoc(doc(db("driver1"), "driver_onboardings/driver1"), {
      approvalStatus: "APPROVED",
    }),
  );
  await assertFails(
    setDoc(doc(db("mallory"), "driver_onboardings/victim"), {
      approvalStatus: "PENDING",
    }),
  );
});
test("ride state changes and history are server-only", async () => {
  await env.withSecurityRulesDisabled((ctx) =>
    setDoc(doc(ctx.firestore(), "ride_requests/new"), pending()),
  );
  await assertFails(
    updateDoc(doc(db("alice"), "ride_requests/new"), { status: "CANCELLED" }),
  );
  await assertFails(
    updateDoc(doc(db("operator", { role: "ADMIN" }), "ride_requests/new"), {
      fareGmd: 1,
    }),
  );
});
test("profiles are private and owners cannot grant themselves privileges", async () => {
  await assertFails(getDoc(doc(db("mallory"), "users/alice")));
  await assertFails(
    updateDoc(doc(db("alice"), "users/alice"), { role: "ADMIN" }),
  );
  await assertFails(
    setDoc(doc(db("mallory"), "users/mallory"), {
      uid: "mallory",
      role: "ADMIN",
    }),
  );
  await assertFails(
    setDoc(doc(db("mallory"), "users/mallory"), {
      uid: "mallory",
      isAdmin: true,
    }),
  );
  await assertSucceeds(
    updateDoc(doc(db("alice"), "users/alice"), { name: "New name" }),
  );
  await assertSucceeds(
    setDoc(doc(db("bob"), "users/bob"), {
      uid: "bob",
      role: "PASSENGER",
      name: "Bob",
    }),
  );
});
test("driver telemetry cannot be enumerated or forged by other users", async () => {
  await assertFails(getDoc(doc(db("alice"), "driver_locations/driver1")));
  await assertFails(
    setDoc(doc(db("mallory"), "driver_locations/driver1"), {
      driverId: "driver1",
      latitude: 13,
      longitude: -16,
    }),
  );
  await assertFails(
    setDoc(doc(db("driver1"), "driver_locations/driver1"), {
      driverId: "driver1",
      latitude: 13,
      longitude: -16,
    }),
  );
  await assertFails(
    setDoc(doc(db("driver1", { role: "DRIVER" }), "driver_locations/driver1"), {
      driverId: "driver1",
      latitude: 13,
      longitude: -16,
    }),
  );
});
test("chat access is participant-only, with no sender spoofing or message rewriting", async () => {
  await assertFails(getDoc(doc(db("mallory"), "trip_chats/trip1/messages/m1")));
  const message = {
    tripId: "trip1",
    senderId: "alice",
    senderRole: "PASSENGER",
    message: "Hello",
    isRead: false,
  };
  await assertFails(
    setDoc(doc(db("driver1"), "trip_chats/trip1/messages/spoof"), message),
  );
  await assertFails(
    setDoc(doc(db("alice"), "trip_chats/trip1/messages/m2"), message),
  );
  await assertFails(
    setDoc(doc(db("alice"), "trip_chats/trip1/messages/large"), {
      ...message,
      message: "x".repeat(1001),
    }),
  );
  await assertFails(
    updateDoc(doc(db("driver1"), "trip_chats/trip1/messages/m1"), {
      message: "Changed",
    }),
  );
  await assertSucceeds(
    updateDoc(doc(db("driver1"), "trip_chats/trip1/messages/m1"), {
      isRead: true,
    }),
  );
});
test("client-side rating writes cannot bypass the server", async () => {
  const rating = { tripId: "trip1", driverId: "driver1", stars: 5 };
  await assertFails(
    setDoc(doc(db("mallory"), "trip_ratings/rating_trip1"), rating),
  );
  await assertFails(
    setDoc(doc(db("alice"), "trip_ratings/rating_trip1"), {
      ...rating,
      stars: 6,
    }),
  );
  await assertFails(
    setDoc(doc(db("alice"), "trip_ratings/rating_trip1"), rating),
  );
  await assertFails(
    updateDoc(doc(db("alice"), "trip_ratings/rating_trip1"), { stars: 1 }),
  );
});
test("audit logs cannot be rewritten, even by admin clients; unknown collections are closed", async () => {
  await assertFails(
    setDoc(doc(db("operator", { role: "ADMIN" }), "audit_logs/fake"), {
      message: "fake",
    }),
  );
  await assertFails(
    setDoc(doc(db("alice"), "unknown/fake"), { message: "fake" }),
  );
});

test("trip PIN is visible only to the passenger, never the assigned driver or other users", async () => {
  await env.withSecurityRulesDisabled((ctx) =>
    setDoc(doc(ctx.firestore(), "ride_pins/trip1"), {
      passengerId: "alice",
      pin: "1234",
    }),
  );
  await assertSucceeds(getDoc(doc(db("alice"), "ride_pins/trip1")));
  await assertFails(
    getDoc(doc(db("driver1", { role: "DRIVER" }), "ride_pins/trip1")),
  );
  await assertFails(getDoc(doc(db("mallory"), "ride_pins/trip1")));
});
