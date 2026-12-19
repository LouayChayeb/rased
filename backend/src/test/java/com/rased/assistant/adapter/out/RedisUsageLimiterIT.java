package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.PostgresTestcontainer;
import com.rased.assistant.port.UsageLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

/** TC-24 against real Redis: the per-minute bucket and the daily token cap. */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class RedisUsageLimiterIT {

    private static final Instant T0 = Instant.parse("2026-12-19T10:00:00Z");

    @Autowired
    StringRedisTemplate redis;

    private final MutableClock clock = new MutableClock(T0);

    private RedisUsageLimiter limiter(int perMinute, long tokensPerDay) {
        return new RedisUsageLimiter(redis, perMinute, tokensPerDay, clock);
    }

    @Test
    void aBurstUpToTheLimitThenWaitForTheRefill() {
        var limiter = limiter(3, 1_000_000);
        String user = "analyst-" + UUID.randomUUID();

        limiter.acquire(user);
        limiter.acquire(user);
        limiter.acquire(user);
        assertThatThrownBy(() -> limiter.acquire(user))
                .isInstanceOf(UsageLimiter.LimitReachedException.class)
                .satisfies(e -> {
                    var limit = (UsageLimiter.LimitReachedException) e;
                    assertThat(limit.limit()).isEqualTo("per-minute");
                    assertThat(limit.retryAfter()).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(20));
                });

        clock.plus(Duration.ofSeconds(20)); // 3 per minute = one every 20 s
        limiter.acquire(user);
        assertThatThrownBy(() -> limiter.acquire(user)).isInstanceOf(UsageLimiter.LimitReachedException.class);
    }

    @Test
    void usersHaveTheirOwnAllowance() {
        var limiter = limiter(1, 1_000_000);

        limiter.acquire("a-" + UUID.randomUUID());
        limiter.acquire("b-" + UUID.randomUUID());
    }

    @Test
    void theDailyTokenCapStopsUntilMidnightUtc() {
        var limiter = limiter(100, 1000);
        String user = "analyst-" + UUID.randomUUID();

        limiter.acquire(user);
        limiter.recordTokens(user, 999);
        limiter.acquire(user);
        limiter.recordTokens(user, 5);

        assertThatThrownBy(() -> limiter.acquire(user))
                .isInstanceOf(UsageLimiter.LimitReachedException.class)
                .satisfies(e -> {
                    var limit = (UsageLimiter.LimitReachedException) e;
                    assertThat(limit.limit()).isEqualTo("tokens-per-day");
                    assertThat(limit.retryAfter()).isEqualTo(Duration.ofHours(14));
                });
        assertThat(redis.getExpire("tok:assistant:" + user + ":2026-12-19")).isBetween(24L * 3600, 25L * 3600);

        clock.plus(Duration.ofHours(14));
        limiter.acquire(user);
    }

    @Test
    void redisDownRefusesTheRequest() {
        var factory = new LettuceConnectionFactory("127.0.0.1", 1);
        factory.afterPropertiesSet();
        var down = new RedisUsageLimiter(new StringRedisTemplate(factory), 10, 1000, clock);
        try {
            assertThatThrownBy(() -> down.acquire("analyst1"))
                    .isInstanceOf(UsageLimiter.LimiterUnavailableException.class);
        } finally {
            factory.destroy();
        }
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void plus(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
