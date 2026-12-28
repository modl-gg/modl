package gg.modl.minecraft.core.voice;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.UUID;

public interface VoiceEvidenceTap {
    long NO_GROUP = 0L;

    VoiceEvidenceTap NONE = new VoiceEvidenceTap() {
        @Override
        public boolean wantsPackets(UUID speaker) {
            return false;
        }

        @Override
        public boolean wantsAudience(UUID speaker) {
            return false;
        }

        @Override
        public void onPacket(UUID speaker, byte[] data, int flags) {
        }

        @Override
        public void onAudience(UUID speaker, Collection<UUID> listeners, long groupHash) {
        }
    };

    boolean wantsPackets(UUID speaker);

    boolean wantsAudience(UUID speaker);

    void onPacket(UUID speaker, byte[] data, int flags);

    void onAudience(UUID speaker, Collection<UUID> listeners, long groupHash);

    static long groupHash(@Nullable UUID group) {
        if (group == null) return NO_GROUP;
        long hash = group.getMostSignificantBits() ^ group.getLeastSignificantBits();
        return hash == NO_GROUP ? 1L : hash;
    }
}
