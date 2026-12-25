package br.com.controlegastos.identity.web;

import br.com.controlegastos.identity.application.OptionalModulePreferenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/preferences")
class OptionalModulePreferenceController {

    private final OptionalModulePreferenceService preferences;

    OptionalModulePreferenceController(OptionalModulePreferenceService preferences) {
        this.preferences = preferences;
    }

    @GetMapping
    PreferencesResponse read() {
        return PreferencesResponse.from(preferences.current());
    }

    @PutMapping
    PreferencesResponse save(@Valid @RequestBody PreferencesRequest request) {
        return PreferencesResponse.from(preferences.save(request.carteira(), request.business(), request.agents()));
    }

    record PreferencesRequest(
            @NotNull Boolean carteira,
            @NotNull Boolean business,
            @NotNull Boolean agents
    ) {
    }

    record PreferencesResponse(boolean carteira, boolean business, boolean agents) {
        static PreferencesResponse from(OptionalModulePreferenceService.PreferenceView view) {
            return new PreferencesResponse(view.carteira(), view.business(), view.agents());
        }
    }
}
