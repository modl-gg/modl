package gg.modl.backend.appeal.service;

import gg.modl.backend.punishment.type.AppealForm;
import gg.modl.backend.punishment.type.AppealFormField;
import gg.modl.backend.punishment.type.AppealFormSection;
import gg.modl.backend.ticket.form.FieldType;
import gg.modl.backend.ticket.form.OfferedForm;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class OfferedAppealForm {
    private static final int SHORTEST_EXPLANATION = 10;
    private static final int SHORTEST_REASON_WITHOUT_FIELDS = 20;
    private static final Set<String> SYSTEM_FIELD_IDS = Set.of("banId", "email");
    private static final FormField REASON =
        FormField.builder().id("reason").type("textarea").label("Appeal reason").required(true).build();

    private OfferedAppealForm() {
    }

    static OfferedForm of(@Nullable AppealForm form) {
        if (form == null || form.getFields() == null || form.getFields().isEmpty()) {
            return reasonOnly(SHORTEST_EXPLANATION);
        }
        List<AppealFormField> drawn = form.getFields().stream().filter(OfferedAppealForm::isDrawn).toList();
        if (drawn.isEmpty()) {
            return reasonOnly(SHORTEST_REASON_WITHOUT_FIELDS);
        }
        return new OfferedForm(TicketForm.builder()
            .fields(drawn.stream().filter(field -> !SYSTEM_FIELD_IDS.contains(field.getId())).map(OfferedAppealForm::field).toList())
            .sections(Objects.requireNonNullElse(form.getSections(), List.<AppealFormSection>of()).stream()
                .map(OfferedAppealForm::section).toList())
            .build(), SHORTEST_EXPLANATION);
    }

    private static OfferedForm reasonOnly(int shortestReason) {
        return new OfferedForm(TicketForm.builder().fields(List.of(REASON)).build(), shortestReason);
    }

    private static boolean isDrawn(AppealFormField field) {
        return field.getId() != null
            && FieldType.named(field.getType()).filter(type -> type != FieldType.DESCRIPTION).isPresent();
    }

    private static FormField field(AppealFormField field) {
        return FormField.builder()
            .id(field.getId())
            .type(field.getType())
            .label(field.getLabel())
            .required(Boolean.TRUE.equals(field.getRequired()))
            .options(field.getOptions())
            .sectionId(field.getSectionId())
            .optionSectionMapping(field.getOptionSectionMapping())
            .build();
    }

    private static FormSection section(AppealFormSection section) {
        return FormSection.builder().id(section.getId()).title(section.getTitle()).hideByDefault(section.isHideByDefault()).build();
    }
}
