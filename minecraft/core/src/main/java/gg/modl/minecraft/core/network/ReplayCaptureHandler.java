package gg.modl.minecraft.core.network;

import gg.modl.minecraft.core.replay.ReplayCaptureResult;
import gg.modl.minecraft.core.replay.ReplayRecordingResult;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface ReplayCaptureHandler {
    CompletableFuture<ReplayCaptureResult> capture(UUID target, String targetName);

    CompletableFuture<ReplayRecordingResult> startRecording(UUID target, String targetName);

    CompletableFuture<ReplayRecordingResult> stopRecording(UUID target, String targetName);

    CompletableFuture<ReplayRecordingResult> recordingStatus(UUID target, String targetName);
}
