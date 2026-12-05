import { timingSafeEqual } from "node:crypto";
import Stripe from "stripe";
import { ApiError, requireThat } from "./policy.js";

export function safeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || !a || !b) return false;
  const x = Buffer.from(a),
    y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}
export function createGateways({
  stripeKey,
  flutterwaveKey,
  returnUrl,
  fetchImpl = fetch,
}) {
  requireThat(
    new URL(returnUrl).protocol === "https:" &&
      new URL(returnUrl).hostname !== "example.invalid",
    "failed-precondition",
    "A server-configured HTTPS return URL is required.",
  );
  const gateways = {};
  if (stripeKey) {
    const stripe = new Stripe(stripeKey, {
      timeout: 15000,
      maxNetworkRetries: 2,
    });
    gateways.STRIPE = {
      async create(p, actor) {
        const session = await stripe.checkout.sessions.create(
          {
            mode: "payment",
            client_reference_id: p.reference,
            metadata: { rideId: p.rideId, passengerId: p.passengerId },
            customer_email: actor.email || undefined,
            line_items: [
              {
                price_data: {
                  currency: "gmd",
                  unit_amount: p.amountMinor,
                  product_data: { name: "WayGo ride" },
                },
                quantity: 1,
              },
            ],
            success_url: returnUrl,
            cancel_url: returnUrl,
          },
          { idempotencyKey: p.reference },
        );
        return { id: session.id, url: session.url };
      },
    };
  }
  if (flutterwaveKey)
    gateways.FLUTTERWAVE = {
      async create(p, actor) {
        requireThat(
          actor.email,
          "failed-precondition",
          "Add a verified email before paying with Flutterwave.",
        );
        const response = await fetchImpl(
          "https://api.flutterwave.com/v3/payments",
          {
            method: "POST",
            redirect: "error",
            signal: AbortSignal.timeout(15000),
            headers: {
              Authorization: `Bearer ${flutterwaveKey}`,
              "Content-Type": "application/json",
              "X-Idempotency-Key": p.reference,
            },
            body: JSON.stringify({
              tx_ref: p.reference,
              amount: (p.amountMinor / 100).toFixed(2),
              currency: "GMD",
              redirect_url: returnUrl,
              customer: { email: actor.email, name: actor.name || "Passenger" },
              customizations: { title: "WayGo ride" },
            }),
          },
        );
        requireThat(
          response.ok,
          "unavailable",
          "The payment provider could not create checkout.",
        );
        const body = await response.json();
        requireThat(
          body.status === "success" && body.data?.link,
          "unavailable",
          "Invalid checkout response.",
        );
        return { id: p.reference, url: body.data.link };
      },
    };
  return gateways;
}
export function stripeEvent(rawBody, signature, key, webhookSecret) {
  requireThat(
    key && webhookSecret,
    "failed-precondition",
    "Stripe webhook is not configured.",
  );
  const stripe = new Stripe(key);
  let event;
  try {
    event = stripe.webhooks.constructEvent(rawBody, signature, webhookSecret);
  } catch {
    throw new ApiError("permission-denied", "Invalid webhook signature.");
  }
  if (
    ![
      "checkout.session.completed",
      "checkout.session.async_payment_succeeded",
    ].includes(event.type)
  )
    return null;
  const s = event.data.object;
  if (s.mode !== "payment" || s.payment_status !== "paid") return null;
  return {
    reference: s.client_reference_id,
    status: "successful",
    amountMinor: s.amount_total,
    currency: s.currency?.toUpperCase(),
    providerId: s.id,
  };
}
export async function flutterwaveEvent(
  body,
  signature,
  secret,
  key,
  fetchImpl = fetch,
) {
  // This is the v3 API: verify verif-hash, then independently fetch the transaction from Flutterwave.
  requireThat(
    safeEqual(signature, secret),
    "permission-denied",
    "Invalid webhook signature.",
  );
  if (body?.event !== "charge.completed") return null;
  const transactionId = body.data?.id;
  requireThat(
    Number.isSafeInteger(transactionId) && transactionId > 0,
    "invalid-argument",
    "Invalid transaction ID.",
  );
  const response = await fetchImpl(
    `https://api.flutterwave.com/v3/transactions/${transactionId}/verify`,
    {
      redirect: "error",
      signal: AbortSignal.timeout(15000),
      headers: { Authorization: `Bearer ${key}` },
    },
  );
  requireThat(
    response.ok,
    "unavailable",
    "Transaction verification is unavailable.",
  );
  const result = await response.json();
  const d = result.data;
  requireThat(
    result.status === "success" && d?.id === transactionId,
    "failed-precondition",
    "Invalid verification response.",
  );
  const amount = typeof d.amount === "number" ? d.amount : Number(d.amount);
  requireThat(
    Number.isFinite(amount) && Number.isSafeInteger(Math.round(amount * 100)),
    "failed-precondition",
    "Invalid transaction amount.",
  );
  return {
    reference: d.tx_ref,
    status: d.status,
    amountMinor: Math.round(amount * 100),
    currency: d.currency,
    providerId: String(d.id),
  };
}
