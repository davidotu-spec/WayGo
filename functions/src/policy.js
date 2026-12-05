import { randomInt } from "node:crypto";

export class ApiError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}
export function requireThat(condition, code, message) {
  if (!condition) throw new ApiError(code, message);
}
export function object(value) {
  requireThat(
    value && typeof value === "object" && !Array.isArray(value),
    "invalid-argument",
    "Expected an object.",
  );
  return value;
}
export function text(value, name, max = 200) {
  requireThat(
    typeof value === "string" && value.trim().length > 0 && value.length <= max,
    "invalid-argument",
    `Invalid ${name}.`,
  );
  return value.trim();
}
export function id(value) {
  requireThat(
    typeof value === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(value),
    "invalid-argument",
    "Invalid record identifier.",
  );
  return value;
}
export function coords(lat, lng) {
  requireThat(
    Number.isFinite(lat) &&
      lat >= -90 &&
      lat <= 90 &&
      Number.isFinite(lng) &&
      lng >= -180 &&
      lng <= 180,
    "invalid-argument",
    "Invalid coordinates.",
  );
  // Service operates in The Gambia; broad bounding box includes the entire country.
  requireThat(
    lat >= 13 && lat <= 14 && lng >= -17 && lng <= -13.5,
    "invalid-argument",
    "Outside the service area.",
  );
}
export function distanceKm(a, b) {
  const rad = (v) => (v * Math.PI) / 180;
  const x =
    Math.sin(rad(b.latitude - a.latitude) / 2) ** 2 +
    Math.cos(rad(a.latitude)) *
      Math.cos(rad(b.latitude)) *
      Math.sin(rad(b.longitude - a.longitude) / 2) ** 2;
  return 6371 * 2 * Math.atan2(Math.sqrt(x), Math.sqrt(Math.max(0, 1 - x)));
}
export function actorRequired(actor, role) {
  requireThat(
    actor?.uid && !actor.disabled,
    "unauthenticated",
    "Sign in to continue.",
  );
  requireThat(
    actor.verified,
    "permission-denied",
    "Verify your account before booking.",
  );
  if (role)
    requireThat(
      actor.role === role || actor.role === "ADMIN",
      "permission-denied",
      "This action requires an authorized role.",
    );
}
export function participant(actor, ride) {
  actorRequired(actor);
  requireThat(
    ride &&
      (actor.uid === ride.passengerId ||
        actor.uid === ride.driverId ||
        actor.role === "ADMIN"),
    "permission-denied",
    "You cannot access this ride.",
  );
}
export function newRide(input, actor, pricing, now = Date.now()) {
  actorRequired(actor);
  object(input);
  const pickup = object(input.pickupLocation),
    destination = object(input.destination);
  coords(pickup.latitude, pickup.longitude);
  coords(destination.latitude, destination.longitude);
  const vehicleType = text(input.vehicleType, "vehicle type", 20).toUpperCase();
  const rate = pricing?.vehicles?.[vehicleType];
  requireThat(
    pricing?.enabled === true && rate,
    "failed-precondition",
    "Service pricing is not configured.",
  );
  for (const field of ["baseFare", "perKm", "perMinute", "minimumFare"])
    requireThat(
      Number.isFinite(rate[field]) && rate[field] >= 0,
      "failed-precondition",
      "Invalid server pricing configuration.",
    );
  const distance = Math.max(0.2, distanceKm(pickup, destination));
  requireThat(
    distance <= 150,
    "invalid-argument",
    "Trip exceeds the maximum service distance.",
  );
  const minutes = Math.max(5, Math.floor((distance / 25) * 60) + 2);
  const fareGmd = Math.max(
    rate.minimumFare,
    Math.round(
      (rate.baseFare + distance * rate.perKm + minutes * rate.perMinute) / 5,
    ) * 5,
  );
  requireThat(
    Number.isSafeInteger(fareGmd) && fareGmd > 0 && fareGmd <= 100000,
    "failed-precondition",
    "Invalid calculated fare.",
  );
  const paymentMethod = input.paymentMethod ?? "CASH";
  requireThat(
    ["CASH", "STRIPE", "FLUTTERWAVE"].includes(paymentMethod) && (pricing.paymentMethods || ["CASH"]).includes(paymentMethod),
    "invalid-argument",
    "Unsupported payment method.",
  );
  return {
    passengerId: actor.uid,
    passengerName: actor.name || "Passenger",
    passengerPhone: actor.phone || "",
    pickupName: text(pickup.name, "pickup"),
    pickupLat: pickup.latitude,
    pickupLng: pickup.longitude,
    dropoffName: text(destination.name, "destination"),
    dropoffLat: destination.latitude,
    dropoffLng: destination.longitude,
    pickupLocation: {
      name: pickup.name.trim(),
      latitude: pickup.latitude,
      longitude: pickup.longitude,
    },
    destination: {
      name: destination.name.trim(),
      latitude: destination.latitude,
      longitude: destination.longitude,
    },
    vehicleType,
    fareGmd,
    distanceKm: Math.round(distance * 100) / 100,
    durationMinutes: minutes,
    pricingVersion: text(pricing.version, "pricing version", 80),
    currency: "GMD",
    paymentMethod,
    paymentStatus: "unpaid",
    status: "REQUESTED",
    driverId: null,
    driverName: null,
    driverPhone: null,
    vehiclePlate: null,
    verificationPin: String(randomInt(1000, 10000)),
    preferences:
      typeof input.preferences === "string"
        ? input.preferences.slice(0, 500)
        : "",
    createdAt: now,
    updatedAt: now,
  };
}
export function transition(actor, ride, status, pin) {
  participant(actor, ride);
  const allowed = {
    ACCEPTED: ["ARRIVED", "CANCELLED"],
    ARRIVED: ["EN_ROUTE", "CANCELLED"],
    EN_ROUTE: ["COMPLETED"],
    REQUESTED: ["CANCELLED"],
  };
  requireThat(
    allowed[ride.status]?.includes(status),
    "failed-precondition",
    "Invalid ride transition.",
  );
  if (status === "CANCELLED") {
    requireThat(
      actor.uid === ride.passengerId ||
        actor.uid === ride.driverId ||
        actor.role === "ADMIN",
      "permission-denied",
      "Cannot cancel this ride.",
    );
    // Payment initiation is allowed only after completion, so cancellation never settles a payment.
  } else {
    requireThat(
      (actor.uid === ride.driverId && actor.role === "DRIVER") ||
        actor.role === "ADMIN",
      "permission-denied",
      "Only the assigned driver can advance this ride.",
    );
    if (status === "EN_ROUTE")
      requireThat(
        typeof pin === "string" && pin === ride.verificationPin,
        "permission-denied",
        "Invalid trip PIN.",
      );
  }
  return { ...ride, status, updatedAt: Date.now() };
}
export function dispatchProjection(ride) {
  // No passenger identity, phone, PIN, or precise pickup until a driver atomically accepts.
  return {
    requestId: ride.requestId,
    vehicleType: ride.vehicleType,
    fareGmd: ride.fareGmd,
    status: ride.status,
    pickupLat: Math.round(ride.pickupLat * 100) / 100,
    pickupLng: Math.round(ride.pickupLng * 100) / 100,
    pickupName: "Nearby pickup",
    dropoffName: "Destination available after acceptance",
    createdAt: ride.createdAt,
  };
}
export function verifiedPayment(ride, expected, actual) {
  requireThat(
    ride?.status === "COMPLETED",
    "failed-precondition",
    "Payment requires a completed ride.",
  );
  requireThat(
    expected &&
      actual &&
      actual.status === "successful" &&
      expected.rideId === ride.requestId &&
      expected.passengerId === ride.passengerId &&
      actual.reference === expected.reference &&
      actual.currency === "GMD" &&
      actual.amountMinor === expected.amountMinor &&
      expected.amountMinor === ride.fareGmd * 100 &&
      actual.providerId &&
      typeof actual.providerId === "string",
    "failed-precondition",
    "Payment does not match this ride.",
  );
}
