package com.rased.intake.adapter.in;

import com.rased.CorrelationIdFilter;
import com.rased.intake.application.IdempotencyKeyReusedException;
import com.rased.intake.application.InvalidPaymentException;
import com.rased.intake.domain.FieldError;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns intake errors into RFC 9457 problem details (ERROR_HANDLING catalogue). Details never
 * contain a name or an account number: only field paths and the broken rule.
 */
@RestControllerAdvice(assignableTypes = PaymentController.class)
class IntakeProblemHandler {

    static final String PROBLEMS = "https://rased.example/problems/";
    private static final Logger LOG = LoggerFactory.getLogger(IntakeProblemHandler.class);

    @ExceptionHandler(InvalidPaymentException.class)
    ResponseEntity<ProblemDetail> invalid(InvalidPaymentException e) {
        LOG.info(
                "payment.rejected invalidFields={}",
                e.errors().stream().map(FieldError::field).toList());
        return validation(e.errors());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException e) {
        // The parser's message can quote the input, so it is not passed on.
        LOG.info("payment.rejected reason=unreadable body");
        return validation(List.of(new FieldError("", "body must be valid JSON matching the PaymentRequest schema")));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> badPathValue(MethodArgumentTypeMismatchException e) {
        return validation(List.of(new FieldError(e.getName(), "has the wrong format")));
    }

    @ExceptionHandler(IdempotencyKeyReusedException.class)
    ResponseEntity<ProblemDetail> keyReused(IdempotencyKeyReusedException e) {
        LOG.warn("payment.rejected reason=idempotency key reused with a different body");
        return problem(
                HttpStatus.CONFLICT,
                "idempotency-key-reused",
                "Idempotency key already used",
                "This Idempotency-Key was already used for a different payment. Use a new key for a new payment.",
                null);
    }

    @ExceptionHandler(PaymentController.PaymentNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(PaymentController.PaymentNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", "No decision for this payment id.", null);
    }

    private static ResponseEntity<ProblemDetail> validation(List<FieldError> errors) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "validation",
                "Invalid payment",
                "The payment was not screened. Fix the listed fields and send it again.",
                errors.stream()
                        .map(f -> Map.of("field", f.field(), "message", f.message()))
                        .toList());
    }

    private static ResponseEntity<ProblemDetail> problem(
            HttpStatus status, String type, String title, String detail, List<Map<String, String>> errors) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setType(URI.create(PROBLEMS + type));
        p.setTitle(title);
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null) {
            p.setProperty("correlationId", correlationId);
        }
        if (errors != null) {
            p.setProperty("errors", errors);
        }
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(p);
    }
}
