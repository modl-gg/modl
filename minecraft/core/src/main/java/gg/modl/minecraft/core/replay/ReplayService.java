package gg.modl.minecraft.core.replay;

import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface ReplayService {
    CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName);

    CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName);

    CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName);

    CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName);

    default CompletableFuture<@Nullable String> captureReplay(UUID targetUuid, String targetName) {
        return captureReplayResult(targetUuid, targetName).thenApply(result ->
                result.getStatus() == ReplayCaptureStatus.OK ? result.getReplayId() : null);
    }

    default ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
        return ReplayCaptureStatus.NO_ACTIVE_RECORDING;
    }

    default boolean shouldAttemptCapture(UUID playerUuid) {
        return getReplayStatus(playerUuid) != ReplayCaptureStatus.NO_SERVER_CONNECTED;
    }

    default CompletableFuture<Boolean> offersCapture(UUID playerUuid, String playerName) {
        return CompletableFuture.completedFuture(getReplayStatus(playerUuid) == ReplayCaptureStatus.OK);
    }

    default void recordOnSuspicion(UUID playerUuid) {}

    default void keepOutOfReplays(String chatText) {}

    default void onPlayerDisconnect(UUID playerUuid) {}
}
