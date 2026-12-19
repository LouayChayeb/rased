package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.assistant.adapter.out.ClasspathCorpusSource;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * The real corpus/ folder: every listed file matches CHECKSUMS.sha256 and parses. Fails the build
 * when a document was edited without updating the checksums (see corpus/README.md).
 */
class ReviewedCorpusTest {

    @Test
    void everyDocumentMatchesItsChecksumAndHasSections() {
        var source = new ClasspathCorpusSource("corpus");
        var manifest = CorpusManifest.parse(source.manifest());

        assertThat(manifest.files()).isNotEmpty();
        manifest.files().keySet().forEach(file -> {
            byte[] bytes = source.read(file).orElseThrow();
            String checksum = manifest.verify(file, bytes);
            CorpusDocument doc =
                    MarkdownChunker.parse("corpus/" + file, checksum, new String(bytes, StandardCharsets.UTF_8));
            assertThat(doc.chunks()).as(file).hasSizeGreaterThan(1);
        });
    }

    @Test
    void thePolicyHasTheSectionsTheAssistantCites() {
        var source = new ClasspathCorpusSource("corpus");
        String policy = new String(source.read("screening-policy.md").orElseThrow(), StandardCharsets.UTF_8);

        assertThat(MarkdownChunker.parse("corpus/screening-policy.md", "x", policy)
                        .chunks())
                .extracting(CorpusChunk::section)
                .contains("2", "4.2", "7.3", "8");
    }
}
