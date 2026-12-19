package com.rased.assistant.adapter.out;

import com.rased.assistant.port.CorpusSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Reads {@code corpus/} from the jar; Maven copies the repository's corpus/ folder there. */
public class ClasspathCorpusSource implements CorpusSource {

    private final String folder;

    /** @param folder classpath folder, normally {@code corpus} */
    public ClasspathCorpusSource(String folder) {
        this.folder = folder;
    }

    @Override
    public String manifest() {
        return read("CHECKSUMS.sha256")
                .map(b -> new String(b, StandardCharsets.UTF_8))
                .orElseThrow(() -> new IllegalStateException(folder + "/CHECKSUMS.sha256 is not on the classpath"));
    }

    @Override
    public Optional<byte[]> read(String fileName) {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(folder + "/" + fileName)) {
            return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
