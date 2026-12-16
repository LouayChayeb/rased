package com.rased.audit.adapter.in;

import com.rased.audit.application.AuditBrowser;
import com.rased.audit.domain.AuditEntry;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /api/v1/audit/entries} and {@code /event-types}: the Audit Trail screen. Admin only. */
@RestController
@RequestMapping("/api/v1/audit")
class AuditEntriesController {

    private final AuditBrowser browser;
    private final JsonMapper json;

    AuditEntriesController(AuditBrowser browser, JsonMapper json) {
        this.browser = browser;
        this.json = json;
    }

    record EntryRow(
            long seq,
            String eventType,
            String actor,
            Instant at,
            String listVersion,
            String ruleVersion,
            String modelVersion,
            JsonNode payload,
            String prevHash,
            String hash,
            boolean hashMatches,
            boolean linked) {}

    record EntryPage(List<EntryRow> items, long total, Long nextBefore) {}

    @GetMapping("/entries")
    EntryPage entries(
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String actor,
            @RequestParam(defaultValue = "50") int size) {
        AuditBrowser.Page p =
                browser.recent(Optional.ofNullable(before), blankToEmpty(type), blankToEmpty(actor), size);
        return new EntryPage(
                p.items().stream().map(this::row).toList(),
                p.total(),
                p.nextBefore().orElse(null));
    }

    @GetMapping("/event-types")
    List<String> eventTypes() {
        return browser.eventTypes();
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail badRequest(Exception e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Check the request: before is a sequence number, size 1 to 200.");
        p.setType(URI.create("https://rased.example/problems/validation"));
        p.setTitle("Invalid request");
        return p;
    }

    private EntryRow row(AuditBrowser.Row r) {
        AuditEntry e = r.entry();
        return new EntryRow(
                e.seq(),
                e.eventType(),
                e.actor(),
                e.at(),
                e.listVersion(),
                e.ruleVersion(),
                e.modelVersion(),
                json.readTree(e.payload()),
                e.prevHash(),
                e.hash(),
                r.hashMatches(),
                r.linked());
    }

    private static Optional<String> blankToEmpty(String s) {
        return Optional.ofNullable(s).map(String::trim).filter(x -> !x.isEmpty());
    }
}
