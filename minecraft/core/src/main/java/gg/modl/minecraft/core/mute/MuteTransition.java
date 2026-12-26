package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

@Value
public class MuteTransition {
    UUID player;
    MuteSlot slot;
    @Nullable SimplePunishment from;
    @Nullable SimplePunishment to;

    public boolean ended() {
        return from != null && to == null;
    }
}
