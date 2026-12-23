package gg.modl.minecraft.core.voice;

import java.util.UUID;

public interface VoiceSessions {
    void connected(UUID player);

    void disconnected(UUID player);
}
