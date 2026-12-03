package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.data.TicketFormSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class TicketFormSettingsService {

    static final String INVALID_OPTION_CODE = "TICKET_FORM_OPTION_INVALID";
    private static final String INVALID_OPTION_MESSAGE =
        "Choice options must be non-blank, trimmed, and unique, and checkboxes options cannot contain a comma";
    private static final Set<String> CHOICE_FIELD_TYPES = Set.of("dropdown", "multiple_choice", "checkboxes");
    private static final String CHECKBOXES_TYPE = "checkboxes";
    private static final String CHECKBOX_VALUE_SEPARATOR = ",";

    private final VersionedSettingsSupport<TicketFormSettings> support;

    public TicketFormSettingsService(SettingsDocumentService settingsDocumentService) {
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.TICKET_FORMS, this::mapToTicketFormSettings,
            data -> codec().decodeForWrite(data));
    }

    public VersionedSettings<TicketFormSettings> patchTicketFormSettings(
        Server server,
        long expectedVersion,
        TicketFormSettings newSettings
    ) {
        TicketFormSettings merged = newSettings != null ? newSettings : getDefaultTicketFormSettings();
        ensureFormDefaults(merged);
        requireValidChoiceOptions(merged);
        return support.save(server, expectedVersion, codec().encode(merged));
    }

    private static void requireValidChoiceOptions(TicketFormSettings settings) {
        for (TicketFormSettings.TicketForm form : forms(settings)) {
            for (TicketFormSettings.FormField field : form.getFields()) {
                requireValidChoiceOptions(field);
            }
        }
    }

    private static void requireValidChoiceOptions(TicketFormSettings.@Nullable FormField field) {
        if (field == null || field.getType() == null || !CHOICE_FIELD_TYPES.contains(field.getType())) {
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

    private static List<TicketFormSettings.TicketForm> forms(TicketFormSettings settings) {
        return List.of(
            settings.getBug(), settings.getSupport(), settings.getApplication(),
            settings.getPlayer(), settings.getChat()
        );
    }

    public TicketFormSettings.@Nullable TicketForm getFormByType(Server server, String formType) {
        TicketFormSettings settings = getTicketFormSettings(server);

        return switch (formType.toLowerCase(Locale.ROOT)) {
            case "bug" -> settings.getBug();
            case "support" -> settings.getSupport();
            case "application", "staff" -> settings.getApplication();
            case "player" -> settings.getPlayer();
            case "chat" -> settings.getChat();
            default -> null;
        };
    }

    public TicketFormSettings getTicketFormSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<TicketFormSettings> getTicketFormSettingsState(Server server) {
        return support.state(server);
    }

    private TicketFormSettings mapToTicketFormSettings(Map<String, Object> data) {
        TicketFormSettings mapped = codec().decode(data);
        ensureFormDefaults(mapped);
        return mapped;
    }

    private SettingsCodec<TicketFormSettings> codec() {
        return SettingsCodec.of(TicketFormSettings.class, this::getDefaultTicketFormSettings);
    }

    private void ensureFormDefaults(TicketFormSettings settings) {
        if (settings.getBug() == null) {
            settings.setBug(emptyForm());
        }
        if (settings.getSupport() == null) {
            settings.setSupport(emptyForm());
        }
        if (settings.getApplication() == null) {
            settings.setApplication(emptyForm());
        }
        if (settings.getPlayer() == null) {
            settings.setPlayer(emptyForm());
        }
        if (settings.getChat() == null) {
            settings.setChat(emptyForm());
        }

        for (TicketFormSettings.TicketForm form : forms(settings)) {
            sanitizeForm(form);
        }
    }

    private void sanitizeForm(TicketFormSettings.TicketForm form) {
        if (form.getFields() == null) {
            form.setFields(new ArrayList<>());
        }
        if (form.getSections() == null) {
            form.setSections(new ArrayList<>());
        }
        if (form.getAllowEmailNotifications() == null) {
            form.setAllowEmailNotifications(true);
        }
    }

    private TicketFormSettings getDefaultTicketFormSettings() {
        return TicketFormSettings.builder()
            .bug(emptyForm())
            .support(emptyForm())
            .application(emptyForm())
            .player(emptyForm())
            .chat(emptyForm())
            .build();
    }

    private TicketFormSettings.TicketForm emptyForm() {
        return TicketFormSettings.TicketForm.builder()
            .allowEmailNotifications(true)
            .fields(new ArrayList<>())
            .sections(new ArrayList<>())
            .build();
    }

    public Map<String, Object> buildTicketFormsResponse(TicketFormSettings ticketForms) {
        Map<String, Object> forms = new HashMap<>();
        putFormIfNotNull(forms, "bug", ticketForms.getBug());
        putFormIfNotNull(forms, "support", ticketForms.getSupport());
        putFormIfNotNull(forms, "application", ticketForms.getApplication());
        putFormIfNotNull(forms, "player", ticketForms.getPlayer());
        putFormIfNotNull(forms, "chat", ticketForms.getChat());
        return forms;
    }

    private void putFormIfNotNull(Map<String, Object> forms, String key, TicketFormSettings.TicketForm form) {
        if (form != null) {
            forms.put(key, SettingsCodec.toDocument(form));
        }
    }
}
