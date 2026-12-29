package gg.modl.minecraft.core.sync;

import lombok.Value;

@Value
public class MuteChannelChange {
    String minecraftUuid;
    String punishmentId;
    boolean chat;
    boolean voice;
}
