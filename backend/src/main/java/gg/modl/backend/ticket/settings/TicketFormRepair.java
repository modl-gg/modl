package gg.modl.backend.ticket.settings;

import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class TicketFormRepair {
    private static final String CHECKBOX_VALUE_REPLACEMENT = ";";

    private final Map<String, Map<String, String>> renamedOptionsByField = new HashMap<>();
    private int changes;

    private TicketFormRepair() {
    }

    public static Repaired repaired(TicketForm form) {
        TicketFormRepair repair = new TicketFormRepair();
        List<FormField> fields = repair.present(form.getFields()).stream().map(repair::field).toList();
        List<FormSection> sections = repair.present(form.getSections()).stream().map(repair::section).toList();
        TicketForm repairedForm = TicketForm.builder()
            .requireEmail(form.isRequireEmail())
            .requireEmailAuth(form.isRequireEmailAuth())
            .allowEmailNotifications(form.getAllowEmailNotifications())
            .fields(fields)
            .sections(sections)
            .build();
        return new Repaired(repairedForm, repair.changes);
    }

    private <T> List<T> present(@Nullable List<T> items) {
        if (items == null) {
            return List.of();
        }
        List<T> present = items.stream().filter(Objects::nonNull).toList();
        changes += items.size() - present.size();
        return present;
    }

    private FormField field(FormField field) {
        FormField.FormFieldBuilder repaired = FormField.builder()
            .id(field.getId())
            .type(field.getType())
            .label(text(field.getLabel(), field.getDescription(), field.getId()))
            .description(field.getDescription())
            .required(field.isRequired())
            .options(field.getOptions())
            .order(field.getOrder())
            .sectionId(field.getSectionId())
            .optionSectionMapping(field.getOptionSectionMapping());
        if (field.getType() != null && TicketFormRules.CHOICE_FIELD_TYPES.contains(field.getType())) {
            options(field, repaired);
        }
        return repaired.build();
    }

    private void options(FormField field, FormField.FormFieldBuilder repaired) {
        boolean checkboxes = TicketFormRules.CHECKBOXES_TYPE.equals(field.getType());
        List<String> source = field.getOptions() == null ? List.of() : field.getOptions();
        Map<String, String> renamed = new HashMap<>();
        Map<String, String> originals = new LinkedHashMap<>();
        for (String original : source) {
            String option = option(original, checkboxes);
            if (option.isEmpty()) {
                changes++;
                continue;
            }
            boolean first = originals.putIfAbsent(option, original) == null;
            if (!first || !option.equals(original)) {
                changes++;
            }
            renamed.putIfAbsent(original, option);
        }
        Map<String, String> sections = field.getOptionSectionMapping() == null ? Map.of() : field.getOptionSectionMapping();
        repaired.options(List.copyOf(originals.keySet()));
        repaired.optionSectionMapping(mapping(sections, originals, renamed));
        if (field.getId() != null) {
            renamedOptionsByField.put(field.getId(), renamed);
        }
    }

    private static String option(@Nullable String original, boolean checkboxes) {
        if (original == null) {
            return "";
        }
        String stripped = original.strip();
        return checkboxes
            ? stripped.replace(TicketFormRules.CHECKBOX_VALUE_SEPARATOR, CHECKBOX_VALUE_REPLACEMENT).strip()
            : stripped;
    }

    private static Map<String, String> mapping(Map<String, String> sections, Map<String, String> originals, Map<String, String> renamed) {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sections.entrySet()) {
            if (!renamed.containsKey(entry.getKey())) {
                mapping.put(entry.getKey(), entry.getValue());
            }
        }
        for (Map.Entry<String, String> option : originals.entrySet()) {
            String section = sections.get(option.getValue());
            if (section != null) {
                mapping.put(option.getKey(), section);
            }
        }
        return mapping;
    }

    private FormSection section(FormSection section) {
        Map<String, String> renamed = renamedOptionsByField.getOrDefault(section.getShowIfFieldId(), new HashMap<>());
        List<String> shownValues = section.getShowIfValues() == null ? List.of() : section.getShowIfValues();
        return FormSection.builder()
            .id(section.getId())
            .title(text(section.getTitle(), section.getId()))
            .description(section.getDescription())
            .order(section.getOrder())
            .showIfFieldId(section.getShowIfFieldId())
            .showIfValue(renamed.getOrDefault(section.getShowIfValue(), section.getShowIfValue()))
            .showIfValues(shownValues.stream().map(value -> renamed.getOrDefault(value, value)).distinct().toList())
            .hideByDefault(section.isHideByDefault())
            .build();
    }

    private String text(@Nullable String current, String... fallbacks) {
        if (current != null && !current.isBlank()) {
            return current;
        }
        for (String fallback : fallbacks) {
            if (!TicketFormRules.isBlank(fallback)) {
                changes++;
                return fallback;
            }
        }
        return "";
    }

    public record Repaired(TicketForm form, int changes) {
    }
}
