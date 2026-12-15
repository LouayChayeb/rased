package com.rased.monitoring.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.domain.RecordedPayment;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** The Lua script against a real Redis (T-4.1), same image as docker-compose.yml. */
@Testcontainers
class RedisCounterStoreIT {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8.12-alpine")).withExposedPorts(6379);

    static LettuceConnectionFactory connections;
    static StringRedisTemplate redis;

    @BeforeAll
    static void connect() {
        connections = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)));
        connections.afterPropertiesSet();
        connections.start();
        redis = new StringRedisTemplate(connections);
    }

    @AfterAll
    static void disconnect() {
        connections.destroy();
    }

    private static final Instant T0 = Instant.parse("2026-03-03T09:00:00Z");
    private static final Duration DAY = Duration.ofHours(24);

    private RedisCounterStore store() {
        return new RedisCounterStore(redis);
    }

    private static RecordedPayment payment(String amount, Instant at) {
        return new RecordedPayment(UUID.randomUUID(), new BigDecimal(amount), "TND", at);
    }

    @Test
    void readsBackTheWindow_withAmountsAndTimes() {
        String customer = "customer:" + UUID.randomUUID();
        RecordedPayment first = payment("4900.000", T0);
        RecordedPayment second = payment("4750.5", T0.plusSeconds(600));

        store().recordAndRead(customer, first, "TN", DAY);
        CustomerHistory history = store().recordAndRead(customer, second, "TN", DAY);

        assertThat(history.recent())
                .containsExactly(
                        new RecordedPayment(first.paymentId(), new BigDecimal("4900"), "TND", T0),
                        new RecordedPayment(second.paymentId(), new BigDecimal("4750.5"), "TND", second.at()));
    }

    @Test
    void theSamePaymentTwice_isCountedOnce_andStaysFirstToItsCountry() {
        String customer = "customer:" + UUID.randomUUID();
        RecordedPayment p = payment("100", T0);

        CustomerHistory once = store().recordAndRead(customer, p, "IR", DAY);
        CustomerHistory twice = store().recordAndRead(customer, p, "IR", DAY);

        assertThat(once.firstPaymentToCountry()).isTrue();
        assertThat(twice.firstPaymentToCountry()).isTrue();
        assertThat(twice.recent()).hasSize(1);
        assertThat(store().recordAndRead(customer, payment("100", T0.plusSeconds(60)), "IR", DAY)
                        .firstPaymentToCountry())
                .isFalse();
    }

    @Test
    void longTermStats_areReadBeforeThePayment_andCountedOnce() {
        String customer = "customer:" + UUID.randomUUID();
        store().recordAndRead(customer, payment("100", T0), "TN", DAY);
        store().recordAndRead(customer, payment("1000", T0.plusSeconds(60)), "TN", DAY);
        RecordedPayment third = payment("10", T0.plusSeconds(120));

        CustomerHistory once = store().recordAndRead(customer, third, "TN", DAY);
        CustomerHistory again = store().recordAndRead(customer, third, "TN", DAY);

        assertThat(once.priorCount()).isEqualTo(2);
        assertThat(once.priorSumLog()).isCloseTo(Math.log(100) + Math.log(1000), within(1e-9));
        assertThat(again.priorCount()).isEqualTo(2);
        assertThat(again.priorSumLog()).isCloseTo(once.priorSumLog(), within(1e-9));
        // Stats outlive the 24-hour window.
        assertThat(store().recordAndRead(customer, payment("10", T0.plus(Duration.ofDays(5))), "TN", DAY)
                        .priorCount())
                .isEqualTo(3);
    }

    @Test
    void paymentsOlderThanTheLookback_areDropped() {
        String customer = "customer:" + UUID.randomUUID();
        store().recordAndRead(customer, payment("100", T0), "TN", DAY);

        CustomerHistory history = store().recordAndRead(customer, payment("100", T0.plus(DAY)), "TN", DAY);

        assertThat(history.recent()).hasSize(1);
    }

    @Test
    void customersAreSeparate_andStoredOnlyAsAHash() {
        String customer = "account:TN5910006035183598478831";
        store().recordAndRead(customer, payment("100", T0), "TN", DAY);
        CustomerHistory other = store().recordAndRead("customer:someone-else", payment("100", T0), "TN", DAY);

        assertThat(other.recent()).hasSize(1);
        assertThat(redis.keys("rased:mon:*")).isNotEmpty().noneMatch(k -> k.contains("TN5910006035183598478831"));
    }
}
