package com.rased.assistant.adapter.in;

import com.rased.CorrelationIdFilter;
import com.rased.assistant.application.AssistantService;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.port.UsageLimiter;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Errors of the assistant API as problem details (ERROR_HANDLING.md). */
@RestControllerAdvice(assignableTypes = AssistantController.class)
class AssistantProblemHandler {

    private static final Logger LOG = LoggerFactory.getLogger(AssistantProblemHandler.class);
    private static final String PROBLEMS = "https://rased.example/problems/";

    @ExceptionHandler(AssistantService.CaseNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(AssistantService.CaseNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Not found", "No case with this id.");
    }

    @ExceptionHandler(AssistantService.NotEscalatedException.class)
    ResponseEntity<ProblemDetail> notEscalated(AssistantService.NotEscalatedException e) {
        return problem(
                HttpStatus.CONFLICT,
                "not-escalated",
                "Only for escalated cases",
                "A report is drafted only once the escalation is approved.");
    }

    @ExceptionHandler(ModelUnavailableException.class)
    ResponseEntity<ProblemDetail> modelUnavailable(ModelUnavailableException e) {
        // The reason names the provider (e.g. "Ollama unreachable"), never the prompt.
        LOG.warn("assistant.model_unavailable {}", e.getMessage());
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "assistant-unavailable",
                "Assistant unavailable",
                "The language model is not answering. Start Ollama (docker compose --profile ai up -d ollama)"
                        + " or try again later.");
    }

    /** AC-US-22.3: beyond the per-user limit, 429 with when to try again. */
    @ExceptionHandler(UsageLimiter.LimitReachedException.class)
    ResponseEntity<ProblemDetail> limitReached(UsageLimiter.LimitReachedException e) {
        LOG.info("assistant.limit_reached limit={}", e.limit());
        long seconds = Math.max(1, e.retryAfter().toSeconds());
        String detail = e.limit().equals("tokens-per-day")
                ? "You have used today's assistant allowance. It resets at midnight UTC."
                : "Too many questions in a minute. Try again in " + seconds + " s.";
        ResponseEntity<ProblemDetail> r =
                problem(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Assistant limit reached", detail);
        return ResponseEntity.status(r.getStatusCode())
                .headers(r.getHeaders())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds))
                .body(r.getBody());
    }

    @ExceptionHandler(UsageLimiter.LimiterUnavailableException.class)
    ResponseEntity<ProblemDetail> limiterUnavailable(UsageLimiter.LimiterUnavailableException e) {
        LOG.warn("assistant.limiter_unavailable {}", e.getMessage());
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "assistant-unavailable",
                "Assistant unavailable",
                "Usage limits can't be checked right now, so the assistant is paused. Try again later.");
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
                "The question is optional and at most " + AssistantService.MAX_QUESTION_CHARS + " characters.");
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
