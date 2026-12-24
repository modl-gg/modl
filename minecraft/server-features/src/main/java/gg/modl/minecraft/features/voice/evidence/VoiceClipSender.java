package gg.modl.minecraft.features.voice.evidence;

import gg.modl.proto.modl.v1.VoiceClipUploadRequest;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public interface VoiceClipSender {
    CompletableFuture<String> upload(File clip, VoiceClipUploadRequest request, Consumer<String> granted);
}
