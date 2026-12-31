package gg.modl.backend.retention.settings;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.CountedUnits;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class DataRetentionSettingsService {
    private static final String CHAT_LOG_DAYS = "chatLogDays";
    private static final String AUDIT_LOG_DAYS = "auditLogDays";
    private static final String VOICE_CLIP_DAYS = "voiceClipDays";
    private static final String VOICE_LOG_DAYS = "voiceLogDays";
    private static final String ATTACHED_FILES_EXPIRE = "attachedFilesExpire";
    private static final String ATTACHED_FILE_DAYS = "attachedFileDays";
    private static final SettingsCodec<DataRetentionSettings> CODEC =
        SettingsCodec.withDefaults(DataRetentionSettings.class, DataRetentionSettings::defaults);

    private final VersionedSettingsSupport<DataRetentionSettings> support;
    private final PanelActionAuditor auditor;

    public DataRetentionSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.support = VersionedSettingsSupport.of(settingsDocumentService, SettingsType.DATA_RETENTION, DataRetentionSettingsService::decode,
            CODEC::decodeForWrite);
        this.auditor = auditor;
    }

    public DataRetentionSettings getDataRetentionSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<DataRetentionSettings> getDataRetentionSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<DataRetentionSettings> patchDataRetentionSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        DataRetentionChange change
    ) {
        return support.change(server, expectedVersion, data -> patched(data, change), write -> {
            DataRetentionSettings before = write.before();
            DataRetentionSettings after = write.after().data();
            if (!after.equals(before)) {
                auditor.recordStaffAction(server, actorEmail, "Changed data retention: chat and command logs "
                    + change(before.getChatLogDays(), after.getChatLogDays()) + ", audit log "
                    + change(before.getAuditLogDays(), after.getAuditLogDays()) + ", voice clips "
                    + change(before.getVoiceClipDays(), after.getVoiceClipDays()) + ", voice logs "
                    + change(before.getVoiceLogDays(), after.getVoiceLogDays()) + ", ticket, appeal, and evidence files "
                    + describeAttachedFiles(before) + " to " + describeAttachedFiles(after));
            }
        }).after();
    }

    private static String change(int beforeDays, int afterDays) {
        return CountedUnits.days(beforeDays) + " to " + CountedUnits.days(afterDays);
    }

    private static String describeAttachedFiles(DataRetentionSettings settings) {
        return settings.isAttachedFilesExpire() ? CountedUnits.days(settings.getAttachedFileDays()) : "kept until deleted";
    }

    private static Map<String, Object> patched(Map<String, Object> data, DataRetentionChange change) {
        DataRetentionSettings stored = clamped(CODEC.decodeForWrite(data));
        data.put(CHAT_LOG_DAYS, requireWithin(change.chatLogDays(), stored.getChatLogDays(), DataRetentionSettings.CHAT_LOG_PERIOD,
            "Chat and command log retention"));
        data.put(AUDIT_LOG_DAYS, requireWithin(change.auditLogDays(), stored.getAuditLogDays(), DataRetentionSettings.AUDIT_LOG_PERIOD,
            "Audit log retention"));
        data.put(VOICE_CLIP_DAYS, requireWithin(change.voiceClipDays(), stored.getVoiceClipDays(),
            DataRetentionSettings.VOICE_CLIP_PERIOD, "Voice clip retention"));
        data.put(VOICE_LOG_DAYS, requireWithin(change.voiceLogDays(), stored.getVoiceLogDays(),
            DataRetentionSettings.VOICE_LOG_PERIOD, "Voice log retention"));
        data.put(ATTACHED_FILES_EXPIRE, Objects.requireNonNullElse(change.attachedFilesExpire(), stored.isAttachedFilesExpire()));
        data.put(ATTACHED_FILE_DAYS, requireWithin(change.attachedFileDays(), stored.getAttachedFileDays(),
            DataRetentionSettings.ATTACHED_FILE_PERIOD, "Ticket, appeal, and evidence file retention"));
        return data;
    }

    private static DataRetentionSettings decode(Map<String, Object> data) {
        return clamped(CODEC.decode(data));
    }

    private static DataRetentionSettings clamped(DataRetentionSettings decoded) {
        decoded.setChatLogDays(DataRetentionSettings.CHAT_LOG_PERIOD.clamp(decoded.getChatLogDays()));
        decoded.setAuditLogDays(DataRetentionSettings.AUDIT_LOG_PERIOD.clamp(decoded.getAuditLogDays()));
        decoded.setVoiceClipDays(DataRetentionSettings.VOICE_CLIP_PERIOD.clamp(decoded.getVoiceClipDays()));
        decoded.setVoiceLogDays(DataRetentionSettings.VOICE_LOG_PERIOD.clamp(decoded.getVoiceLogDays()));
        decoded.setAttachedFileDays(DataRetentionSettings.ATTACHED_FILE_PERIOD.clamp(decoded.getAttachedFileDays()));
        return decoded;
    }

    private static int requireWithin(@Nullable Integer requested, int current, RetentionPeriod period, String label) {
        int days = requested != null ? requested : current;
        if (!period.admits(days)) {
            throw new ValidationException(label + " must be between " + period.minDays() + " and " + period.maxDays() + " days");
        }
        return days;
    }
}
