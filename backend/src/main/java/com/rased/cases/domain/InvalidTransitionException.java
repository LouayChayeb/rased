package com.rased.cases.domain;

/** The case is not in a state where this can happen, e.g. clearing a case that is already closed. */
public class InvalidTransitionException extends RuntimeException {
    public InvalidTransitionException(String message) {
        super(message);
    }
}
