package br.com.controlegastos.sharing.application;

import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.SplitMode;
import br.com.controlegastos.shared.money.Money;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Regras de compartilhamento da verba e consentimento de renda do próprio titular (ADR-0041). */
@Service
public class SharingRulesService {

    private static final Logger log = LoggerFactory.getLogger(SharingRulesService.class);

    private final EnvelopeService envelopes;

    public SharingRulesService(EnvelopeService envelopes) {
        this.envelopes = envelopes;
    }

    @Transactional(readOnly = true)
    public Rules rules(UUID envelopeId) {
        return Rules.of(envelopes.requireMemberAccess(envelopeId));
    }

    @Transactional
    public Rules update(UUID envelopeId, SplitMode mode, Money approvalThreshold) {
        Envelope updated = envelopes.changeSharingRules(envelopeId, mode, approvalThreshold);
        log.info("sharing_rules_changed envelopeId={} splitMode={}", envelopeId, mode);
        return Rules.of(updated);
    }

    @Transactional(readOnly = true)
    public EnvelopeService.IncomeConsent consent(UUID envelopeId) {
        return envelopes.ownIncomeConsent(envelopeId);
    }

    @Transactional
    public EnvelopeService.IncomeConsent updateConsent(UUID envelopeId, boolean useInSplit, boolean showAmount) {
        EnvelopeService.IncomeConsent consent = envelopes.changeOwnIncomeConsent(envelopeId, useInSplit, showAmount);
        // Sem valores de renda no log: só o fato do consentimento.
        log.info("income_consent_changed envelopeId={} use={} show={}", envelopeId, consent.useInSplit(),
                consent.showAmount());
        return consent;
    }

    public record Rules(SplitMode splitMode, Money approvalThreshold) {
        static Rules of(Envelope envelope) {
            return new Rules(envelope.splitMode(), envelope.approvalThreshold());
        }
    }
}
