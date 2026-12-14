package com.rased.monitoring.api;

/**
 * Behaviour rules for one payment (US-18, FR-MON-01..03). Screening calls it on the payment's
 * path, so it answers synchronously. It also records the payment in the customer's live counters,
 * so call it once per payment; calling it again for the same payment id does not count it twice.
 *
 * <p>Any failure (Redis down or slow) is thrown, and screening holds the payment with {@code
 * SCREENING_UNAVAILABLE} (fail closed, ADR-0003).
 */
public interface MonitoringApi {

    MonitoringResult evaluate(PaymentActivity activity);
}
