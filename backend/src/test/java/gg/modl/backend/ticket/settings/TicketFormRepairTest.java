package gg.modl.backend.ticket.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class TicketFormRepairTest {
    @Test
    void aFormThePanelAcceptsStaysAsItIs() {
        TicketForm form = form(List.of(choice("dropdown", Map.of("Red, green", "details"), "Red, green", "Blue")),
            List.of(section("details", "Details", "color", "Red, green", List.of("Blue"))));

        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(form);

        assertThat(repaired.changes()).isZero();
        assertThat(repaired.form()).isEqualTo(form);
    }

    @Test
    void checkboxOptionsLoseTheirCommasEverywhereTheyAreNamed() {
        TicketForm form = form(List.of(choice("checkboxes", Map.of("Red, green", "details"), "Red, green", "Blue")),
            List.of(section("details", "Details", "color", "Red, green", List.of("Red, green", "Blue"))));

        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(form);

        FormField field = repaired.form().getFields().getFirst();
        FormSection section = repaired.form().getSections().getFirst();
        assertThat(field.getOptions()).containsExactly("Red; green", "Blue");
        assertThat(field.getOptionSectionMapping()).isEqualTo(Map.of("Red; green", "details"));
        assertThat(section.getShowIfValue()).isEqualTo("Red; green");
        assertThat(section.getShowIfValues()).containsExactly("Red; green", "Blue");
        assertThat(repaired.changes()).isEqualTo(1);
        assertAccepted(repaired);
    }

    @Test
    void aSectionOfAnotherFieldKeepsItsValue() {
        TicketForm form = form(List.of(choice("checkboxes", Map.of(), "Red, green")),
            List.of(section("details", "Details", "other", "Red, green", List.of())));

        assertThat(TicketFormRepair.repaired(form).form().getSections().getFirst().getShowIfValue()).isEqualTo("Red, green");
    }

    @Test
    void optionsAreTrimmedAndBlankAndRepeatedOnesGo() {
        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(
            form(List.of(choice("multiple_choice", Map.of(" Yes ", "details"), " Yes ", "Yes", "  ", null, "No")), List.of()));

        FormField field = repaired.form().getFields().getFirst();
        assertThat(field.getOptions()).containsExactly("Yes", "No");
        assertThat(field.getOptionSectionMapping()).isEqualTo(Map.of("Yes", "details"));
        assertThat(repaired.changes()).isEqualTo(4);
        assertAccepted(repaired);
    }

    @Test
    void ofTwoOptionsThatBecomeEqualTheFirstKeepsItsSection() {
        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(
            form(List.of(choice("checkboxes", Map.of("a,b", "first", "a;b", "second"), "a,b", "a;b")), List.of()));

        FormField field = repaired.form().getFields().getFirst();
        assertThat(field.getOptions()).containsExactly("a;b");
        assertThat(field.getOptionSectionMapping()).isEqualTo(Map.of("a;b", "first"));
        assertAccepted(repaired);
    }

    @Test
    void missingLabelsAndTitlesComeFromWhatTheFormStillSays() {
        FormField described = FormField.builder().id("why").type("text").label(" ").description("Why?").build();
        FormField bare = FormField.builder().id("who").type("text").build();
        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(
            form(Arrays.asList(described, null, bare), Arrays.asList(section("details", "", null, null, null), null)));

        assertThat(repaired.form().getFields()).extracting(FormField::getLabel).containsExactly("Why?", "who");
        assertThat(repaired.form().getSections()).extracting(FormSection::getTitle).containsExactly("details");
        assertThat(repaired.changes()).isEqualTo(5);
        assertAccepted(repaired);
    }

    @Test
    void aFieldThatSaysNothingAtAllStaysRefused() {
        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(form(List.of(FormField.builder().type("text").build()), List.of()));

        assertThatThrownBy(() -> TicketFormRules.require(List.of(repaired.form()))).isInstanceOf(ValidationException.class);
    }

    @Test
    void aFormWithoutListsGetsEmptyOnes() {
        TicketFormRepair.Repaired repaired = TicketFormRepair.repaired(form(null, null));

        assertThat(repaired.changes()).isZero();
        assertAccepted(repaired);
    }

    private static void assertAccepted(TicketFormRepair.Repaired repaired) {
        assertThatCode(() -> TicketFormRules.require(List.of(repaired.form()))).doesNotThrowAnyException();
    }

    private static TicketForm form(@Nullable List<@Nullable FormField> fields, @Nullable List<@Nullable FormSection> sections) {
        return TicketForm.builder().requireEmail(true).allowEmailNotifications(false).fields(fields).sections(sections).build();
    }

    private static FormField choice(String type, Map<String, String> mapping, @Nullable String... options) {
        return FormField.builder().id("color").type(type).label("Color").options(new ArrayList<>(Arrays.asList(options)))
            .optionSectionMapping(mapping).build();
    }

    private static FormSection section(String id, String title, @Nullable String showIfFieldId, @Nullable String showIfValue,
                                       @Nullable List<String> showIfValues) {
        return FormSection.builder().id(id).title(title).showIfFieldId(showIfFieldId).showIfValue(showIfValue)
            .showIfValues(showIfValues).build();
    }
}
