package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.domain.OptionalModulePreference;
import br.com.controlegastos.identity.infrastructure.OptionalModulePreferenceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Preferências de módulos opcionais da conta autenticada; sem linha significa tudo desligado. */
@Service
public class OptionalModulePreferenceService {

    private final OptionalModulePreferenceRepository preferences;
    private final AuthenticationService authentication;
    private final Clock clock;

    public OptionalModulePreferenceService(
            OptionalModulePreferenceRepository preferences,
            AuthenticationService authentication,
            Clock clock
    ) {
        this.preferences = preferences;
        this.authentication = authentication;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PreferenceView current() {
        return preferences.findById(authentication.currentUserId())
                .map(PreferenceView::of)
                .orElse(PreferenceView.hidden());
    }

    @Transactional
    public PreferenceView save(boolean carteira, boolean business, boolean agents) {
        UUID userId = authentication.currentUserId();
        Instant now = clock.instant();
        OptionalModulePreference preference = preferences.findById(userId).orElse(null);
        if (preference == null) {
            preference = OptionalModulePreference.defaults(userId, now);
        }
        preference.replace(carteira, business, agents, now);
        return PreferenceView.of(preferences.save(preference));
    }

    public record PreferenceView(boolean carteira, boolean business, boolean agents) {
        static PreferenceView hidden() {
            return new PreferenceView(false, false, false);
        }

        static PreferenceView of(OptionalModulePreference preference) {
            return new PreferenceView(preference.carteira(), preference.business(), preference.agents());
        }
    }
}
