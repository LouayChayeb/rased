package com.rased.screening.accuracy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** AC-US-12.1: the labelled set exists, is big enough, balanced, and reproducible. */
class LabelledSetTest {

    @Test
    void committedFile_equalsFreshGeneration() throws IOException {
        String fresh = LabelledSetGenerator.toCsv(new LabelledSetGenerator().generate());
        if (Boolean.getBoolean("regenerate")) {
            Files.createDirectories(LabelledSetGenerator.FILE.getParent());
            Files.writeString(LabelledSetGenerator.FILE, fresh, StandardCharsets.UTF_8);
        }

        assertThat(Files.readString(LabelledSetGenerator.FILE, StandardCharsets.UTF_8))
                .as("labelled-pairs.csv is out of date: run ./mvnw test -Dtest=LabelledSetTest -Dregenerate=true")
                .isEqualTo(fresh);
    }

    @Test
    void hasAtLeast1000Pairs_withMatchesAndNonMatches() throws IOException {
        var pairs = LabelledSet.load();
        var byLabel = pairs.stream().collect(Collectors.partitioningBy(LabelledSet.Row::match, Collectors.counting()));

        assertThat(pairs).hasSizeGreaterThanOrEqualTo(1000);
        assertThat(byLabel.get(true)).isGreaterThanOrEqualTo(500);
        assertThat(byLabel.get(false)).isGreaterThanOrEqualTo(500);
        assertThat(pairs)
                .extracting(LabelledSet.Row::kind)
                .contains("arabic_vs_latin", "swapped_order", "typo", "same_family_name", "different_person");
    }
}
