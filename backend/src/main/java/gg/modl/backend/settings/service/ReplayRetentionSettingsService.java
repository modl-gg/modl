package gg.modl.backend.settings.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.CountedUnits;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.ReplayRetentionSettings;
import gg.modl.backend.settings.data.SettingsType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class ReplayRetentionSettingsService {
    public static final String DAYS_INVALID = "REPLAY_RETENTION_DAYS_INVALID";
    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 365;

    private final VersionedSettingsSupport<ReplayRetentionSettings> support;
    private final PanelActionAuditor auditor;

    public ReplayRetentionSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.REPLAY_RETENTION, this::mapToSettings,
            data -> codec().decodeForWrite(data));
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

    private Map<String, Object> patched(Map<String, Object> data, @Nullable Boolean enabled, @Nullable Integer days) {
        ReplayRetentionSettings merged = normalizeForRead(codec().decodeForWrite(withDefaults(data)));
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

    private ReplayRetentionSettings mapToSettings(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return ReplayRetentionSettings.defaults();
        }
        return normalizeForRead(codec().decode(withDefaults(data)));
    }

    private static Map<String, Object> withDefaults(@Nullable Map<String, Object> data) {
        Map<String, Object> merged = new LinkedHashMap<>();
        ReplayRetentionSettings defaults = ReplayRetentionSettings.defaults();
        merged.put("enabled", defaults.isEnabled());
        merged.put("days", defaults.getDays());
        if (data != null) {
            merged.putAll(data);
        }
        return merged;
    }

    private SettingsCodec<ReplayRetentionSettings> codec() {
        return SettingsCodec.of(ReplayRetentionSettings.class, ReplayRetentionSettings::defaults);
    }

    private ReplayRetentionSettings normalizeForRead(ReplayRetentionSettings settings) {
        ReplayRetentionSettings normalized = settings != null ? settings : ReplayRetentionSettings.defaults();
        if (normalized.getDays() < MIN_DAYS) {
            normalized.setDays(MIN_DAYS);
        } else if (normalized.getDays() > MAX_DAYS) {
            normalized.setDays(MAX_DAYS);
        }
        return normalized;
    }

    private static void requireDaysInRange(int days) {
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw new ValidationException("Replay retention days must be between 1 and 365", DAYS_INVALID);
        }
    }
}
