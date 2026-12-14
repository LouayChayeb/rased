package com.rased.intake;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/** Spring wiring for the intake module: Kafka topics and how listener failures are retried. */
@Configuration(proxyBeanMethods = false)
class IntakeConfiguration {

    /** Payments from channels; key = idempotency key (API_SPECIFICATION, Kafka topics). */
    public static final String PAYMENTS_INCOMING = "payments.incoming";

    /** Messages that can never be screened as sent (invalid, unreadable, reused key). */
    public static final String PAYMENTS_DLQ = "payments.incoming.dlq";

    private static final int PARTITIONS = 3;

    @Bean
    NewTopic paymentsIncoming() {
        return TopicBuilder.name(PAYMENTS_INCOMING)
                .partitions(PARTITIONS)
                .replicas(1)
                .build();
    }

    @Bean
    NewTopic paymentsDlq() {
        return TopicBuilder.name(PAYMENTS_DLQ)
                .partitions(PARTITIONS)
                .replicas(1)
                .build();
    }

    /**
     * What happens when the listener throws. Bad messages never get here: the listener sends them
     * to the DLQ itself. What gets here is an outage (database down, Kafka can't take the DLQ
     * message), so the message is retried, waiting 1 s, 2 s, 4 s... up to 30 s between tries, for
     * as long as it takes. A payment is never dropped; the cost is that its partition waits.
     */
    @Bean
    CommonErrorHandler kafkaErrorHandler() {
        var backOff = new ExponentialBackOff(1_000, 2.0);
        backOff.setMaxInterval(30_000);
        return new DefaultErrorHandler(backOff);
    }
}
