package br.com.controlegastos.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.infrastructure.EmailVerificationTokenRepository;
import br.com.controlegastos.identity.domain.EmailAddress;
import br.com.controlegastos.identity.domain.IdentityProviderLink;
import br.com.controlegastos.identity.domain.OAuthProvider;
import br.com.controlegastos.identity.domain.TotpCredential;
import br.com.controlegastos.identity.domain.UserAccount;
import br.com.controlegastos.identity.domain.UserStatus;
import br.com.controlegastos.identity.infrastructure.IdentityProviderLinkRepository;
import br.com.controlegastos.identity.infrastructure.MfaLoginChallengeRepository;
import br.com.controlegastos.identity.infrastructure.OAuthAuthorizationStateRepository;
import br.com.controlegastos.identity.infrastructure.OAuthMobileHandoffRepository;
import br.com.controlegastos.identity.infrastructure.OAuthReauthProofRepository;
import br.com.controlegastos.identity.infrastructure.PasswordResetTokenRepository;
import br.com.controlegastos.identity.infrastructure.RecoveryCodeRepository;
import br.com.controlegastos.identity.infrastructure.TotpCredentialRepository;
import br.com.controlegastos.identity.infrastructure.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AccountClosureServiceTest {

    private static final Instant NOW = Instant.parse("2026-09-15T15:00:00Z");
    private static final String PASSWORD = "frase segura de teste";

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final SessionService sessions = mock(SessionService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final TotpCredentialRepository totp = mock(TotpCredentialRepository.class);
    private final RecoveryCodeRepository recoveryCodes = mock(RecoveryCodeRepository.class);
    private final MfaLoginChallengeRepository challenges = mock(MfaLoginChallengeRepository.class);
    private final PasswordResetTokenRepository resetTokens = mock(PasswordResetTokenRepository.class);
    private final EmailVerificationTokenRepository verificationTokens = mock(EmailVerificationTokenRepository.class);
    private final IdentityProviderLinkRepository links = mock(IdentityProviderLinkRepository.class);
    private final OAuthAuthorizationStateRepository states = mock(OAuthAuthorizationStateRepository.class);
    private final OAuthMobileHandoffRepository handoffs = mock(OAuthMobileHandoffRepository.class);
    private final OAuthReauthProofRepository reauthProofs = mock(OAuthReauthProofRepository.class);
    private final AccountClosureService service = new AccountClosureService(users, sessions, encoder, totp,
            recoveryCodes, challenges, resetTokens, verificationTokens, links, states, handoffs, reauthProofs, Clock.fixed(NOW, ZoneOffset.UTC));
    private UserAccount user;

    @BeforeEach
    void setUp() {
        user = UserAccount.register(EmailAddress.from("encerrar@example.com"), "hash", NOW.minusSeconds(86400));
        when(users.findById(user.id())).thenReturn(Optional.of(user));
        when(encoder.matches(PASSWORD, "hash")).thenReturn(true);
    }

    @Test
    @DisplayName("encerrar com a senha correta revoga acessos, apaga vínculos e pseudonimiza a conta")
    void encerrarComSenhaCorreta() {
        TotpCredential credential = TotpCredential.initiallyDisabled(user.id(), NOW);
        when(totp.findById(user.id())).thenReturn(Optional.of(credential));

        service.closeAccount(user.id(), PASSWORD);

        verify(sessions).revokeAllForAccountClosure(user.id());
        verify(resetTokens).invalidateActiveForUserId(user.id(), NOW);
        verify(verificationTokens).invalidateActiveForUserId(user.id(), NOW);
        verify(recoveryCodes).invalidateActiveForUserId(user.id(), NOW);
        verify(totp).delete(credential);
        verify(challenges).deleteByUserId(user.id());
        verify(links).deleteByUserId(user.id());
        verify(states).deleteByLinkingUserId(user.id());
        verify(handoffs).deleteByUserId(user.id());
        assertThat(user.status()).isEqualTo(UserStatus.DELETED);
        assertThat(user.emailNormalized()).doesNotContain("encerrar");
        assertThat(user.hasPassword()).isFalse();
        verify(users).save(user);
    }

    @Test
    @DisplayName("exporta identidade sem hash de senha e com provedores vinculados")
    void exportaIdentidade() {
        when(links.findByUserId(user.id()))
                .thenReturn(List.of(IdentityProviderLink.link(user.id(), OAuthProvider.GITHUB, "gh-1", "encerrar@example.com", NOW)));

        Map<String, Object> exported = service.exportIdentity(user.id());

        assertThat(exported).containsEntry("email", "encerrar@example.com")
                .containsEntry("hasPassword", true)
                .containsEntry("linkedProviders", List.of("GITHUB"))
                .doesNotContainKey("passwordHash");
        assertThat(exported.values()).doesNotContain("hash");
    }

    @Test
    @DisplayName("senha errada lança InvalidCredentialsException e não revoga nada")
    void senhaErradaNaoEncerra() {
        assertThatThrownBy(() -> service.closeAccount(user.id(), "errada"))
                .isInstanceOf(InvalidCredentialsException.class);
        verifyNoInteractions(sessions, links, handoffs);
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("senha errada com hash BCrypt legado não encerra a conta")
    void senhaErradaComHashBcryptLegadoNaoEncerra() {
        String bcryptHash = new BCryptPasswordEncoder(12).encode(PASSWORD);
        UserAccount legacy = UserAccount.register(EmailAddress.from("encerrar-legado@example.com"), bcryptHash, NOW);
        when(users.findById(legacy.id())).thenReturn(Optional.of(legacy));
        AccountClosureService realEncoderService = new AccountClosureService(
                users, sessions, new IdentityPasswordEncoder(), totp, recoveryCodes, challenges, resetTokens,
                verificationTokens, links, states, handoffs, reauthProofs, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> realEncoderService.closeAccount(legacy.id(), "senha totalmente errada"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(sessions, never()).revokeAllForAccountClosure(any());
        assertThat(legacy.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(legacy.passwordCredential().passwordHash()).isEqualTo(bcryptHash);
    }

    @Test
    @DisplayName("senha nula lança InvalidCredentialsException")
    void senhaNulaFalha() {
        assertThatThrownBy(() -> service.closeAccount(user.id(), null))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("conta só com login social não pode ser encerrada por senha")
    void contaSocialNaoEncerraPorSenha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));

        assertThatThrownBy(() -> service.closeAccount(social.id(), PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("conta já encerrada lança InvalidCredentialsException ao encerrar de novo")
    void contaJaEncerradaFalha() {
        user.closeAsDeleted(NOW);

        assertThatThrownBy(() -> service.closeAccount(user.id(), PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(sessions, never()).revokeAllForAccountClosure(any());
    }

    @Test
    @DisplayName("conta bloqueada não exporta identidade")
    void contaBloqueadaNaoExporta() {
        user.block(NOW);

        assertThatThrownBy(() -> service.exportIdentity(user.id()))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("conta inexistente lança InvalidCredentialsException")
    void contaInexistenteFalha() {
        UUID ghost = UUID.randomUUID();
        when(users.findById(ghost)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.exportIdentity(ghost)).isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> service.closeAccount(ghost, PASSWORD)).isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("conta social encerra com prova de reautenticação válida da sessão atual")
    void contaSocialEncerraComReauth() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        UUID sessionId = UUID.randomUUID();
        var proof = br.com.controlegastos.identity.domain.OAuthReauthProof.issue(
                social.id(), sessionId, Sha256.hex("prova-ok"), NOW, java.time.Duration.ofMinutes(5));
        when(reauthProofs.findLockedByTokenHash(Sha256.hex("prova-ok"))).thenReturn(Optional.of(proof));

        service.closeAccountWithReauth(social.id(), sessionId, "prova-ok");

        verify(sessions).revokeAllForAccountClosure(social.id());
        verify(reauthProofs).deleteByUserId(social.id());
        assertThat(social.status()).isEqualTo(UserStatus.DELETED);
    }

    @Test
    @DisplayName("prova de outro usuário não encerra a conta")
    void reauthDeOutroUsuarioFalha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social2@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        UUID sessionId = UUID.randomUUID();
        var proof = br.com.controlegastos.identity.domain.OAuthReauthProof.issue(
                UUID.randomUUID(), sessionId, Sha256.hex("prova-alheia"), NOW, java.time.Duration.ofMinutes(5));
        when(reauthProofs.findLockedByTokenHash(Sha256.hex("prova-alheia"))).thenReturn(Optional.of(proof));

        assertThatThrownBy(() -> service.closeAccountWithReauth(social.id(), sessionId, "prova-alheia"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThat(social.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("prova de outra sessão não encerra a conta")
    void reauthDeOutraSessaoFalha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social3@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        var proof = br.com.controlegastos.identity.domain.OAuthReauthProof.issue(
                social.id(), UUID.randomUUID(), Sha256.hex("prova-sessao"), NOW, java.time.Duration.ofMinutes(5));
        when(reauthProofs.findLockedByTokenHash(Sha256.hex("prova-sessao"))).thenReturn(Optional.of(proof));

        assertThatThrownBy(() -> service.closeAccountWithReauth(social.id(), UUID.randomUUID(), "prova-sessao"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("prova expirada não encerra a conta")
    void reauthExpiradoFalha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social4@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        UUID sessionId = UUID.randomUUID();
        var proof = br.com.controlegastos.identity.domain.OAuthReauthProof.issue(
                social.id(), sessionId, Sha256.hex("prova-exp"), NOW.minusSeconds(400), java.time.Duration.ofMinutes(5));
        when(reauthProofs.findLockedByTokenHash(Sha256.hex("prova-exp"))).thenReturn(Optional.of(proof));

        assertThatThrownBy(() -> service.closeAccountWithReauth(social.id(), sessionId, "prova-exp"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("prova já consumida não encerra a conta")
    void reauthReplayFalha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social5@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        UUID sessionId = UUID.randomUUID();
        var proof = br.com.controlegastos.identity.domain.OAuthReauthProof.issue(
                social.id(), sessionId, Sha256.hex("prova-usada"), NOW, java.time.Duration.ofMinutes(5));
        proof.consume(NOW);
        when(reauthProofs.findLockedByTokenHash(Sha256.hex("prova-usada"))).thenReturn(Optional.of(proof));

        assertThatThrownBy(() -> service.closeAccountWithReauth(social.id(), sessionId, "prova-usada"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("conta com senha recusa encerramento só com reauthToken")
    void contaComSenhaRecusaReauth() {
        assertThatThrownBy(() -> service.closeAccountWithReauth(user.id(), UUID.randomUUID(), "qualquer"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(sessions, never()).revokeAllForAccountClosure(any());
    }

    @Test
    @DisplayName("prova desconhecida não encerra a conta social")
    void reauthDesconhecidoFalha() {
        UserAccount social = UserAccount.registerWithProvider(EmailAddress.from("social6@example.com"), NOW);
        when(users.findById(social.id())).thenReturn(Optional.of(social));
        when(reauthProofs.findLockedByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.closeAccountWithReauth(social.id(), UUID.randomUUID(), "nao-existe"))
                .isInstanceOf(InvalidCredentialsException.class);
    }
}
