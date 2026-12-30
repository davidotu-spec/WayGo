import { createHash } from "node:crypto";
import {
  ApiError,
  requireThat,
  object,
  text,
  id,
  coords,
  actorRequired,
  participant,
  newRide,
  transition,
  distanceKm,
  dispatchProjection,
  verifiedPayment,
} from "./policy.js";

export function makeService({
  db,
  auth,
  gateways = {},
  now = () => Date.now(),
}) {
  const rides = db.collection("ride_requests");
  const driverRef = (uid) => db.collection("driver_onboardings").doc(uid);
  const audit = (tx, actor, action, resource) =>
    tx.create(db.collection("audit_logs").doc(), {
      actorId: actor.uid,
      action,
      resource,
      timestamp: now(),
    });
  async function approvedDriver(actor) {
    actorRequired(actor, "DRIVER");
    const snap = await driverRef(actor.uid).get();
    requireThat(
      snap.data()?.approvalStatus === "APPROVED",
      "permission-denied",
      "Driver approval is required.",
    );
    return snap.data();
  }
  async function limit(actor, action, max = 60, periodMs = 60000) {
    const bucket = Math.floor(now() / periodMs),
      ref = db
        .collection("_rate_limits")
        .doc(`${actor.uid}_${action}_${bucket}`);
    await db.runTransaction(async (tx) => {
      const snap = await tx.get(ref),
        count = snap.data()?.count ?? 0;
      requireThat(
        count < max,
        "resource-exhausted",
        "Too many requests. Please try again later.",
      );
      tx.set(ref, {
        count: count + 1,
        expiresAt: new Date((bucket + 2) * periodMs),
      });
    });
  }
  function writeRide(tx, ride) {
    if (ride.verificationPin) {
      tx.set(db.doc(`ride_pins/${ride.requestId}`), {
        passengerId: ride.passengerId,
        pin: ride.verificationPin,
      });
      const { verificationPin, ...publicRide } = ride;
      ride = publicRide;
    }
    for (const collection of ["ride_requests", "rides", "active_ride_requests"])
      tx.set(db.collection(collection).doc(ride.requestId), ride);
    if (["COMPLETED", "CANCELLED"].includes(ride.status))
      tx.set(
        db.collection("trips_history").doc(ride.requestId),
        {
          ...ride,
          id: ride.requestId,
          timestamp: ride.completedAt || ride.updatedAt,
        },
        { merge: true },
      );
    const dispatch = db.collection("dispatch_requests").doc(ride.requestId);
    if (ride.status === "REQUESTED") tx.set(dispatch, dispatchProjection(ride));
    else tx.delete(dispatch);
  }
  const methods = {
    async session(actor, input) {
      if (input.portal !== undefined) {
        requireThat(["PASSENGER", "DRIVER"].includes(input.portal), "invalid-argument", "Unknown sign-in portal.");
        requireThat(actor.role === input.portal, "permission-denied", "This account is not authorized for the selected portal.");
      }
      if (actor.role === "DRIVER") await approvedDriver(actor);
      const application = (await driverRef(actor.uid).get()).data();
      return {
        uid: actor.uid,
        role: actor.role,
        displayName: actor.name,
        email: actor.email,
        phone: actor.phone,
        driver: application || null,
      };
    },
    async listRides(actor, input) {
      if (actor.role !== "ADMIN") requireThat(actor.role === (input.asDriver ? "DRIVER" : "PASSENGER"), "permission-denied", "This ride history is not available for your account role.");
      let query = rides;
      if (actor.role !== "ADMIN")
        query = query.where(
          input.asDriver ? "driverId" : "passengerId",
          "==",
          actor.uid,
        );
      const snap = await query.limit(100).get();
      return {
        rides: snap.docs
          .map((d) => d.data())
          .filter((r) => !input.status || r.status === input.status),
      };
    },
    async driverLocation(actor, input) {
      const driverId = id(input.driverId);
      if (actor.uid === driverId || actor.role === "ADMIN")
        return {
          location:
            (await db.doc(`driver_locations/${driverId}`).get()).data() || null,
        };
      const snap = await rides
        .where("passengerId", "==", actor.uid)
        .limit(100)
        .get();
      const ride = snap.docs
        .map((d) => d.data())
        .find(
          (r) =>
            r.driverId === driverId &&
            ["ACCEPTED", "ARRIVED", "EN_ROUTE"].includes(r.status),
        );
      requireThat(
        ride,
        "permission-denied",
        "No active ride with this driver.",
      );
      return methods.assignedLocation(actor, { requestId: ride.requestId });
    },
    async allOnlineDrivers(actor) {
      actorRequired(actor, "ADMIN");
      const snap = await db
        .collection("driver_locations")
        .where("isOnline", "==", true)
        .limit(100)
        .get();
      return { drivers: snap.docs.map((d) => d.data()) };
    },
    async getRide(actor, input) {
      const ride = (await rides.doc(id(input.requestId)).get()).data();
      participant(actor, ride);
      if (actor.uid === ride.passengerId)
        ride.verificationPin =
          (await db.doc(`ride_pins/${ride.requestId}`).get()).data()?.pin || "";
      return ride;
    },
    async quoteRide(actor, input) {
      const pricing = (await db.doc("configuration/pricing").get()).data();
      const quote = newRide(input, actor, pricing, now());
      return {
        fareGmd: quote.fareGmd,
        currency: "GMD",
        pricingVersion: quote.pricingVersion,
        distanceKm: quote.distanceKm,
      };
    },
    async createRide(actor, input) {
      const requestId = id(input.requestId);
      const result = await db.runTransaction(async (tx) => {
        const ref = rides.doc(requestId),
          old = await tx.get(ref);
        if (old.exists) {
          participant(actor, old.data());
          requireThat(
            old.data().passengerId === actor.uid,
            "permission-denied",
            "Request ID is already used.",
          );
          const pins = await tx.get(db.doc(`ride_pins/${requestId}`));
          return { ...old.data(), verificationPin: pins.data()?.pin || "" };
        }
        const [pricing, profile, state] = await Promise.all([
          tx.get(db.doc("configuration/pricing")),
          tx.get(db.doc(`users/${actor.uid}`)),
          tx.get(db.doc(`_passenger_state/${actor.uid}`)),
        ]);
        requireThat(
          !state.data()?.activeRideId && !state.data()?.unpaidRideId,
          "failed-precondition",
          "Finish and settle your current ride before booking another.",
        );
        const ride = {
          ...newRide(
            input,
            {
              ...actor,
              name: profile.data()?.displayName || actor.name,
              phone: actor.phone || profile.data()?.phoneNumber,
            },
            pricing.data(),
            now(),
          ),
          requestId,
        };
        requireThat(
          input.confirmedFareGmd === ride.fareGmd &&
            input.pricingVersion === ride.pricingVersion,
          "failed-precondition",
          "Fare changed. Confirm a fresh server quote before booking.",
        );
        writeRide(tx, ride);
        tx.set(
          db.doc(`_passenger_state/${actor.uid}`),
          { activeRideId: requestId },
          { merge: true },
        );
        audit(tx, actor, "ride.created", requestId);
        return ride;
      });
      return result;
    },
    async acceptRide(actor, input) {
      const driver = await approvedDriver(actor),
        ref = rides.doc(id(input.requestId));
      return db.runTransaction(async (tx) => {
        const [snap, loc] = await Promise.all([
          tx.get(ref),
          tx.get(db.doc(`driver_locations/${actor.uid}`)),
        ]);
        const ride = snap.data();
        requireThat(
          ride &&
            !ride.legacyImported &&
            ride.pricingVersion &&
            ride.status === "REQUESTED" &&
            !ride.driverId,
          "failed-precondition",
          "This ride has already been assigned.",
        );
        requireThat(
          ride.passengerId !== actor.uid,
          "permission-denied",
          "You cannot accept your own ride.",
        );
        requireThat(
          ride.vehicleType === driver.vehicleType,
          "failed-precondition",
          "Vehicle type does not match.",
        );
        const location = loc.data();
        requireThat(
          location?.isOnline === true &&
            location?.isAvailable === true &&
            !location.activeRideId &&
            now() - location.lastUpdated <= 120000,
          "failed-precondition",
          "Update your available location before accepting.",
        );
        requireThat(
          distanceKm(location, {
            latitude: ride.pickupLat,
            longitude: ride.pickupLng,
          }) <= 15,
          "permission-denied",
          "Pickup is outside your dispatch area.",
        );
        const next = {
          ...ride,
          driverId: actor.uid,
          driverName: driver.name,
          driverPhone: driver.phone,
          vehiclePlate: driver.vehiclePlate,
          status: "ACCEPTED",
          updatedAt: now(),
        };
        writeRide(tx, next);
        tx.update(loc.ref, {
          isAvailable: false,
          activeRideId: ride.requestId,
        });
        audit(tx, actor, "ride.accepted", ride.requestId);
        return next;
      });
    },
    async transitionRide(actor, input) {
      const ref = rides.doc(id(input.requestId));
      return db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        requireThat(snap.exists, "not-found", "Ride not found.");
        const ride = snap.data();
        requireThat(
          !ride.legacyImported && ride.pricingVersion,
          "failed-precondition",
          "Legacy ride requires operator review.",
        );
        // Read the driver's approval on every transition; revoked drivers cannot continue.
        const approval = ride.driverId
          ? await tx.get(driverRef(ride.driverId))
          : null;
        if (actor.role !== "ADMIN" && input.status !== "CANCELLED")
          requireThat(
            approval?.data()?.approvalStatus === "APPROVED",
            "permission-denied",
            "Driver approval is required.",
          );
        const pins = await tx.get(db.doc(`ride_pins/${ride.requestId}`));
        const next = transition(
          actor,
          { ...ride, verificationPin: pins.data()?.pin },
          input.status,
          input.pin,
        );
        delete next.verificationPin;
        if (next.status === "COMPLETED") {
          next.commissionGmd = Math.floor(ride.fareGmd * 0.15);
          next.completedAt = now();
        }
        writeRide(tx, next);
        if (["COMPLETED", "CANCELLED"].includes(next.status))
          tx.set(
            db.doc(`_passenger_state/${ride.passengerId}`),
            {
              activeRideId: null,
              unpaidRideId:
                next.status === "COMPLETED" && ride.paymentMethod !== "CASH"
                  ? ride.requestId
                  : null,
            },
            { merge: true },
          );
        if (ride.driverId && ["COMPLETED", "CANCELLED"].includes(next.status))
          tx.set(
            db.doc(`driver_locations/${ride.driverId}`),
            { isAvailable: true, activeRideId: null },
            { merge: true },
          );
        audit(tx, actor, `ride.${input.status.toLowerCase()}`, ride.requestId);
        return next;
      });
    },
    async availableRides(actor) {
      const driver = await approvedDriver(actor);
      const loc = (await db.doc(`driver_locations/${actor.uid}`).get()).data();
      requireThat(
        loc?.isOnline && !loc.activeRideId && now() - loc.lastUpdated <= 120000,
        "failed-precondition",
        "A recent available driver location is required.",
      );
      const snap = await db
        .collection("dispatch_requests")
        .where("vehicleType", "==", driver.vehicleType)
        .limit(100)
        .get();
      return {
        rides: snap.docs
          .map((d) => d.data())
          .filter(
            (r) =>
              distanceKm(loc, {
                latitude: r.pickupLat,
                longitude: r.pickupLng,
              }) <= 15,
          ),
      };
    },
    async updateLocation(actor, input) {
      const driver = await approvedDriver(actor);
      coords(input.latitude, input.longitude);
      requireThat(
        typeof input.isOnline === "boolean",
        "invalid-argument",
        "Online state is required.",
      );
      const ref = db.doc(`driver_locations/${actor.uid}`);
      return db.runTransaction(async (tx) => {
        const old = (await tx.get(ref)).data();
        const location = {
          driverId: actor.uid,
          driverName: driver.name,
          driverPhone: driver.phone,
          vehiclePlate: driver.vehiclePlate,
          vehicleType: driver.vehicleType,
          latitude: input.latitude,
          longitude: input.longitude,
          bearing: Number.isFinite(input.bearing) ? input.bearing : 0,
          speedMps:
            Number.isFinite(input.speedMps) && input.speedMps >= 0
              ? input.speedMps
              : 0,
          isOnline: input.isOnline,
          isAvailable: !old?.activeRideId,
          activeRideId: old?.activeRideId ?? null,
          lastUpdated: now(),
        };
        tx.set(ref, location);
        return { updated: true };
      });
    },
    async nearbyDrivers(actor, input) {
      coords(input.latitude, input.longitude);
      const snap = await db
        .collection("driver_locations")
        .where("isOnline", "==", true)
        .limit(100)
        .get();
      const drivers = snap.docs
        .map((d) => d.data())
        .filter(
          (d) =>
            d.isAvailable &&
            now() - d.lastUpdated <= 120000 &&
            (!input.vehicleType ||
              input.vehicleType === "ALL" ||
              d.vehicleType === input.vehicleType) &&
            distanceKm(d, input) <= 10,
        )
        .map((d) => ({
          driverId: d.driverId,
          vehicleType: d.vehicleType,
          latitude: Math.round(d.latitude * 100) / 100,
          longitude: Math.round(d.longitude * 100) / 100,
          isOnline: true,
          isAvailable: true,
          lastUpdated: d.lastUpdated,
          distanceFromPickupKm: Math.round(distanceKm(d, input) * 10) / 10,
        }));
      return { drivers };
    },
    async assignedLocation(actor, input) {
      const ride = (await rides.doc(id(input.requestId)).get()).data();
      participant(actor, ride);
      requireThat(
        ["ACCEPTED", "ARRIVED", "EN_ROUTE"].includes(ride.status) &&
          ride.driverId,
        "failed-precondition",
        "No active assigned driver.",
      );
      const loc = (
        await db.doc(`driver_locations/${ride.driverId}`).get()
      ).data();
      return {
        location:
          loc && now() - loc.lastUpdated <= 120000
            ? {
                driverId: loc.driverId,
                latitude: loc.latitude,
                longitude: loc.longitude,
                bearing: loc.bearing || 0,
                speedMps: loc.speedMps || 0,
                lastUpdated: loc.lastUpdated,
              }
            : null,
      };
    },
    async submitOnboarding(actor, input) {
      const data = {
        id: actor.uid,
        name: text(input.name, "name"),
        phone:
          actor.phone ||
          (typeof input.phone === "string" ? input.phone.slice(0, 30) : ""),
        vehicleType: text(input.vehicleType, "vehicle type", 20),
        vehiclePlate: text(input.vehiclePlate, "vehicle plate", 30),
        driverLicense: text(input.driverLicense, "license", 100),
        approvalStatus: "PENDING",
        updatedAt: now(),
      };
      requireThat(
        ["CAR", "TAXI", "TRICYCLE", "VAN"].includes(data.vehicleType),
        "invalid-argument",
        "Invalid vehicle type.",
      );
      await db.runTransaction(async (tx) => {
        const ref = driverRef(actor.uid);
        const old = await tx.get(ref);
        requireThat(
          !old.exists || old.data().approvalStatus === "PENDING",
          "failed-precondition",
          "Application is already reviewed.",
        );
        tx.set(ref, data);
        audit(tx, actor, "driver.applied", actor.uid);
      });
      return { submitted: true };
    },
    async reviewDriver(actor, input) {
      actorRequired(actor, "ADMIN");
      const uid = id(input.driverId);
      requireThat(
        ["APPROVED", "REJECTED"].includes(input.status),
        "invalid-argument",
        "Invalid approval status.",
      );
      const ref = driverRef(uid);
      requireThat(
        (await ref.get()).exists,
        "not-found",
        "Driver application not found.",
      );
      // No client endpoint can create ADMIN claims. Existing custom claims are preserved.
      const user = await auth.getUser(uid);
      if (input.status === "APPROVED")
        requireThat(
          user.emailVerified || user.phoneNumber,
          "failed-precondition",
          "Verify the applicant identity first.",
        );
      const claims = { ...user.customClaims };
      if (input.status === "APPROVED") claims.role = "DRIVER";
      else if (claims.role === "DRIVER") delete claims.role;
      requireThat(
        user.customClaims?.role !== "ADMIN",
        "failed-precondition",
        "Do not change an administrator through driver approval.",
      );
      // Deactivate access before changing claims; a partial failure never grants an approved role.
      await ref.update({ approvalStatus: "REVIEWING" });
      await auth.setCustomUserClaims(uid, claims);
      await auth.revokeRefreshTokens(uid);
      await db.runTransaction(async (tx) => {
        tx.update(ref, {
          approvalStatus: input.status,
          reviewedBy: actor.uid,
          updatedAt: now(),
        });
        audit(tx, actor, "driver.reviewed", uid);
      });
      return { status: input.status };
    },
    async beginCheckout(actor, input) {
      const rideId = id(input.requestId),
        provider = input.provider;
      requireThat(
        provider === "STRIPE",
        "invalid-argument",
        "Invalid payment provider.",
      );
      const gateway = gateways[provider];
      requireThat(
        gateway,
        "failed-precondition",
        "This payment provider is not configured.",
      );
      const ref = db.doc(`payments/${rideId}`),
        reference = `waygo_${createHash("sha256").update(rideId).digest("hex").slice(0, 40)}`;
      const payment = await db.runTransaction(async (tx) => {
        const [rideSnap, old] = await Promise.all([
          tx.get(rides.doc(rideId)),
          tx.get(ref),
        ]);
        const ride = rideSnap.data();
        participant(actor, ride);
        requireThat(
          actor.uid === ride.passengerId,
          "permission-denied",
          "Only the passenger can pay.",
        );
        requireThat(
          ride.pricingVersion &&
            !ride.legacyImported &&
            ride.status === "COMPLETED" &&
            ride.paymentStatus !== "paid",
          "failed-precondition",
          "Only unpaid completed rides can be paid.",
        );
        requireThat(
          ride.paymentMethod === provider,
          "failed-precondition",
          "Payment provider does not match the ride.",
        );
        if (old.exists) {
          requireThat(
            old.data().provider === provider &&
              old.data().amountMinor === ride.fareGmd * 100,
            "failed-precondition",
            "Payment details changed.",
          );
          return old.data();
        }
        const p = {
          rideId,
          passengerId: actor.uid,
          provider,
          reference,
          amountMinor: ride.fareGmd * 100,
          currency: "GMD",
          status: "pending",
          createdAt: now(),
        };
        tx.create(ref, p);
        return p;
      });
      if (payment.checkoutUrl)
        return { url: payment.checkoutUrl, requestId: rideId };
      const checkout = await gateway.create(payment, actor);
      const expectedHost = "checkout.stripe.com";
      requireThat(
        typeof checkout.url === "string" &&
          new URL(checkout.url).protocol === "https:" &&
          new URL(checkout.url).hostname === expectedHost,
        "internal",
        "Invalid payment gateway response.",
      );
      await ref.set(
        { checkoutUrl: checkout.url, providerSessionId: checkout.id },
        { merge: true },
      );
      return { url: checkout.url, requestId: rideId };
    },
    async paymentStatus(actor, input) {
      const ride = (await rides.doc(id(input.requestId)).get()).data();
      participant(actor, ride);
      return {
        requestId: ride.requestId,
        paymentStatus: ride.paymentStatus || "unpaid",
        fareGmd: ride.fareGmd,
        currency: "GMD",
      };
    },
    async sendMessage(actor, input) {
      const rideId = id(input.requestId),
        messageId = id(input.messageId),
        message = text(input.message, "message", 1000);
      return db.runTransaction(async (tx) => {
        const ride = (await tx.get(rides.doc(rideId))).data();
        participant(actor, ride);
        const role =
          actor.uid === ride.passengerId
            ? "PASSENGER"
            : actor.uid === ride.driverId && actor.role === "DRIVER"
              ? "DRIVER"
              : actor.role === "ADMIN"
                ? "ADMIN"
                : null;
        requireThat(
          role,
          "permission-denied",
          "You cannot send a message as this participant.",
        );
        const ref = db.doc(`trip_chats/${rideId}/messages/${messageId}`),
          old = await tx.get(ref);
        if (old.exists) {
          requireThat(
            old.data().senderId === actor.uid && old.data().message === message,
            "permission-denied",
            "Message identifier is already used.",
          );
          return { sent: true };
        }
        tx.create(ref, {
          id: messageId,
          tripId: rideId,
          senderId: actor.uid,
          senderName: actor.name || role,
          senderRole: role,
          message,
          timestamp: now(),
          isRead: false,
        });
        return { sent: true };
      });
    },
    async rateRide(actor, input) {
      const ride = (await rides.doc(id(input.requestId)).get()).data();
      participant(actor, ride);
      requireThat(
        actor.uid === ride.passengerId && ride.status === "COMPLETED",
        "permission-denied",
        "Only the passenger can rate a completed ride.",
      );
      requireThat(
        Number.isInteger(input.stars) && input.stars >= 1 && input.stars <= 5,
        "invalid-argument",
        "Invalid star rating.",
      );
      const data = {
        tripId: ride.requestId,
        driverId: ride.driverId,
        passengerId: actor.uid,
        stars: input.stars,
        reviewComment:
          typeof input.comment === "string" ? input.comment.slice(0, 1000) : "",
        timestamp: now(),
      };
      await db.runTransaction(async (tx) => {
        const ref = db.doc(`trip_ratings/rating_${ride.requestId}`);
        requireThat(
          !(await tx.get(ref)).exists,
          "already-exists",
          "Ride has already been rated.",
        );
        tx.create(ref, data);
        tx.update(db.doc(`trips_history/${ride.requestId}`), {
          rating: input.stars,
          reviewComment: data.reviewComment,
        });
      });
      return { rated: true };
    },
  };
  return {
    async call(actor, action, input = {}) {
      if (action === "submitOnboarding")
        requireThat(
          actor?.uid && !actor.disabled,
          "unauthenticated",
          "Sign in to apply.",
        );
      else actorRequired(actor);
      object(input);
      if (["quoteRide", "createRide", "beginCheckout", "rateRide"].includes(action))
        requireThat(actor.role === "PASSENGER", "permission-denied", "A passenger account is required.");
      requireThat(
        Object.hasOwn(methods, action),
        "invalid-argument",
        "Unknown action.",
      );
      await limit(
        actor,
        action,
        action === "createRide" ? 20 : 60,
        action === "createRide" ? 3600000 : 60000,
      );
      return methods[action](actor, input);
    },
    async settlePayment(provider, actual) {
      const snap = await db
        .collection("payments")
        .where("reference", "==", actual.reference)
        .limit(1)
        .get();
      requireThat(!snap.empty, "not-found", "Payment reference not found.");
      const ref = snap.docs[0].ref;
      return db.runTransaction(async (tx) => {
        const p = (await tx.get(ref)).data();
        const r = await tx.get(rides.doc(p.rideId));
        const ride = r.data();
        requireThat(
          p.provider === provider,
          "failed-precondition",
          "Wrong payment provider.",
        );
        if (provider === "STRIPE")
          requireThat(
            p.providerSessionId === actual.providerId,
            "failed-precondition",
            "Stripe session does not match the expected checkout.",
          );
        verifiedPayment(ride, p, actual);
        const receipt = db.doc(
          `payment_receipts/${provider}_${id(actual.providerId)}`,
        );
        const used = await tx.get(receipt);
        requireThat(
          !used.exists || used.data().rideId === p.rideId,
          "failed-precondition",
          "Transaction has already been used.",
        );
        if (p.status === "paid") {
          requireThat(
            p.providerTransactionId === actual.providerId,
            "failed-precondition",
            "Different transaction for a paid ride.",
          );
          return { duplicate: true };
        }
        tx.set(receipt, {
          rideId: p.rideId,
          reference: p.reference,
          timestamp: now(),
        });
        tx.update(ref, {
          status: "paid",
          providerTransactionId: actual.providerId,
          paidAt: now(),
        });
        writeRide(tx, {
          ...ride,
          paymentStatus: "paid",
          paidAt: now(),
          updatedAt: now(),
        });
        tx.set(
          db.doc(`_passenger_state/${p.passengerId}`),
          { unpaidRideId: null },
          { merge: true },
        );
        audit(tx, { uid: `webhook:${provider}` }, "payment.settled", p.rideId);
        return { paid: true };
      });
    },
  };
}
