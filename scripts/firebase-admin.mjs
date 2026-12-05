#!/usr/bin/env node
/** Privileged operator tool. Dry-run by default; no credential values or record contents are logged. */
import { createRequire } from "node:module";
import { readFileSync, writeFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { parseArgs } from "node:util";
import { migrateLegacy } from "../functions/src/migration.js";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
const { values } = parseArgs({
  options: {
    project: { type: "string" },
    database: { type: "string", default: "(default)" },
    operation: { type: "string", default: "inspect" },
    mapping: { type: "string" },
    plan: { type: "string" },
    uid: { type: "string" },
    role: { type: "string" },
    pricing: { type: "string" },
    apply: { type: "boolean", default: false },
    "acknowledge-project": { type: "string" },
  },
});
if (!values.project) throw new Error("--project is required.");
if (values.apply && values["acknowledge-project"] !== values.project)
  throw new Error(
    "Writes require --apply --acknowledge-project=<exact-project-id>.",
  );
const app = initializeApp({
  projectId: values.project,
  credential: applicationDefault(),
});
const db = getFirestore(app, values.database),
  auth = getAuth(app);
const digest = (data) =>
  createHash("sha256").update(JSON.stringify(data)).digest("hex");
const collections = [
  "ride_requests",
  "rides",
  "active_ride_requests",
  "trips_history",
  "users",
  "driver_onboardings",
  "driver_locations",
];
try {
  if (values.operation === "inspect") {
    const counts = {};
    for (const collection of collections)
      counts[collection] = (
        await db.collection(collection).count().get()
      ).data().count;
    console.log(
      JSON.stringify(
        { project: values.project, database: values.database, counts },
        null,
        2,
      ),
    );
  } else if (values.operation === "grant-role") {
    if (!values.uid || !["ADMIN", "DRIVER", "PASSENGER"].includes(values.role))
      throw new Error("An explicit Firebase UID and exact role are required.");
    const user = await auth.getUser(values.uid);
    if (user.disabled || !(user.emailVerified || user.phoneNumber))
      throw new Error("Role grants require a verified, enabled user.");
    const role = values.role;
    if (values.apply) {
      if (
        role === "DRIVER" &&
        (await db.doc(`driver_onboardings/${user.uid}`).get()).data()
          ?.approvalStatus !== "APPROVED"
      )
        throw new Error("Review the driver application first.");
      await auth.setCustomUserClaims(user.uid, { ...user.customClaims, role });
      await auth.revokeRefreshTokens(user.uid);
      await db
        .collection("audit_logs")
        .add({
          action: "operator.role_changed",
          resource: user.uid,
          role,
          timestamp: Date.now(),
        });
    }
    console.log(
      JSON.stringify({
        project: values.project,
        uid: user.uid,
        role,
        applied: values.apply,
      }),
    );
  } else if (values.operation === "seed-pricing") {
    if (!values.pricing)
      throw new Error("--pricing=<reviewed-json-file> is required.");
    const pricing = JSON.parse(readFileSync(values.pricing, "utf8"));
    if (pricing.enabled !== true || typeof pricing.version !== "string")
      throw new Error("Pricing needs enabled:true and a version.");
    for (const type of ["CAR", "TRICYCLE", "TAXI", "VAN"])
      for (const field of ["baseFare", "perKm", "perMinute", "minimumFare"]) {
        if (
          !Number.isFinite(pricing.vehicles?.[type]?.[field]) ||
          pricing.vehicles[type][field] < 0
        )
          throw new Error("Every vehicle needs valid nonnegative pricing.");
      }
    if (values.apply) await db.doc("configuration/pricing").set(pricing);
    console.log(
      JSON.stringify({
        project: values.project,
        database: values.database,
        pricingVersion: pricing.version,
        applied: values.apply,
      }),
    );
  } else if (values.operation === "plan-migration") {
    if (!values.mapping || !values.plan || values.apply)
      throw new Error(
        "Planning requires --mapping and --plan. It never writes to Firebase.",
      );
    const mapping = JSON.parse(readFileSync(values.mapping, "utf8")),
      resolved = new Map();
    async function userFor(value) {
      if (!value || typeof value !== "string") return null;
      if (resolved.has(value)) return resolved.get(value);
      const candidate = mapping[value] || value;
      try {
        const user = await auth.getUser(candidate);
        const owner =
          !user.disabled && (user.emailVerified || user.phoneNumber)
            ? {
                uid: user.uid,
                email: user.emailVerified ? user.email || "" : "",
              }
            : null;
        resolved.set(value, owner);
        return owner;
      } catch (error) {
        if (!["auth/user-not-found", "auth/invalid-uid"].includes(error.code))
          throw error;
        resolved.set(value, null);
        return null;
      }
    }
    const items = [],
      unresolved = [],
      destinations = new Set();
    for (const collection of collections) {
      let cursor;
      while (true) {
        let query = db.collection(collection).orderBy("__name__").limit(200);
        if (cursor) query = query.startAfter(cursor);
        const page = await query.get();
        if (page.empty) break;
        for (const snapshot of page.docs) {
          const data = snapshot.data(),
            ride = [
              "ride_requests",
              "rides",
              "active_ride_requests",
              "trips_history",
            ].includes(collection);
          const owner =
            collection === "driver_locations"
              ? null
              : await userFor(
                  mapping[snapshot.ref.path] ||
                    (ride ? data.passengerId : snapshot.id),
                );
          const driver =
            ride && data.driverId ? await userFor(data.driverId) : null;
          if (
            collection !== "driver_locations" &&
            (!owner || (ride && data.driverId && !driver))
          ) {
            unresolved.push(snapshot.ref.path);
            continue;
          }
          const migration = migrateLegacy(
            snapshot.ref.path,
            data,
            owner,
            driver,
          );
          if (
            migration.destination &&
            migration.destination !== snapshot.ref.path &&
            ((await db.doc(migration.destination).get()).exists ||
              destinations.has(migration.destination))
          ) {
            unresolved.push(snapshot.ref.path);
            continue;
          }
          if (migration.destination) destinations.add(migration.destination);
          items.push({
            path: snapshot.ref.path,
            expectedHash: digest(data),
            owner,
            driver,
            destination: migration.destination,
          });
        }
        cursor = page.docs.at(-1);
        if (page.size < 200) break;
      }
    }
    const plan = {
      schemaVersion: 2,
      project: values.project,
      database: values.database,
      createdAt: new Date().toISOString(),
      mappingHash: digest(mapping),
      items,
      unresolved,
    };
    writeFileSync(values.plan, JSON.stringify(plan, null, 2) + "\n", {
      mode: 0o600,
    });
    console.log(
      JSON.stringify({
        project: values.project,
        planned: items.length,
        unresolved: unresolved.length,
        planFile: values.plan,
      }),
    );
  } else if (values.operation === "apply-plan") {
    if (!values.plan) throw new Error("--plan is required.");
    const plan = JSON.parse(readFileSync(values.plan, "utf8"));
    if (
      plan.schemaVersion !== 2 ||
      plan.project !== values.project ||
      plan.database !== values.database
    )
      throw new Error("Plan target does not match.");
    if (plan.unresolved.length)
      throw new Error(
        "Resolve every ambiguous ownership record before applying this plan.",
      );
    if (!values.apply) {
      console.log(
        JSON.stringify({
          project: plan.project,
          planned: plan.items.length,
          applied: false,
        }),
      );
    } else {
      const planHash = digest(plan);
      for (const item of plan.items) {
        if (
          !/^(ride_requests|rides|active_ride_requests|trips_history|users|driver_onboardings|driver_locations)\/[^/]+$/.test(
            item.path,
          )
        )
          throw new Error("Invalid plan path.");
        if (item.owner) {
          const user = await auth.getUser(item.owner.uid);
          if (user.disabled || !(user.emailVerified || user.phoneNumber))
            throw new Error("Mapped owner is no longer verified.");
        }
        if (item.driver) await auth.getUser(item.driver.uid);
        await db.runTransaction(async (tx) => {
          const ledger = db.doc(
            `_migrations/${digest({ planHash, path: item.path })}`,
          );
          if ((await tx.get(ledger)).exists) return; // resumable after a partial failure
          const ref = db.doc(item.path),
            snapshot = await tx.get(ref),
            data = snapshot.data();
          if (digest(data) !== item.expectedHash)
            throw new Error(`Record changed since planning: ${item.path}`);
          const migration = migrateLegacy(
            item.path,
            data,
            item.owner,
            item.driver,
          );
          if (migration.destination !== item.destination)
            throw new Error("Plan destination changed.");
          const target = migration.destination
            ? db.doc(migration.destination)
            : null;
          if (
            target &&
            target.path !== ref.path &&
            (await tx.get(target)).exists
          )
            throw new Error(
              "Destination now exists; re-plan before migration.",
            );
          const [collection, recordId] = item.path.split("/");
          tx.create(
            db
              .collection("legacy_quarantine")
              .doc(`${collection}_${recordId}_${planHash.slice(0, 12)}`),
            { source: item.path, original: data, migratedAt: Date.now() },
          );
          if (target)
            tx.set(target, { ...migration.data, updatedAt: Date.now() });
          if (!target || target.path !== ref.path) tx.delete(ref);
          tx.create(ledger, {
            source: item.path,
            planHash,
            appliedAt: Date.now(),
          });
          tx.create(db.collection("audit_logs").doc(), {
            action: "operator.legacy_record_quarantined",
            resource: item.path,
            timestamp: Date.now(),
          });
        });
      }
      console.log(
        JSON.stringify({ project: plan.project, applied: plan.items.length }),
      );
    }
  } else throw new Error("Unknown operation.");
} catch (error) {
  const detail = String(error?.message || "");
  console.error(
    /invalid_grant|invalid_rapt/.test(detail)
      ? "Google credentials have expired. Reauthenticate using gcloud auth application-default login."
      : `Operator action failed (${error.code || "validation"}). No further records will be changed. Review inputs and permissions.`,
  );
  process.exitCode = 1;
} finally {
  await db.terminate();
}
