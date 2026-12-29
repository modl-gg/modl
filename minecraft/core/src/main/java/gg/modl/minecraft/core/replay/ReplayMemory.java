package gg.modl.minecraft.core.replay;

import lombok.Value;

@Value
public class ReplayMemory {
    long usedBytes;
    long limitBytes;
    int recordings;
}
