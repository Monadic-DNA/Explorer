import { test } from "node:test";
import assert from "node:assert/strict";
import type Stripe from "stripe";
import { initializeInvoice } from "../lib/stripe-invoice";
import { subscriptionWallet } from "../lib/subscription-wallet";

test("card checkout uses the first verified wallet", () => {
  assert.equal(subscriptionWallet({ verifiedCredentials: [{}, { address: "A" }, { address: "B" }] }), "A");
  assert.equal(subscriptionWallet(null), undefined);
});

function checkout(amount: number, secret?: string) {
  const calls: string[] = [];
  const stripe = {
    invoices: { retrieve: async () => {
      calls.push("refresh");
      return { confirmation_secret: { client_secret: secret } };
    }},
    subscriptions: { cancel: async (id: string) => calls.push("cancel " + id) },
    setupIntents: { create: async () => {
      calls.push("setup");
      return { client_secret: "setup-secret" };
    }},
  } as unknown as Stripe;
  const subscription = { id: "sub", status: "incomplete", latest_invoice: { id: "inv", amount_due: amount } } as Stripe.Subscription;
  return { calls, response: initializeInvoice(stripe, subscription, "customer", "wallet", false) };
}

test("a missing secret after refresh cancels the incomplete subscription before 502", async () => {
  const { calls, response } = checkout(500);
  assert.equal((await response).status, 502);
  assert.deepEqual(calls, ["refresh", "cancel sub"]);
});

test("a refreshed secret keeps the subscription", async () => {
  const { calls, response } = checkout(500, "secret");
  assert.equal((await (await response).json()).clientSecret, "secret");
  assert.deepEqual(calls, ["refresh"]);
});

test("zero due collects a card with a SetupIntent", async () => {
  const { calls, response } = checkout(0);
  assert.equal((await (await response).json()).isSetupIntent, true);
  assert.deepEqual(calls, ["setup"]);
});
