package com.rased.audit.application;

import com.rased.audit.domain.AuditEntry;
import com.rased.audit.domain.ChainCheck;
import com.rased.audit.port.AuditStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Walks the whole audit chain from the first entry, recomputing every hash, and names the first
 * broken entry (FR-AUD-02, AC-US-24.3). Reads in pages, so a long chain doesn't fill memory.
 */
@Service
public class ChainVerifier {

    static final int PAGE = 1_000;

    private final AuditStore store;

    public ChainVerifier(AuditStore store) {
        this.store = store;
    }

    /**
     * @param valid true when every entry checks out
     * @param checked entries that checked out before the first break (or all of them)
     * @param firstBrokenSeq the first broken entry, when not valid
     * @param problem what is wrong with it, when not valid
     * @param lastHash hash of the last good entry, empty for an empty chain
     */
    public record Result(
            boolean valid,
            long checked,
            Optional<Long> firstBrokenSeq,
            Optional<ChainCheck.Problem> problem,
            Optional<String> lastHash) {}

    public Result verify() {
        var check = new ChainCheck();
        long after = 0;
        while (true) {
            List<AuditEntry> page = store.page(after, PAGE);
            for (AuditEntry e : page) {
                if (!check.accept(e)) {
                    return result(check);
                }
            }
            if (page.size() < PAGE) {
                return result(check);
            }
            after = page.getLast().seq();
        }
    }

    private static Result result(ChainCheck check) {
        return new Result(
                check.firstBreak().isEmpty(),
                check.checked(),
                check.firstBreak().map(ChainCheck.Break::seq),
                check.firstBreak().map(ChainCheck.Break::problem),
                check.lastHash());
    }
}
