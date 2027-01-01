package gg.modl.backend.player.settings;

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
public class StaffNoteSettingsService {
    static final String LIMIT_INVALID = "STAFF_NOTE_SETTINGS_INVALID";
    private static final SettingsCodec<StaffNoteSettings> CODEC =
        SettingsCodec.withDefaults(StaffNoteSettings.class, StaffNoteSettings::defaults);

    private final VersionedSettingsSupport<StaffNoteSettings> support;
    private final PanelActionAuditor auditor;

    public StaffNoteSettingsService(SettingsDocumentService settingsDocumentService, PanelActionAuditor auditor) {
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.STAFF_NOTES, data -> clamped(CODEC.decode(data)), CODEC::decodeForWrite);
        this.auditor = auditor;
    }

    public StaffNoteSettings get(Server server) {
        return support.get(server);
    }

    public VersionedSettings<StaffNoteSettings> state(Server server) {
        return support.state(server);
    }

    public VersionedSettings<StaffNoteSettings> patch(Server server, String actorEmail, long expectedVersion,
                                                      @Nullable Integer notesPerMinute, @Nullable Integer warningsOnJoin) {
        if (notesPerMinute != null) {
            requireInRange(notesPerMinute, clampedNotes(notesPerMinute), "Notes per minute");
        }
        if (warningsOnJoin != null) {
            requireInRange(warningsOnJoin, clampedWarnings(warningsOnJoin), "Warnings shown on join");
        }
        return support.change(server, expectedVersion, data -> patched(data, notesPerMinute, warningsOnJoin), write -> {
            if (!write.after().data().equals(write.before())) {
                auditor.recordStaffAction(server, actorEmail, "Changed note and warning limits: " + describe(write.before())
                    + " to " + describe(write.after().data()));
            }
        }).after();
    }

    private static Map<String, Object> patched(Map<String, Object> data, @Nullable Integer notesPerMinute,
                                               @Nullable Integer warningsOnJoin) {
        StaffNoteSettings merged = clamped(CODEC.decodeForWrite(data));
        data.put("notesPerMinute", notesPerMinute != null ? notesPerMinute : merged.getNotesPerMinute());
        data.put("warningsOnJoin", warningsOnJoin != null ? warningsOnJoin : merged.getWarningsOnJoin());
        return data;
    }

    private static String describe(StaffNoteSettings settings) {
        return settings.getNotesPerMinute() + " a minute, " + settings.getWarningsOnJoin() + " warnings on join";
    }

    private static void requireInRange(int value, int clamped, String name) {
        if (value != clamped) {
            throw new ValidationException(name + " is out of range", LIMIT_INVALID);
        }
    }

    private static StaffNoteSettings clamped(StaffNoteSettings settings) {
        return new StaffNoteSettings(clampedNotes(settings.getNotesPerMinute()), clampedWarnings(settings.getWarningsOnJoin()));
    }

    private static int clampedNotes(int notesPerMinute) {
        return Math.clamp(notesPerMinute, StaffNoteSettings.FEWEST_NOTES_PER_MINUTE, StaffNoteSettings.MOST_NOTES_PER_MINUTE);
    }

    private static int clampedWarnings(int warningsOnJoin) {
        return Math.clamp(warningsOnJoin, StaffNoteSettings.FEWEST_WARNINGS_ON_JOIN, StaffNoteSettings.MOST_WARNINGS_ON_JOIN);
    }
}
