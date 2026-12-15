package com.rased.monitoring.adapter.out;

import com.rased.monitoring.domain.CustomerHistory;
import com.rased.monitoring.domain.RecordedPayment;
import com.rased.monitoring.port.CounterStore;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Live counters in Redis (T-4.1). Per customer, two keys:
 *
 * <ul>
 *   <li>{@code rased:mon:{h}:payments}: a sorted set, one member per payment ({@code
 *       id|amount|currency}), scored by its time in milliseconds. A sliding window is a range of
 *       scores; members older than the longest window are removed on each write.
 *   <li>{@code rased:mon:{h}:countries}: a hash from country to the first payment id sent there.
 *       A payment is "first to this country" when it is the one stored, which stays true if the
 *       same payment is evaluated again.
 * </ul>
 *
 * <p>{@code h} is a SHA-256 hash of the customer, so Redis never holds a customer id or account
 * number. One Lua script does the write and the read, so it is atomic. The braces put both keys in
 * the same Redis Cluster slot.
 */
public class RedisCounterStore implements CounterStore {

    /** How long a customer's countries are remembered after their last payment. */
    static final Duration COUNTRY_MEMORY = Duration.ofDays(400);

    private static final RedisScript<List> SCRIPT = new DefaultRedisScript<>("""
            redis.call('ZADD', KEYS[1], ARGV[1], ARGV[2])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[3])
            redis.call('PEXPIRE', KEYS[1], ARGV[4])
            redis.call('HSETNX', KEYS[2], ARGV[5], ARGV[6])
            redis.call('PEXPIRE', KEYS[2], ARGV[7])
            local first = 0
            if redis.call('HGET', KEYS[2], ARGV[5]) == ARGV[6] then first = 1 end
            return {first, redis.call('ZRANGEBYSCORE', KEYS[1], '(' .. ARGV[3], ARGV[1], 'WITHSCORES')}
            """, List.class);

    private final StringRedisTemplate redis;

    public RedisCounterStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public CustomerHistory recordAndRead(
            String customer, RecordedPayment payment, String creditorCountry, Duration lookback) {
        String h = hash(customer);
        long at = payment.at().toEpochMilli();
        String member = payment.paymentId() + "|"
                + payment.amount().stripTrailingZeros().toPlainString() + "|" + payment.currency();
        List<?> result = redis.execute(
                SCRIPT,
                List.of("rased:mon:{" + h + "}:payments", "rased:mon:{" + h + "}:countries"),
                Long.toString(at),
                member,
                Long.toString(at - lookback.toMillis()),
                Long.toString(lookback.plusHours(1).toMillis()),
                creditorCountry,
                payment.paymentId().toString(),
                Long.toString(COUNTRY_MEMORY.toMillis()));
        if (result == null || result.size() != 2) {
            throw new IllegalStateException("unexpected answer from the counter script");
        }
        boolean first = ((Number) result.get(0)).longValue() == 1;
        // WITHSCORES answers member, score, member, score, ...
        List<?> flat = (List<?>) result.get(1);
        var recent = new ArrayList<RecordedPayment>(flat.size() / 2);
        for (int i = 0; i + 1 < flat.size(); i += 2) {
            recent.add(parse(flat.get(i).toString(), flat.get(i + 1).toString()));
        }
        return new CustomerHistory(recent, first);
    }

    private static RecordedPayment parse(String member, String score) {
        String[] parts = member.split("\\|", 3);
        // Lua turns the score into a string; for millisecond times it is a whole number.
        long millis = new BigDecimal(score).longValueExact();
        return new RecordedPayment(
                UUID.fromString(parts[0]), new BigDecimal(parts[1]), parts[2], Instant.ofEpochMilli(millis));
    }

    static String hash(String customer) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(customer.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
