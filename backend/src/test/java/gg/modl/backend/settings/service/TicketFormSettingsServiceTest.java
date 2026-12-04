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
import org.jspecify.annotations.Nullable;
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

    @Test
    void anEmptyFieldLabelIsRefused() {
        assertRefused(formWith(field("text", ""), section("General")), TicketFormRules.LABEL_REQUIRED_CODE);
    }

    @Test
    void aBlankFieldLabelIsRefused() {
        assertRefused(formWith(field("text", "   "), section("General")), TicketFormRules.LABEL_REQUIRED_CODE);
    }

    @Test
    void aMissingFieldLabelIsRefused() {
        assertRefused(formWith(field("text", null), section("General")), TicketFormRules.LABEL_REQUIRED_CODE);
    }

    @Test
    void anEmptySectionTitleIsRefused() {
        assertRefused(formWith(field("text", "Field"), section("")), TicketFormRules.TITLE_REQUIRED_CODE);
    }

    @Test
    void aBlankSectionTitleIsRefused() {
        assertRefused(formWith(field("text", "Field"), section(" \t ")), TicketFormRules.TITLE_REQUIRED_CODE);
    }

    @Test
    void aFormLargerThanTheCapIsRefused() {
        List<TicketFormSettings.FormField> fields = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            TicketFormSettings.FormField field = field("dropdown", index + "l".repeat(997));
            field.setDescription("d".repeat(2000));
            List<String> options = new ArrayList<>();
            for (int option = 0; option < 10; option++) {
                options.add(option + "o".repeat(250));
            }
            field.setOptions(options);
            fields.add(field);
        }
        TicketFormSettings settings = TicketFormSettings.builder()
            .support(TicketFormSettings.TicketForm.builder().fields(fields).build())
            .build();

        assertThat(SettingsCodec.encodedBytes(settings.getSupport())).isGreaterThan(TicketFormRules.MAX_FORM_BYTES);
        assertRefused(settings, TicketFormRules.TOO_LARGE_CODE);
    }

    @Test
    void fiveFormsJustUnderTheCapAreAccepted() {
        acceptWrites();
        TicketFormSettings.TicketForm form = TicketFormSettings.TicketForm.builder()
            .fields(new ArrayList<>(List.of(field("textarea", "Field"))))
            .build();
        form.getFields().getFirst().setDescription("d".repeat(TicketFormRules.MAX_FORM_BYTES - 1024));
        TicketFormSettings settings = TicketFormSettings.builder()
            .bug(form).support(form).application(form).player(form).chat(form)
            .build();

        VersionedSettings<TicketFormSettings> saved = service.patchTicketFormSettings(mock(Server.class), 1, settings);

        assertThat(saved.version()).isEqualTo(2);
    }

    private void acceptWrites() {
        when(documents.updateExpecting(anyString(), anyLong(), any())).thenAnswer(invocation -> {
            UnaryOperator<Map<String, Object>> change = invocation.getArgument(2);
            return new SettingsDocumentService.RawSettingsState(change.apply(Map.of()), 2, null, true);
        });
    }

    private void assertRefused(TicketFormSettings settings) {
        assertRefused(settings, TicketFormRules.INVALID_OPTION_CODE);
    }

    private void assertRefused(TicketFormSettings settings, String code) {
        assertThatThrownBy(() -> service.patchTicketFormSettings(mock(Server.class), 1, settings))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(code);
        verifyNoInteractions(documents);
    }

    private static TicketFormSettings formWith(TicketFormSettings.FormField field, TicketFormSettings.FormSection section) {
        return TicketFormSettings.builder()
            .support(TicketFormSettings.TicketForm.builder()
                .fields(new ArrayList<>(List.of(field)))
                .sections(new ArrayList<>(List.of(section)))
                .build())
            .build();
    }

    private static TicketFormSettings.FormField field(String type, @Nullable String label) {
        return TicketFormSettings.FormField.builder().id("field").type(type).label(label).build();
    }

    private static TicketFormSettings.FormSection section(String title) {
        return TicketFormSettings.FormSection.builder().id("section").title(title).build();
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
