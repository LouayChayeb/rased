package com.rased.lists.application;

import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs a refresh of every list in the background, one at a time (US-01). Used by the admin's
 * "download now" button and by the first start of an empty database, so nobody waits for 03:00 UTC.
 */
@Service
public class ListRefreshRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ListRefreshRunner.class);

    private final ListRefreshService service;
    private final AtomicBoolean running = new AtomicBoolean();

    ListRefreshRunner(ListRefreshService service) {
        this.service = service;
    }

    /** Starts a refresh of every list; false when one is already running (nothing new is started). */
    public boolean startAll(String reason) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        Thread.ofVirtual().name("list-refresh").start(() -> {
            try {
                LOG.info("list.refresh.started reason={}", reason);
                service.refreshAll();
            } catch (RuntimeException e) {
                LOG.error(
                        "list.refresh.failed reason={} error={}",
                        reason,
                        e.getClass().getName());
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    public boolean isRunning() {
        return running.get();
    }
}
