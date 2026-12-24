package br.com.controlegastos.identity.config;

import br.com.controlegastos.identity.application.IdentityPasswordEncoder;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.infrastructure.TotpSecretCipher;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
class AuthConfiguration {

    /** Sem plano pago ainda: a issue de monetização troca só esta implementação (ADR-0043). */
    @Bean
    PremiumAccess premiumAccess() {
        return userId -> true;
    }

    private final byte[] generatedJwtSecret = generatedSecret();
    private final byte[] generatedTotpEncryptionKey = generatedSecret();

    @Value("${app.auth.issuer}")
    private String issuer;

    @Value("${app.auth.audience}")
    private String audience;

    @Value("${app.auth.jwt-secret:}")
    private String jwtSecret;

    @Value("${app.auth.totp.encryption-key:}")
    private String totpEncryptionKey;

    @Value("${app.auth.totp.encryption-key-version:1}")
    private int totpEncryptionKeyVersion;

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    TotpSecretCipher totpSecretCipher() {
        return new TotpSecretCipher(totpEncryptionKeyBytes(), totpEncryptionKeyVersion);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new IdentityPasswordEncoder();
    }

    @Bean
    SecretKey jwtSecretKey() {
        return new SecretKeySpec(jwtSecretBytes(), "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        OctetSequenceKey jwk = new OctetSequenceKey.Builder(jwtSecretKey)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.HS256)
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(validators(clock));
        return decoder;
    }

    private OAuth2TokenValidator<Jwt> validators(Clock clock) {
        OAuth2TokenValidator<Jwt> audienceValidator = token -> token.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Audience inválida", null));
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(java.time.Duration.ZERO);
        timestampValidator.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(
                timestampValidator,
                new JwtIssuerValidator(issuer),
                audienceValidator
        );
    }

    private byte[] jwtSecretBytes() {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            return generatedJwtSecret.clone();
        }
        byte[] value = jwtSecret.getBytes(StandardCharsets.UTF_8);
        if (value.length < 32) {
            throw new IllegalStateException("AUTH_JWT_SECRET deve ter ao menos 32 bytes");
        }
        return value;
    }

    private byte[] totpEncryptionKeyBytes() {
        if (totpEncryptionKey == null || totpEncryptionKey.isBlank()) {
            return generatedTotpEncryptionKey.clone();
        }
        byte[] value = Base64.getDecoder().decode(totpEncryptionKey);
        if (value.length != 32) {
            throw new IllegalStateException("AUTH_TOTP_ENCRYPTION_KEY deve decodificar para 32 bytes");
        }
        return value;
    }

    private static byte[] generatedSecret() {
        byte[] value = new byte[32];
        new SecureRandom().nextBytes(value);
        return value;
    }
}
