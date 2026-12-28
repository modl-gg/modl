package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import gg.modl.minecraft.core.voice.AudienceSampleClock;
import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.voice.format.VoicePacketFlags;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

final class SvcAttachment implements VoiceAttachment, Consumer<Map<String, Object>> {
    private final Map<String, Object> holder;
    private final VoiceHost host;
    private final ForcedMute forcedMute;
    private final LongSupplier clock;
    private final AudienceSampleClock audienceClock = new AudienceSampleClock();
    private final Set<UUID> forced = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Predicate<UUID> gate = this::wantsMicrophone;
    private volatile @Nullable Runnable stopListening;
    private boolean detached;

    SvcAttachment(Map<String, Object> holder, VoiceHost host, ForcedMute forcedMute, LongSupplier clock) {
        this.holder = holder;
        this.host = host;
        this.forcedMute = forcedMute;
        this.clock = clock;
    }

    void start() {
        holder.put(SvcBridge.GATE, gate);
        holder.put(SvcBridge.TARGET, this);
        stopListening = host.roster().listen((player, muted) -> followRoster(player));
        VoicechatServerApi api = api();
        for (UUID player : host.onlinePlayers()) {
            if (api != null && inVoice(api.getConnectionOf(player))) host.sessions().connected(player);
            followRoster(player);
        }
    }

    @Override
    public Set<VoiceCapability> capabilities() {
        Set<VoiceCapability> capabilities = EnumSet.of(VoiceCapability.MUTE, VoiceCapability.AUDIENCE, VoiceCapability.CAPTURE);
        if (forcedMute.available()) capabilities.add(VoiceCapability.NATIVE_MUTE_INDICATOR);
        return capabilities;
    }

    @Override
    public void detach() {
        holder.remove(SvcBridge.TARGET, this);
        holder.remove(SvcBridge.GATE, gate);
        Runnable stop = stopListening;
        stopListening = null;
        if (stop != null) stop.run();
        synchronized (forced) {
            for (UUID player : forced.toArray(new UUID[0])) applyForcedMute(player, false);
            detached = true;
        }
    }

    @Override
    public void accept(Map<String, Object> event) {
        Object kind = event.get(SvcBridge.EVENT);
        Object player = event.get(SvcBridge.PLAYER);
        if (!(player instanceof UUID)) return;
        UUID uuid = (UUID) player;
        if (SvcBridge.MICROPHONE.equals(kind)) {
            onMicrophone(uuid, event);
        } else if (SvcBridge.CONNECTED.equals(kind)) {
            host.sessions().connected(uuid);
            forgetPlayersWhoLeft();
            restateMute(uuid);
        } else if (SvcBridge.DISCONNECTED.equals(kind)) {
            host.sessions().disconnected(uuid);
            audienceClock.forget(uuid);
            if (!host.onlinePlayers().contains(uuid)) forced.remove(uuid);
        }
    }

    private void forgetPlayersWhoLeft() {
        if (forced.isEmpty()) return;
        Set<UUID> online = new HashSet<>(host.onlinePlayers());
        forced.removeIf(player -> !online.contains(player));
    }

    private boolean wantsMicrophone(UUID speaker) {
        return isMuted(speaker) || host.evidence().wantsPackets(speaker);
    }

    private static boolean inVoice(@Nullable VoicechatConnection connection) {
        return connection != null && connection.isConnected() && !connection.isDisabled();
    }

    private void onMicrophone(UUID speaker, Map<String, Object> event) {
        long now = clock.getAsLong();
        if (host.roster().isMuted(speaker, now)) {
            Object cancel = event.get(SvcBridge.CANCEL);
            if (cancel instanceof Runnable) ((Runnable) cancel).run();
            host.mutedSpeakers().speakingWhileMuted(speaker);
            return;
        }
        VoiceEvidenceTap evidence = host.evidence();
        if (!evidence.wantsPackets(speaker)) return;
        boolean whispering = Boolean.TRUE.equals(event.get(SvcBridge.WHISPERING));
        Object opus = event.get(SvcBridge.OPUS);
        if (opus instanceof byte[]) {
            evidence.onPacket(speaker, (byte[]) opus, whispering ? VoicePacketFlags.WHISPER : VoicePacketFlags.NONE);
        }
        if (evidence.wantsAudience(speaker)) sampleAudience(evidence, speaker, whispering, now);
    }

    private void sampleAudience(VoiceEvidenceTap evidence, UUID speaker, boolean whispering, long now) {
        VoicechatServerApi api = api();
        if (api == null) return;
        Object key = SvcAudienceSampler.audienceKey(api.getConnectionOf(speaker));
        if (!audienceClock.due(speaker, now, whispering, key)) return;
        evidence.onAudience(speaker, SvcAudienceSampler.listeners(api, speaker, whispering, host.onlinePlayers()),
                VoiceEvidenceTap.groupHash(key instanceof UUID ? (UUID) key : null));
    }

    private void followRoster(UUID player) {
        synchronized (forced) {
            boolean muted = isMuted(player);
            if (muted || forced.contains(player)) applyForcedMute(player, muted);
        }
    }

    private void restateMute(UUID player) {
        synchronized (forced) {
            applyForcedMute(player, isMuted(player));
        }
    }

    private boolean isMuted(UUID player) {
        return host.roster().isMuted(player, clock.getAsLong());
    }

    private void applyForcedMute(UUID player, boolean muted) {
        if (detached || !forcedMute.available()) return;
        VoicechatServerApi api = api();
        Object bridge = holder.get(SvcBridge.BRIDGE);
        if (api == null || bridge == null) return;
        try {
            forcedMute.set(api, bridge, player, muted);
            if (muted) {
                forced.add(player);
            } else {
                forced.remove(player);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            host.logger().debug("[voice] Simple Voice Chat refused the native mute of " + player + ": " + failure);
        }
    }

    private @Nullable VoicechatServerApi api() {
        Object api = holder.get(SvcBridge.API);
        return api instanceof VoicechatServerApi ? (VoicechatServerApi) api : null;
    }
}
