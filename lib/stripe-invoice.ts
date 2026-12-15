import type Stripe from "stripe";
import { NextResponse } from "next/server";

export async function initializeInvoice(
  stripe: Stripe, subscription: Stripe.Subscription, customerId: string,
  walletAddress: string, xConnectDiscount: boolean,
) {
  let cancellationAttempted = false;
  async function cancelIncomplete() {
    if (subscription.status !== "incomplete" || cancellationAttempted) return;
    cancellationAttempted = true;
    await stripe.subscriptions.cancel(subscription.id);
  }

  try {
    const latest = subscription.latest_invoice;
    const invoice = typeof latest === "string"
      ? await stripe.invoices.retrieve(latest, { expand: ["confirmation_secret"] })
      : latest;

    if (!invoice) {
      console.error(`[Stripe] No invoice found for subscription ${subscription.id}`);
      await cancelIncomplete();
      return NextResponse.json(
        { error: 'Failed to create invoice' },
        { status: 500 }
      );
    }

    console.log(`[Stripe] Invoice ID: ${invoice.id}, Status: ${invoice.status}, Amount: ${invoice.amount_due}`);

    // Get discount information if available
    let discountInfo = null;
    const invoiceDiscount = invoice.discounts?.find(
      (d): d is Stripe.Discount => typeof d !== 'string' && !d.deleted
    );
    if (invoiceDiscount || (invoice.total_discount_amounts && invoice.total_discount_amounts.length > 0)) {
      const discountAmount = invoice.total_discount_amounts?.[0]?.amount || 0;
      const originalAmount = invoice.subtotal || 0;
      const finalAmount = invoice.amount_due || 0;

      discountInfo = {
        originalAmount: (originalAmount / 100).toFixed(2), // Convert cents to dollars
        discountAmount: (discountAmount / 100).toFixed(2),
        finalAmount: (finalAmount / 100).toFixed(2),
        promotionCode: invoiceDiscount?.promotion_code || null,
        xConnectDiscount,
      };

      console.log(`[Stripe] Discount applied:`, discountInfo);
    }

    let confirmationSecret = invoice.confirmation_secret?.client_secret;
    if (!confirmationSecret && invoice.amount_due !== 0) {
      const refreshedInvoice = await stripe.invoices.retrieve(invoice.id, {
        expand: ['confirmation_secret'],
      });
      confirmationSecret = refreshedInvoice.confirmation_secret?.client_secret;
      if (!confirmationSecret) {
        console.error(`[Stripe] Missing payment confirmation secret for invoice ${invoice.id}`);
        await cancelIncomplete();
        return NextResponse.json(
          { error: 'Unable to initialize invoice payment' },
          { status: 502 }
        );
      }
    }

    if (!confirmationSecret) {
      console.log(`[Stripe] No payment required for $0 invoice - creating SetupIntent to collect payment method`);

      const setupIntent = await stripe.setupIntents.create({
        customer: customerId,
        allowed_payment_method_types: ['card'],
        metadata: {
          subscription_id: subscription.id,
          wallet_address: walletAddress.toLowerCase(),
        },
      });

      console.log(`[Stripe] SetupIntent created: ${setupIntent.id}`);

      return NextResponse.json({
        success: true,
        subscriptionId: subscription.id,
        customerId: customerId,
        clientSecret: setupIntent.client_secret,
        isSetupIntent: true, // Flag to indicate this is setup, not payment
        discount: discountInfo,
      });
    }

    return NextResponse.json({
      success: true,
      subscriptionId: subscription.id,
      clientSecret: confirmationSecret,
      isSetupIntent: false,
      discount: discountInfo,
    });
  } catch (error) {
    await cancelIncomplete();
    throw error;
  }
}
