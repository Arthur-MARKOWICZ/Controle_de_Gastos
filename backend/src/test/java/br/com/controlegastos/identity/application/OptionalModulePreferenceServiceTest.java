package br.com.controlegastos.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.domain.OptionalModulePreference;
import br.com.controlegastos.identity.infrastructure.OptionalModulePreferenceRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OptionalModulePreferenceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final OptionalModulePreferenceRepository preferences = mock(OptionalModulePreferenceRepository.class);
    private final AuthenticationService authentication = mock(AuthenticationService.class);
    private final UUID userId = UUID.randomUUID();
    private final OptionalModulePreferenceService service =
            new OptionalModulePreferenceService(preferences, authentication, CLOCK);

    OptionalModulePreferenceServiceTest() {
        when(authentication.currentUserId()).thenReturn(userId);
    }

    @Test
    void missingPreferenceReadsAsHiddenWithoutCreatingARow() {
        when(preferences.findById(userId)).thenReturn(Optional.empty());

        OptionalModulePreferenceService.PreferenceView view = service.current();

        assertThat(view.carteira()).isFalse();
        assertThat(view.business()).isFalse();
        assertThat(view.agents()).isFalse();
        verify(preferences, never()).upsert(any(), anyBoolean(), anyBoolean(), anyBoolean(), any());
    }

    @Test
    void firstSaveCreatesAndSecondReplaces() {
        assertThat(service.save(true, false, false).carteira()).isTrue();

        OptionalModulePreferenceService.PreferenceView view = service.save(false, true, true);

        assertThat(view.carteira()).isFalse();
        assertThat(view.business()).isTrue();
        assertThat(view.agents()).isTrue();
        verify(preferences).upsert(userId, true, false, false, NOW);
        verify(preferences).upsert(userId, false, true, true, NOW);
    }

    @Test
    void readsStoredFlags() {
        OptionalModulePreference existing = OptionalModulePreference.defaults(userId, NOW);
        existing.replace(true, true, false, NOW);
        when(preferences.findById(userId)).thenReturn(Optional.of(existing));

        OptionalModulePreferenceService.PreferenceView view = service.current();

        assertThat(view.carteira()).isTrue();
        assertThat(view.business()).isTrue();
        assertThat(view.agents()).isFalse();
    }

    @Test
    void saveUsesAuthenticatedUserOnly() {
        service.save(false, false, true);

        verify(preferences).upsert(userId, false, false, true, NOW);
        verify(authentication).currentUserId();
    }

    @Test
    void hidingDoesNotRequireExistingModules() {
        OptionalModulePreferenceService.PreferenceView view = service.save(false, false, false);

        assertThat(view).isEqualTo(OptionalModulePreferenceService.PreferenceView.hidden());
        verify(preferences).upsert(userId, false, false, false, NOW);
    }

    @Test
    void currentDoesNotWriteWhenRowExists() {
        OptionalModulePreference existing = OptionalModulePreference.defaults(userId, NOW);
        when(preferences.findById(userId)).thenReturn(Optional.of(existing));

        service.current();

        verify(preferences, never()).upsert(any(), anyBoolean(), anyBoolean(), anyBoolean(), any());
    }

    @Test
    void savePersistsThroughRepository() {
        service.save(true, true, true);

        verify(preferences).upsert(userId, true, true, true, NOW);
    }
}
