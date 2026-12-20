package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CorpusChunkTest {

    @Test
    void theHeadingIsEmbeddedAboveTheText() {
        var chunk = new CorpusChunk(0, "4.2", "Name match hold", "A payment is held when...");

        assertThat(chunk.textForEmbedding()).isEqualTo("Name match hold\nA payment is held when...");
    }

    @Test
    void withoutAHeadingOnlyTheTextIsEmbedded() {
        var chunk = new CorpusChunk(0, "intro", "", "Rased screens payments.");

        assertThat(chunk.textForEmbedding()).isEqualTo("Rased screens payments.");
    }
}
