package gg.modl.backend.voice.data;

public record VoiceClipSpeaker(int trackIndex, String speakerUuid, VoiceSpeakerRole role, int speechMs) {
}
