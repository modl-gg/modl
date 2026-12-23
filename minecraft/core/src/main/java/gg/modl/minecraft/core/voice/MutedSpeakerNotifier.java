package gg.modl.minecraft.core.voice;

import java.util.UUID;

public interface MutedSpeakerNotifier {
    void speakingWhileMuted(UUID player);
}
