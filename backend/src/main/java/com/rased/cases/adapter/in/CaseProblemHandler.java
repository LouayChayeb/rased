package com.rased.cases.adapter.in;

import com.rased.CorrelationIdFilter;
import com.rased.cases.application.CaseService;
import com.rased.cases.domain.Approval;
import com.rased.cases.domain.CaseAction;
import com.rased.cases.domain.InvalidTransitionException;
import java.net.URI;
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

/** Errors of the cases and approvals API as problem details (ERROR_HANDLING.md). */
@RestControllerAdvice(assignableTypes = {CaseController.class, ApprovalController.class})
class CaseProblemHandler {

    private static final Logger LOG = LoggerFactory.getLogger(CaseProblemHandler.class);
    static final String PROBLEMS = "https://rased.example/problems/";

    @ExceptionHandler(CaseAction.MissingCommentException.class)
    ResponseEntity<ProblemDetail> missingComment(CaseAction.MissingCommentException e) {
        return problem(HttpStatus.BAD_REQUEST, "comment-required", "Comment required", "Say why in the comment.");
    }

    @ExceptionHandler({
        IllegalArgumentException.class,
        MethodArgumentTypeMismatchException.class,
        HttpMessageNotReadableException.class
    })
    ResponseEntity<ProblemDetail> badRequest(Exception e) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "validation",
                "Invalid request",
                "Check the request: statuses and actions must be known values, page >= 0, size 1 to 200,"
                        + " comment up to 2000 characters.");
    }

    @ExceptionHandler(Approval.FourEyesViolationException.class)
    ResponseEntity<ProblemDetail> fourEyes(Approval.FourEyesViolationException e) {
        LOG.warn("case.four_eyes_violation refused");
        return problem(
                HttpStatus.FORBIDDEN,
                "four-eyes-violation",
                "Four-eyes rule",
                "You made this decision; another supervisor must approve it.");
    }

    @ExceptionHandler({CaseService.CaseNotFoundException.class, CaseService.ApprovalNotFoundException.class})
    ResponseEntity<ProblemDetail> notFound(RuntimeException e) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", "No case or approval with this id.");
    }

    @ExceptionHandler(InvalidTransitionException.class)
    ResponseEntity<ProblemDetail> invalidTransition(InvalidTransitionException e) {
        return problem(
                HttpStatus.CONFLICT,
                "invalid-transition",
                "Not possible now",
                "The case is not in a state that allows this. Reload it to see its current status.");
    }

    @ExceptionHandler(CaseService.ConcurrentChangeException.class)
    ResponseEntity<ProblemDetail> concurrent(CaseService.ConcurrentChangeException e) {
        return problem(
                HttpStatus.CONFLICT,
                "concurrent-change",
                "Changed by someone else",
                "Someone else acted on this case at the same time. Reload it and try again.");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String type, String title, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setType(URI.create(PROBLEMS + type));
        p.setTitle(title);
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null) {
            p.setProperty("correlationId", correlationId);
        }
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(p);
    }
}
