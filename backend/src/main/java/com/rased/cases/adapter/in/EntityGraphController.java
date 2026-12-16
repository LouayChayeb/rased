package com.rased.cases.adapter.in;

import com.rased.cases.application.EntityGraph;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/entities/graph?kind=PARTY&key=...}: the Entity Explorer's graph, one hop
 * around a party, a masked account or a payment. Reads only.
 */
@RestController
class EntityGraphController {

    private final EntityGraph graph;

    EntityGraphController(EntityGraph graph) {
        this.graph = graph;
    }

    @GetMapping("/api/v1/entities/graph")
    EntityGraph.Graph graph(@RequestParam EntityGraph.Kind kind, @RequestParam String key) {
        return graph.around(kind, key);
    }
}
