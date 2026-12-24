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
import org.junit.jupiter.api.Test;
import su.plo.slib.api.entity.player.McPlayer;
import su.plo.voice.api.server.event.audio.source.PlayerSpeakEvent;
import su.plo.voice.api.server.player.VoicePlayer;
import su.plo.voice.proto.packets.udp.serverbound.PlayerAudioPacket;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlasmoMuteListenerTest {
    private static final long NOW = 5_000L;

    private final VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
    private final List<UUID> notified = new ArrayList<>();
    private final List<UUID> packets = new ArrayList<>();
    private final List<UUID> connected = new ArrayList<>();
    private final UUID speaker = UUID.randomUUID();
    private final PlasmoMuteListener listener = new PlasmoMuteListener(host(), () -> NOW, PlasmoMuteListener.AudienceSink.NONE);

    @Test
    void aMutedSpeakerIsCancelledAndNotified() {
        roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        PlayerSpeakEvent event = speaking();

        listener.onSpeak(event);

        assertTrue(event.isCancelled());
        assertEquals(Collections.singletonList(speaker), notified);
        assertTrue(packets.isEmpty());
    }

    @Test
    void anUnmutedSpeakerIsHeardAndTapped() {
        roster.mute(speaker, NOW - 1);
        PlayerSpeakEvent event = speaking();

        listener.onSpeak(event);

        assertFalse(event.isCancelled());
        assertTrue(notified.isEmpty());
        assertEquals(Collections.singletonList(speaker), packets);
    }

    @Test
    void playersAlreadyInVoiceWhenTheAddonStartsBeginTheirSessions() {
        UUID disabled = UUID.randomUUID();
        UUID withoutMod = UUID.randomUUID();

        listener.adoptSessions(Arrays.asList(voicePlayer(speaker, true, false), voicePlayer(disabled, true, true),
                voicePlayer(withoutMod, false, false)));

        assertEquals(Collections.singletonList(speaker), connected);
    }

    private VoicePlayer voicePlayer(UUID uuid, boolean hasVoiceChat, boolean voiceDisabled) {
        McPlayer player = (McPlayer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {McPlayer.class},
                (proxy, method, args) -> method.getName().equals("getUuid") ? uuid : null);
        return (VoicePlayer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {VoicePlayer.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getInstance")) return player;
                    if (method.getName().equals("hasVoiceChat")) return hasVoiceChat;
                    return method.getName().equals("isVoiceDisabled") ? voiceDisabled : null;
                });
    }

    private PlayerSpeakEvent speaking() {
        McPlayer player = (McPlayer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {McPlayer.class},
                (proxy, method, args) -> method.getName().equals("getUuid") ? speaker : null);
        VoicePlayer voicePlayer = (VoicePlayer) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {VoicePlayer.class}, (proxy, method, args) -> method.getName().equals("getInstance") ? player : null);
        return new PlayerSpeakEvent(voicePlayer, new PlayerAudioPacket(1L, new byte[] {1, 2}, UUID.randomUUID(), (short) 16, false));
    }

    private VoiceHost host() {
        return new VoiceHost() {
            @Override
            public VoiceMuteRoster roster() {
                return roster;
            }

            @Override
            public MutedSpeakerNotifier mutedSpeakers() {
                return notified::add;
            }

            @Override
            public void decryptPacketsWith(@Nullable VoicePacketDecryptor decryptor) {
            }

            @Override
            public VoiceEvidenceTap evidence() {
                return new VoiceEvidenceTap() {
                    @Override
                    public boolean wantsAudience(UUID player) {
                        return false;
                    }

                    @Override
                    public void onPacket(UUID player, byte[] data, int flags) {
                        packets.add(player);
                    }

                    @Override
                    public void onAudience(UUID player, Collection<UUID> listeners, long groupHash) {
                    }
                };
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
                return Collections.emptyList();
            }

            @Override
            public PluginLogger logger() {
                return PluginLogger.fromJul(Logger.getAnonymousLogger());
            }
        };
    }
}
