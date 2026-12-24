package br.com.controlegastos.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.domain.IdentityProviderLink;
import br.com.controlegastos.identity.domain.OAuthAuthorizationState;
import br.com.controlegastos.identity.domain.OAuthClientKind;
import br.com.controlegastos.identity.domain.OAuthMobileHandoff;
import br.com.controlegastos.identity.domain.OAuthProvider;
import br.com.controlegastos.identity.domain.OAuthPurpose;
import br.com.controlegastos.identity.domain.OAuthReauthProof;
import br.com.controlegastos.identity.infrastructure.IdentityProviderLinkRepository;
import br.com.controlegastos.identity.infrastructure.OAuthAuthorizationStateRepository;
import br.com.controlegastos.identity.infrastructure.OAuthMobileHandoffRepository;
import br.com.controlegastos.identity.infrastructure.OAuthReauthProofRepository;
import br.com.controlegastos.identity.infrastructure.TotpCredentialRepository;
import br.com.controlegastos.identity.infrastructure.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OAuthReauthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration STATE_LIFETIME = Duration.ofMinutes(10);
    private static final Duration HANDOFF_LIFETIME = Duration.ofSeconds(60);
    private static final Duration REAUTH_LIFETIME = Duration.ofMinutes(5);
    private static final String RAW_STATE = "raw-state";
    private static final String STATE_HASH = Sha256.hex(RAW_STATE);
    private static final String CODE = "auth-code";
    private static final String PROVIDER_USER_ID = "google-123";

    @Test
    @DisplayName("callback REAUTH web emite prova sem iniciar sessão")
    void reauthWebEmiteProva() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Fixture fx = fixture(OAuthClientKind.WEB, userId, sessionId, PROVIDER_USER_ID, userId);

        OAuthCallbackOutcome outcome = fx.service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1");

        assertThat(outcome).isInstanceOf(OAuthCallbackOutcome.Reauthenticated.class);
        assertThat(((OAuthCallbackOutcome.Reauthenticated) outcome).reauthToken()).isNotBlank();
        verify(fx.sessions, never()).start(any());
        verify(fx.proofs).save(any(OAuthReauthProof.class));
    }

    @Test
    @DisplayName("callback REAUTH mobile emite handoff de reauth sem sessão")
    void reauthMobileEmiteHandoff() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Fixture fx = fixture(OAuthClientKind.MOBILE, userId, sessionId, PROVIDER_USER_ID, userId);

        OAuthCallbackOutcome outcome = fx.service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1");

        assertThat(outcome).isInstanceOf(OAuthCallbackOutcome.ReauthHandedOffToMobile.class);
        ArgumentCaptor<OAuthMobileHandoff> captor = ArgumentCaptor.forClass(OAuthMobileHandoff.class);
        verify(fx.handoffs).save(captor.capture());
        assertThat(captor.getValue().purpose()).isEqualTo(OAuthPurpose.REAUTH);
        verify(fx.sessions, never()).start(any());
    }

    @Test
    @DisplayName("identidade de outro titular falha a reautenticação")
    void identidadeDeOutroTitular() {
        UUID userId = UUID.randomUUID();
        Fixture fx = fixture(OAuthClientKind.WEB, userId, UUID.randomUUID(), PROVIDER_USER_ID, UUID.randomUUID());

        assertThatThrownBy(() -> fx.service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1"))
                .isInstanceOf(OAuthReauthFailedException.class)
                .extracting(ex -> ((OAuthReauthFailedException) ex).client())
                .isEqualTo(OAuthClientKind.WEB);
        verify(fx.proofs, never()).save(any());
        verify(fx.attempts).recordOAuthCallbackFailure("127.0.0.1");
    }

    @Test
    @DisplayName("falha no provider durante REAUTH mobile não vira erro de vínculo")
    void falhaProviderReauthMobile() {
        UUID userId = UUID.randomUUID();
        Fixture fx = fixture(OAuthClientKind.MOBILE, userId, UUID.randomUUID(), PROVIDER_USER_ID, userId);
        OAuthProviderClient client = mock(OAuthProviderClient.class);
        when(client.provider()).thenReturn(OAuthProvider.GOOGLE);
        when(client.exchangeCode(CODE)).thenThrow(new IllegalStateException("provider fora"));
        OAuthAuthorizationState state = OAuthAuthorizationState.issueReauth(
                STATE_HASH, OAuthProvider.GOOGLE, userId, UUID.randomUUID(), OAuthClientKind.MOBILE, NOW, STATE_LIFETIME);
        when(fx.states.findLockedByStateHash(STATE_HASH)).thenReturn(Optional.of(state));
        OAuthLoginService service = new OAuthLoginService(
                List.of(client), fx.states, fx.handoffs, fx.proofs, mock(IdentityProviderLinkRepository.class),
                mock(UserAccountRepository.class), mock(TotpCredentialRepository.class), mock(MfaLoginService.class),
                fx.sessions, fx.attempts, CLOCK, STATE_LIFETIME, HANDOFF_LIFETIME, REAUTH_LIFETIME);

        assertThatThrownBy(() -> service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1"))
                .isInstanceOf(OAuthReauthFailedException.class)
                .extracting(ex -> ((OAuthReauthFailedException) ex).client())
                .isEqualTo(OAuthClientKind.MOBILE);
        verify(fx.attempts).recordOAuthCallbackFailure("127.0.0.1");
    }

    @Test
    @DisplayName("state inválido falha a reautenticação")
    void stateInvalido() {
        Fixture fx = fixture(OAuthClientKind.WEB, UUID.randomUUID(), UUID.randomUUID(), PROVIDER_USER_ID, UUID.randomUUID());
        when(fx.states.findLockedByStateHash(STATE_HASH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> fx.service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1"))
                .isInstanceOf(OAuthLoginFailedException.class);
    }

    @Test
    @DisplayName("handoff de login não é aceito no resgate de reauth")
    void handoffDeLoginNoReauth() {
        OAuthMobileHandoffRepository handoffs = mock(OAuthMobileHandoffRepository.class);
        AuthAttemptService attempts = mock(AuthAttemptService.class);
        OAuthMobileHandoff login = OAuthMobileHandoff.issue(UUID.randomUUID(), Sha256.hex("raw-code"), NOW, HANDOFF_LIFETIME);
        when(handoffs.findLockedByCodeHash(Sha256.hex("raw-code"))).thenReturn(Optional.of(login));
        OAuthLoginService service = service(handoffs, mock(OAuthReauthProofRepository.class), attempts);

        assertThatThrownBy(() -> service.redeemMobileReauthHandoff("raw-code", login.userId(), UUID.randomUUID(), "127.0.0.1"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("handoff de reauth de outra sessão falha")
    void handoffOutraSessao() {
        UUID userId = UUID.randomUUID();
        OAuthMobileHandoffRepository handoffs = mock(OAuthMobileHandoffRepository.class);
        AuthAttemptService attempts = mock(AuthAttemptService.class);
        OAuthMobileHandoff reauth = OAuthMobileHandoff.issueReauth(
                userId, UUID.randomUUID(), Sha256.hex("raw-code"), NOW, HANDOFF_LIFETIME);
        when(handoffs.findLockedByCodeHash(Sha256.hex("raw-code"))).thenReturn(Optional.of(reauth));
        OAuthLoginService service = service(handoffs, mock(OAuthReauthProofRepository.class), attempts);

        assertThatThrownBy(() -> service.redeemMobileReauthHandoff("raw-code", userId, UUID.randomUUID(), "127.0.0.1"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("handoff de reauth válido devolve prova e não inicia sessão")
    void handoffReauthValido() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        OAuthMobileHandoffRepository handoffs = mock(OAuthMobileHandoffRepository.class);
        OAuthReauthProofRepository proofs = mock(OAuthReauthProofRepository.class);
        AuthAttemptService attempts = mock(AuthAttemptService.class);
        SessionService sessions = mock(SessionService.class);
        OAuthMobileHandoff reauth = OAuthMobileHandoff.issueReauth(
                userId, sessionId, Sha256.hex("raw-code"), NOW, HANDOFF_LIFETIME);
        when(handoffs.findLockedByCodeHash(Sha256.hex("raw-code"))).thenReturn(Optional.of(reauth));
        OAuthLoginService service = new OAuthLoginService(
                List.of(), mock(OAuthAuthorizationStateRepository.class), handoffs, proofs,
                mock(IdentityProviderLinkRepository.class), mock(UserAccountRepository.class),
                mock(TotpCredentialRepository.class), mock(MfaLoginService.class), sessions, attempts, CLOCK,
                STATE_LIFETIME, HANDOFF_LIFETIME, REAUTH_LIFETIME);

        OAuthLoginService.IssuedReauthProof issued =
                service.redeemMobileReauthHandoff("raw-code", userId, sessionId, "127.0.0.1");

        assertThat(issued.reauthToken()).isNotBlank();
        verify(sessions, never()).start(any());
        verify(proofs).save(any(OAuthReauthProof.class));
    }

    @Test
    @DisplayName("rate limit bloqueia o callback de reauth")
    void rateLimit() {
        AuthAttemptService attempts = mock(AuthAttemptService.class);
        org.mockito.Mockito.doThrow(new TooManyAttemptsException()).when(attempts).assertOAuthCallbackAllowed("127.0.0.1");
        OAuthLoginService service = new OAuthLoginService(
                List.of(), mock(OAuthAuthorizationStateRepository.class), mock(OAuthMobileHandoffRepository.class),
                mock(OAuthReauthProofRepository.class), mock(IdentityProviderLinkRepository.class),
                mock(UserAccountRepository.class), mock(TotpCredentialRepository.class), mock(MfaLoginService.class),
                mock(SessionService.class), attempts, CLOCK, STATE_LIFETIME, HANDOFF_LIFETIME, REAUTH_LIFETIME);

        assertThatThrownBy(() -> service.completeCallback(OAuthProvider.GOOGLE, CODE, RAW_STATE, "127.0.0.1"))
                .isInstanceOf(TooManyAttemptsException.class);
    }

    private Fixture fixture(
            OAuthClientKind clientKind, UUID userId, UUID sessionId, String providerUserId, UUID linkedUserId) {
        OAuthProviderClient client = mock(OAuthProviderClient.class);
        when(client.provider()).thenReturn(OAuthProvider.GOOGLE);
        when(client.exchangeCode(CODE)).thenReturn("access-token");
        when(client.fetchProfile("access-token"))
                .thenReturn(new OAuthProviderClient.ProviderProfile(providerUserId, "pessoa@example.com", true));
        OAuthAuthorizationStateRepository states = mock(OAuthAuthorizationStateRepository.class);
        OAuthAuthorizationState state = OAuthAuthorizationState.issueReauth(
                STATE_HASH, OAuthProvider.GOOGLE, userId, sessionId, clientKind, NOW, STATE_LIFETIME);
        when(states.findLockedByStateHash(STATE_HASH)).thenReturn(Optional.of(state));
        IdentityProviderLinkRepository links = mock(IdentityProviderLinkRepository.class);
        when(links.findByProviderAndProviderUserId(OAuthProvider.GOOGLE, providerUserId))
                .thenReturn(Optional.of(IdentityProviderLink.link(
                        linkedUserId, OAuthProvider.GOOGLE, providerUserId, "pessoa@example.com", NOW)));
        OAuthMobileHandoffRepository handoffs = mock(OAuthMobileHandoffRepository.class);
        OAuthReauthProofRepository proofs = mock(OAuthReauthProofRepository.class);
        SessionService sessions = mock(SessionService.class);
        AuthAttemptService attempts = mock(AuthAttemptService.class);
        OAuthLoginService service = new OAuthLoginService(
                List.of(client), states, handoffs, proofs, links, mock(UserAccountRepository.class),
                mock(TotpCredentialRepository.class), mock(MfaLoginService.class), sessions, attempts, CLOCK,
                STATE_LIFETIME, HANDOFF_LIFETIME, REAUTH_LIFETIME);
        return new Fixture(service, states, handoffs, proofs, sessions, attempts);
    }

    private OAuthLoginService service(
            OAuthMobileHandoffRepository handoffs, OAuthReauthProofRepository proofs, AuthAttemptService attempts) {
        return new OAuthLoginService(
                List.of(), mock(OAuthAuthorizationStateRepository.class), handoffs, proofs,
                mock(IdentityProviderLinkRepository.class), mock(UserAccountRepository.class),
                mock(TotpCredentialRepository.class), mock(MfaLoginService.class), mock(SessionService.class),
                attempts, CLOCK, STATE_LIFETIME, HANDOFF_LIFETIME, REAUTH_LIFETIME);
    }

    private record Fixture(
            OAuthLoginService service,
            OAuthAuthorizationStateRepository states,
            OAuthMobileHandoffRepository handoffs,
            OAuthReauthProofRepository proofs,
            SessionService sessions,
            AuthAttemptService attempts) {
    }
}
