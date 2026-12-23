package gg.modl.minecraft.core.voice;

import java.util.Collection;
import java.util.UUID;

public interface VoiceEvidenceTap {
    VoiceEvidenceTap NONE = new VoiceEvidenceTap() {
        @Override
        public boolean wantsAudience(UUID speaker) {
            return false;
        }

        @Override
        public void onPacket(UUID speaker, boolean whispering, byte[] opus) {
        }

        @Override
        public void onAudience(UUID speaker, Collection<UUID> listeners) {
        }
    };

    boolean wantsAudience(UUID speaker);

    void onPacket(UUID speaker, boolean whispering, byte[] opus);

    void onAudience(UUID speaker, Collection<UUID> listeners);
}
