package com.rased.intake.domain;

/**
 * One problem with a received payment. The message describes the rule, never the value, so no
 * name or account number ends up in an error or a log.
 *
 * @param field JSON path, e.g. {@code creditor.name}
 * @param message what is wrong
 */
public record FieldError(String field, String message) {}
