package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import gg.modl.minecraft.core.voice.AudienceSampleClock;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

final class SvcAudienceSampler {
    static final String WHISPER_DISTANCE_KEY = "whisper_distance";

    private SvcAudienceSampler() {
    }

    static Object audienceKey(@Nullable VoicechatConnection sender) {
        Group group = sender == null ? null : sender.getGroup();
        return group == null ? "" : group.getId();
    }

    static Set<UUID> listeners(VoicechatServerApi api, UUID speaker, boolean whispering, Collection<UUID> online) {
        Set<UUID> listeners = new LinkedHashSet<>();
        VoicechatConnection sender = api.getConnectionOf(speaker);
        if (sender == null) return listeners;
        Group group = sender.getGroup();
        if (group != null) addGroupMembers(api, speaker, group, online, listeners);
        if (group == null || Group.Type.OPEN.equals(group.getType())) {
            addInRange(api, sender, group, distance(api, whispering), listeners);
        }
        return listeners;
    }

    private static void addGroupMembers(VoicechatServerApi api, UUID speaker, Group group, Collection<UUID> online,
                                        Set<UUID> listeners) {
        for (UUID candidate : online) {
            if (listeners.size() >= AudienceSampleClock.MAX_LISTENERS) return;
            if (candidate.equals(speaker)) continue;
            VoicechatConnection connection = api.getConnectionOf(candidate);
            if (connection == null || !hears(connection)) continue;
            Group candidateGroup = connection.getGroup();
            if (candidateGroup != null && candidateGroup.getId().equals(group.getId())) listeners.add(candidate);
        }
    }

    private static void addInRange(VoicechatServerApi api, VoicechatConnection sender, @Nullable Group senderGroup,
                                   double distance, Set<UUID> listeners) {
        ServerPlayer speaker = sender.getPlayer();
        UUID speakerId = speaker.getUuid();
        Collection<ServerPlayer> inRange = api.getPlayersInRange(speaker.getServerLevel(), speaker.getPosition(), distance,
                candidate -> !candidate.getUuid().equals(speakerId));
        for (ServerPlayer candidate : inRange) {
            if (listeners.size() >= AudienceSampleClock.MAX_LISTENERS) return;
            VoicechatConnection connection = api.getConnectionOf(candidate.getUuid());
            if (connection == null || !hears(connection)) continue;
            Group candidateGroup = connection.getGroup();
            if (candidateGroup != null) {
                if (senderGroup != null && candidateGroup.getId().equals(senderGroup.getId())) continue;
                if (Group.Type.ISOLATED.equals(candidateGroup.getType())) continue;
            }
            listeners.add(candidate.getUuid());
        }
    }

    private static boolean hears(VoicechatConnection connection) {
        return connection.isConnected() && !connection.isDisabled();
    }

    private static double distance(VoicechatServerApi api, boolean whispering) {
        double normal = api.getVoiceChatDistance();
        if (!whispering) return normal;
        return api.getServerConfig().getDouble(WHISPER_DISTANCE_KEY, normal / 2);
    }
}
