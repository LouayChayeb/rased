package com.rased.monitoring.port;

import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.domain.RecordedPayment;
import java.time.Duration;

/**
 * A customer's live counters (FR-MON-01): recent payments in a sliding window and the countries
 * they have paid to. Adds the payment and reads the history in one step, so two payments of the
 * same customer arriving together both see each other.
 */
public interface CounterStore {

    /**
     * Records {@code payment} (once, however often it is called with the same id) and the creditor
     * country, then reads the history.
     *
     * @param customer who pays, as given; implementations store only a hash of it
     * @param lookback how far back from {@code payment.at()} to read
     */
    CustomerHistory recordAndRead(String customer, RecordedPayment payment, String creditorCountry, Duration lookback);
}
