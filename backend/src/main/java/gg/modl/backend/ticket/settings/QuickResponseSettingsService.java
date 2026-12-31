package gg.modl.backend.ticket.settings;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.FieldChanges;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import gg.modl.backend.ticket.content.TicketInputLimits;
import java.util.ArrayList;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class QuickResponseSettingsService {
    private static final FieldChanges<QuickResponseSettings> CHANGES =
        FieldChanges.<QuickResponseSettings>summarizedAs("Changed the quick responses: ")
            .compare("categories", QuickResponseSettings::getCategories)
            .build();

    private final VersionedSettingsSupport<QuickResponseSettings> support;
    private final PanelActionAuditor auditor;

    public QuickResponseSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.auditor = auditor;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.QUICK_RESPONSES, this::mapToQuickResponseSettings,
            data -> codec().decodeForWrite(data));
    }

    public VersionedSettings<QuickResponseSettings> getQuickResponseSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<QuickResponseSettings> patchQuickResponseSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        UpdateQuickResponsesRequest quickResponses
    ) {
        return support.change(server, expectedVersion, data -> {
            QuickResponseSettings settings = withCategories(codec().decodeForWrite(data));
            if (quickResponses != null && quickResponses.categories() != null) {
                settings.setCategories(quickResponses.categories());
            }
            return codec().encode(settings);
        }, write -> CHANGES.summary(write.before(), write.after().data())
            .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary))).after();
    }

    private QuickResponseSettings mapToQuickResponseSettings(Map<String, Object> data) {
        return withCategories(codec().decode(data));
    }

    private static QuickResponseSettings withCategories(QuickResponseSettings mapped) {
        if (mapped.getCategories() == null) {
            mapped.setCategories(new ArrayList<>());
        }
        mapped.getCategories().stream()
            .filter(category -> category.getActions() != null)
            .flatMap(category -> category.getActions().stream())
            .forEach(action -> action.setMessage(TicketInputLimits.shortened(action.getMessage())));
        return mapped;
    }

    private SettingsCodec<QuickResponseSettings> codec() {
        return SettingsCodec.withoutDefaults(QuickResponseSettings.class, this::defaultQuickResponseSettings);
    }

    private QuickResponseSettings defaultQuickResponseSettings() {
        QuickResponseSettings settings = new QuickResponseSettings();
        settings.setCategories(new ArrayList<>());
        return settings;
    }
}
