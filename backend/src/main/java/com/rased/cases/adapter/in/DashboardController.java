package com.rased.cases.adapter.in;

import com.rased.cases.application.Dashboard;
import com.rased.cases.domain.CaseStatus;
import com.rased.screening.api.DecisionStats;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/dashboard}: counts for the console's first screen. Reads only. */
@RestController
class DashboardController {

    private final Dashboard dashboard;

    DashboardController(Dashboard dashboard) {
        this.dashboard = dashboard;
    }

    record Screened(long total, long passed, long held) {}

    record Hour(Instant start, long passed, long held) {}

    /** Every case status is present, with 0 when no case is in it, so clients need no defaults. */
    record DashboardResponse(
            Instant from,
            Instant to,
            Screened screened,
            Map<String, Long> holdReasons,
            List<Hour> hourly,
            List<Long> riskHistogram,
            Map<CaseStatus, Long> cases,
            long approvalsWaiting,
            List<String> listVersions) {

        static DashboardResponse of(Dashboard.View v) {
            DecisionStats d = v.decisions();
            var cases = new EnumMap<CaseStatus, Long>(CaseStatus.class);
            for (CaseStatus s : CaseStatus.values()) {
                cases.put(s, v.casesByStatus().getOrDefault(s, 0L));
            }
            return new DashboardResponse(
                    v.from(),
                    v.to(),
                    new Screened(d.passed() + d.held(), d.passed(), d.held()),
                    d.holdReasons(),
                    d.hourly().stream()
                            .map(h -> new Hour(h.start(), h.passed(), h.held()))
                            .toList(),
                    d.riskHistogram(),
                    cases,
                    v.approvalsWaiting(),
                    v.listVersions());
        }
    }

    @GetMapping("/api/v1/dashboard")
    DashboardResponse dashboard(@RequestParam(defaultValue = "24") int hours) {
        return DashboardResponse.of(dashboard.lastHours(hours));
    }
}
