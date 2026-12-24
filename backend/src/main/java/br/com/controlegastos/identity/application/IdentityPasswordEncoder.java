package br.com.controlegastos.identity.application;

import java.util.regex.Pattern;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Codifica senhas novas em Argon2id (ADR-0005) e verifica hashes BCrypt
 * legados sem prefixo ({@code $2a$}, {@code $2b$}, {@code $2y$}).
 */
public final class IdentityPasswordEncoder implements PasswordEncoder {

    static final int SALT_LENGTH = 16;
    static final int HASH_LENGTH = 32;
    static final int PARALLELISM = 1;
    static final int MEMORY_KIB = 19_456;
    static final int ITERATIONS = 2;

    private static final Pattern LEGACY_BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");
    private static final Pattern ARGON2ID = Pattern.compile("^\\$argon2id\\$v=\\d+\\$m=\\d+,t=\\d+,p=\\d+\\$.+");

    private final Argon2PasswordEncoder argon2 = new Argon2PasswordEncoder(
            SALT_LENGTH, HASH_LENGTH, PARALLELISM, MEMORY_KIB, ITERATIONS);
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);

    @Override
    public String encode(CharSequence rawPassword) {
        return argon2.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        try {
            if (LEGACY_BCRYPT.matcher(encodedPassword).matches()) {
                return bcrypt.matches(rawPassword, encodedPassword);
            }
            if (ARGON2ID.matcher(encodedPassword).matches()) {
                return argon2.matches(rawPassword, encodedPassword);
            }
            return false;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        if (encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        if (LEGACY_BCRYPT.matcher(encodedPassword).matches()) {
            return true;
        }
        if (!ARGON2ID.matcher(encodedPassword).matches()) {
            return false;
        }
        try {
            return argon2.upgradeEncoding(encodedPassword);
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
