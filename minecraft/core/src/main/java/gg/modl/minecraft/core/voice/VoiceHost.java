package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.util.PluginLogger;

import java.util.Collection;
import java.util.UUID;

public interface VoiceHost {
    VoiceMuteRoster roster();

    MutedSpeakerNotifier mutedSpeakers();

    VoiceEvidenceTap evidence();

    VoiceSessions sessions();

    VoicePlayers players();

    Collection<UUID> onlinePlayers();

    PluginLogger logger();
}
