package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.repository.ServerKeyRepository;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceClipStaffService {
    private final VoiceClipRepository clips;
    private final VoiceClipService clipService;
    private final VoicePlayerNames names;
    private final ServerKeyRepository serverKeys;
    private final MediaAccessLog accessLog;
    private final MediaDeletionService deletions;
    private final PanelActionAuditor auditor;
    private final AuditActors auditActors;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public VoiceClipDetails details(String clipId) {
        VoiceClip clip = requireClip(clipId);
        return describe(clip, clips.speakers(clip.id()));
    }

    public List<VoiceClipDetails> describeForExport(List<VoiceClip> page) {
        Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(page.stream().map(VoiceClip::id).toList());
        List<String> uuids = new ArrayList<>();
        page.forEach(clip -> uuids.addAll(namedUuids(clip, speakers.getOrDefault(clip.id(), List.of()))));
        Map<String, String> speakerNames = names.namesOf(uuids);
        Map<String, String> keyNames = new HashMap<>();
        page.stream().map(VoiceClip::uploaderKeyId).filter(Objects::nonNull).distinct()
            .forEach(keyId -> serverKeys.findById(keyId).ifPresent(key -> keyNames.put(keyId, key.name())));
        return page.stream()
            .map(clip -> new VoiceClipDetails(clip, speakers.getOrDefault(clip.id(), List.of()), speakerNames,
                clip.uploaderKeyId() == null ? null : keyNames.get(clip.uploaderKeyId()), requesterName(clip, speakerNames), List.of()))
            .toList();
    }

    public StoredMediaFile file(Server server, @Nullable String actorEmail, String clipId, MediaAccessKind access) {
        StoredMediaFile file = clipService.completedFile(clipId).orElseThrow(VoiceFailures::clipNotFound);
        accessLog.record(server, actorEmail, MediaKind.VOICE, clipId, access);
        return file;
    }

    public VoiceClipDetails preserve(Server server, @Nullable String actorEmail, String clipId, String reason) {
        String actor = auditActors.account(server, actorEmail).displayName();
        Instant now = clock.instant();
        VoiceClip clip = unitOfWork.write(() -> {
            VoiceClip found = requireClip(clipId);
            if (!found.isComplete()) {
                throw VoiceFailures.notPreservable();
            }
            if (!found.preserved() && clips.setPreserved(found.id(), actor, reason, now)) {
                unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                    "Preserved the voice clip of " + found.targetUuid() + ": " + reason));
            }
            return found;
        });
        return details(clip.id());
    }

    public VoiceClipDetails release(Server server, @Nullable String actorEmail, String clipId, String reason) {
        VoiceClip clip = unitOfWork.write(() -> {
            VoiceClip found = requireClip(clipId);
            if (!found.preserved()) {
                throw VoiceFailures.notPreserved();
            }
            if (clips.setPreserved(found.id(), null, null, null)) {
                unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                    "Released the preserved voice clip of " + found.targetUuid() + ": " + reason));
            }
            return found;
        });
        return details(clip.id());
    }

    public void delete(Server server, @Nullable String actorEmail, String clipId, String reason) {
        unitOfWork.write(() -> {
            VoiceClip clip = clips.lockForDeletion(List.of(clipId)).stream().findFirst().orElseThrow(VoiceFailures::clipNotFound);
            if (clip.preserved()) {
                throw VoiceFailures.clipPreserved();
            }
            if (deletions.delete(server, MediaKind.VOICE, List.of(clip.id())) > 0) {
                unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                    "Deleted the voice clip of " + clip.targetUuid() + ": " + reason));
            }
        });
    }

    private VoiceClip requireClip(String clipId) {
        return clips.findById(clipId).orElseThrow(VoiceFailures::clipNotFound);
    }

    public String targetNameOf(VoiceClip clip) {
        String stored = clip.targetName();
        return stored != null ? stored : names.nameOf(clip.targetUuid(), clip.targetUuid());
    }

    private VoiceClipDetails describe(VoiceClip clip, List<VoiceClipSpeaker> speakers) {
        Map<String, String> speakerNames = names.namesOf(namedUuids(clip, speakers));
        String keyName = Optional.ofNullable(clip.uploaderKeyId()).flatMap(serverKeys::findById).map(ServerKey::name).orElse(null);
        return new VoiceClipDetails(clip, speakers, speakerNames, keyName, requesterName(clip, speakerNames),
            accessLog.list(MediaKind.VOICE, clip.id(), null, MediaAccessLog.MAX_LISTED));
    }

    private static List<String> namedUuids(VoiceClip clip, List<VoiceClipSpeaker> speakers) {
        List<String> uuids = new ArrayList<>();
        uuids.add(clip.targetUuid());
        speakers.forEach(speaker -> uuids.add(speaker.speakerUuid()));
        if (clip.requesterKind() == CaptureRequesterKind.CORE && clip.requesterId() != null) {
            uuids.add(clip.requesterId());
        }
        return uuids;
    }

    private static @Nullable String requesterName(VoiceClip clip, Map<String, String> speakerNames) {
        String requesterId = clip.requesterId();
        return requesterId == null ? null : speakerNames.getOrDefault(requesterId, requesterId);
    }
}
