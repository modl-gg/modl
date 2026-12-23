package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.voice.capture.VoiceUploadKind;
import gg.modl.minecraft.features.media.MediaUploader;
import gg.modl.proto.modl.v1.VoiceClipUploadRequest;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

public final class VoiceClipUploads implements VoiceClipSender {
    private static final String THREAD_NAME = "modl-voice-upload";
    private static final long SHUTDOWN_GRACE_SECONDS = 5L;

    private volatile @Nullable MediaUploader<VoiceClipUploadRequest> current;

    public void uploadTo(@Nullable BackendConnections connections) {
        MediaUploader<VoiceClipUploadRequest> next = connections == null ? null
                : MediaUploader.direct(connections, VoiceUploadKind.INSTANCE, THREAD_NAME);
        MediaUploader<VoiceClipUploadRequest> previous;
        synchronized (this) {
            previous = current;
            current = next;
        }
        if (previous != null) previous.awaitClosed(SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public CompletableFuture<String> upload(File clip, VoiceClipUploadRequest request) {
        MediaUploader<VoiceClipUploadRequest> uploader = current;
        if (uploader != null) return uploader.upload(clip, request);
        CompletableFuture<String> refused = new CompletableFuture<>();
        refused.completeExceptionally(new RejectedExecutionException("modl is not connected to the panel"));
        return refused;
    }
}
