package com.rased.assistant.adapter.in;

import com.rased.CorrelationIdFilter;
import com.rased.assistant.application.AssistantService;
import com.rased.assistant.domain.ModelUnavailableException;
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
