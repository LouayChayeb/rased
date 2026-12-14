package com.rased.intake.application;

import com.rased.intake.domain.FieldError;
import java.util.List;

/** The payment failed validation; it was not stored or screened (FR-INT-04, HTTP 400). */
public class InvalidPaymentException extends RuntimeException {

    private final transient List<FieldError> errors;

    public InvalidPaymentException(List<FieldError> errors) {
        super(errors.size() + " invalid field(s)");
        this.errors = List.copyOf(errors);
    }

    public List<FieldError> errors() {
        return errors;
    }
}
