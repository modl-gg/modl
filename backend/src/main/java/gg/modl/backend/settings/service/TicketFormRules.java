package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.settings.data.TicketFormSettings;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class TicketFormRules {
    static final String INVALID_OPTION_CODE = "TICKET_FORM_OPTION_INVALID";
    static final String LABEL_REQUIRED_CODE = "TICKET_FORM_LABEL_REQUIRED";
    static final String TITLE_REQUIRED_CODE = "TICKET_FORM_SECTION_TITLE_REQUIRED";
    static final String TOO_LARGE_CODE = "TICKET_FORM_TOO_LARGE";
    static final int MAX_FORM_BYTES = 512 * 1024;

    private static final String INVALID_OPTION_MESSAGE =
        "Choice options must be non-blank, trimmed, and unique, and checkboxes options cannot contain a comma";
    private static final String LABEL_REQUIRED_MESSAGE = "Every form field needs a label";
    private static final String TITLE_REQUIRED_MESSAGE = "Every form section needs a title";
    private static final String TOO_LARGE_MESSAGE = "A ticket form can be at most " + MAX_FORM_BYTES + " bytes";
    private static final Set<String> CHOICE_FIELD_TYPES = Set.of("dropdown", "multiple_choice", "checkboxes");
    private static final String CHECKBOXES_TYPE = "checkboxes";
    private static final String CHECKBOX_VALUE_SEPARATOR = ",";

    private TicketFormRules() {
    }

    static void require(List<TicketFormSettings.TicketForm> forms) {
        for (TicketFormSettings.TicketForm form : forms) {
            requireValid(form);
        }
    }

    private static void requireValid(TicketFormSettings.TicketForm form) {
        for (TicketFormSettings.FormField field : form.getFields()) {
            requireValid(field);
        }
        for (TicketFormSettings.FormSection section : form.getSections()) {
            requireValid(section);
        }
        if (SettingsCodec.encodedBytes(form) > MAX_FORM_BYTES) {
            throw new ValidationException(TOO_LARGE_MESSAGE, TOO_LARGE_CODE);
        }
    }

    private static void requireValid(TicketFormSettings.@Nullable FormSection section) {
        if (section == null || isBlank(section.getTitle())) {
            throw new ValidationException(TITLE_REQUIRED_MESSAGE, TITLE_REQUIRED_CODE);
        }
    }

    private static void requireValid(TicketFormSettings.@Nullable FormField field) {
        if (field == null || isBlank(field.getLabel())) {
            throw new ValidationException(LABEL_REQUIRED_MESSAGE, LABEL_REQUIRED_CODE);
        }
        if (field.getType() == null || !CHOICE_FIELD_TYPES.contains(field.getType())) {
            return;
        }
        List<String> options = field.getOptions() == null ? List.of() : field.getOptions();
        Set<String> seen = new HashSet<>();
        for (String option : options) {
            if (!isAcceptableOption(field.getType(), option) || !seen.add(option)) {
                throw new ValidationException(INVALID_OPTION_MESSAGE, INVALID_OPTION_CODE);
            }
        }
    }

    private static boolean isAcceptableOption(String type, @Nullable String option) {
        return option != null
            && !option.isBlank()
            && option.strip().equals(option)
            && !(CHECKBOXES_TYPE.equals(type) && option.contains(CHECKBOX_VALUE_SEPARATOR));
    }

    private static boolean isBlank(@Nullable String text) {
        return text == null || text.isBlank();
    }
}
