package gg.modl.backend.player.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import gg.modl.backend.player.settings.StaffNoteSettings;
import gg.modl.backend.player.settings.StaffNoteSettingsService;
import java.time.Clock;

final class StaffNotes {
    private StaffNotes() {
    }

    static StaffNoteRules rules(Clock clock) {
        return new StaffNoteRules(settings(StaffNoteSettings.defaults()), clock);
    }

    static StaffNoteSettingsService settings(StaffNoteSettings settings) {
        StaffNoteSettingsService service = mock(StaffNoteSettingsService.class);
        lenient().when(service.get(any())).thenReturn(settings);
        return service;
    }
}
