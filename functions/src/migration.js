import { requireThat } from "./policy.js";
const pick = (data, keys) =>
  Object.fromEntries(
    keys.filter((k) => data[k] !== undefined).map((k) => [k, data[k]]),
  );
/** Only an operator-reviewed identity map may connect legacy documents to Firebase UIDs. */
export function migrateLegacy(path, data, owner, driver = null) {
  const [collection, documentId] = path.split("/");
  if (collection === "driver_locations")
    return { destination: null, data: null }; // stale/untrusted GPS is never republished
  requireThat(
    owner && typeof owner.uid === "string",
    "failed-precondition",
    "A verified mapped owner is required.",
  );
  if (
    [
      "ride_requests",
      "rides",
      "active_ride_requests",
      "trips_history",
    ].includes(collection)
  ) {
    const { verificationPin, ...rest } = data;
    return {
      destination: path,
      data: {
        ...rest,
        passengerId: owner.uid,
        driverId: driver?.uid || null,
        legacyImported: true,
        status: "LEGACY_REVIEW",
        paymentStatus: "requires_review",
      },
    };
  }
  if (collection === "users")
    return {
      destination: `users/${owner.uid}`,
      data: {
        ...pick(data, [
          "displayName",
          "name",
          "phoneNumber",
          "phone",
          "photoUri",
          "photoUrl",
        ]),
        uid: owner.uid,
        email: owner.email || "",
        role: "PASSENGER",
        legacyImported: true,
      },
    };
  if (collection === "driver_onboardings")
    return {
      destination: `driver_onboardings/${owner.uid}`,
      data: {
        ...pick(data, [
          "name",
          "phone",
          "vehicleType",
          "vehiclePlate",
          "driverLicense",
        ]),
        id: owner.uid,
        approvalStatus: "PENDING",
        isVerified: false,
        legacyImported: true,
      },
    };
  throw new Error(`Unsupported legacy collection: ${collection}`);
}
