package com.rased.cases.adapter.in;

import com.rased.CorrelationIdFilter;
import java.net.URI;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Bad filters answer 400 with a problem document, like the rest of the API. */
@RestControllerAdvice(
        assignableTypes = {PaymentListController.class, DashboardController.class, EntityGraphController.class})
class ReadViewProblemHandler {

    @ExceptionHandler({
        IllegalArgumentException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
    })
    ResponseEntity<ProblemDetail> badRequest(Exception e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Check the request: outcome is PASS or HOLD, from and to are ISO-8601 times,"
                        + " page >= 0, size 1 to 200, hours 1 to 720; kind is PARTY, ACCOUNT or PAYMENT with a key.");
        p.setType(URI.create("https://rased.example/problems/validation"));
        p.setTitle("Invalid request");
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null) {
            p.setProperty("correlationId", correlationId);
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(p);
    }
}
