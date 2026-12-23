package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.Event;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import gg.modl.minecraft.core.voice.VoiceBridges;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvcBridgeRegistryTest {
    private final Map<String, Object> holder = VoiceBridges.holder(SvcBridge.BRIDGE_NAME);

    @BeforeEach
    @AfterEach
    void clearTheJvmHolder() {
        holder.clear();
    }

    @Test
    void aModlOnlyReloadKeepsTheRegisteredBridge() {
        List<VoicechatPlugin> registered = new ArrayList<>();
        BukkitVoicechatService service = registered::add;
        assertTrue(SvcBridgeRegistry.registerWith(holder, service));
        Object bridge = holder.get(SvcBridge.BRIDGE);
        assertFalse(SvcBridgeRegistry.registerWith(holder, service));
        assertEquals(1, registered.size());
        assertSame(bridge, holder.get(SvcBridge.BRIDGE));
    }

    @Test
    void aNewVoiceChatServiceGetsANewBridge() {
        List<VoicechatPlugin> first = new ArrayList<>();
        List<VoicechatPlugin> second = new ArrayList<>();
        SvcBridgeRegistry.registerWith(holder, (BukkitVoicechatService) first::add);
        holder.put(SvcBridge.API, new Object());
        assertTrue(SvcBridgeRegistry.registerWith(holder, (BukkitVoicechatService) second::add));
        assertEquals(1, second.size());
        assertNotSame(first.get(0), second.get(0));
        assertFalse(holder.containsKey(SvcBridge.API));
    }

    @Test
    void aBridgeFromAClosedLoaderForwardsToTheCurrentTarget() throws Exception {
        Map<Class<?>, Consumer<Event>> handlers = new HashMap<>();
        URL classes = SvcBridge.class.getProtectionDomain().getCodeSource().getLocation();
        try (ChildFirstLoader previousModl = new ChildFirstLoader(classes, SvcBridge.class.getClassLoader())) {
            Class<?> bridgeType = previousModl.loadClass(SvcBridge.class.getName());
            assertNotSame(SvcBridge.class, bridgeType);
            VoicechatPlugin bridge = (VoicechatPlugin) bridgeType.getConstructor().newInstance();
            bridge.registerEvents(recording(handlers));
        }
        List<Map<String, Object>> received = new ArrayList<>();
        holder.put(SvcBridge.TARGET, (Consumer<Map<String, Object>>) received::add);
        UUID speaker = UUID.randomUUID();
        AtomicBoolean cancelled = new AtomicBoolean();
        handlers.get(MicrophonePacketEvent.class).accept(microphone(speaker, cancelled));

        assertEquals(1, received.size());
        Map<String, Object> event = received.get(0);
        assertEquals(SvcBridge.MICROPHONE, event.get(SvcBridge.EVENT));
        assertEquals(speaker, event.get(SvcBridge.PLAYER));
        assertEquals(true, event.get(SvcBridge.WHISPERING));
        ((Runnable) event.get(SvcBridge.CANCEL)).run();
        assertTrue(cancelled.get());
    }

    private static EventRegistration recording(Map<Class<?>, Consumer<Event>> handlers) {
        return new EventRegistration() {
            @Override
            @SuppressWarnings("unchecked")
            public <T extends Event> void registerEvent(Class<T> type, Consumer<T> handler, int priority) {
                handlers.put(type, event -> handler.accept((T) event));
            }
        };
    }

    private static MicrophonePacketEvent microphone(UUID speaker, AtomicBoolean cancelled) {
        Map<String, Function<Object[], Object>> player = Fakes.answers();
        player.put("getUuid", args -> speaker);
        ServerPlayer serverPlayer = Fakes.of(ServerPlayer.class, player);
        Map<String, Function<Object[], Object>> connection = Fakes.answers();
        connection.put("getPlayer", args -> serverPlayer);
        VoicechatConnection sender = Fakes.of(VoicechatConnection.class, connection);
        Map<String, Function<Object[], Object>> packet = Fakes.answers();
        packet.put("isWhispering", args -> true);
        packet.put("getOpusEncodedData", args -> new byte[] {1, 2, 3});
        MicrophonePacket microphonePacket = Fakes.of(MicrophonePacket.class, packet);
        Map<String, Function<Object[], Object>> event = Fakes.answers();
        event.put("getSenderConnection", args -> sender);
        event.put("getPacket", args -> microphonePacket);
        event.put("cancel", args -> {
            cancelled.set(true);
            return true;
        });
        return Fakes.of(MicrophonePacketEvent.class, event);
    }

    private static final class ChildFirstLoader extends URLClassLoader {
        private static final String OWN_PACKAGE = SvcBridge.class.getPackage().getName() + ".";

        private ChildFirstLoader(URL classes, ClassLoader parent) {
            super(new URL[] {classes}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                if (!name.startsWith(OWN_PACKAGE)) return super.loadClass(name, resolve);
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) loaded = findClass(name);
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        }
    }
}
