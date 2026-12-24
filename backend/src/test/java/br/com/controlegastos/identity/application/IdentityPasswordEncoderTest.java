package br.com.controlegastos.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class IdentityPasswordEncoderTest {

    private static final String PASSWORD = "frase segura de teste";
    private final PasswordEncoder encoder = new IdentityPasswordEncoder();
    private final BCryptPasswordEncoder legacyBcrypt = new BCryptPasswordEncoder(12);

    @Test
    @DisplayName("codifica senha nova em Argon2id com os parâmetros do ADR-0005")
    void encodesWithArgon2idAdrParameters() {
        String encoded = encoder.encode(PASSWORD);

        assertThat(encoded).startsWith("$argon2id$");
        assertThat(encoded).contains("v=19");
        assertThat(encoded).contains("m=19456");
        assertThat(encoded).contains("t=2");
        assertThat(encoded).contains("p=1");
        assertThat(encoded).doesNotContain(PASSWORD);
        assertThat(encoder.matches(PASSWORD, encoded)).isTrue();
    }

    @Test
    @DisplayName("aceita hash Argon2id gerado pelo próprio encoder")
    void matchesCurrentArgon2idHash() {
        String encoded = encoder.encode(PASSWORD);

        assertThat(encoder.matches(PASSWORD, encoded)).isTrue();
        assertThat(encoder.matches("outra frase segura", encoded)).isFalse();
    }

    @Test
    @DisplayName("aceita hashes BCrypt legados sem prefixo nos formatos $2a$, $2b$ e $2y$")
    void matchesLegacyBcryptHashesWithoutPrefix() {
        String bcrypt2a = legacyBcrypt.encode(PASSWORD);
        assertThat(bcrypt2a).startsWith("$2a$");

        assertThat(encoder.matches(PASSWORD, bcrypt2a)).isTrue();
        assertThat(encoder.matches(PASSWORD, withPrefix(bcrypt2a, "$2b$"))).isTrue();
        assertThat(encoder.matches(PASSWORD, withPrefix(bcrypt2a, "$2y$"))).isTrue();
        assertThat(encoder.matches("senha errada 123", bcrypt2a)).isFalse();
    }

    @Test
    @DisplayName("pede upgrade para hash BCrypt legado e recusa para Argon2id atual")
    void upgradeEncodingForLegacyAndCurrentHashes() {
        String bcrypt = legacyBcrypt.encode(PASSWORD);
        String argon2 = encoder.encode(PASSWORD);

        assertThat(encoder.upgradeEncoding(bcrypt)).isTrue();
        assertThat(encoder.upgradeEncoding(withPrefix(bcrypt, "$2b$"))).isTrue();
        assertThat(encoder.upgradeEncoding(withPrefix(bcrypt, "$2y$"))).isTrue();
        assertThat(encoder.upgradeEncoding(argon2)).isFalse();
    }

    @Test
    @DisplayName("pede upgrade quando o Argon2id está fora dos parâmetros atuais")
    void upgradeEncodingForOutdatedArgon2idParameters() {
        String outdated = new Argon2PasswordEncoder(16, 32, 1, 16384, 2).encode(PASSWORD);

        assertThat(encoder.matches(PASSWORD, outdated)).isTrue();
        assertThat(encoder.upgradeEncoding(outdated)).isTrue();
    }

    @Test
    @DisplayName("hash Argon2id v=18 não corresponde aos parâmetros atuais")
    void argon2Version18DoesNotMatchCurrentParameters() {
        String current = encoder.encode(PASSWORD);
        String version18 = current.replace("$v=19$", "$v=18$");

        assertThat(version18).contains("$v=18$");
        assertThat(encoder.matches(PASSWORD, version18)).isFalse();
        assertThat(encoder.upgradeEncoding(version18)).isFalse();
    }

    @Test
    @DisplayName("matches com senha ou hash nulos devolve falso")
    void matchesRejectsNullInputs() {
        String encoded = encoder.encode(PASSWORD);

        assertThat(encoder.matches(null, encoded)).isFalse();
        assertThat(encoder.matches(PASSWORD, null)).isFalse();
        assertThat(encoder.matches(null, null)).isFalse();
    }

    @Test
    @DisplayName("matches com hash vazio ou malformado devolve falso")
    void matchesRejectsMalformedHashes() {
        assertThat(encoder.matches(PASSWORD, "")).isFalse();
        assertThat(encoder.matches(PASSWORD, "nao-e-um-hash")).isFalse();
        assertThat(encoder.matches(PASSWORD, "$2a$not-a-valid-bcrypt")).isFalse();
        assertThat(encoder.matches(PASSWORD, "$argon2id$malformed")).isFalse();
        assertThat(encoder.matches(PASSWORD, "{bcrypt}" + legacyBcrypt.encode(PASSWORD))).isFalse();
    }

    @Test
    @DisplayName("upgradeEncoding com hash nulo, vazio ou malformado devolve falso")
    void upgradeEncodingRejectsInvalidHashes() {
        assertThat(encoder.upgradeEncoding(null)).isFalse();
        assertThat(encoder.upgradeEncoding("")).isFalse();
        assertThat(encoder.upgradeEncoding("nao-e-um-hash")).isFalse();
        assertThat(encoder.upgradeEncoding("$2a$not-a-valid-bcrypt")).isFalse();
        assertThat(encoder.upgradeEncoding("$argon2id$malformed")).isFalse();
    }

    private static String withPrefix(String bcryptHash, String prefix) {
        return prefix + bcryptHash.substring(4);
    }
}
