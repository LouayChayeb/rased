package com.rased.intake.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.KafkaTestcontainer;
import com.rased.PostgresTestcontainer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.kafka.KafkaContainer;

/**
 * TC-06 (AC-US-06.1, AC-US-06.2) against real Kafka and PostgreSQL: payments published on {@code
 * payments.incoming} are screened and their decisions come out on {@code screening.decisions}
 * through the outbox; bad messages land in {@code payments.incoming.dlq} without personal data in
 * the logs.
 */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.admin.auto-create=true",
            "rased.outbox.relay-enabled=true",
            "rased.outbox.poll-interval=100ms"
        })
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, KafkaTestcontainer.class})
@ExtendWith(OutputCaptureExtension.class)
class KafkaIntakeIT {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaContainer broker;

    @Autowired
    JdbcClient jdbc;

    private static String message(String key, String creditorName, String amount) {
        String body = PaymentApiIT.body(creditorName, amount).strip();
        return body.substring(0, body.length() - 1) + ", \"idempotencyKey\": \"" + key + "\"\n}";
    }

    @Test
    void paymentOnKafka_isScreened_andItsDecisionIsPublishedOnce() throws Exception { // AC-US-06.1
        String key = "kafka-" + UUID.randomUUID();
        String value = message(key, "Acme Trading SARL", "4900.000");

        kafka.send("payments.incoming", key, value).get(10, TimeUnit.SECONDS);
        kafka.send("payments.incoming", key, value).get(10, TimeUnit.SECONDS); // a retry by the channel

        String paymentId = paymentIdFor(key);
        List<ConsumerRecord<String, String>> decisions =
                awaitRecords("screening.decisions", r -> paymentId.equals(r.key()));
        assertThat(decisions)
                .as("one decision event, even though the payment was sent twice")
                .hasSize(1);
        assertThat(decisions.getFirst().value())
                .contains("\"eventId\"")
                .contains("\"outcome\":\"HOLD\"")
                .contains("\"holdReasons\":[\"SCREENING_UNAVAILABLE\"]")
                .contains("\"rules\":\"thresholds-v");
        assertThat(jdbc.sql("select count(*) from payment where idempotency_key = ?")
                        .param(key)
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void badMessages_goToTheDlq_withACode_andNoPersonalDataInTheLog(CapturedOutput output) throws Exception {
        String unreadableKey = "kafka-bad-" + UUID.randomUUID();
        String invalidKey = "kafka-invalid-" + UUID.randomUUID();
        kafka.send("payments.incoming", unreadableKey, "{ this is not json").get(10, TimeUnit.SECONDS);
        kafka.send("payments.incoming", invalidKey, message(invalidKey, "", "-5.000"))
                .get(10, TimeUnit.SECONDS);

        List<ConsumerRecord<String, String>> dlq = awaitRecords(
                "payments.incoming.dlq",
                r -> r.key().equals(unreadableKey) || r.key().equals(invalidKey));
        assertThat(dlq).hasSize(2);
        assertThat(header(dlq, unreadableKey, PaymentKafkaListener.ERROR_CODE)).isEqualTo("UNREADABLE");
        assertThat(header(dlq, invalidKey, PaymentKafkaListener.ERROR_CODE)).isEqualTo("VALIDATION");
        assertThat(header(dlq, invalidKey, PaymentKafkaListener.ERROR_FIELDS))
                .isEqualTo("creditor.name,instructedAmount.amount");
        assertThat(dlq.stream()
                        .filter(r -> r.key().equals(invalidKey))
                        .findFirst()
                        .orElseThrow()
                        .value())
                .as("the original message is kept for operators")
                .contains("Mohamed Ben Ali");
        assertThat(output.getAll())
                .contains("payment.dead-lettered")
                .doesNotContain("Mohamed Ben Ali", "TN5904018104004942712345");
    }

    private String paymentIdFor(String key) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline) {
            var id = jdbc.sql("select id::text from payment where idempotency_key = ?")
                    .param(key)
                    .query(String.class)
                    .optional();
            if (id.isPresent()) {
                return id.get();
            }
            sleep();
        }
        throw new AssertionError("payment with key " + key + " was not stored within " + WAIT);
    }

    private List<ConsumerRecord<String, String>> awaitRecords(
            String topic, java.util.function.Predicate<ConsumerRecord<String, String>> wanted) {
        var props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        var found = new ArrayList<ConsumerRecord<String, String>>();
        try (var consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + WAIT.toNanos();
            long quietUntil = Long.MAX_VALUE;
            while (System.nanoTime() < Math.min(deadline, quietUntil)) {
                for (var r : consumer.poll(Duration.ofMillis(200))) {
                    if (wanted.test(r)) {
                        found.add(r);
                        // Keep reading a little longer, to catch duplicates that must not be there.
                        quietUntil = System.nanoTime() + Duration.ofSeconds(3).toNanos();
                    }
                }
            }
        }
        return found;
    }

    private static String header(List<ConsumerRecord<String, String>> records, String key, String name) {
        var record =
                records.stream().filter(r -> r.key().equals(key)).findFirst().orElseThrow();
        var header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }

    private static void sleep() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
