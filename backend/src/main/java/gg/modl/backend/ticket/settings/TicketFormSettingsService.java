package gg.modl.backend.ticket.settings;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.FieldChanges;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class TicketFormSettingsService {
    private static final FieldChanges<TicketFormSettings> CHANGES =
        FieldChanges.<TicketFormSettings>summarizedAs("Changed the ticket forms: ")
            .compare("bug report", TicketFormSettings::getBug)
            .compare("support", TicketFormSettings::getSupport)
            .compare("application", TicketFormSettings::getApplication)
            .compare("player report", TicketFormSettings::getPlayer)
            .compare("chat report", TicketFormSettings::getChat)
            .build();

    private final VersionedSettingsSupport<TicketFormSettings> support;
    private final PanelActionAuditor auditor;

    public TicketFormSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.auditor = auditor;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.TICKET_FORMS, this::mapToTicketFormSettings,
            data -> codec().decodeForWrite(data));
    }

    public VersionedSettings<TicketFormSettings> patchTicketFormSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        TicketFormSettings newSettings
    ) {
        TicketFormSettings merged = newSettings != null ? newSettings : getDefaultTicketFormSettings();
        ensureFormDefaults(merged);
        TicketFormRules.require(forms(merged));
        return support.change(server, expectedVersion, current -> codec().encode(merged),
            write -> CHANGES.summary(write.before(), write.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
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
        return SettingsCodec.withoutDefaults(TicketFormSettings.class, this::getDefaultTicketFormSettings);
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
}
