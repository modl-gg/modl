package gg.modl.replay.recording;

import lombok.Value;

@Value
class TimedPacket {
    RawPacket packet;
    long time;
}
