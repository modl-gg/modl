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
import java.util.function.Consumer;

public final class VoiceClipUploads implements VoiceClipSender {
    private static final String THREAD_NAME = "modl-voice-upload";
    private static final long SHUTDOWN_GRACE_SECONDS = 5L;

    private volatile @Nullable MediaUploader<VoiceClipUploadRequest> current;

    public void uploadTo(BackendConnections connections) {
        MediaUploader<VoiceClipUploadRequest> previous = swap(MediaUploader.direct(connections, VoiceUploadKind.INSTANCE, THREAD_NAME));
        if (previous != null) previous.close();
    }

    public void stop() {
        MediaUploader<VoiceClipUploadRequest> previous = swap(null);
        if (previous != null) previous.close();
    }

    public void awaitStopped() {
        MediaUploader<VoiceClipUploadRequest> previous = swap(null);
        if (previous != null) previous.awaitClosed(SHUTDOWN_GRACE_SECONDS, TimeUnit.SECONDS);
    }

    private synchronized @Nullable MediaUploader<VoiceClipUploadRequest> swap(@Nullable MediaUploader<VoiceClipUploadRequest> next) {
        MediaUploader<VoiceClipUploadRequest> previous = current;
        current = next;
        return previous;
    }

    @Override
    public CompletableFuture<String> upload(File clip, VoiceClipUploadRequest request, Consumer<String> granted) {
        MediaUploader<VoiceClipUploadRequest> uploader = current;
        if (uploader != null) return uploader.upload(clip, request, granted);
        CompletableFuture<String> refused = new CompletableFuture<>();
        refused.completeExceptionally(new RejectedExecutionException("modl is not connected to the panel"));
        return refused;
    }
}
