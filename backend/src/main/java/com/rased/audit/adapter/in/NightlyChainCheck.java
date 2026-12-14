package com.rased.audit.adapter.in;

import com.rased.audit.application.ChainVerifier;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks the audit chain every night (FR-AUD-02, default 02:30 UTC). A broken chain is logged as
 * an error and sets the gauge {@code rased.audit.chain.valid} to 0, which an alert can watch.
 */
@Component
@ConditionalOnProperty(name = "rased.audit.verify-enabled", havingValue = "true", matchIfMissing = true)
class NightlyChainCheck {

    private static final Logger LOG = LoggerFactory.getLogger(NightlyChainCheck.class);

    private final ChainVerifier verifier;
    private final AtomicInteger valid = new AtomicInteger(1);

    NightlyChainCheck(ChainVerifier verifier, MeterRegistry meters) {
        this.verifier = verifier;
        meters.gauge("rased.audit.chain.valid", valid);
    }

    @Scheduled(cron = "${rased.audit.verify-cron:0 30 2 * * *}", zone = "UTC")
    void verify() {
        ChainVerifier.Result r = verifier.verify();
        valid.set(r.valid() ? 1 : 0);
        if (r.valid()) {
            LOG.info(
                    "audit.chain.valid entries={} lastHash={}",
                    r.checked(),
                    r.lastHash().orElse("-"));
        } else {
            LOG.error(
                    "audit.chain.broken firstBrokenSeq={} problem={} checkedBefore={}",
                    r.firstBrokenSeq().orElseThrow(),
                    r.problem().orElseThrow(),
                    r.checked());
        }
    }
}
