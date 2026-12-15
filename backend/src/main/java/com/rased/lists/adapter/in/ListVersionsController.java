package com.rased.lists.adapter.in;

import com.rased.lists.application.ListRefreshRunner;
import com.rased.lists.port.ListVersionStore;
import com.rased.lists.port.ListVersionSummary;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
