package com.rased.monitoring.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.rased.monitoring.api.PaymentActivity;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The feature contract with the Python model (T-4.4): the same golden file is checked by {@code
 * ml/tests/test_features.py}, so the two definitions can't drift apart.
 */
class AnomalyFeaturesTest {

    private static final Path GOLDEN = Path.of("../ml/tests/fixtures/features-golden.json");

    @Test
    void featuresMatchThePythonDefinition() throws IOException {
        JsonNode golden = JsonMapper.builder().build().readTree(Files.readString(GOLDEN));
        Map<String, List<RecordedPayment>> seen = new HashMap<>();
        Map<String, List<String>> countries = new HashMap<>();
        int checked = 0;
        for (JsonNode p : golden.required("payments")) {
            String customer = p.required("customer").asString();
            var payment = new PaymentActivity(
                    UUID.randomUUID(),
                    customer,
                    new BigDecimal(p.required("amount").asString()),
                    p.required("currency").asString(),
                    p.required("creditorCountry").asString(),
                    Instant.parse(p.required("at").asString()));
            List<RecordedPayment> earlier = seen.computeIfAbsent(customer, c -> new ArrayList<>());
            List<String> paidTo = countries.computeIfAbsent(customer, c -> new ArrayList<>());
            double sumLog = earlier.stream()
                    .mapToDouble(e -> Math.log(e.amount().doubleValue()))
                    .sum();
            var current = new RecordedPayment(payment.paymentId(), payment.amount(), payment.currency(), payment.at());
            var recent = new ArrayList<>(earlier);
            recent.add(current);
            var history = new CustomerHistory(
                    recent.stream()
                            .filter(r -> r.at().isAfter(payment.at().minus(Duration.ofHours(24))))
                            .toList(),
                    !paidTo.contains(payment.creditorCountry()),
                    earlier.size(),
                    sumLog);

            Map<String, Double> features = AnomalyFeatures.of(payment, history);

            JsonNode expected = p.required("features");
            assertThat(features.keySet())
                    .containsExactly(
                            "logAmount",
                            "amountVsUsual",
                            "isNight",
                            "txCount1h",
                            "txCount24h",
                            "nearLimitCount6h",
                            "newCountry");
            features.forEach((name, value) -> assertThat(value)
                    .as("%s of payment at %s", name, payment.at())
                    .isCloseTo(expected.required(name).asDouble(), within(1e-6)));
            earlier.add(current);
            paidTo.add(payment.creditorCountry());
            checked++;
        }
        assertThat(checked).isEqualTo(11);
    }
}
