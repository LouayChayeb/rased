package com.rased.assistant.domain;

import java.util.List;

/**
 * A reviewed corpus file, split into sections.
 *
 * @param path e.g. {@code corpus/screening-policy.md}
 * @param checksum SHA-256 of the file (its version)
 */
public record CorpusDocument(String path, String title, AccessScope access, String checksum, List<CorpusChunk> chunks) {

    public CorpusDocument {
        chunks = List.copyOf(chunks);
    }
}
