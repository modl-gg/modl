package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.TicketFormSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class TicketFormSettingsServiceTest {
    private final SettingsDocumentService documents = mock(SettingsDocumentService.class);
    private final TicketFormSettingsService service = new TicketFormSettingsService(documents);

    @Test
    void anEmptyOptionIsRefusedBeforeAnythingIsSaved() {
        assertRefused(settingsWith("dropdown", "Yes", ""));
    }

    @Test
    void aBlankOptionIsRefused() {
        assertRefused(settingsWith("multiple_choice", "Yes", "   "));
    }

    @Test
    void anUntrimmedOptionIsRefused() {
        assertRefused(settingsWith("dropdown", " Yes"));
    }

    @Test
    void aDuplicateOptionIsRefused() {
        assertRefused(settingsWith("multiple_choice", "Yes", "Yes"));
    }

    @Test
    void aCommaInACheckboxesOptionIsRefused() {
        assertRefused(settingsWith("checkboxes", "Red, green"));
    }

    @Test
    void aCommaInADropdownOptionIsAccepted() {
        when(documents.updateExpecting(anyString(), anyLong(), any())).thenAnswer(invocation -> {
            UnaryOperator<Map<String, Object>> change = invocation.getArgument(2);
            return new SettingsDocumentService.RawSettingsState(change.apply(Map.of()), 2, null, true);
        });

        VersionedSettings<TicketFormSettings> saved =
            service.patchTicketFormSettings(mock(Server.class), 1, settingsWith("dropdown", "Red, green", "Blue"));

        assertThat(saved.data().getBug().getFields().getFirst().getOptions()).containsExactly("Red, green", "Blue");
    }

    @Test
    void optionsOfFieldsWithoutChoicesAreNotChecked() {
        when(documents.updateExpecting(anyString(), anyLong(), any())).thenAnswer(invocation -> {
            UnaryOperator<Map<String, Object>> change = invocation.getArgument(2);
            return new SettingsDocumentService.RawSettingsState(change.apply(Map.of()), 2, null, true);
        });

        VersionedSettings<TicketFormSettings> saved =
            service.patchTicketFormSettings(mock(Server.class), 1, settingsWith("text"));

        assertThat(saved.version()).isEqualTo(2);
    }

    private void assertRefused(TicketFormSettings settings) {
        assertThatThrownBy(() -> service.patchTicketFormSettings(mock(Server.class), 1, settings))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(TicketFormSettingsService.INVALID_OPTION_CODE);
        verifyNoInteractions(documents);
    }

    private static TicketFormSettings settingsWith(String type, String... options) {
        TicketFormSettings.FormField field = TicketFormSettings.FormField.builder()
            .id("field")
            .type(type)
            .label("Field")
            .options(new ArrayList<>(List.of(options)))
            .build();
        return TicketFormSettings.builder()
            .bug(TicketFormSettings.TicketForm.builder().fields(new ArrayList<>(List.of(field))).build())
            .build();
    }
}
