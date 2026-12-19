package com.rased.assistant.application;

import com.rased.assistant.domain.CorpusChunk;
import com.rased.assistant.domain.CorpusDocument;
import com.rased.assistant.domain.CorpusException;
import com.rased.assistant.domain.CorpusManifest;
import com.rased.assistant.domain.MarkdownChunker;
import com.rased.assistant.domain.ModelUnavailableException;
import com.rased.assistant.port.CorpusSource;
import com.rased.assistant.port.CorpusStore;
import com.rased.assistant.port.Embedder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads the reviewed {@code corpus/} documents into the store (T-5.2, ADR-0010): checks each file
 * against {@code CHECKSUMS.sha256}, splits it by section, embeds every chunk and replaces the
 * document's chunks in one go. A document whose checksum and embedding model are already loaded is
 * skipped, so running it again is cheap. A file that fails the check is refused and its old chunks
 * (if any) stay as they were.
 */
public class CorpusIngestor {

    private static final Logger LOG = LoggerFactory.getLogger(CorpusIngestor.class);
    private static final String PREFIX = "corpus/";

    /** What one run did. {@code modelDown} means it stopped early and should run again later. */
    public record Report(
            List<String> loaded, List<String> unchanged, List<String> refused, int removed, boolean modelDown) {}

    private final CorpusSource source;
    private final CorpusStore store;
    private final Embedder embedder;

    public CorpusIngestor(CorpusSource source, CorpusStore store, Embedder embedder) {
        this.source = source;
        this.store = store;
        this.embedder = embedder;
    }

    public Report ingest() {
        CorpusManifest manifest = CorpusManifest.parse(source.manifest());
        var loaded = new ArrayList<String>();
        var unchanged = new ArrayList<String>();
        var refused = new ArrayList<String>();
        Set<String> listed = new HashSet<>();
        String model;
        try {
            model = embedder.modelVersion();
        } catch (ModelUnavailableException e) {
            LOG.warn("Corpus not loaded, the embedding model is unavailable: {}", e.getMessage());
            return new Report(loaded, unchanged, refused, 0, true);
        }
        for (String file : manifest.files().keySet()) {
            String path = PREFIX + file;
            listed.add(path);
            try {
                CorpusDocument doc = verifyAndParse(manifest, file, path);
                Optional<CorpusStore.Loaded> current = store.loaded(path);
                if (current.isPresent()
                        && current.get().checksum().equals(doc.checksum())
                        && current.get().embeddingModel().equals(model)) {
                    unchanged.add(path);
                    continue;
                }
                var vectors = new ArrayList<float[]>();
                for (CorpusChunk chunk : doc.chunks()) {
                    vectors.add(embedder.embed(chunk.textForEmbedding()));
                }
                store.replace(doc, vectors, model);
                loaded.add(path);
            } catch (CorpusException e) {
                LOG.error("Corpus file refused: {}", e.getMessage());
                refused.add(path);
            } catch (ModelUnavailableException e) {
                LOG.warn("Corpus loading stopped at {}, the embedding model is unavailable: {}", path, e.getMessage());
                return new Report(loaded, unchanged, refused, 0, true);
            }
        }
        int removed = store.removeAllExcept(listed);
        LOG.info(
                "Corpus: {} loaded, {} unchanged, {} refused, {} removed",
                loaded.size(),
                unchanged.size(),
                refused.size(),
                removed);
        return new Report(loaded, unchanged, refused, removed, false);
    }

    private CorpusDocument verifyAndParse(CorpusManifest manifest, String file, String path) {
        byte[] bytes = source.read(file).orElseThrow(() -> new CorpusException(path + " is listed but missing"));
        String checksum = manifest.verify(file, bytes);
        return MarkdownChunker.parse(path, checksum, new String(bytes, StandardCharsets.UTF_8));
    }
}
