package gg.modl.backend.transcription.transcript;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.authorization.PanelPrincipalPermissions;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.transcription.job.TranscriptionJobs;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceTranscriptService {
    static final String OWNER_REQUESTER = "owner";
    private static final String NOT_PERMITTED = "You do not have permission to transcribe voice clips";

    private final ClipTranscripts transcripts;
    private final TranscriptionJobs jobs;
    private final VoiceClipRepository clips;
    private final MediaAccessLog accessLog;
    private final RoleAuthorization roleAuthorization;
    private final PermissionService permissionService;
    private final IssuerNameResolver issuerNames;
    private final TranscriptionSettingsService settings;
    private final UnitOfWork unitOfWork;

    public TranscriptView read(Server server, @Nullable String actorEmail, String clipId) {
        VoiceClip clip = requireClip(clipId);
        return view(server, actorEmail, clip);
    }

    public TranscriptView transcribe(Server server, String actorEmail, String clipId, boolean allTracks) {
        requireReply(server, actorEmail);
        VoiceClip clip = requireClip(clipId);
        PunishmentIssuer issuer = issuerNames.panelIssuer(server, actorEmail);
        String requester = issuer.id();
        jobs.requestManual(clipId, requester == null ? OWNER_REQUESTER : requester, allTracks);
        return view(server, actorEmail, clip);
    }

    private TranscriptView view(Server server, @Nullable String actorEmail, VoiceClip clip) {
        ClipTranscription transcription = transcripts.of(clip.id());
        if (!transcription.transcripts().isEmpty()) {
            accessLog.record(server, actorEmail, MediaKind.VOICE, clip.id(), MediaAccessKind.TRANSCRIPT);
        }
        return new TranscriptView(transcription, clip.trackCount(), available());
    }

    public record TranscriptView(ClipTranscription transcription, int trackCount, boolean transcriptionAvailable) {
    }

    private boolean available() {
        return settings.usable().isPresent();
    }

    private void requireReply(Server server, String actorEmail) {
        boolean permitted = PanelPrincipalPermissions.identified(server, roleAuthorization.panelPerformer(server, actorEmail), permissionService)
            .filter(performer -> performer.has(PermissionService.TICKET_REPLY_ALL))
            .isPresent();
        if (!permitted) {
            throw new ForbiddenException(NOT_PERMITTED);
        }
    }

    private VoiceClip requireClip(String clipId) {
        return unitOfWork.read(() -> clips.findById(clipId)).orElseThrow(VoiceFailures::clipNotFound);
    }
}
