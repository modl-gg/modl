package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.replay.ReplayUploadKind;
import gg.modl.minecraft.core.replay.ReplayUploadRequest;
import gg.modl.minecraft.features.media.MediaUploader;
import gg.modl.minecraft.replay.format.ReplayLimits;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

public class ModlBackendReplayUploader implements AutoCloseable {
    static final int MAX_PENDING_UPLOADS = MediaUploader.MAX_PENDING_UPLOADS;
    private static final String THREAD_NAME = "modl-replay-upload";

    private final MediaUploader<ReplayUploadRequest> uploads;

    private ModlBackendReplayUploader(MediaUploader<ReplayUploadRequest> uploads) {
        this.uploads = uploads;
    }

    public static ModlBackendReplayUploader direct(BackendConnections connections) {
        return new ModlBackendReplayUploader(MediaUploader.direct(connections, ReplayUploadKind.INSTANCE, THREAD_NAME));
    }

    static ModlBackendReplayUploader direct(BackendConnections connections, ExecutorService uploadExecutor) {
        return new ModlBackendReplayUploader(MediaUploader.direct(connections, ReplayUploadKind.INSTANCE, uploadExecutor));
    }

    public CompletableFuture<String> uploadAsync(File replayFile, String mcVersion) {
        return uploadAsync(replayFile, mcVersion, null, null);
    }

    public CompletableFuture<String> uploadAsync(File replayFile, String mcVersion, @Nullable UUID targetUuid,
                                                @Nullable String targetName) {
        long size = replayFile.length();
        if (size > ReplayLimits.MAX_COMPRESSED_BYTES) {
            CompletableFuture<String> refused = new CompletableFuture<>();
            refused.completeExceptionally(new ReplayFileTooLargeException(size, ReplayLimits.MAX_COMPRESSED_BYTES));
            return refused;
        }
        return uploads.upload(replayFile, new ReplayUploadRequest(mcVersion, size, targetUuid, targetName));
    }

    @Override
    public void close() {
        uploads.close();
    }

    public void awaitClosed(long timeout, TimeUnit unit) {
        uploads.awaitClosed(timeout, unit);
    }
}
