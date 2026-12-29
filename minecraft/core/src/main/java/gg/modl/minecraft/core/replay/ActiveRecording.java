package gg.modl.minecraft.core.replay;

import lombok.Value;

@Value
public class ActiveRecording {
    RecordingOrigin origin;
    long recordingMillis;
}
