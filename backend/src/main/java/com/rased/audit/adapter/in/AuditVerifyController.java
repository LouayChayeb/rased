package com.rased.audit.adapter.in;

import com.rased.audit.application.ChainVerifier;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/audit/verify}: checks the chain now (FR-AUD-02). Admin only (see {@code
 * SecurityConfiguration}); the admin screen has a button for it.
 */
@RestController
@RequestMapping("/api/v1/audit")
class AuditVerifyController {

    private final ChainVerifier verifier;

    AuditVerifyController(ChainVerifier verifier) {
        this.verifier = verifier;
    }

    /** Answer, e.g. {@code {"valid": false, "checked": 18233, "firstBrokenSeq": 18234, "problem": "CONTENT_CHANGED"}}. */
    record VerifyResponse(boolean valid, long checked, Long firstBrokenSeq, String problem, String lastHash) {}

    @PostMapping("/verify")
    VerifyResponse verify() {
        ChainVerifier.Result r = verifier.verify();
        return new VerifyResponse(
                r.valid(),
                r.checked(),
                r.firstBrokenSeq().orElse(null),
                r.problem().map(Enum::name).orElse(null),
                r.lastHash().orElse(null));
    }
}
