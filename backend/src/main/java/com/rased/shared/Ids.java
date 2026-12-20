package com.rased.shared;

import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.UUID;

/**
 * New ids for rows, events and requests: UUID version 7 (RFC 9562), 48 bits of Unix time in
 * milliseconds followed by 74 random bits.
 *
 * <p>Why not {@link UUID#randomUUID()}: it draws from one shared {@code NativePRNG}, which reads
 * {@code /dev/urandom} under a single lock. The load test (T-6.1) showed it as the most contended
 * lock in the backend: about 6,800 waits in a 5-minute run, 130 ms on average, on the path of every
 * payment (payment id, decision id, evidence ids). Here each thread has its own {@code DRBG}
 * instance (NIST SP 800-90A), seeded once from the operating system, so there is no shared lock
 * and the ids stay unpredictable: they appear in API paths, so they must not be guessable.
 *
 * <p>Version 7 ids also grow with time, so new rows land at the end of the primary-key index
 * instead of at random pages, which keeps Postgres inserts cheaper as tables grow. The creation
 * time can be read from the id; every record that has an id also stores its time, so this reveals
 * nothing new.
 */
public final class Ids {

    private static final ThreadLocal<SecureRandom> RANDOM = ThreadLocal.withInitial(Ids::drbg);

    private Ids() {}

    /** A new random, time-ordered id. */
    public static UUID newId() {
        return at(System.currentTimeMillis(), RANDOM.get());
    }

    /** The id for a given time and source of randomness (tests). */
    static UUID at(long unixMillis, SecureRandom random) {
        byte[] r = new byte[10];
        random.nextBytes(r);
        long high = (unixMillis & 0xFFFF_FFFF_FFFFL) << 16 // 48 bits of time
                | 0x7000L // version 7
                | ((r[0] & 0x0FL) << 8 | (r[1] & 0xFFL)); // 12 random bits
        long low = 0;
        for (int i = 2; i < 10; i++) {
            low = low << 8 | (r[i] & 0xFFL);
        }
        low = 0x8000_0000_0000_0000L | (low & 0x3FFF_FFFF_FFFF_FFFFL); // variant 10, 62 random bits
        return new UUID(high, low);
    }

    private static SecureRandom drbg() {
        try {
            return SecureRandom.getInstance("DRBG");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("no DRBG SecureRandom in this JVM", e);
        }
    }
}
