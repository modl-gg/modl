package gg.modl.backend.transcription.transcript;

import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobRepository;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.service.VoiceClipSnapshot;
import gg.modl.backend.voice.service.VoiceClipSnapshots;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ClipTranscripts {
    private final VoiceTranscriptRepository transcripts;
    private final TranscriptionJobRepository jobs;
    private final VoiceClipSnapshots snapshots;

    public Optional<VoiceClipSnapshot<ClipTranscription>> find(String clipId) {
        return snapshots.find(clipId, this::transcriptions);
    }

    public List<VoiceClipSnapshot<ClipTranscription>> require(Collection<String> clipIds) {
        return snapshots.require(clipIds, this::transcriptions);
    }

    public List<VoiceTranscript> sharedTargetTranscripts(String clipId) {
        return snapshots.read(List.of(clipId), this::transcriptions).settled().stream()
            .flatMap(snapshot -> sharedTargetTranscripts(snapshot).stream())
            .toList();
    }

    private static List<VoiceTranscript> sharedTargetTranscripts(VoiceClipSnapshot<ClipTranscription> snapshot) {
        List<VoiceTranscript> shared = new ArrayList<>();
        int sharedIndex = 0;
        for (VoiceClipSpeaker speaker : snapshot.speakers()) {
            if (speaker.role() == VoiceSpeakerRole.TARGET) {
                int trackInSharedFile = sharedIndex++;
                snapshot.attachment().transcript(speaker.trackIndex())
                    .ifPresent(transcript -> shared.add(transcript.onTrack(trackInSharedFile)));
            }
        }
        return shared;
    }

    private Map<String, ClipTranscription> transcriptions(List<String> clipIds) {
        Map<String, List<VoiceTranscript>> found = transcripts.findByClips(clipIds);
        Map<String, List<TranscriptionJob>> queued = jobs.findByClips(clipIds);
        Map<String, ClipTranscription> byClip = new LinkedHashMap<>();
        for (String clipId : clipIds) {
            byClip.put(clipId, new ClipTranscription(clipId, found.getOrDefault(clipId, List.of()), queued.getOrDefault(clipId, List.of())));
        }
        return byClip;
    }
}
