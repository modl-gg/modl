package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerConnectedEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import gg.modl.minecraft.core.voice.VoiceBridges;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

@ForgeVoicechatPlugin
public final class SvcBridge implements VoicechatPlugin {
    public static final String BRIDGE_NAME = "svc";
    public static final String PLUGIN_ID = "modl";
    public static final int MICROPHONE_PRIORITY = 100;

    public static final String BRIDGE = "bridge";
    public static final String SERVICE = "service";
    public static final String API = "api";
    public static final String TARGET = "target";
    public static final String GATE = "gate";
    public static final String EVENT = "event";
    public static final String PLAYER = "player";
    public static final String WHISPERING = "whispering";
    public static final String OPUS = "opus";
    public static final String CANCEL = "cancel";
    public static final String MICROPHONE = "microphone";
    public static final String CONNECTED = "connected";
    public static final String DISCONNECTED = "disconnected";

    static final List<Class<?>> RESOLVED_AT_CREATION = Arrays.asList(
            VoicechatApi.class, VoicechatServerApi.class, VoicechatConnection.class, ServerPlayer.class,
            EventRegistration.class, MicrophonePacketEvent.class, MicrophonePacket.class,
            PlayerConnectedEvent.class, PlayerDisconnectedEvent.class, VoicechatServerStartedEvent.class,
            Consumer.class, Predicate.class, HashMap.class, UUID.class, Boolean.class, Cancel.class);

    private final Map<String, Object> holder;

    public SvcBridge() {
        this(VoiceBridges.holder(BRIDGE_NAME));
    }

    SvcBridge(Map<String, Object> holder) {
        this.holder = holder;
        Cancel.load();
        holder.put(BRIDGE, this);
    }

    @Override
    public String getPluginId() {
        return PLUGIN_ID;
    }

    @Override
    public void initialize(VoicechatApi api) {
        if (api instanceof VoicechatServerApi) holder.put(API, api);
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone, MICROPHONE_PRIORITY);
        registration.registerEvent(PlayerConnectedEvent.class, this::onConnected);
        registration.registerEvent(PlayerDisconnectedEvent.class, this::onDisconnected);
        registration.registerEvent(VoicechatServerStartedEvent.class, this::onServerStarted);
    }

    private void onServerStarted(VoicechatServerStartedEvent event) {
        holder.put(API, event.getVoicechat());
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        Consumer<Map<String, Object>> target = target();
        VoicechatConnection sender = event.getSenderConnection();
        if (target == null || sender == null) return;
        UUID speaker = sender.getPlayer().getUuid();
        if (!wanted(speaker)) return;
        MicrophonePacket packet = event.getPacket();
        Map<String, Object> forwarded = new HashMap<>(8);
        forwarded.put(EVENT, MICROPHONE);
        forwarded.put(PLAYER, speaker);
        forwarded.put(WHISPERING, packet.isWhispering());
        forwarded.put(OPUS, packet.getOpusEncodedData());
        forwarded.put(CANCEL, new Cancel(event));
        target.accept(forwarded);
    }

    private void onConnected(PlayerConnectedEvent event) {
        VoicechatConnection connection = event.getConnection();
        if (connection != null) forward(CONNECTED, connection.getPlayer().getUuid());
    }

    private void onDisconnected(PlayerDisconnectedEvent event) {
        forward(DISCONNECTED, event.getPlayerUuid());
    }

    private void forward(String kind, UUID player) {
        Consumer<Map<String, Object>> target = target();
        if (target == null) return;
        Map<String, Object> forwarded = new HashMap<>(4);
        forwarded.put(EVENT, kind);
        forwarded.put(PLAYER, player);
        target.accept(forwarded);
    }

    @SuppressWarnings("unchecked")
    private boolean wanted(UUID speaker) {
        Object gate = holder.get(GATE);
        return !(gate instanceof Predicate) || ((Predicate<UUID>) gate).test(speaker);
    }

    @SuppressWarnings("unchecked")
    private @Nullable Consumer<Map<String, Object>> target() {
        Object current = holder.get(TARGET);
        return current instanceof Consumer ? (Consumer<Map<String, Object>>) current : null;
    }

    private static final class Cancel implements Runnable {
        private final MicrophonePacketEvent event;

        private Cancel(MicrophonePacketEvent event) {
            this.event = event;
        }

        private static void load() {
        }

        @Override
        public void run() {
            event.cancel();
        }
    }
}
