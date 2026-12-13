package com.xjicloud.admin;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigBackupCryptoTest {
    private final ConfigBackupCrypto crypto = new ConfigBackupCrypto();

    @Test
    void encryptsAndAuthenticatesTheContentsAndHeader() {
        byte[] plain = "{\"credential\":\"sensitive-example\"}".getBytes(StandardCharsets.UTF_8);
        char[] password = "test-password-123".toCharArray();
        byte[] encrypted = crypto.encrypt(plain, password);
        assertThat(new String(encrypted, StandardCharsets.ISO_8859_1)).doesNotContain("sensitive-example");
        assertThat(crypto.decrypt(encrypted, password)).isEqualTo(plain);
        assertThat(crypto.encrypt(plain, password)).isNotEqualTo(encrypted);
        assertThatThrownBy(() -> crypto.decrypt(encrypted, "wrong-password-123".toCharArray()))
                .isInstanceOf(IllegalArgumentException.class);
        encrypted[encrypted.length - 1] ^= 1;
        assertThatThrownBy(() -> crypto.decrypt(encrypted, password)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsWeakPasswordsAndUnsupportedHeaders() {
        assertThatThrownBy(() -> crypto.encrypt(new byte[0], "short".toCharArray()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.decrypt(new byte[64], "test-password-123".toCharArray()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
