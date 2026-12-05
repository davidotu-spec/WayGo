import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { onCall, onRequest, HttpsError } from "firebase-functions/v2/https";
import { defineSecret, defineString } from "firebase-functions/params";
import { makeService } from "./service.js";
import { ApiError, requireThat } from "./policy.js";
import { createGateways, stripeEvent, flutterwaveEvent } from "./gateways.js";

initializeApp();
const databaseId = defineString("FIRESTORE_DATABASE_ID", {
  default: "(default)",
});
const returnUrl = defineString("PAYMENT_RETURN_URL", {
  default: "https://example.invalid/payment-return",
});
// Only discover payment endpoints after their provider has been explicitly enabled.
const providers = process.env.WAYGO_PAYMENT_PROVIDERS || "none";
const stripeEnabled = ["stripe", "both"].includes(providers);
const flwEnabled = ["flutterwave", "both"].includes(providers);
const stripeKey = stripeEnabled ? defineSecret("STRIPE_SECRET_KEY") : null;
const stripeWebhook = stripeEnabled
  ? defineSecret("STRIPE_WEBHOOK_SECRET")
  : null;
const flwKey = flwEnabled ? defineSecret("FLUTTERWAVE_SECRET_KEY") : null;
const flwHash = flwEnabled ? defineSecret("FLUTTERWAVE_WEBHOOK_HASH") : null;
const runtimeAccount = defineString("WAYGO_SERVICE_ACCOUNT");
const options = {
  region: "us-central1",
  serviceAccount: runtimeAccount,
  maxInstances: 10,
  timeoutSeconds: 30,
  memory: "256MiB",
  enforceAppCheck: process.env.FUNCTIONS_EMULATOR !== "true",
};
function service(gateways = {}) {
  return makeService({
    db: getFirestore(databaseId.value()),
    auth: getAuth(),
    gateways,
  });
}
async function actor(request) {
  const bearer = request.rawRequest.headers.authorization;
  requireThat(
    request.auth && typeof bearer === "string" && bearer.startsWith("Bearer "),
    "unauthenticated",
    "Sign in to continue.",
  );
  const decoded = await getAuth().verifyIdToken(bearer.slice(7), true);
  const user = await getAuth().getUser(decoded.uid);
  requireThat(!user.disabled, "unauthenticated", "Account is disabled.");
  return {
    uid: user.uid,
    role: user.customClaims?.role || "PASSENGER",
    name: user.displayName || "",
    email: user.emailVerified ? user.email : "",
    phone: user.phoneNumber || "",
    verified: user.emailVerified || Boolean(user.phoneNumber),
  };
}
async function handle(request, checkout = null) {
  try {
    const user = await actor(request);
    if (checkout)
      requireThat(
        request.data?.action === "beginCheckout",
        "invalid-argument",
        "Unknown action.",
      );
    else
      requireThat(
        request.data?.action !== "beginCheckout",
        "invalid-argument",
        "Use the checkout endpoint.",
      );
    if (checkout)
      requireThat(
        request.data?.input?.provider === checkout,
        "invalid-argument",
        "Wrong checkout provider.",
      );
    const gateways = checkout
      ? createGateways({
          stripeKey: checkout === "STRIPE" ? stripeKey.value() : "",
          flutterwaveKey: checkout === "FLUTTERWAVE" ? flwKey.value() : "",
          returnUrl: returnUrl.value(),
        })
      : {};
    return await service(gateways).call(
      user,
      request.data?.action,
      request.data?.input || {},
    );
  } catch (error) {
    if (error instanceof ApiError)
      throw new HttpsError(error.code, error.message);
    if (typeof error?.code === "string" && error.code.startsWith("auth/"))
      throw new HttpsError("unauthenticated", "Sign in again to continue.");
    // No provider response bodies, tokens or customer data are exposed to clients/logs.
    throw new HttpsError(
      "unavailable",
      "The operation could not be completed. Please try again.",
    );
  }
}
export const waygoApi = onCall(options, (request) => handle(request));
export const waygoStripeCheckout = stripeEnabled
  ? onCall({ ...options, secrets: [stripeKey] }, (request) =>
      handle(request, "STRIPE"),
    )
  : undefined;
export const waygoFlutterwaveCheckout = flwEnabled
  ? onCall({ ...options, secrets: [flwKey] }, (request) =>
      handle(request, "FLUTTERWAVE"),
    )
  : undefined;
async function webhook(req, res, provider) {
  if (req.method !== "POST") {
    res.status(405).send("Method not allowed");
    return;
  }
  try {
    const event =
      provider === "STRIPE"
        ? stripeEvent(
            req.rawBody,
            req.get("stripe-signature"),
            stripeKey.value(),
            stripeWebhook.value(),
          )
        : await flutterwaveEvent(
            req.body,
            req.get("verif-hash"),
            flwHash.value(),
            flwKey.value(),
          );
    if (event) await service().settlePayment(provider, event);
    res.status(200).send("Received");
  } catch (error) {
    const code = error instanceof ApiError ? error.code : "unavailable";
    res
      .status(
        code === "permission-denied"
          ? 401
          : ["invalid-argument", "failed-precondition"].includes(code)
            ? 400
            : 503,
      )
      .send("Webhook not processed");
  }
}
export const stripePaymentWebhook = stripeEnabled
  ? onRequest(
      {
        region: "us-central1",
        serviceAccount: runtimeAccount,
        maxInstances: 5,
        secrets: [stripeKey, stripeWebhook],
      },
      (req, res) => webhook(req, res, "STRIPE"),
    )
  : undefined;
export const flutterwavePaymentWebhook = flwEnabled
  ? onRequest(
      {
        region: "us-central1",
        serviceAccount: runtimeAccount,
        maxInstances: 5,
        secrets: [flwKey, flwHash],
      },
      (req, res) => webhook(req, res, "FLUTTERWAVE"),
    )
  : undefined;
export const paymentReturn = onRequest(
  { region: "us-central1", serviceAccount: runtimeAccount, maxInstances: 2 },
  (req, res) => {
    res.set(
      "Content-Security-Policy",
      "default-src 'none'; frame-ancestors 'none'",
    );
    res.set("Cache-Control", "no-store");
    res
      .status(200)
      .type("html")
      .send(
        '<!doctype html><meta charset="utf-8"><title>WayGo payment</title><h1>Return to WayGo</h1><p>Your payment is being verified. Return to the app and check its payment status. This page does not confirm payment.</p>',
      );
  },
);
