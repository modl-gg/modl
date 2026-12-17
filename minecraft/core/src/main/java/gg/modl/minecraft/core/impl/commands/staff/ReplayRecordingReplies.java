package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ActiveRecording;
import gg.modl.minecraft.core.service.RecordingOrigin;
import gg.modl.minecraft.core.service.ReplayCaptureStatus;
import gg.modl.minecraft.core.service.ReplayMemory;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.text.ChatText;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
final class ReplayRecordingReplies {
    private static final double BYTES_PER_MEGABYTE = 1024.0 * 1024.0;
    private static final String RECORD_FAILED = "replay.record_failed";
    private static final String STATUS_FAILED = "replay.status_failed";
    private static final String CAPTURE_FAILED = "replay.capture_failed";
    private static final String PLAYER_LEFT = "replay.player_left";
    private static final String SERVER_UNREACHABLE = "replay.server_unreachable";

    private final LocaleManager localeManager;

    List<ChatText> started(ReplayRecordingResult result, String player) {
        switch (result.getOutcome()) {
            case OK:
                return line("replay.record_started", player);
            case ALREADY_RECORDING:
                return line("replay.already_recording", player);
            default:
                return failure(result, player, RECORD_FAILED);
        }
    }

    List<ChatText> stopped(ReplayRecordingResult result, String player) {
        switch (result.getOutcome()) {
            case OK:
                return line("replay.record_stopped", player);
            case NOT_STARTED_BY_STAFF:
                return kept(result.getRecording(), player);
            default:
                return failure(result, player, RECORD_FAILED);
        }
    }

    List<ChatText> status(ReplayRecordingResult result, String player) {
        if (result.getOutcome() != ReplayRecordingOutcome.OK) return failure(result, player, STATUS_FAILED);
        List<ChatText> lines = new ArrayList<>();
        ActiveRecording recording = result.getRecording();
        if (recording == null) {
            lines.add(localeManager.text("replay.status_not_recording", mapOf("player", player)));
        } else {
            lines.add(localeManager.text("replay.status_recording", mapOf(
                    "player", player,
                    "origin", origin(recording),
                    "duration", localeManager.formatSpan(recording.getRecordingMillis()))));
        }
        ReplayMemory memory = result.getMemory();
        if (memory != null) {
            lines.add(localeManager.text("replay.memory", mapOf(
                    "used", megabytes(memory.getUsedBytes()),
                    "limit", megabytes(memory.getLimitBytes()),
                    "recordings", String.valueOf(memory.getRecordings()))));
        }
        return lines;
    }

    List<ChatText> captureRefused(ReplayCaptureStatus status, String player) {
        switch (status) {
            case NO_ACTIVE_RECORDING:
                return line("replay.no_active_recording", player);
            case NOT_LOCAL:
                return line(PLAYER_LEFT, player);
            case NO_SERVER_CONNECTED:
                return line(SERVER_UNREACHABLE, player);
            default:
                return captureFailed(player);
        }
    }

    List<ChatText> captureFailed(String player) {
        return line(CAPTURE_FAILED, player);
    }

    List<ChatText> changeFailed(String player) {
        return line(RECORD_FAILED, player);
    }

    List<ChatText> statusFailed(String player) {
        return line(STATUS_FAILED, player);
    }

    private List<ChatText> kept(@Nullable ActiveRecording recording, String player) {
        if (recording == null) return line("replay.status_not_recording", player);
        return Collections.singletonList(localeManager.text("replay.recording_kept",
                mapOf("player", player, "origin", origin(recording))));
    }

    private List<ChatText> failure(ReplayRecordingResult result, String player, String failedKey) {
        switch (result.getOutcome()) {
            case NOT_RECORDING:
                return line("replay.status_not_recording", player);
            case NOT_LOCAL:
                return line(PLAYER_LEFT, player);
            case NO_SERVER_CONNECTED:
                return line(SERVER_UNREACHABLE, player);
            case NOT_AVAILABLE:
                return Collections.singletonList(localeManager.text("replay.not_available"));
            default:
                return line(failedKey, player);
        }
    }

    private ChatText origin(ActiveRecording recording) {
        return localeManager.text(originKey(recording.getOrigin()));
    }

    private List<ChatText> line(String key, String player) {
        return Collections.singletonList(localeManager.text(key, mapOf("player", player)));
    }

    private static String originKey(RecordingOrigin origin) {
        switch (origin) {
            case ANTICHEAT_FLAG:
                return "replay.origins.anticheat_flag";
            case STAFF:
                return "replay.origins.staff";
            default:
                return "replay.origins.auto_record";
        }
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / BYTES_PER_MEGABYTE);
    }
}
