package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class MuteSnapshot {
    private static final MuteSnapshot NONE = new MuteSnapshot(null, null);

    @Nullable SimplePunishment chat;
    @Nullable SimplePunishment voice;

    public static MuteSnapshot none() {
        return NONE;
    }

    public static MuteSnapshot of(ActivePunishments punishments) {
        return new MuteSnapshot(punishments.chatMute(), punishments.voiceMute());
    }

    public @Nullable SimplePunishment in(MuteSlot slot) {
        return slot == MuteSlot.CHAT ? chat : voice;
    }

    public boolean isEmpty() {
        return chat == null && voice == null;
    }
}
