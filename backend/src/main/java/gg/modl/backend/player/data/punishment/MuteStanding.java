package gg.modl.backend.player.data.punishment;

import org.jspecify.annotations.Nullable;

public record MuteStanding(MuteChannels channels, @Nullable Boolean voiceChoice) {
    public static final MuteStanding NONE = new MuteStanding(MuteChannels.NONE, null);
}
