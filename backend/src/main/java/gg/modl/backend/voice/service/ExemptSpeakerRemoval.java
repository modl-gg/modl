package gg.modl.backend.voice.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ExemptSpeakerRemoval {
    private final VoiceClipRepository clips;
    private final VoiceExemptionService exemptions;
    private final VoiceClipRewriter rewriter;

    public boolean removeFrom(Server server, String clipId) {
        Optional<VoiceClip> clip = clips.findById(clipId);
        if (clip.isEmpty() || clip.get().completedStorageKey().isEmpty()) {
            return true;
        }
        List<String> contextSpeakers = clips.speakers(clipId).stream()
            .filter(speaker -> speaker.trackIndex() != 0)
            .map(VoiceClipSpeaker::speakerUuid)
            .toList();
        Set<String> exempt = exemptions.exemptAmong(contextSpeakers);
        if (exempt.isEmpty()) {
            return true;
        }
        return rewriter.rewrite(server, clip.get(), archive -> VoiceArchives.withoutAny(archive, exempt), Marks.none()) != Outcome.FAILED;
    }
}
