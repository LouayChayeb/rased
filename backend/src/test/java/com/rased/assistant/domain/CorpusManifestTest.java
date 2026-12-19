package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class CorpusManifestTest {

    private static final byte[] CONTENT = "hello\n".getBytes(StandardCharsets.UTF_8);
    // sha256sum of "hello\n"
    private static final String SHA = "5891b5b522d5df086d0ff0b110fbd9d21bb4fc7163af34d08286a2e846f6be03";

    @Test
    void acceptsAListedFileWithTheReviewedBytes() {
        var manifest = CorpusManifest.parse(SHA + "  a.md\n\n");

        assertThat(manifest.files()).containsOnlyKeys("a.md");
        assertThat(manifest.verify("a.md", CONTENT)).isEqualTo(SHA);
    }

    @Test
    void refusesChangedOrUnlistedFiles() {
        var manifest = CorpusManifest.parse(SHA + "  a.md\n");

        assertThatThrownBy(() -> manifest.verify("a.md", "hello!\n".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(CorpusException.class)
                .hasMessageContaining("changed after review");
        assertThatThrownBy(() -> manifest.verify("b.md", CONTENT)).hasMessageContaining("not in CHECKSUMS");
    }

    @Test
    void refusesABrokenManifest() {
        assertThatThrownBy(() -> CorpusManifest.parse("nonsense a.md")).hasMessageContaining("line 1");
        assertThatThrownBy(() -> CorpusManifest.parse(SHA + "  ../etc/passwd")).hasMessageContaining("line 1");
        assertThatThrownBy(() -> CorpusManifest.parse(SHA + "  a.md\n" + SHA + "  a.md\n"))
                .hasMessageContaining("twice");
    }
}
