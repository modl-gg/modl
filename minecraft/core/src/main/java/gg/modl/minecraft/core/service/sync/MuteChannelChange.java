package gg.modl.minecraft.core.service.sync;

import lombok.Value;

@Value
public class MuteChannelChange {
    String minecraftUuid;
    String punishmentId;
    boolean chat;
    boolean voice;
}
