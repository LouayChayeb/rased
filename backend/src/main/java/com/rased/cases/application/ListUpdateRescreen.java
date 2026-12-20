package com.rased.cases.application;

import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentLookup;
import com.rased.lists.api.ListVersionPublished;
import com.rased.screening.api.ListUpdateHit;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.shared.Ids;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Re-screening after a list update (US-03, FR-LST-04): a company listed on Friday night is caught
 * on Monday even if it doesn't send another payment. When a new list version adds names, every
 * counterparty seen in the last {@code rased.cases.rescreen-window} is scored against only those
 * names, with the same matchers and threshold as a payment. Each match opens a case with reason
 * {@code LIST_UPDATE_MATCH} on the counterparty's latest payment. No new names, no cases
 * (AC-US-03.2).
 *
 * <p>Logs carry counts and ids only, never names.
 */
@Service
public class ListUpdateRescreen {

    private static final Logger LOG = LoggerFactory.getLogger(ListUpdateRescreen.class);

    private final CaseStore store;
    private final PaymentLookup payments;
    private final ScreeningApi screening;
    private final MeterRegistry meters;
    private final Clock clock;
    private final Duration window;

    public ListUpdateRescreen(
            CaseStore store,
            PaymentLookup payments,
            ScreeningApi screening,
            MeterRegistry meters,
            Clock clock,
            @Value("${rased.cases.rescreen-window:90d}") Duration window) {
        this.store = store;
        this.payments = payments;
        this.screening = screening;
        this.meters = meters;
        this.clock = clock;
        this.window = window;
    }

    /** @return how many cases were opened */
    @Transactional
    public int onListVersion(ListVersionPublished published) {
        if (published.added().isEmpty()) {
            LOG.info("rescreen.skipped version={} reason=no new names", published.versionId());
            return 0;
        }
        Instant now = clock.instant();
        List<KnownParty> parties = payments.partiesSeenSince(now.minus(window));
        int opened = 0;
        for (KnownParty party : parties) {
            List<ListUpdateHit> hits = screening.matchNewNames(
                    new PartyToScreen(party.name(), party.birthYear(), party.nationality()), published);
            for (ListUpdateHit hit : hits) {
                var c = ReviewCase.openForListUpdate(
                        Ids.newId(),
                        new ReviewCase.ListMatch(hit.listVersion(), hit.entryRef(), party.role()),
                        party.lastPaymentId(),
                        hit.finalScore(),
                        now);
                if (store.saveIfNew(c)) {
                    opened++;
                    LOG.info(
                            "case.opened case={} payment={} reason={} list={} entry={}",
                            c.id(),
                            c.paymentId(),
                            ReviewCase.LIST_UPDATE_MATCH,
                            hit.listVersion(),
                            hit.entryRef());
                }
            }
        }
        meters.counter("rased.cases.opened.list.update").increment(opened);
        LOG.info(
                "rescreen.done version={} newEntries={} parties={} casesOpened={}",
                published.versionId(),
                published.added().size(),
                parties.size(),
                opened);
        return opened;
    }
}
