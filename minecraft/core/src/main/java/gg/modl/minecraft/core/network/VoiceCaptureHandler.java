package gg.modl.minecraft.core.network;

import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;

import java.util.concurrent.CompletableFuture;

public interface VoiceCaptureHandler {
    CompletableFuture<VoiceCaptureResult> capture(VoiceCaptureRequest request);
}
