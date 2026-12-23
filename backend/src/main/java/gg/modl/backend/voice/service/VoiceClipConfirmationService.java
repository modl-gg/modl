package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.upload.ClaimedUploadConfirmer;
import gg.modl.backend.media.upload.ClaimedUploads;
import gg.modl.backend.media.upload.MediaConfirmation;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.MediaValidationGate;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageDeletionService;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class VoiceClipConfirmationService {
    private final VoiceClipRepository clips;
    private final ClaimedUploadConfirmer<VoiceClip, ValidatedVoiceClip> confirmer;
    private final ApplicationEventPublisher events;

    public VoiceClipConfirmationService(VoiceClipRepository clips, ObjectStorage objectStorage, StorageLimitPolicy storageLimitPolicy,
                                        StorageMetadataService storageMetadataService,
                                        StorageDeletionService storageDeletionService, VoiceClipFileValidator validator,
                                        MediaValidationGate validationGate, UnitOfWork unitOfWork, Clock clock,
                                        ApplicationEventPublisher events) {
        this.clips = clips;
        this.events = events;
        this.confirmer = ClaimedUploadConfirmer.<VoiceClip, ValidatedVoiceClip>builder()
            .label("Voice clip")
            .contentType(VoiceClipService.CONTENT_TYPE)
            .uploads(new VoiceUploads(clips))
            .validator(validator)
            .objectStorage(objectStorage)
            .storageLimitPolicy(storageLimitPolicy)
            .storageMetadataService(storageMetadataService)
            .storageDeletionService(storageDeletionService)
            .validationGate(validationGate)
            .unitOfWork(unitOfWork)
            .clock(clock)
            .build();
    }

    public MediaConfirmation confirm(Server server, String clipId, Optional<String> uploaderKeyId) {
        Optional<VoiceClip> clip = clips.findById(clipId);
        if (clip.isEmpty() || !uploadedBy(clip.get(), uploaderKeyId)) {
            return MediaConfirmation.NOT_FOUND;
        }
        MediaConfirmation confirmation = confirmer.confirm(server, clipId);
        if (confirmation == MediaConfirmation.CONFIRMED) {
            events.publishEvent(new VoiceClipCompleted(clipId));
        }
        return confirmation;
    }

    private static boolean uploadedBy(VoiceClip clip, Optional<String> uploaderKeyId) {
        String recorded = clip.uploaderKeyId();
        return recorded == null || uploaderKeyId.map(recorded::equals).orElse(false);
    }

    private record VoiceUploads(VoiceClipRepository clips) implements ClaimedUploads<VoiceClip, ValidatedVoiceClip> {
        @Override
        public Optional<VoiceClip> find(String mediaId) {
            return clips.findById(mediaId);
        }

        @Override
        public boolean claim(MediaUploadClaim claim, Instant now) {
            return clips.claimUpload(claim, now);
        }

        @Override
        public boolean hold(MediaUploadClaim claim) {
            return clips.holdClaim(claim);
        }

        @Override
        public boolean complete(MediaUploadClaim claim, UploadedFile file, ValidatedVoiceClip validated) {
            return clips.completeUpload(claim, file, validated);
        }

        @Override
        public boolean fail(MediaUploadClaim claim) {
            return clips.failUpload(claim);
        }

        @Override
        public boolean release(MediaUploadClaim claim) {
            return clips.releaseUpload(claim);
        }
    }
}
