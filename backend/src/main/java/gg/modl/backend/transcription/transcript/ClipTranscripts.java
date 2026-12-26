package gg.modl.backend.transcription.transcript;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.transcription.job.TranscriptionJob;
import gg.modl.backend.transcription.job.TranscriptionJobRepository;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ClipTranscripts {
    private final VoiceTranscriptRepository transcripts;
    private final TranscriptionJobRepository jobs;
    private final VoiceClipRepository clips;
    private final UnitOfWork unitOfWork;

    public ClipTranscription of(String clipId) {
        return unitOfWork.read(() -> new ClipTranscription(clipId, transcripts.findByClip(clipId), jobs.findByClip(clipId)));
    }

    public List<VoiceTranscript> sharedTargetTranscripts(String clipId) {
        return unitOfWork.read(() -> {
            Map<Integer, VoiceTranscript> byTrack = transcripts.findByClip(clipId).stream()
                .collect(Collectors.toMap(VoiceTranscript::trackIndex, Function.identity()));
            List<VoiceTranscript> shared = new ArrayList<>();
            int sharedIndex = 0;
            for (VoiceClipSpeaker speaker : clips.speakers(clipId)) {
                if (speaker.role() == VoiceSpeakerRole.TARGET) {
                    VoiceTranscript transcript = byTrack.get(speaker.trackIndex());
                    if (transcript != null) {
                        shared.add(transcript.onTrack(sharedIndex));
                    }
                    sharedIndex++;
                }
            }
            return shared;
        });
    }

    public Map<String, ClipTranscription> of(Collection<String> clipIds) {
        return unitOfWork.read(() -> {
            Map<String, List<VoiceTranscript>> found = transcripts.findByClips(clipIds);
            Map<String, List<TranscriptionJob>> queued = jobs.findByClips(clipIds);
            Map<String, ClipTranscription> byClip = new LinkedHashMap<>();
            for (String clipId : clipIds) {
                byClip.put(clipId, new ClipTranscription(clipId, found.getOrDefault(clipId, List.of()), queued.getOrDefault(clipId, List.of())));
            }
            return byClip;
        });
    }
}
