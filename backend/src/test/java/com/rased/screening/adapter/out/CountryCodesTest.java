package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CountryCodesTest {

    @Test
    void englishNamesAndListSpellings_becomeIsoCodes() {
        assertThat(CountryCodes.toIsoCode("Tunisia")).contains("TN");
        assertThat(CountryCodes.toIsoCode("  TUNISIA ")).contains("TN");
        assertThat(CountryCodes.toIsoCode("Syrian Arab Republic")).contains("SY");
        assertThat(CountryCodes.toIsoCode("Iran (Islamic Republic of)")).contains("IR");
        assertThat(CountryCodes.toIsoCode("Russian Federation")).contains("RU");
        assertThat(CountryCodes.toIsoCode("tn")).contains("TN");
    }

    @Test
    void unknownOrBlank_isEmpty_soItIsIgnored() {
        assertThat(CountryCodes.toIsoCode("Testland")).isEmpty();
        assertThat(CountryCodes.toIsoCode("")).isEmpty();
        assertThat(CountryCodes.toIsoCode(null)).isEmpty();
        assertThat(CountryCodes.toIsoCode("XX")).isEmpty();
    }
}
