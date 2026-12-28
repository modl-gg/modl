package gg.modl.backend.voice.service;

import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.util.List;

public record VoiceClipSnapshot<T>(VoiceClip clip, List<VoiceClipSpeaker> speakers, T attachment) {
    public VoiceClipSnapshot {
        speakers = List.copyOf(speakers);
    }

    public List<VoiceClipSpeaker> tracksOf(String speakerUuid) {
        return speakers.stream().filter(speaker -> speaker.speakerUuid().equals(speakerUuid)).toList();
    }
}
