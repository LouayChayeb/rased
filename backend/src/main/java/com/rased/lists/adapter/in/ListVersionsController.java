package com.rased.lists.adapter.in;

import com.rased.lists.application.ListRefreshRunner;
import com.rased.lists.port.ListVersionStore;
import com.rased.lists.port.ListVersionSummary;
import com.rased.shared.ListVersionId;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * {@code GET /api/v1/lists/versions}: every stored list version with checksum, counts and changes
 * against the previous version (US-04, FR-LST-05).
 *
 * <p>Admin only (AC-US-04.2): the rule is in {@code SecurityConfiguration}, tested by {@code
 * SecurityRulesIT}. The admin screen in the Angular app reads it.
 */
@RestController
@RequestMapping("/api/v1/lists")
class ListVersionsController {

    private final ListVersionStore store;
    private final ListRefreshRunner refresh;

    ListVersionsController(ListVersionStore store, ListRefreshRunner refresh) {
        this.store = store;
        this.refresh = refresh;
    }

    /** The answer of {@code POST /refresh}: {@code STARTED}, or {@code ALREADY_RUNNING}. */
    record RefreshResponse(String status) {}

    /**
     * {@code POST /api/v1/lists/refresh}: downloads every list now, in the background (FR-LST-01).
     * {@code 202}; the new versions appear in {@code GET /versions} when they are done.
     */
    @PostMapping("/refresh")
    ResponseEntity<RefreshResponse> refresh() {
        boolean started = refresh.startAll("admin");
        return ResponseEntity.accepted().body(new RefreshResponse(started ? "STARTED" : "ALREADY_RUNNING"));
    }

    @GetMapping("/versions")
    List<ListVersionSummary> versions() {
        return store.summaries();
    }

    static final int MAX_PAGE_SIZE = 200;

    /**
     * {@code GET /api/v1/lists/versions/{versionId}/entries?q=&page=&size=}: what a version holds,
     * by primary name; {@code q} matches the primary name or an alias. {@code 404} for an unknown
     * version.
     */
    @GetMapping("/versions/{versionId}/entries")
    ResponseEntity<ListVersionStore.EntryPage> entries(
            @PathVariable String versionId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        Optional<String> text = Optional.ofNullable(q).map(String::trim).filter(t -> !t.isEmpty());
        return store.searchEntries(ListVersionId.parse(versionId), text, page, size)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail badRequest(Exception e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Check the request: a version like OFAC_SDN#14, page >= 0, size 1 to 200.");
        p.setType(URI.create("https://rased.example/problems/validation"));
        p.setTitle("Invalid request");
        return p;
    }
}
