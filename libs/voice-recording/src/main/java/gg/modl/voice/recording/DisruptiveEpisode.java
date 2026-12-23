package gg.modl.voice.recording;

import lombok.Value;

import java.util.UUID;

@Value
public class DisruptiveEpisode {
    UUID speaker;
    long startedAtMs;
    long continuousMs;
    long bytesPerSecond;
}
