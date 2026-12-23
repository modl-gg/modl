package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;
import lombok.Value;

import java.util.List;
import java.util.UUID;

@Value
public class VoiceSegment {
    UUID speaker;
    long startedAtMs;
    int durationMs;
    int channels;
    byte[] oggOpus;
    List<TimeSpan> spans;
}
