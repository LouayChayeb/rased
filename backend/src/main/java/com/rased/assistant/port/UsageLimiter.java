package com.rased.assistant.port;

import java.time.Duration;

/**
 * Per-user limits on the assistant (FR-AST-06, LLM10 unbounded consumption): how many questions a
 * minute, and how many model tokens a day.
 */
public interface UsageLimiter {

    /**
     * Takes one request from the user's allowance before the model is asked.
     *
     * @throws LimitReachedException when a limit is reached
     * @throws LimiterUnavailableException when the limits can't be checked (Redis down)
     */
    void acquire(String userId);

    /** Adds the tokens one answer used to the user's daily total. */
    void recordTokens(String userId, int tokens);

    /** A limit is reached; {@code retryAfter} says when to try again. */
    class LimitReachedException extends RuntimeException {
        private final transient Duration retryAfter;
        private final String limit;

        public LimitReachedException(String limit, Duration retryAfter) {
            super(limit + " limit reached; retry after " + retryAfter.toSeconds() + " s");
            this.limit = limit;
            this.retryAfter = retryAfter;
        }

        public Duration retryAfter() {
            return retryAfter;
        }

        /** {@code per-minute} or {@code tokens-per-day} */
        public String limit() {
            return limit;
        }
    }

    /** The limits could not be checked, so the request is refused (fail closed on cost). */
    class LimiterUnavailableException extends RuntimeException {
        public LimiterUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
