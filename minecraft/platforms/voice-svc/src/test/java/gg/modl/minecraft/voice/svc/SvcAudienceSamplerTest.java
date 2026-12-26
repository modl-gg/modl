package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.config.ConfigAccessor;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SvcAudienceSamplerTest {
    private final Map<UUID, VoicechatConnection> connections = new HashMap<>();
    private final List<ServerPlayer> inRange = new ArrayList<>();
    private final List<Double> askedDistances = new ArrayList<>();
    private final UUID speaker = UUID.randomUUID();

    @Test
    void proximityHearsEveryoneInRangeOutsideIsolatedGroups() {
        UUID near = player(null);
        UUID isolated = player(group(Group.Type.ISOLATED));
        UUID open = player(group(Group.Type.OPEN));
        player(speaker, null);

        Set<UUID> listeners = SvcAudienceSampler.listeners(api(), speaker, false, online());

        assertEquals(new HashSet<>(Arrays.asList(near, open)), listeners);
        assertEquals(Arrays.asList(48.0), askedDistances);
        assertEquals(false, listeners.contains(isolated));
    }

    @Test
    void aNormalGroupIsHeardOnlyByItsMembers() {
        Group normal = group(Group.Type.NORMAL);
        UUID member = playerOutOfRange(normal);
        player(null);
        player(speaker, normal);

        assertEquals(new HashSet<>(Arrays.asList(member)), SvcAudienceSampler.listeners(api(), speaker, false, online()));
        assertEquals(new ArrayList<Double>(), askedDistances);
    }

    @Test
    void anOpenGroupAddsProximityButNotItsMembersTwice() {
        Group open = group(Group.Type.OPEN);
        UUID member = player(open);
        UUID near = player(null);
        player(speaker, open);

        assertEquals(new HashSet<>(Arrays.asList(member, near)), SvcAudienceSampler.listeners(api(), speaker, false, online()));
    }

    @Test
    void everyListenerOfACrowdIsNamed() {
        Set<UUID> crowd = new HashSet<>();
        for (int index = 0; index < 100; index++) crowd.add(player(null));
        player(speaker, null);

        assertEquals(crowd, SvcAudienceSampler.listeners(api(), speaker, false, online()));
    }

    @Test
    void everyMemberOfALargeGroupIsNamed() {
        Group normal = group(Group.Type.NORMAL);
        Set<UUID> members = new HashSet<>();
        for (int index = 0; index < 100; index++) members.add(playerOutOfRange(normal));
        player(speaker, normal);

        assertEquals(members, SvcAudienceSampler.listeners(api(), speaker, false, online()));
    }

    @Test
    void whisperingUsesTheWhisperDistance() {
        player(speaker, null);
        SvcAudienceSampler.listeners(api(), speaker, true, online());
        assertEquals(Arrays.asList(24.0), askedDistances);
    }

    @Test
    void disabledReceiversHearNothing() {
        UUID disabled = UUID.randomUUID();
        connections.put(disabled, connection(disabled, null, true));
        inRange.add(serverPlayer(disabled));
        player(speaker, null);

        assertEquals(new HashSet<UUID>(), SvcAudienceSampler.listeners(api(), speaker, false, online()));
    }

    private Collection<UUID> online() {
        return connections.keySet();
    }

    private UUID player(@Nullable Group group) {
        UUID uuid = UUID.randomUUID();
        player(uuid, group);
        inRange.add(serverPlayer(uuid));
        return uuid;
    }

    private UUID playerOutOfRange(Group group) {
        UUID uuid = UUID.randomUUID();
        player(uuid, group);
        return uuid;
    }

    private void player(UUID uuid, @Nullable Group group) {
        connections.put(uuid, connection(uuid, group, false));
    }

    private static Group group(Group.Type type) {
        UUID id = UUID.randomUUID();
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getId", args -> id);
        answers.put("getType", args -> type);
        return Fakes.of(Group.class, answers);
    }

    private static ServerPlayer serverPlayer(UUID uuid) {
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getUuid", args -> uuid);
        return Fakes.of(ServerPlayer.class, answers);
    }

    private static VoicechatConnection connection(UUID uuid, @Nullable Group group, boolean disabled) {
        ServerPlayer player = serverPlayer(uuid);
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getGroup", args -> group);
        answers.put("getPlayer", args -> player);
        answers.put("isConnected", args -> true);
        answers.put("isDisabled", args -> disabled);
        return Fakes.of(VoicechatConnection.class, answers);
    }

    @SuppressWarnings("unchecked")
    private VoicechatServerApi api() {
        Map<String, Function<Object[], Object>> config = Fakes.answers();
        config.put("getDouble", args -> SvcAudienceSampler.WHISPER_DISTANCE_KEY.equals(args[0]) ? 24.0 : (Double) args[1]);
        ConfigAccessor accessor = Fakes.of(ConfigAccessor.class, config);
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getConnectionOf", args -> connections.get((UUID) args[0]));
        answers.put("getVoiceChatDistance", args -> 48.0);
        answers.put("getServerConfig", args -> accessor);
        answers.put("getPlayersInRange", args -> {
            askedDistances.add((Double) args[2]);
            List<ServerPlayer> matching = new ArrayList<>();
            for (ServerPlayer candidate : inRange) {
                if (((Predicate<ServerPlayer>) args[3]).test(candidate)) matching.add(candidate);
            }
            return matching;
        });
        return Fakes.of(VoicechatServerApi.class, answers);
    }
}
