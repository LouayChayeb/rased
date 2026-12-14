package com.rased.lists.adapter.in;

import com.rased.lists.port.ListVersionStore;
import com.rased.lists.port.ListVersionSummary;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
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

    ListVersionsController(ListVersionStore store) {
        this.store = store;
    }

    @GetMapping("/versions")
    List<ListVersionSummary> versions() {
        return store.summaries();
    }
}
