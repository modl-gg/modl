package gg.modl.minecraft.core.voice;

import java.util.UUID;

public interface VoiceSessions {
    VoiceSessions UNOBSERVED = new VoiceSessions() {
        @Override
        public void connected(UUID player) {
        }

        @Override
        public void disconnected(UUID player) {
        }
    };

    void connected(UUID player);

    void disconnected(UUID player);
}
