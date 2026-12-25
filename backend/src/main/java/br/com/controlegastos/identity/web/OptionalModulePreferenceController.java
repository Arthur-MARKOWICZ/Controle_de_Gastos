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
    OptionalModulePreferencesResponse readOptionalModulePreferences() {
        return OptionalModulePreferencesResponse.from(preferences.current());
    }

    @PutMapping
    OptionalModulePreferencesResponse saveOptionalModulePreferences(
            @Valid @RequestBody OptionalModulePreferencesRequest request
    ) {
        return OptionalModulePreferencesResponse.from(
                preferences.save(request.carteira(), request.business(), request.agents()));
    }

    record OptionalModulePreferencesRequest(
            @NotNull Boolean carteira,
            @NotNull Boolean business,
            @NotNull Boolean agents
    ) {
    }

    record OptionalModulePreferencesResponse(boolean carteira, boolean business, boolean agents) {
        static OptionalModulePreferencesResponse from(OptionalModulePreferenceService.PreferenceView view) {
            return new OptionalModulePreferencesResponse(view.carteira(), view.business(), view.agents());
        }
    }
}
