package gg.modl.backend.voice.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceClipVerdict;
import gg.modl.backend.voice.repository.VoiceClipLabelRepository;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceClipLabelService {
    private final VoiceClipRepository clips;
    private final VoiceClipLabelRepository labels;
    private final AuditActors auditActors;
    private final PanelActionAuditor auditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public List<VoiceClipLabel> labels(String clipId) {
        return unitOfWork.read(() -> labels.findByClip(clipId));
    }

    public List<VoiceClipLabel> submit(Server server, @Nullable String actorEmail, String clipId, List<LabelInput> inputs) {
        String labelledBy = auditActors.account(server, actorEmail).displayName();
        Instant now = clock.instant();
        unitOfWork.write(() -> {
            VoiceClip clip = clips.findById(clipId).orElseThrow(VoiceFailures::clipNotFound);
            for (LabelInput input : inputs) {
                if (input.trackIndex() < 0 || input.trackIndex() >= clip.trackCount() || input.notes().length() > VoiceClipLabel.MAX_NOTES) {
                    throw VoiceFailures.labelInvalid();
                }
                labels.save(new VoiceClipLabel(clip.id(), input.trackIndex(), input.verdict(), input.notes().strip(), labelledBy, now));
            }
            unitOfWork.afterCommit(() -> auditor.recordModerationAction(server, actorEmail,
                "Labelled the voice clip of " + clip.targetUuid()));
            return null;
        });
        return labels(clipId);
    }

    public record LabelInput(int trackIndex, VoiceClipVerdict verdict, String notes) {
    }
}
