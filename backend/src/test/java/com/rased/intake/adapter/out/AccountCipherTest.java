package com.rased.intake.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class AccountCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private final AccountCipher cipher = new AccountCipher(KEY);

    @Test
    void roundTrip_givesTheNumberBack_andTheCiphertextHidesIt() {
        byte[] sealed = cipher.encrypt("TN5910005355001234567812", "p1:debtor_");

        assertThat(new String(sealed, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("1234567812");
        assertThat(cipher.decrypt(sealed, "p1:debtor_")).isEqualTo("TN5910005355001234567812");
    }

    @Test
    void sameNumberTwice_givesDifferentCiphertexts() {
        assertThat(cipher.encrypt("TN59", "c")).isNotEqualTo(cipher.encrypt("TN59", "c"));
    }

    @Test
    void ciphertextMovedToAnotherPayment_isRefused() {
        byte[] sealed = cipher.encrypt("TN5910005355001234567812", "p1:debtor_");

        assertThatThrownBy(() -> cipher.decrypt(sealed, "p2:debtor_")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void changedBytes_orAnotherKey_areRefused() {
        byte[] sealed = cipher.encrypt("TN5910005355001234567812", "c");
        byte[] tampered = sealed.clone();
        tampered[tampered.length - 1] ^= 1;
        var otherKey =
                new AccountCipher(Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes()));

        assertThatThrownBy(() -> cipher.decrypt(tampered, "c")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> otherKey.decrypt(sealed, "c")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingOrShortKey_stopsTheApplication() {
        assertThatThrownBy(() -> new AccountCipher(" "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("openssl rand -base64 32");
        assertThatThrownBy(() -> new AccountCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
