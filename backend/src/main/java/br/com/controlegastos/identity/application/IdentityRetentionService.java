package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.infrastructure.AgentPairingRepository;
import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.identity.infrastructure.EmailVerificationTokenRepository;
import br.com.controlegastos.identity.infrastructure.MfaLoginChallengeRepository;
import br.com.controlegastos.identity.infrastructure.OAuthAuthorizationStateRepository;
import br.com.controlegastos.identity.infrastructure.OAuthMobileHandoffRepository;
import br.com.controlegastos.identity.infrastructure.OAuthReauthProofRepository;
import br.com.controlegastos.identity.infrastructure.PasswordResetTokenRepository;
import br.com.controlegastos.identity.infrastructure.RecoveryCodeRepository;
import br.com.controlegastos.identity.infrastructure.TotpCredentialRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityRetentionService {

    private static final Duration SESSION_FORENSIC_WINDOW = Duration.ofDays(30);
    private static final Duration MFA_ARTIFACT_RETENTION = Duration.ofHours(24);
    private final AuthAttemptRepository attempts;
    private final SessionRepository sessions;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final EmailVerificationTokenRepository emailVerificationTokens;
    private final MfaLoginChallengeRepository mfaLoginChallenges;
    private final RecoveryCodeRepository recoveryCodes;
    private final TotpCredentialRepository totpCredentials;
    private final OAuthAuthorizationStateRepository oauthAuthorizationStates;
    private final OAuthMobileHandoffRepository mobileHandoffs;
    private final OAuthReauthProofRepository reauthProofs;
    private final AgentPairingRepository agentPairings;
    private final Clock clock;

    public IdentityRetentionService(AuthAttemptRepository attempts, SessionRepository sessions,
                                    PasswordResetTokenRepository passwordResetTokens,
                                    EmailVerificationTokenRepository emailVerificationTokens,
                                    MfaLoginChallengeRepository mfaLoginChallenges,
                                    RecoveryCodeRepository recoveryCodes,
                                    TotpCredentialRepository totpCredentials,
                                    OAuthAuthorizationStateRepository oauthAuthorizationStates,
                                    OAuthMobileHandoffRepository mobileHandoffs,
                                    OAuthReauthProofRepository reauthProofs,
                                    AgentPairingRepository agentPairings,
                                    Clock clock) {
        this.attempts = attempts;
        this.sessions = sessions;
        this.passwordResetTokens = passwordResetTokens;
        this.emailVerificationTokens = emailVerificationTokens;
        this.mfaLoginChallenges = mfaLoginChallenges;
        this.recoveryCodes = recoveryCodes;
        this.totpCredentials = totpCredentials;
        this.oauthAuthorizationStates = oauthAuthorizationStates;
        this.mobileHandoffs = mobileHandoffs;
        this.reauthProofs = reauthProofs;
        this.agentPairings = agentPairings;
        this.clock = clock;
    }

    @Scheduled(cron = "0 17 3 * * *", zone = "UTC")
    @Transactional
    public void discardExpiredTechnicalData() {
        var now = clock.instant();
        attempts.deleteExpired(now);
        sessions.deleteEndedBefore(now.minus(SESSION_FORENSIC_WINDOW));
        passwordResetTokens.deleteEndedBefore(now.minus(Duration.ofHours(24)));
        emailVerificationTokens.deleteEndedBefore(now.minus(Duration.ofHours(24)));
        mfaLoginChallenges.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
        recoveryCodes.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
        totpCredentials.discardAbandonedPending(now);
        oauthAuthorizationStates.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
        mobileHandoffs.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
        reauthProofs.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
        agentPairings.deleteEndedBefore(now.minus(MFA_ARTIFACT_RETENTION));
    }
}
