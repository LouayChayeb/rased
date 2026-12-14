package com.rased;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;

/** Real single-node Kafka (KRaft) in Docker, same image as docker-compose.yml. */
@TestConfiguration(proxyBeanMethods = false)
public class KafkaTestcontainer {

    public static final String IMAGE = "apache/kafka:4.4.0";

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return new KafkaContainer(IMAGE);
    }
}
