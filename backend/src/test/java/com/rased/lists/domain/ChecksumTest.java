package com.rased.lists.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ChecksumTest {

    @Test
    void sha256_ofKnownInput() {
        assertThat(Checksum.of("abc".getBytes(StandardCharsets.US_ASCII)).sha256Hex())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void sameBytes_sameChecksum_differentBytes_differentChecksum() {
        assertThat(Checksum.of(new byte[] {1, 2})).isEqualTo(Checksum.of(new byte[] {1, 2}));
        assertThat(Checksum.of(new byte[] {1, 2})).isNotEqualTo(Checksum.of(new byte[] {1, 3}));
    }

    @Test
    void invalidHex_isRejected() {
        assertThatThrownBy(() -> new Checksum("xyz")).isInstanceOf(IllegalArgumentException.class);
    }
}
