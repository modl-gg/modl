package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import su.plo.slib.api.server.world.McServerWorld;
import su.plo.voice.api.server.audio.capture.PlayerActivationInfo;
import su.plo.voice.api.server.audio.source.ServerAudioSource;
import su.plo.voice.api.server.audio.source.ServerBroadcastSource;
import su.plo.voice.api.server.audio.source.ServerDirectSource;
import su.plo.voice.api.server.audio.source.ServerProximitySource;
import su.plo.voice.api.server.event.audio.source.ServerSourceAudioPacketEvent;
import su.plo.voice.api.server.player.VoicePlayer;
import su.plo.voice.api.server.player.VoiceServerPlayer;
import su.plo.voice.proto.packets.udp.clientbound.SourceAudioPacket;
import su.plo.voice.proto.packets.udp.serverbound.PlayerAudioPacket;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlasmoAudienceListenerTest {
    private static final short DISTANCE = 16;
    private static final short DISTANCE_THE_CLIENT_NAMED = 1_000;
    private static final UUID ACTIVATION = UUID.randomUUID();

    private final VoiceServerPlayer speaker = PlasmoPlayers.at(UUID.randomUUID(), PlasmoPlayers.OVERWORLD, 0);
    private final List<VoiceServerPlayer> online = new ArrayList<>(Collections.singletonList(speaker));
    private final RecordingVoiceHost host = new RecordingVoiceHost();
    private final List<Set<UUID>> audiences = new ArrayList<>();
    private final List<Long> groups = new ArrayList<>();
    private boolean wanted = true;
    private final PlasmoAudienceListener listener = new PlasmoAudienceListener(host, () -> 1_000L, () -> online);

    @BeforeEach
    void evidenceIsOn() {
        host.evidence = new VoiceEvidenceTap() {
            @Override
            public boolean wantsPackets(UUID player) {
                return true;
            }

            @Override
            public boolean wantsAudience(UUID player) {
                return wanted;
            }

            @Override
            public void onPacket(UUID player, byte[] data, int flags) {
            }

            @Override
            public void onAudience(UUID player, Collection<UUID> listeners, long groupHash) {
                assertEquals(uuidOf(speaker), player);
                audiences.add(new HashSet<>(listeners));
                groups.add(groupHash);
            }
        };
    }

    @Test
    void proximityIsHeardUpToTheDistanceTheServerSet() {
        UUID atTheRange = joined(PlasmoPlayers.OVERWORLD, DISTANCE);
        joined(PlasmoPlayers.OVERWORLD, DISTANCE + 1);
        joined(PlasmoPlayers.NETHER, 0);

        listener.onSourceAudio(spoken(proximity()));

        assertEquals(Collections.singletonList(Collections.singleton(atTheRange)), audiences);
        assertEquals(Collections.singletonList(VoiceEvidenceTap.NO_GROUP), groups);
    }

    @Test
    void playersWithoutVoiceOrWithVoiceDisabledHearNothing() {
        online.add(PlasmoPlayers.player(UUID.randomUUID(), PlasmoPlayers.OVERWORLD, 1, false, false));
        online.add(PlasmoPlayers.player(UUID.randomUUID(), PlasmoPlayers.OVERWORLD, 1, true, true));

        listener.onSourceAudio(spoken(proximity()));

        assertEquals(Collections.singletonList(Collections.<UUID>emptySet()), audiences);
    }

    @Test
    void everyListenerOfACrowdIsNamed() {
        Set<UUID> crowd = new HashSet<>();
        for (int index = 0; index < 100; index++) crowd.add(joined(PlasmoPlayers.OVERWORLD, 1));

        listener.onSourceAudio(spoken(proximity()));

        assertEquals(Collections.singletonList(crowd), audiences);
    }

    @Test
    void aPlayerTheSourceFiltersOutIsNotAListener() {
        UUID allowed = joined(PlasmoPlayers.OVERWORLD, 1);
        UUID filtered = joined(PlasmoPlayers.OVERWORLD, 2);
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPosition", args -> PlasmoPlayers.position(PlasmoPlayers.OVERWORLD, 0));
        answers.put("matchFilters", args -> !uuidOf((VoicePlayer) args[0]).equals(filtered));

        listener.onSourceAudio(spoken(Fakes.of(ServerProximitySource.class, answers)));

        assertEquals(Collections.singletonList(Collections.singleton(allowed)), audiences);
    }

    @Test
    void aGroupIsHeardByItsMembersAtAnyDistanceAndByNoBystander() {
        joined(PlasmoPlayers.OVERWORLD, 1);
        VoiceServerPlayer member = PlasmoPlayers.at(UUID.randomUUID(), PlasmoPlayers.NETHER, 5_000);
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPlayers", args -> Arrays.asList(speaker, member));

        listener.onSourceAudio(spoken(Fakes.of(ServerBroadcastSource.class, answers)));

        assertEquals(Collections.singletonList(Collections.singleton(uuidOf(member))), audiences);
        assertEquals(Collections.singletonList(VoiceEvidenceTap.groupHash(ACTIVATION)), groups);
    }

    @Test
    void aBroadcastWithoutAPlayerListIsHeardByEveryone() {
        UUID near = joined(PlasmoPlayers.OVERWORLD, 1);
        UUID far = joined(PlasmoPlayers.NETHER, 5_000);
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPlayers", args -> null);

        listener.onSourceAudio(spoken(Fakes.of(ServerBroadcastSource.class, answers)));

        assertEquals(Collections.singletonList(new HashSet<>(Arrays.asList(near, far))), audiences);
    }

    @Test
    void aDirectSourceWithoutAPlayerIsHeardByNobody() {
        joined(PlasmoPlayers.OVERWORLD, 1);
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPlayer", args -> null);

        listener.onSourceAudio(spoken(Fakes.of(ServerDirectSource.class, answers)));

        assertEquals(Collections.singletonList(Collections.<UUID>emptySet()), audiences);
    }

    @Test
    void aDirectSourceIsHeardByItsPlayer() {
        VoiceServerPlayer partner = PlasmoPlayers.at(UUID.randomUUID(), PlasmoPlayers.NETHER, 0);
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPlayer", args -> partner);

        listener.onSourceAudio(spoken(Fakes.of(ServerDirectSource.class, answers)));

        assertEquals(Collections.singletonList(Collections.singleton(uuidOf(partner))), audiences);
    }

    @Test
    void anUnknownKindOfSourceNamesNobody() {
        joined(PlasmoPlayers.OVERWORLD, 1);

        listener.onSourceAudio(spoken(Fakes.of(ServerAudioSource.class, source())));

        assertEquals(Collections.singletonList(Collections.<UUID>emptySet()), audiences);
    }

    @Test
    void aSoundNoPlayerSpokeHasNoAudience() {
        joined(PlasmoPlayers.OVERWORLD, 1);

        listener.onSourceAudio(event(proximity(), null));

        assertTrue(audiences.isEmpty());
    }

    @Test
    void aSpeakerWhoIsNotBufferedIsNotMeasured() {
        wanted = false;

        listener.onSourceAudio(spoken(proximity()));

        assertTrue(audiences.isEmpty());
    }

    private UUID joined(McServerWorld world, double x) {
        UUID uuid = UUID.randomUUID();
        online.add(PlasmoPlayers.at(uuid, world, x));
        return uuid;
    }

    private static ServerAudioSource<?> proximity() {
        Map<String, Function<Object[], Object>> answers = source();
        answers.put("getPosition", args -> PlasmoPlayers.position(PlasmoPlayers.OVERWORLD, 0));
        return Fakes.of(ServerProximitySource.class, answers);
    }

    private static Map<String, Function<Object[], Object>> source() {
        UUID id = UUID.randomUUID();
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getId", args -> id);
        answers.put("matchFilters", args -> true);
        return answers;
    }

    private ServerSourceAudioPacketEvent spoken(ServerAudioSource<?> source) {
        return event(source, new PlayerActivationInfo(speaker,
                new PlayerAudioPacket(1L, new byte[]{1}, ACTIVATION, DISTANCE_THE_CLIENT_NAMED, false)));
    }

    private static ServerSourceAudioPacketEvent event(ServerAudioSource<?> source, @Nullable PlayerActivationInfo activation) {
        SourceAudioPacket packet = new SourceAudioPacket(1L, (byte) 0, new byte[]{1}, source.getId(), DISTANCE_THE_CLIENT_NAMED);
        return new ServerSourceAudioPacketEvent(source, packet, DISTANCE, activation);
    }

    private static UUID uuidOf(VoicePlayer player) {
        return player.getInstance().getUuid();
    }
}
