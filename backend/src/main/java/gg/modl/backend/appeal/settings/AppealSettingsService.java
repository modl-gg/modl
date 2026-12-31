package gg.modl.backend.appeal.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AppealSettingsService {
    static final String LIMIT_INVALID = "APPEALS_PER_PUNISHMENT_INVALID";
    private static final SettingsCodec<AppealSettings> CODEC =
        SettingsCodec.withDefaults(AppealSettings.class, AppealSettings::defaults);

    private final VersionedSettingsSupport<AppealSettings> support;
    private final PanelActionAuditor auditor;

    public AppealSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.APPEALS, data -> clamped(CODEC.decode(data)), CODEC::decodeForWrite);
        this.auditor = auditor;
    }

    public AppealSettings getAppealSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<AppealSettings> getAppealSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<AppealSettings> patchAppealSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        @Nullable Boolean codeRequired,
        @Nullable Integer appealsPerPunishment
    ) {
        if (appealsPerPunishment != null && appealsPerPunishment != clampedLimit(appealsPerPunishment)) {
            throw new ValidationException("Appeals per punishment must be between " + AppealSettings.UNLIMITED + " and "
                + AppealSettings.MOST_APPEALS, LIMIT_INVALID);
        }
        return support.change(server, expectedVersion, data -> patched(data, codeRequired, appealsPerPunishment), write -> {
            if (!write.after().data().equals(write.before())) {
                auditor.recordStaffAction(server, actorEmail, "Changed appeal settings: " + describe(write.before()) + " to "
                    + describe(write.after().data()));
            }
        }).after();
    }

    private static Map<String, Object> patched(Map<String, Object> data, @Nullable Boolean codeRequired,
                                               @Nullable Integer appealsPerPunishment) {
        AppealSettings merged = clamped(CODEC.decodeForWrite(data));
        if (codeRequired != null) {
            merged.setCodeRequired(codeRequired);
        }
        if (appealsPerPunishment != null) {
            merged.setAppealsPerPunishment(appealsPerPunishment);
        }
        data.put("codeRequired", merged.isCodeRequired());
        data.put("appealsPerPunishment", merged.getAppealsPerPunishment());
        return data;
    }

    private static String describe(AppealSettings settings) {
        String limit = settings.getAppealsPerPunishment() == AppealSettings.UNLIMITED
            ? "unlimited" : String.valueOf(settings.getAppealsPerPunishment());
        return "code from the game " + (settings.isCodeRequired() ? "on" : "off") + ", appeals per punishment " + limit;
    }

    private static AppealSettings clamped(AppealSettings settings) {
        settings.setAppealsPerPunishment(clampedLimit(settings.getAppealsPerPunishment()));
        return settings;
    }

    private static int clampedLimit(int appealsPerPunishment) {
        return Math.clamp(appealsPerPunishment, AppealSettings.UNLIMITED, AppealSettings.MOST_APPEALS);
    }
}
