package gg.modl.minecraft.core.voice;

import java.util.UUID;

public interface VoiceMuteRosterListener {
    void rosterChanged(UUID player, boolean muted);
}
