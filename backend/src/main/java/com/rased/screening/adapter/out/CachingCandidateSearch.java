package com.rased.screening.adapter.out;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.screening.port.CandidateSearch;
import com.rased.shared.name.NormalizedName;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Remembers the candidates found for a name in a set of list versions (T-6.1).
 *
 * <p>A published list version never changes (its index is written once), so the same name searched
 * in the same versions always gets the same candidates: the cached answer is exactly what
 * Elasticsearch would return. A new list version is part of the key, so it is searched afresh.
 * Payments go to the same counterparties again and again, so most searches are answered from
 * memory and Elasticsearch only sees names it hasn't seen in this version.
 *
 * <p>Failed searches are not cached: they reach the caller (fail closed) and are tried again next
 * time. The key is the normalised name, which is personal data; it stays in this process's memory,
 * bounded in size and dropped an hour after its last use.
 */
public final class CachingCandidateSearch implements CandidateSearch {

    private static final Logger LOG = LoggerFactory.getLogger(CachingCandidateSearch.class);

    private record Key(NormalizedName name, List<PublishedListVersion> versions, int limit) {}

    private final CandidateSearch delegate;
    private final Cache<Key, List<Candidate>> cache;

    public CachingCandidateSearch(CandidateSearch delegate, long maxNames, MeterRegistry meters) {
        this.delegate = delegate;
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxNames)
                .expireAfterAccess(Duration.ofHours(1))
                .recordStats()
                .build();
        CaffeineCacheMetrics.monitor(meters, cache, "screening-candidates");
    }

    @Override
    public List<Candidate> search(NormalizedName name, List<PublishedListVersion> versions, int limit) {
        var key = new Key(name, List.copyOf(versions), limit);
        List<Candidate> known = cache.getIfPresent(key);
        if (known != null) {
            return known;
        }
        List<Candidate> found = List.copyOf(delegate.search(name, versions, limit));
        cache.put(key, found);
        logStatsNow();
        return found;
    }

    @Override
    public void warmUp(List<PublishedListVersion> versions) {
        delegate.warmUp(versions);
    }

    /** One line per 10,000 searches sent to Elasticsearch, so a load run shows the hit rate. */
    private void logStatsNow() {
        var stats = cache.stats();
        if (stats.missCount() % 10_000 == 0) {
            LOG.info(
                    "screening.cache hits={} misses={} hitRate={}",
                    stats.hitCount(),
                    stats.missCount(),
                    String.format("%.3f", stats.hitRate()));
        }
    }
}
