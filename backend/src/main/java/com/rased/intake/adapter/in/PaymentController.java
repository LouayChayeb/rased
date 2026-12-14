package com.rased.intake.adapter.in;

import com.rased.intake.application.IntakeService;
import com.rased.intake.application.InvalidPaymentException;
import com.rased.intake.domain.FieldError;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payment intake over HTTP (US-05, FR-INT-01). The contract is {@code api/openapi.yaml}; a test
 * checks every answer against it (AC-US-05.4). Client authentication is added in week 3.
 */
@RestController
@RequestMapping("/api/v1/payments")
class PaymentController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,128}");

    private final IntakeService intake;

    PaymentController(IntakeService intake) {
        this.intake = intake;
    }

    @PostMapping
    DecisionResponse screen(
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody PaymentRequest body) {
        if (idempotencyKey == null || !KEY.matcher(idempotencyKey).matches()) {
            throw new InvalidPaymentException(List.of(
                    new FieldError(IDEMPOTENCY_KEY, "header is required: 8 to 128 letters, digits or . _ : -")));
        }
        return DecisionResponse.of(intake.submit(idempotencyKey, body.toDraft()));
    }

    @GetMapping("/{paymentId}/decision")
    ResponseEntity<DecisionResponse> decision(@PathVariable UUID paymentId) {
        return intake.decision(paymentId)
                .map(DecisionResponse::of)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    /** No payment (or no decision yet) with this id; answered as 404. */
    static class PaymentNotFoundException extends RuntimeException {
        PaymentNotFoundException(UUID paymentId) {
            super("no decision for payment " + paymentId);
        }
    }
}
