package br.com.controlegastos.business.application;

import br.com.controlegastos.business.domain.BudgetMode;
import br.com.controlegastos.business.domain.BusinessProfile;
import br.com.controlegastos.business.domain.BusinessType;
import br.com.controlegastos.business.infrastructure.BusinessProfileRepository;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.application.PremiumRequiredException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Perfil de negócio do titular autenticado e as perguntas que as verbas fazem sobre ele (ADR-0049). */
@Service
@NamedInterface("profile")
public class BusinessProfileService {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private final BusinessProfileRepository profiles;
    private final BusinessEnvelopes envelopes;
    private final AuthenticationService authentication;
    private final PremiumAccess premium;
    private final Clock clock;

    BusinessProfileService(BusinessProfileRepository profiles, BusinessEnvelopes envelopes,
                           AuthenticationService authentication, PremiumAccess premium, Clock clock) {
        this.profiles = profiles;
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.premium = premium;
        this.clock = clock;
    }

    /** O orçamento do negócio deste dono fica fora do pessoal. */
    @Transactional(readOnly = true)
    public boolean separatesBusiness(UUID ownerId) {
        return profiles.findById(ownerId).map(p -> p.budgetMode() == BudgetMode.SEPARATE).orElse(false);
    }

    /** Para marcar uma verba como do negócio: premium e perfil ativo. */
    @Transactional(readOnly = true)
    public void requireBusinessEnvelopeAllowed() {
        UUID ownerId = requirePremium();
        if (profiles.findById(ownerId).filter(BusinessProfile::active).isEmpty()) {
            throw new BusinessConflictException("BUSINESS_PROFILE_REQUIRED", "Ative o perfil de negócio antes");
        }
    }

    @Transactional(readOnly = true)
    public BusinessProfile current() {
        return active(requirePremium());
    }

    /** {@code budgetMode} nulo mantém o atual (SEPARATE em perfil novo). */
    @Transactional
    public BusinessProfile save(BusinessType type, LocalDate openingDate, BudgetMode budgetMode) {
        UUID ownerId = requirePremium();
        BusinessProfile profile = profiles.findById(ownerId)
                .orElseGet(() -> new BusinessProfile(ownerId, clock.instant()));
        BudgetMode mode = budgetMode == null ? profile.budgetMode() : budgetMode;
        if (mode == BudgetMode.COMBINED && profile.budgetMode() != BudgetMode.COMBINED
                && !envelopes.fitsCombined(ownerId)) {
            throw new BusinessConflictException("COMBINED_EXCEEDS_INCOME",
                    "As verbas somadas passam da renda do mês");
        }
        profile.configure(type, openingDate, mode, LocalDate.now(clock.withZone(BUSINESS_ZONE)), clock.instant());
        return profiles.save(profile);
    }

    @Transactional
    public void deactivate() {
        BusinessProfile profile = active(requirePremium());
        if (envelopes.hasActive(profile.ownerId())) {
            throw new BusinessConflictException("BUSINESS_ENVELOPES_ACTIVE",
                    "Antes de desativar, arquive as verbas do negócio ou mude o contexto delas para Pessoal");
        }
        profile.deactivate(clock.instant());
    }

    /** Titular autenticado com premium; é a porta de todos os endpoints de negócio. */
    UUID requirePremium() {
        UUID userId = authentication.currentUserId();
        if (!premium.isAllowed(userId)) throw new PremiumRequiredException();
        return userId;
    }

    BusinessProfile active(UUID ownerId) {
        return profiles.findById(ownerId).filter(BusinessProfile::active)
                .orElseThrow(() -> new BusinessNotFoundException("BUSINESS_PROFILE_NOT_FOUND",
                        "Não há perfil de negócio ativo"));
    }
}
