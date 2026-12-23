package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.repository.ServerKeyRepository;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceRequesterKind;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.log.service.AuditActors;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    public List<VoiceClipDetails> describeAll(List<VoiceClip> found) {
        var speakers = clips.speakersOf(found.stream().map(VoiceClip::id).toList());
        return found.stream().map(clip -> describe(clip, speakers.getOrDefault(clip.id(), List.of()))).toList();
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
            clips.setPreserved(found.id(), actor, reason, now);
            unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                "Preserved the voice clip of " + found.targetUuid() + ": " + reason));
            return found;
        });
        return details(clip.id());
    }

    public VoiceClipDetails release(Server server, @Nullable String actorEmail, String clipId, String reason) {
        VoiceClip clip = unitOfWork.write(() -> {
            VoiceClip found = requireClip(clipId);
            clips.setPreserved(found.id(), null, null, null);
            unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                "Released the preserved voice clip of " + found.targetUuid() + ": " + reason));
            return found;
        });
        return details(clip.id());
    }

    public void delete(Server server, @Nullable String actorEmail, String clipId, String reason) {
        VoiceClip clip = requireClip(clipId);
        deletions.delete(server, MediaKind.VOICE, List.of(clip.id()));
        auditor.recordModerationAction(server, actorEmail, "Deleted the voice clip of " + clip.targetUuid() + ": " + reason);
    }

    private VoiceClip requireClip(String clipId) {
        return clips.findById(clipId).orElseThrow(VoiceFailures::clipNotFound);
    }

    private VoiceClipDetails describe(VoiceClip clip, List<VoiceClipSpeaker> speakers) {
        List<String> uuids = new ArrayList<>();
        uuids.add(clip.targetUuid());
        speakers.forEach(speaker -> uuids.add(speaker.speakerUuid()));
        if (clip.requesterKind() == VoiceRequesterKind.CORE && clip.requesterId() != null) {
            uuids.add(clip.requesterId());
        }
        var speakerNames = names.namesOf(uuids);
        String keyName = Optional.ofNullable(clip.uploaderKeyId()).flatMap(serverKeys::findById).map(ServerKey::name).orElse(null);
        String requesterName = clip.requesterId() == null ? null : speakerNames.getOrDefault(clip.requesterId(), clip.requesterId());
        return new VoiceClipDetails(clip, speakers, speakerNames, keyName, requesterName,
            accessLog.list(MediaKind.VOICE, clip.id(), null, MediaAccessLog.MAX_LISTED));
    }
}
