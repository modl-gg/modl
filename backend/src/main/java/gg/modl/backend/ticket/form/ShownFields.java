package gg.modl.backend.ticket.form;

import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

final class ShownFields {
    private static final String LEGACY_CHECKED = "checked";

    private final TicketForm form;
    private final Map<String, Object> answers;
    private final Map<String, FormField> fieldsById = new HashMap<>();
    private final Set<String> openSections;

    private ShownFields(TicketForm form, Map<String, Object> answers) {
        this.form = form;
        this.answers = answers;
        form.getFields().forEach(field -> fieldsById.put(field.getId(), field));
        this.openSections = form.getSections().stream()
            .filter(ShownFields::isAlwaysOpen)
            .map(FormSection::getId)
            .collect(Collectors.toCollection(HashSet::new));
    }

    static List<FormField> of(TicketForm form, Map<String, Object> answers) {
        ShownFields shown = new ShownFields(form, new HashMap<>(answers));
        shown.followAnswers();
        return form.getFields().stream()
            .filter(shown::isShown)
            .filter(field -> FieldType.drawnFor(field.getType()) != FieldType.DESCRIPTION)
            .toList();
    }

    private void followAnswers() {
        int openBefore;
        do {
            openBefore = openSections.size();
            openSections.addAll(sectionsOpenedByAnswers());
        } while (openSections.size() > openBefore);
        openSections.retainAll(form.getSections().stream().map(FormSection::getId).collect(Collectors.toSet()));
    }

    private Set<String> sectionsOpenedByAnswers() {
        return Stream.concat(
                form.getSections().stream().filter(this::isOpenedByItsCondition).map(FormSection::getId),
                form.getFields().stream().flatMap(this::sectionsOpenedBy))
            .collect(Collectors.toSet());
    }

    private static boolean isAlwaysOpen(FormSection section) {
        return isUnset(section.getShowIfFieldId()) && !section.isHideByDefault();
    }

    private boolean isOpenedByItsCondition(FormSection section) {
        String trigger = isUnset(section.getShowIfFieldId()) ? null : shownText(section.getShowIfFieldId());
        if (trigger == null) {
            return false;
        }
        return (!isUnset(section.getShowIfValue()) && section.getShowIfValue().equals(trigger))
            || (section.getShowIfValues() != null && section.getShowIfValues().contains(trigger));
    }

    private Stream<String> sectionsOpenedBy(FormField field) {
        Map<String, String> sectionOfOption = field.getOptionSectionMapping();
        String answer = shownText(field.getId());
        if (sectionOfOption == null || answer == null || answer.isEmpty()) {
            return Stream.empty();
        }
        Stream<String> opened = switch (FieldType.drawnFor(field.getType())) {
            case DROPDOWN, MULTIPLE_CHOICE -> Stream.of(answer).map(sectionOfOption::get);
            case CHECKBOXES -> FieldAnswer.choices(answer).stream().map(sectionOfOption::get);
            case CHECKBOX -> Stream.of(answer).map(value -> sectionOfCheckbox(sectionOfOption, value));
            case TEXT, TEXTAREA, FILE_UPLOAD, DESCRIPTION -> Stream.empty();
        };
        return opened.filter(Objects::nonNull).filter(section -> !section.isEmpty());
    }

    private static @Nullable String sectionOfCheckbox(Map<String, String> sectionOfOption, String value) {
        String section = sectionOfOption.get(value);
        return isUnset(section) && FieldAnswer.CHECKED.equals(value) ? sectionOfOption.get(LEGACY_CHECKED) : section;
    }

    private @Nullable String shownText(@Nullable String fieldId) {
        FormField field = fieldsById.get(fieldId);
        return field == null || isShown(field) ? FieldAnswer.text(answers.get(fieldId)) : null;
    }

    private boolean isShown(FormField field) {
        return isUnset(field.getSectionId()) || openSections.contains(field.getSectionId());
    }

    private static boolean isUnset(@Nullable String text) {
        return text == null || text.isEmpty();
    }
}
