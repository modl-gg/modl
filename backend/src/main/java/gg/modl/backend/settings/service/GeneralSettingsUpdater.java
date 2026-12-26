package gg.modl.backend.settings.service;

import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GeneralSettingsUpdater {
    private static final FieldChanges<GeneralSettings> CHANGES =
        FieldChanges.<GeneralSettings>summarizedAs("Changed the general settings: ")
            .compare("server name", GeneralSettings::getServerDisplayName)
            .compare("panel URL", GeneralSettings::getPublicUrl)
            .compare("homepage icon", GeneralSettings::getHomepageIconUrl)
            .compare("panel icon", GeneralSettings::getPanelIconUrl)
            .compare("default language", GeneralSettings::getDefaultLanguage)
            .build();

    private final GeneralSettingsService settings;
    private final PanelActionAuditor auditor;

    public VersionedSettings<GeneralSettings> patchGeneralSettings(Server server, String actorEmail, long expectedVersion,
                                                                  GeneralSettings patch) {
        return settings.patchGeneralSettings(server, expectedVersion, patch,
            write -> CHANGES.summary(write.before(), write.after().data())
                .ifPresent(summary -> auditor.recordStaffAction(server, actorEmail, summary)));
    }
}
