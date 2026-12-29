package gg.modl.backend.voice.service;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceArchiveSwap;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceArchives.ReducedArchive;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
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
        Optional<ReducedArchive> rewritten;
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

    private static Optional<ReducedArchive> apply(Rewrite rewrite, byte[] data) {
        try {
            return rewrite.apply(data);
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private Outcome swap(Server server, VoiceClip clip, String sourceKey, ReducedArchive reduced, Marks marks) {
        RewrittenArchive rewritten = reduced.archive();
        String rewrittenKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, REWRITTEN_FILE_NAME, null);
        if (!store(clip, rewrittenKey, rewritten)) {
            return Outcome.FAILED;
        }
        VoiceArchiveSwap change = new VoiceArchiveSwap(clip.id(), sourceKey, rewrittenKey, rewritten.size(), rewritten.sha256(),
            rewritten.durationMs(), rewritten.speakers(), marks.minimizedAt(), marks.forgottenRequester());
        Outcome outcome;
        try {
            outcome = unitOfWork.write(() -> record(server, change, reduced.remap()));
        } catch (DatabaseUnavailableException | DatabaseBusyException e) {
            discardAfter(e, server, rewrittenKey);
            throw e;
        } catch (RuntimeException e) {
            discardAfter(e, server, rewrittenKey);
            log.warn("The rewritten voice clip {} could not be recorded", clip.id(), e);
            return Outcome.FAILED;
        }
        if (outcome != Outcome.REWRITTEN) {
            storageDeletionService.discard(server, rewrittenKey);
        }
        return outcome;
    }

    private Outcome record(Server server, VoiceArchiveSwap change, TrackRemap remap) {
        Optional<VoiceClip> locked = clips.lockById(change.clipId())
            .filter(current -> current.completedStorageKey().filter(change.expectedStorageKey()::equals).isPresent());
        if (locked.isEmpty()) {
            return Outcome.FAILED;
        }
        VoiceClip current = locked.get();
        if (current.preserved()) {
            return Outcome.PRESERVED;
        }
        if (change.minimizedAt() != null && current.minimized()) {
            return Outcome.UNCHANGED;
        }
        if (!storageMetadataService.confirmUpload(server, change.storageKey(), change.fileSize(), VoiceClipService.CONTENT_TYPE).recorded()) {
            return Outcome.FAILED;
        }
        if (!clips.swapArchive(change)) {
            throw new IllegalStateException("The locked voice clip did not take its rewritten file");
        }
        if (!remap.identity()) {
            trackListeners.forEach(listener -> listener.tracksRewritten(change.clipId(), remap));
        }
        storageDeletionService.deleteWithUnit(server, List.of(change.expectedStorageKey()));
        return Outcome.REWRITTEN;
    }

    private void discardAfter(RuntimeException failure, Server server, String rewrittenKey) {
        try {
            storageDeletionService.discard(server, rewrittenKey);
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
        }
    }

    private boolean store(VoiceClip clip, String rewrittenKey, RewrittenArchive rewritten) {
        try {
            storageLimitPolicy.reserveRewrite(rewrittenKey, rewritten.size(), clip.fileSize(), storageLimitPolicy.uploadDeadline());
        } catch (DatabaseUnavailableException | DatabaseBusyException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Voice clip {} could not be rewritten: {}", clip.id(), e.toString());
            return false;
        }
        try {
            objectStorage.write(rewrittenKey, rewritten.open(), rewritten.size(), VoiceClipService.CONTENT_TYPE);
            return true;
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(rewrittenKey);
            log.warn("Voice clip {} could not be rewritten: {}", clip.id(), e.toString());
            return false;
        }
    }

    @FunctionalInterface
    public interface Rewrite {
        Optional<ReducedArchive> apply(byte[] archive) throws IOException;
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
        PRESERVED,
        FAILED
    }
}
