package com.rased.lists.adapter.in;

import com.rased.lists.api.ListsApi;
import com.rased.lists.application.ListRefreshRunner;
import com.rased.lists.application.ListRefreshService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Refreshes every list once a day (default 03:00 UTC, FR-LST-01), and once right after start-up
 * when no list has been downloaded yet, so a fresh install screens against real lists within
 * minutes instead of holding every payment until the first night.
 */
@Component
@ConditionalOnProperty(name = "rased.lists.scheduler-enabled", havingValue = "true", matchIfMissing = true)
class ListRefreshScheduler {

    private final ListRefreshService service;
    private final ListRefreshRunner runner;
    private final ListsApi lists;

    ListRefreshScheduler(ListRefreshService service, ListRefreshRunner runner, ListsApi lists) {
        this.service = service;
        this.runner = runner;
        this.lists = lists;
    }

    @Scheduled(cron = "${rased.lists.refresh-cron}", zone = "UTC")
    void refreshDaily() {
        service.refreshAll();
    }

    @EventListener(ApplicationReadyEvent.class)
    void refreshIfEmpty() {
        if (lists.currentVersions().isEmpty()) {
            runner.startAll("first start, no list yet");
        }
    }
}
