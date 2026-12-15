package com.rased.screening;

import com.rased.screening.api.ScreeningRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A small payment from a fresh customer: no behaviour rule fires, so tests see the name check. */
public final class TestActivity {

    private TestActivity() {}

    public static ScreeningRequest.Activity quiet() {
        return new ScreeningRequest.Activity(
                "customer:" + UUID.randomUUID(), new BigDecimal("120.000"), "TND", "TN", Instant.now());
    }
}
