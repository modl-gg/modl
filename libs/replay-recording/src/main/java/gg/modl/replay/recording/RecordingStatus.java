package gg.modl.replay.recording;

import lombok.Value;

@Value
public class RecordingStatus {
    RecordingCause cause;
    long recordingMillis;
}
