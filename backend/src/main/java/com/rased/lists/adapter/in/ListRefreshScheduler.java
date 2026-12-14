package com.rased.lists.adapter.in;

import com.rased.lists.application.ListRefreshService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Refreshes every list once a day (default 03:00 UTC, FR-LST-01). */
@Component
@ConditionalOnProperty(name = "rased.lists.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class ListRefreshScheduler {

    private final ListRefreshService service;

    ListRefreshScheduler(ListRefreshService service) {
        this.service = service;
    }

    @Scheduled(cron = "${rased.lists.refresh-cron}", zone = "UTC")
    void refreshDaily() {
        service.refreshAll();
    }
}
