package gg.modl.backend.ai.analysis;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public record ReportVoice(List<Clip> clips, Map<String, String> speakerNames) {
    public static final ReportVoice NONE = new ReportVoice(List.of(), Map.of());

    public ReportVoice {
        clips = List.copyOf(clips);
        speakerNames = Map.copyOf(speakerNames);
    }

    public boolean present() {
        return !clips.isEmpty();
    }

    public boolean pending() {
        return clips.stream().anyMatch(Clip::pending);
    }

    public Set<String> transcribedTracks() {
        Set<String> tracks = new TreeSet<>();
        for (Clip clip : clips) {
            clip.transcription().transcripts().stream()
                .filter(transcript -> !transcript.lines().isEmpty())
                .forEach(transcript -> tracks.add(trackKey(clip.clip().id(), transcript.trackIndex())));
        }
        return tracks;
    }

    public static String trackKey(String clipId, int trackIndex) {
        return clipId + "/" + trackIndex;
    }

    public record Clip(VoiceClip clip, List<VoiceClipSpeaker> speakers, ClipTranscription transcription) {
        public Clip {
            speakers = List.copyOf(speakers);
        }

        boolean pending() {
            return clip.status() == MediaStatus.PENDING || transcription.pending();
        }
    }
}
