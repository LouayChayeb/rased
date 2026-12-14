package com.rased.intake.application;

/** The idempotency key was already used for a different payment (FR-INT-03, HTTP 409). */
public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException() {
        super("idempotency key already used with a different payment");
    }
}
