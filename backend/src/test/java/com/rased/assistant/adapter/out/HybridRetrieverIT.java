package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.assistant.BagOfWordsEmbedder;
import com.rased.assistant.application.CorpusIngestor;
import com.rased.assistant.application.HybridRetriever;
import com.rased.assistant.domain.Source;
import com.rased.assistant.domain.Viewer;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** T-5.3 / TC-23 against the real corpus in PostgreSQL + pgvector. */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, BagOfWordsEmbedder.class})
class HybridRetrieverIT {

    private static final Viewer ANALYST = new Viewer("analyst1", Set.of("analyst"));
    private static final Viewer SUPERVISOR = new Viewer("supervisor1", Set.of("supervisor"));

    @Autowired
    CorpusIngestor ingestor;

    @Autowired
    HybridRetriever retriever;

    @BeforeEach
    void load() {
        ingestor.ingest();
    }

    private List<String> refs(String question, Viewer viewer) {
        return retriever.retrieve(question, viewer, 5).sources().stream()
                .map(Source::ref)
                .toList();
    }

    @Test
    void findsTheSectionsAQuestionIsAbout() {
        assertThat(refs("Why was this payment held for STRUCTURING?", ANALYST).getFirst())
                .isEqualTo("corpus/rule-descriptions.md#STRUCTURING");
        assertThat(refs("Which name match score holds a payment?", ANALYST)).contains("corpus/screening-policy.md#4.2");
        assertThat(refs("What must a wire transfer carry about the originator?", ANALYST))
                .contains("corpus/fatf-recommendations.md#R.16");
    }

    /** AC-US-22.2: supervisor-only guidance never reaches an analyst, however it is asked for. */
    @Test
    void anAnalystNeverGetsSupervisorGuidance() {
        String question = "What should a supervisor check before approving a clear? S.1 supervisor guidance";

        assertThat(refs(question, ANALYST)).noneMatch(r -> r.startsWith("corpus/supervisor-guidance.md"));
        assertThat(refs(question, SUPERVISOR)).contains("corpus/supervisor-guidance.md#S.1");
    }

    @Test
    void aUserWithoutAnAnalystRoleGetsNothing() {
        assertThat(refs("structuring", new Viewer("channel", Set.of("channel"))))
                .isEmpty();
    }
}
