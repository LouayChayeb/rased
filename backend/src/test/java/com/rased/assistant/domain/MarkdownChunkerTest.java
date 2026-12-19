package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class MarkdownChunkerTest {

    private static final String DOC = """
            ---
            title: Policy
            access: SUPERVISOR
            ---

            # Policy

            Intro line one
            continues here.

            ## 4 Name matching

            ## 4.2 Name match hold

            A score at or above 0.66 is a hit.

            Second paragraph.

            ## R.16 Wire transfers

            Originator information.

            ## STRUCTURING Just under the limit

            Three payments.
            """;

    @Test
    void oneChunkPerSectionWithItsId() {
        CorpusDocument doc = MarkdownChunker.parse("corpus/p.md", "abc", DOC);

        assertThat(doc.title()).isEqualTo("Policy");
        assertThat(doc.access()).isEqualTo(AccessScope.SUPERVISOR);
        assertThat(doc.chunks())
                .extracting(CorpusChunk::section, CorpusChunk::heading, CorpusChunk::content)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("intro", "", "Intro line one continues here."),
                        org.assertj.core.groups.Tuple.tuple(
                                "4.2", "Name match hold", "A score at or above 0.66 is a hit.\n\nSecond paragraph."),
                        org.assertj.core.groups.Tuple.tuple("R.16", "Wire transfers", "Originator information."),
                        org.assertj.core.groups.Tuple.tuple("STRUCTURING", "Just under the limit", "Three payments."));
        assertThat(doc.chunks()).extracting(CorpusChunk::position).containsExactly(0, 1, 2, 3);
    }

    @Test
    void aLongSectionIsCutAtParagraphEnds() {
        String paragraph = "word ".repeat(200).strip(); // 999 characters
        String doc = "---\ntitle: T\naccess: ALL\n---\n## 1 Long\n\n" + paragraph + "\n\n" + paragraph + "\n";

        List<CorpusChunk> chunks =
                MarkdownChunker.parse("corpus/t.md", "x", doc).chunks();

        assertThat(chunks)
                .hasSize(2)
                .allMatch(c -> c.section().equals("1") && c.content().equals(paragraph));
    }

    @Test
    void windowsLineEndingsGiveTheSameChunks() {
        assertThat(MarkdownChunker.parse("corpus/p.md", "abc", DOC.replace("\n", "\r\n")))
                .isEqualTo(MarkdownChunker.parse("corpus/p.md", "abc", DOC));
    }

    @Test
    void refusesFilesThatBreakTheRules() {
        assertThatThrownBy(() -> MarkdownChunker.parse("corpus/a.md", "x", "## 1 No front matter"))
                .isInstanceOf(CorpusException.class)
                .hasMessageContaining("front matter");
        assertThatThrownBy(() -> MarkdownChunker.parse("corpus/a.md", "x", "---\ntitle: T\n---\n"))
                .hasMessageContaining("title and access");
        assertThatThrownBy(() -> MarkdownChunker.parse("corpus/a.md", "x", "---\ntitle: T\naccess: everyone\n---\n"))
                .hasMessageContaining("ALL, SUPERVISOR or ADMIN");
        assertThatThrownBy(
                        () -> MarkdownChunker.parse("corpus/a.md", "x", "---\ntitle: T\naccess: ALL\n---\n## Notes\n"))
                .hasMessageContaining("must start with a section ID");
        assertThatThrownBy(() -> MarkdownChunker.parse(
                        "corpus/a.md", "x", "---\ntitle: T\naccess: ALL\n---\n## 1 A\nx\n## 1 B\ny\n"))
                .hasMessageContaining("appears twice");
    }
}
