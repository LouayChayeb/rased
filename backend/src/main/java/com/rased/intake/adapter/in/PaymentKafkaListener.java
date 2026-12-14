package com.rased.intake.adapter.in;

import com.rased.intake.application.IdempotencyKeyReusedException;
import com.rased.intake.application.IntakeService;
import com.rased.intake.application.InvalidPaymentException;
import com.rased.intake.domain.FieldError;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Screens payments that channels publish on {@code payments.incoming} (US-06, FR-INT-02), with the
 * same {@link IntakeService} as the REST API. The message key is the idempotency key; the value is
 * the REST body plus {@code idempotencyKey}. Decisions go out on {@code screening.decisions}
 * through the outbox.
 *
 * <p>A message that can never be screened as sent goes to {@code payments.incoming.dlq} (dead
 * letter queue: a parking place operators look at), unchanged, with headers saying why: {@code
 * rased-error-code} and, for validation errors, {@code rased-error-fields}. The log line holds the
 * topic position and error code, never a name or account (AC-US-06.2).
 */
@Component
class PaymentKafkaListener {

    static final String ERROR_CODE = "rased-error-code";
    static final String ERROR_FIELDS = "rased-error-fields";

    private static final Logger LOG = LoggerFactory.getLogger(PaymentKafkaListener.class);
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,128}");
    private static final long DLQ_TIMEOUT_SECONDS = 10;

    private final IntakeService intake;
    private final JsonMapper json;
    private final KafkaTemplate<String, String> kafka;

    PaymentKafkaListener(IntakeService intake, JsonMapper json, KafkaTemplate<String, String> kafka) {
        this.intake = intake;
        this.json = json;
        this.kafka = kafka;
    }

    @KafkaListener(topics = "payments.incoming", groupId = "rased-intake")
    void onPayment(ConsumerRecord<String, String> record) {
        String key;
        PaymentRequest body;
        try {
            JsonNode node = json.readTree(record.value() == null ? "" : record.value());
            if (!(node instanceof ObjectNode object)) {
                deadLetter(record, "UNREADABLE", List.of());
                return;
            }
            JsonNode keyInBody = object.remove("idempotencyKey");
            key = record.key() != null ? record.key() : keyInBody == null ? null : keyInBody.asString();
            body = json.treeToValue(object, PaymentRequest.class);
        } catch (JacksonException e) {
            deadLetter(record, "UNREADABLE", List.of());
            return;
        }
        if (key == null || !KEY.matcher(key).matches()) {
            deadLetter(record, "MISSING_IDEMPOTENCY_KEY", List.of());
            return;
        }
        try {
            var result = intake.submit(key, body.toDraft());
            LOG.info(
                    "payment.screened source=kafka partition={} offset={} payment={} outcome={}",
                    record.partition(),
                    record.offset(),
                    result.paymentId(),
                    result.outcome());
        } catch (InvalidPaymentException e) {
            deadLetter(
                    record,
                    "VALIDATION",
                    e.errors().stream().map(FieldError::field).toList());
        } catch (IdempotencyKeyReusedException e) {
            deadLetter(record, "IDEMPOTENCY_KEY_REUSED", List.of());
        }
    }

    private void deadLetter(ConsumerRecord<String, String> record, String code, List<String> fields) {
        var dlq = new ProducerRecord<>("payments.incoming.dlq", record.key(), record.value());
        dlq.headers().add(ERROR_CODE, code.getBytes(StandardCharsets.UTF_8));
        if (!fields.isEmpty()) {
            dlq.headers()
                    .add(
                            ERROR_FIELDS,
                            fields.stream().collect(Collectors.joining(",")).getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafka.send(dlq).get(DLQ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while sending to the DLQ", e);
        } catch (ExecutionException | TimeoutException e) {
            // Thrown so the error handler retries: the message must not be lost.
            throw new IllegalStateException("sending to the DLQ failed", e);
        }
        LOG.warn(
                "payment.dead-lettered partition={} offset={} code={} fields={}",
                record.partition(),
                record.offset(),
                code,
                fields);
    }
}
