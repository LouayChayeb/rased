package com.rased.cases.adapter.in;

import com.rased.cases.application.LabelExporter;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/cases/export/labels} (FR-CAS-06, AC-US-12.4): analysts' decisions as labelled
 * name pairs, a CSV in the format of {@code labelled-pairs.csv}. Admin only (see {@code
 * SecurityConfiguration}); the file holds customers' names, so it is downloaded, never cached.
 */
@RestController
class LabelExportController {

    static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final LabelExporter exporter;

    LabelExportController(LabelExporter exporter) {
        this.exporter = exporter;
    }

    @GetMapping("/api/v1/cases/export/labels")
    ResponseEntity<String> labels() {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("analyst-labels.csv")
                                .build()
                                .toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(exporter.csv());
    }
}
