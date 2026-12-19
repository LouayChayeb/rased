package com.rased.assistant.port;

import java.util.Optional;

/** Where the reviewed {@code corpus/} files come from (packed into the jar at build time). */
public interface CorpusSource {

    /** The text of {@code CHECKSUMS.sha256}. */
    String manifest();

    /** The bytes of one corpus file, empty if it is missing. */
    Optional<byte[]> read(String fileName);
}
