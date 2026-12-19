package com.rased.assistant.adapter.out;

import com.rased.assistant.port.UsageLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * The assistant's limits in Redis (DATA_MODEL "Redis keys").
 *
 * <ul>
 *   <li>{@code rl:assistant:{user}}: a token bucket. It holds up to {@code perMinute} requests
 *       and refills at {@code perMinute} per minute, so a burst is allowed but the average is
 *       capped. One Lua script refills, checks and takes, so two requests at once can't both take
 *       the last one.
 *   <li>{@code tok:assistant:{user}:{UTC date}}: model tokens used that day, kept 25 hours.
 * </ul>
 *
 * <p>If Redis can't answer, the request is refused: an unchecked model call costs money or quota.
 */
public class RedisUsageLimiter implements UsageLimiter {

    private static final RedisScript<List> BUCKET = new DefaultRedisScript<>("""
            local capacity = tonumber(ARGV[1])
            local perMs = capacity / 60000
            local now = tonumber(ARGV[2])
            local tokens = tonumber(redis.call('HGET', KEYS[1], 'tokens') or capacity)
            local at = tonumber(redis.call('HGET', KEYS[1], 'at') or now)
            tokens = math.min(capacity, tokens + (now - at) * perMs)
            local allowed = 0
            local waitMs = 0
            if tokens >= 1 then
              tokens = tokens - 1
              allowed = 1
            else
              waitMs = math.ceil((1 - tokens) / perMs)
            end
            redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', tostring(now))
            redis.call('PEXPIRE', KEYS[1], 120000)
            return {allowed, waitMs}
            """, List.class);

    private final StringRedisTemplate redis;
    private final int perMinute;
    private final long tokensPerDay;
    private final Clock clock;

    public RedisUsageLimiter(StringRedisTemplate redis, int perMinute, long tokensPerDay, Clock clock) {
        this.redis = redis;
        this.perMinute = perMinute;
        this.tokensPerDay = tokensPerDay;
        this.clock = clock;
    }

    @Override
    public void acquire(String userId) {
        Instant now = clock.instant();
        try {
            String used = redis.opsForValue().get(dayKey(userId, now));
            if (used != null && Long.parseLong(used) >= tokensPerDay) {
                throw new LimitReachedException("tokens-per-day", untilTomorrow(now));
            }
            List<?> r = redis.execute(
                    BUCKET,
                    List.of("rl:assistant:" + userId),
                    String.valueOf(perMinute),
                    String.valueOf(now.toEpochMilli()));
            if (r == null || r.size() != 2) {
                throw new LimiterUnavailableException("unexpected answer from the rate limit script", null);
            }
            if (((Number) r.get(0)).longValue() != 1) {
                long waitMs = ((Number) r.get(1)).longValue();
                throw new LimitReachedException("per-minute", Duration.ofMillis(Math.max(1000, waitMs)));
            }
        } catch (DataAccessException e) {
            throw new LimiterUnavailableException("Redis unavailable for the assistant limits", e);
        }
    }

    @Override
    public void recordTokens(String userId, int tokens) {
        if (tokens <= 0) {
            return;
        }
        String key = dayKey(userId, clock.instant());
        try {
            redis.opsForValue().increment(key, tokens);
            redis.expire(key, Duration.ofHours(25));
        } catch (DataAccessException e) {
            // The answer was already given; the next acquire() fails closed if Redis is still down.
        }
    }

    private static String dayKey(String userId, Instant now) {
        return "tok:assistant:" + userId + ":" + LocalDate.ofInstant(now, ZoneOffset.UTC);
    }

    private static Duration untilTomorrow(Instant now) {
        Instant midnight = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .plusDays(1)
                .atStartOfDay()
                .toInstant(ZoneOffset.UTC);
        return Duration.between(now, midnight);
    }
}
