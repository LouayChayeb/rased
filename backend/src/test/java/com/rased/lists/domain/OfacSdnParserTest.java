package com.rased.lists.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OfacSdnParserTest {

    private final OfacSdnParser parser = new OfacSdnParser();

    @Test
    void parsesIndividualWithAliasesMainDateOfBirthAndNationality() throws IOException {
        List<ListEntry> entries = parser.parse(Samples.read("ofac-sdn-sample.xml"));

        assertThat(entries).hasSize(3);
        ListEntry person = entries.getFirst();
        assertThat(person.sourceRef()).isEqualTo("900001");
        assertThat(person.type()).isEqualTo(EntityType.INDIVIDUAL);
        assertThat(person.primaryName()).isEqualTo("Mohamed Ben Ali TESTMAN");
        assertThat(person.aliases()).containsExactly("Muhammad bin Aly TESTMAN");
        assertThat(person.weakAliases()).as("category weak: kept, not screened").containsExactly("ABU TEST");
        assertThat(person.dateOfBirth()).contains(LocalDate.of(1964, 3, 10)); // the mainEntry one
        assertThat(person.birthYear()).contains(1964);
        assertThat(person.nationalities()).containsExactly("Testland");
    }

    @Test
    void parsesEntitiesAndVessels() throws IOException {
        List<ListEntry> entries = parser.parse(Samples.read("ofac-sdn-sample.xml"));

        assertThat(entries.get(1).type()).isEqualTo(EntityType.ENTITY);
        assertThat(entries.get(1).primaryName()).isEqualTo("ACME TEST TRADING SARL");
        assertThat(entries.get(1).dateOfBirth()).isEqualTo(Optional.empty());
        assertThat(entries.get(2).type()).isEqualTo(EntityType.VESSEL);
    }

    @Test
    void fileWithoutEntries_isRejected() {
        byte[] empty = "<sdnList><publshInformation/></sdnList>".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> parser.parse(empty)).isInstanceOf(ListParseException.class);
    }

    @Test
    void malformedXml_isRejected() {
        byte[] broken = "<sdnList><sdnEntry><uid>1</uid>".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> parser.parse(broken)).isInstanceOf(ListParseException.class);
    }

    @Test
    void externalEntities_areNotResolved() {
        // An XXE attack: the entity would read a local file into the name if DTDs were allowed.
        byte[] xxe = ("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY secret SYSTEM \"file:///etc/passwd\">]>"
                        + "<sdnList><sdnEntry><uid>1</uid><lastName>&secret;</lastName></sdnEntry></sdnList>")
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> parser.parse(xxe)).isInstanceOf(ListParseException.class);
    }
}
