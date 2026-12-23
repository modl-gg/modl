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
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class HeldClipMinimizer {
    static final String MINIMIZED_FILE_NAME = "minimized.modlvoice";

    private final VoiceClipRepository clips;
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final StorageMetadataService storageMetadataService;
    private final StorageDeletionService storageDeletionService;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public boolean minimize(Server server, VoiceClip clip) {
        Optional<String> sourceKey = clip.completedStorageKey();
        if (sourceKey.isEmpty() || clip.minimized() || clip.preserved() || clip.trackCount() <= 1) {
            return false;
        }
        Optional<VoiceArchives.TargetOnly> reduced = reduce(sourceKey.get(), clip);
        if (reduced.isEmpty()) {
            return false;
        }
        byte[] archive = reduced.get().archive();
        String minimizedKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, MINIMIZED_FILE_NAME, null);
        storageLimitPolicy.reserve(minimizedKey, archive.length, storageLimitPolicy.uploadDeadline());
        try {
            objectStorage.write(minimizedKey, new ByteArrayInputStream(archive), archive.length, VoiceClipService.CONTENT_TYPE);
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(minimizedKey);
            throw e;
        }
        if (!storageMetadataService.confirmUpload(server, minimizedKey, archive.length, VoiceClipService.CONTENT_TYPE).recorded()) {
            storageDeletionService.discard(server, minimizedKey);
            return false;
        }
        VoiceClipSpeaker target = targetSpeaker(clip);
        boolean swapped = unitOfWork.write(() -> {
            boolean done = clips.swapToMinimized(clip.id(), sourceKey.get(), minimizedKey, archive.length,
                reduced.get().sha256(), reduced.get().durationMs(), target, clock.instant());
            if (done) {
                unitOfWork.afterCommit(() -> storageDeletionService.delete(server, List.of(sourceKey.get())));
            }
            return done;
        });
        if (!swapped) {
            storageDeletionService.discard(server, minimizedKey);
        }
        return swapped;
    }

    private Optional<VoiceArchives.TargetOnly> reduce(String sourceKey, VoiceClip clip) {
        try (InputStream source = objectStorage.read(sourceKey)) {
            Optional<byte[]> data = VoiceArchives.readBounded(source, clip.fileSize());
            if (data.isEmpty()) {
                log.warn("Voice clip {} could not be minimized: its stored size changed", clip.id());
                return Optional.empty();
            }
            return Optional.of(VoiceArchives.targetOnly(data.get()));
        } catch (IOException | RuntimeException e) {
            log.warn("Voice clip {} could not be minimized: {}", clip.id(), e.toString());
            return Optional.empty();
        }
    }

    private VoiceClipSpeaker targetSpeaker(VoiceClip clip) {
        return clips.speakers(clip.id()).stream()
            .filter(speaker -> speaker.role() == VoiceSpeakerRole.TARGET)
            .findFirst()
            .orElse(new VoiceClipSpeaker(0, clip.targetUuid(), VoiceSpeakerRole.TARGET, 0));
    }
}
