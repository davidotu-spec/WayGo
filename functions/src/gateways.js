import Stripe from "stripe";
import { ApiError, requireThat } from "./policy.js";

export function createGateways({ stripeKey, returnUrl }) {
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
