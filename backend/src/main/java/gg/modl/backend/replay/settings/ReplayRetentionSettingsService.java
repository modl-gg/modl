package gg.modl.backend.replay.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.CountedUnits;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.retention.settings.RetentionPeriod;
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
public class ReplayRetentionSettingsService {
    public static final String DAYS_INVALID = "REPLAY_RETENTION_DAYS_INVALID";
    private static final SettingsCodec<ReplayRetentionSettings> CODEC =
        SettingsCodec.withDefaults(ReplayRetentionSettings.class, ReplayRetentionSettings::defaults);

    private final VersionedSettingsSupport<ReplayRetentionSettings> support;
    private final PanelActionAuditor auditor;

    public ReplayRetentionSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.REPLAY_RETENTION, ReplayRetentionSettingsService::decode,
            CODEC::decodeForWrite);
        this.auditor = auditor;
    }

    public ReplayRetentionSettings getReplayRetentionSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<ReplayRetentionSettings> getReplayRetentionSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<ReplayRetentionSettings> patchReplayRetentionSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        @Nullable Boolean enabled,
        @Nullable Integer days
    ) {
        if (days != null) {
            requireDaysInRange(days);
        }
        return support.change(server, expectedVersion, data -> patched(data, enabled, days), write -> {
            if (!write.after().data().equals(write.before())) {
                auditor.recordStaffAction(server, actorEmail, "Changed replay retention: " + describe(write.before()) + " to "
                    + describe(write.after().data()));
            }
        }).after();
    }

    private static Map<String, Object> patched(Map<String, Object> data, @Nullable Boolean enabled, @Nullable Integer days) {
        ReplayRetentionSettings merged = clamped(CODEC.decodeForWrite(data));
        if (enabled != null) {
            merged.setEnabled(enabled);
        }
        if (days != null) {
            merged.setDays(days);
        }
        data.put("enabled", merged.isEnabled());
        data.put("days", merged.getDays());
        return data;
    }

    private static String describe(ReplayRetentionSettings settings) {
        return settings.isEnabled() ? CountedUnits.days(settings.getDays()) : "kept until deleted";
    }

    private static ReplayRetentionSettings decode(Map<String, Object> data) {
        return clamped(CODEC.decode(data));
    }

    private static ReplayRetentionSettings clamped(ReplayRetentionSettings settings) {
        settings.setDays(ReplayRetentionSettings.PERIOD.clamp(settings.getDays()));
        return settings;
    }

    private static void requireDaysInRange(int days) {
        RetentionPeriod period = ReplayRetentionSettings.PERIOD;
        if (!period.admits(days)) {
            throw new ValidationException("Replay retention days must be between " + period.minDays() + " and " + period.maxDays(),
                DAYS_INVALID);
        }
    }
}
