package com.rased.assistant.adapter.in;

import com.rased.assistant.application.CorpusIngestor;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Loads the corpus shortly after start, then checks again every
 * {@code rased.assistant.corpus.check-every} (default 10 minutes). Cheap when nothing changed:
 * a few small files are hashed and compared. Ollama started after the backend is picked up at the
 * next check.
 */
public class CorpusLoadJob {

    private final CorpusIngestor ingestor;

    public CorpusLoadJob(CorpusIngestor ingestor) {
        this.ingestor = ingestor;
    }

    @Scheduled(
            initialDelayString = "${rased.assistant.corpus.first-check-after:20s}",
            fixedDelayString = "${rased.assistant.corpus.check-every:10m}")
    public void load() {
        ingestor.ingest();
    }
}
