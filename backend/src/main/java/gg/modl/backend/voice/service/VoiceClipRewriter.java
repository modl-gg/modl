package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceArchiveSwap;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class VoiceClipRewriter {
    static final String REWRITTEN_FILE_NAME = "rewritten.modlvoice";

    private final VoiceClipRepository clips;
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final StorageMetadataService storageMetadataService;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;
    private final List<ClipTracksRewritten> trackListeners;

    public Outcome rewrite(Server server, VoiceClip clip, Rewrite rewrite, Marks marks) {
        Optional<String> sourceKey = clip.completedStorageKey();
        if (sourceKey.isEmpty()) {
            return Outcome.UNCHANGED;
        }
        Optional<RewrittenArchive> rewritten;
        try {
            rewritten = read(sourceKey.get(), clip).flatMap(data -> apply(rewrite, data));
        } catch (IOException | RuntimeException e) {
            log.warn("Voice clip {} could not be rewritten: {}", clip.id(), e.toString());
            return Outcome.FAILED;
        }
        if (rewritten.isEmpty()) {
            return Outcome.UNCHANGED;
        }
        return swap(server, clip, sourceKey.get(), rewritten.get(), marks);
    }

    private Optional<byte[]> read(String sourceKey, VoiceClip clip) throws IOException {
        try (InputStream source = objectStorage.read(sourceKey)) {
            Optional<byte[]> data = VoiceArchives.readBounded(source, clip.fileSize());
            if (data.isEmpty()) {
                throw new IOException("its stored size changed");
            }
            return data;
        }
    }

    private static Optional<RewrittenArchive> apply(Rewrite rewrite, byte[] data) {
        try {
            return rewrite.apply(data);
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private Outcome swap(Server server, VoiceClip clip, String sourceKey, RewrittenArchive rewritten, Marks marks) {
        byte[] archive = rewritten.archive();
        String rewrittenKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, REWRITTEN_FILE_NAME, null);
        if (!store(clip, rewrittenKey, archive)) {
            return Outcome.FAILED;
        }
        VoiceArchiveSwap change = new VoiceArchiveSwap(clip.id(), sourceKey, rewrittenKey, archive.length, rewritten.sha256(),
            rewritten.durationMs(), rewritten.speakers(), marks.minimizedAt(), marks.forgottenRequester());
        boolean recorded;
        try {
            recorded = storageMetadataService.confirmUpload(server, rewrittenKey, archive.length, VoiceClipService.CONTENT_TYPE).recorded();
        } catch (RuntimeException e) {
            storageDeletionService.discard(server, rewrittenKey);
            throw e;
        }
        if (!recorded) {
            storageDeletionService.discard(server, rewrittenKey);
            return Outcome.FAILED;
        }
        boolean swapped;
        try {
            swapped = unitOfWork.write(() -> {
                List<VoiceClipSpeaker> before = clips.speakers(clip.id());
                boolean done = clips.swapArchive(change);
                if (done) {
                    TrackRemap remap = TrackRemap.between(before, change.speakers());
                    if (!remap.identity()) {
                        trackListeners.forEach(listener -> listener.tracksRewritten(clip.id(), remap));
                    }
                    unitOfWork.afterCommit(() -> storageDeletionService.delete(server, List.of(sourceKey)));
                }
                return done;
            });
        } catch (RuntimeException e) {
            storageDeletionService.delete(server, List.of(rewrittenKey));
            throw e;
        }
        if (!swapped) {
            storageDeletionService.delete(server, List.of(rewrittenKey));
            return Outcome.FAILED;
        }
        return Outcome.REWRITTEN;
    }

    private boolean store(VoiceClip clip, String rewrittenKey, byte[] archive) {
        try {
            storageLimitPolicy.reserveRewrite(rewrittenKey, archive.length, clip.fileSize(), storageLimitPolicy.uploadDeadline());
        } catch (RuntimeException e) {
            log.warn("Voice clip {} could not be rewritten: {}", clip.id(), e.toString());
            return false;
        }
        try {
            objectStorage.write(rewrittenKey, new ByteArrayInputStream(archive), archive.length, VoiceClipService.CONTENT_TYPE);
            return true;
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(rewrittenKey);
            log.warn("Voice clip {} could not be rewritten: {}", clip.id(), e.toString());
            return false;
        }
    }

    @FunctionalInterface
    public interface Rewrite {
        Optional<RewrittenArchive> apply(byte[] archive) throws IOException;
    }

    public record Marks(@Nullable Instant minimizedAt, @Nullable String forgottenRequester) {
        public static Marks none() {
            return new Marks(null, null);
        }

        public static Marks minimized(Instant at) {
            return new Marks(at, null);
        }

        public static Marks forgetting(String requesterUuid) {
            return new Marks(null, requesterUuid);
        }
    }

    public enum Outcome {
        REWRITTEN,
        UNCHANGED,
        FAILED
    }
}
