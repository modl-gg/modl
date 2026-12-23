package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePlayers;

import java.util.List;
import java.util.UUID;

public interface VoicePlatform {
    List<VoiceIntegration> integrations();

    VoicePlayers players();

    boolean exemptByPermission(UUID player);
}
