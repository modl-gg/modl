package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.MutedSpeakerNotifier;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoicePacketDecryptor;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.minecraft.core.voice.VoiceSessions;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class RecordingVoiceHost implements VoiceHost {
    final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    final List<UUID> notified = new ArrayList<>();
    final List<UUID> connected = new ArrayList<>();
    final List<UUID> disconnected = new ArrayList<>();
    final Set<UUID> online = new LinkedHashSet<>();
    final List<String> warnings = new ArrayList<>();
    VoiceEvidenceTap evidence = VoiceEvidenceTap.NONE;
    @Nullable VoicePacketDecryptor decryptor;

    @Override
    public VoiceMuteRoster roster() {
        return roster;
    }

    @Override
    public MutedSpeakerNotifier mutedSpeakers() {
        return notified::add;
    }

    @Override
    public void decryptPacketsWith(@Nullable VoicePacketDecryptor next) {
        decryptor = next;
    }

    @Override
    public VoiceEvidenceTap evidence() {
        return evidence;
    }

    @Override
    public VoiceSessions sessions() {
        return new VoiceSessions() {
            @Override
            public void connected(UUID player) {
                connected.add(player);
            }

            @Override
            public void disconnected(UUID player) {
                disconnected.add(player);
            }
        };
    }

    @Override
    public VoicePlayers players() {
        return new VoicePlayers() {
            @Override
            public void runForPlayer(UUID player, Runnable task) {
                task.run();
            }

            @Override
            public void sendActionBar(UUID player, ChatText text) {
            }

            @Override
            public void sendMessage(UUID player, ChatText text) {
            }
        };
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        return online;
    }

    @Override
    public PluginLogger logger() {
        return new PluginLogger() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warning(String message) {
                warnings.add(message);
            }

            @Override
            public void severe(String message) {
            }
        };
    }
}
