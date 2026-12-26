package gg.modl.backend.voice.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HeldClipMinimizer {
    private final VoiceClipRepository clips;
    private final VoiceClipRewriter rewriter;
    private final Clock clock;

    public void minimize(Server server, List<VoiceClip> held) {
        List<VoiceClip> candidates = held.stream()
            .filter(clip -> clip.completedStorageKey().isPresent() && !clip.minimized() && !clip.preserved())
            .toList();
        Map<String, List<VoiceClipSpeaker>> speakers = clips.speakersOf(candidates.stream().map(VoiceClip::id).toList());
        for (VoiceClip clip : candidates) {
            if (holdsSomeoneElse(speakers.getOrDefault(clip.id(), List.of()))) {
                rewriter.rewrite(server, clip, VoiceArchives::targetOnly, Marks.minimized(clock.instant()));
            }
        }
    }

    private static boolean holdsSomeoneElse(List<VoiceClipSpeaker> speakers) {
        return speakers.stream().anyMatch(speaker -> speaker.role() != VoiceSpeakerRole.TARGET);
    }
}
