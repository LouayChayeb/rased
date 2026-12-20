package com.rased.lists.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class UnConsolidatedParserTest {

    private final UnConsolidatedParser parser = new UnConsolidatedParser();

    @Test
    void parsesIndividualsAndEntities() throws IOException {
        List<ListEntry> entries = parser.parse(Samples.read("un-consolidated-sample.xml"));

        assertThat(entries).extracting(ListEntry::sourceRef).containsExactly("QDi.900", "QDi.901", "QDe.900");
        assertThat(entries)
                .extracting(ListEntry::type)
                .containsExactly(EntityType.INDIVIDUAL, EntityType.INDIVIDUAL, EntityType.ENTITY);
    }

    @Test
    void individual_keepsOriginalScriptNameAsAlias() throws IOException {
        ListEntry e = parser.parse(Samples.read("un-consolidated-sample.xml")).getFirst();

        assertThat(e.primaryName()).isEqualTo("ABDULRAHMAN TESTI AL-EXAMPLE");
        assertThat(e.aliases()).containsExactly("عبد الرحمن تستي", "Abderrahmane Testi");
        assertThat(e.weakAliases()).as("quality Low: kept, not screened").containsExactly("Abu Test");
        assertThat(e.dateOfBirth()).contains(LocalDate.of(1971, 6, 15));
        assertThat(e.birthYear()).contains(1971);
        assertThat(e.nationalities()).containsExactly("Testland", "Exampleland");
    }

    @Test
    void yearOnlyDateOfBirth_andEmptyAlias() throws IOException {
        ListEntry e = parser.parse(Samples.read("un-consolidated-sample.xml")).get(1);

        assertThat(e.dateOfBirth()).isEmpty();
        assertThat(e.birthYear()).contains(1980);
        assertThat(e.aliases()).isEmpty();
        assertThat(e.weakAliases()).isEmpty();
        assertThat(e.nationalities()).isEmpty();
    }

    @Test
    void entity_usesEntityAliases() throws IOException {
        ListEntry e = parser.parse(Samples.read("un-consolidated-sample.xml")).get(2);

        assertThat(e.primaryName()).isEqualTo("TEST CHARITABLE FOUNDATION");
        assertThat(e.aliases()).containsExactly("Al-Test Foundation");
    }
}
