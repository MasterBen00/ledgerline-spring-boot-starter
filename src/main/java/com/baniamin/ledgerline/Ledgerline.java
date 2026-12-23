package com.baniamin.ledgerline;

import java.time.Instant;
import java.util.List;

/**
 * What the API sends and receives. Money is a whole number of cents or poisha. Fixed choices such as a status are
 * text, so a value added later does not break an app that was built earlier.
 */
public final class Ledgerline {
    private Ledgerline() {}

    public record Page<T>(List<T> data, boolean hasMore) {}

    public record Customer(String id, String name, String email, String currency, String card, long credit, Instant createdAt) {}

    public record Price(String id, String productId, String productName, String currency, long amount, String interval, String kind,
            int perUnits, long includedUnits, int trialDays, boolean active, Instant createdAt) {}

    public record AppliedCoupon(String code, Integer percentOff, Long amountOff, Integer invoicesLeft) {}

    public record Subscription(String id, String customerId, String customerName, Price price, int quantity, String status, AppliedCoupon coupon,
            long usage, long nextAmount, Instant periodStart, Instant periodEnd, boolean cancelAtPeriodEnd, Instant canceledAt, Instant createdAt) {
        /** Whether to let the customer in. Payment is still being retried while past_due. */
        public boolean grantsAccess() { return List.of("trialing", "active", "past_due").contains(status); }
    }

    /** @param quantity seats; leave it null unless the price is per seat */
    public record NewSubscription(String customerId, String priceId, Integer quantity, Integer trialDays, String coupon) {
        public NewSubscription(String customerId, String priceId) { this(customerId, priceId, null, null, null); }
    }

    public record InvoiceLine(String description, long amount, Instant periodStart, Instant periodEnd) {}

    public record Payment(String id, long amount, String status, String card, String failure, Instant createdAt) {}

    public record CreditNote(String id, String number, String invoiceId, long amount, String method, String reason, Instant createdAt) {}

    /** {@code payments} and {@code creditNotes} are null in a list of invoices. */
    public record Invoice(String id, String number, String customerId, String customerName, String subscriptionId, String currency, String reason,
            String status, List<InvoiceLine> lines, long total, long creditApplied, long amountDue, long amountOpen, long credited,
            Instant nextRetryAt, Instant periodStart, Instant createdAt, Instant paidAt, List<Payment> payments, List<CreditNote> creditNotes) {}

    public record ChangePreview(List<InvoiceLine> lines, long total, long creditApplied, long amountDue, long creditAdded,
            Instant periodStart, Instant periodEnd, String currency) {}

    /** @param id your own id for this report; sending it again counts once */
    public record UsageReport(String id, String subscriptionId, long quantity) {}

    public record UsageResult(int accepted, int duplicates) {}

    public record PortalSession(String url, String customerId, Instant expiresAt) {
        /** The link lets anyone in, so it stays out of logs. */
        @Override
        public String toString() { return "PortalSession[customerId=" + customerId + ", expiresAt=" + expiresAt + "]"; }
    }
}
