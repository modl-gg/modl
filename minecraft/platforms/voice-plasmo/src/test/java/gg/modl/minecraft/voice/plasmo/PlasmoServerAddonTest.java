package gg.modl.minecraft.voice.plasmo;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import su.plo.voice.api.encryption.Encryption;
import su.plo.voice.api.event.EventBus;
import su.plo.voice.api.server.PlasmoVoiceServer;
import su.plo.voice.api.server.player.VoiceServerPlayer;
import su.plo.voice.api.server.player.VoiceServerPlayerManager;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlasmoServerAddonTest {
    private final RecordingVoiceHost host = new RecordingVoiceHost();
    private final List<Class<?>> registered = new ArrayList<>();
    private final List<Object> unregistered = new ArrayList<>();
    private final VoiceServerPlayer online = PlasmoPlayers.at(UUID.randomUUID(), PlasmoPlayers.OVERWORLD, 0);
    private final PlasmoServerAddon addon = new PlasmoServerAddon(host, () -> 1_000L);

    @Test
    void theAddonListensForMutesAndForListenersUntilItShutsDown() throws ReflectiveOperationException {
        useServer(Fakes.of(Encryption.class, Fakes.answers()));

        addon.onAddonInitialize();
        assertEquals(Arrays.asList(PlasmoMuteListener.class, PlasmoAudienceListener.class), registered);
        assertEquals(Collections.singletonList(online.getInstance().getUuid()), host.connected);
        assertTrue(addon.initialized());
        assertTrue(addon.decrypting());
        assertNotNull(host.decryptor);

        addon.onAddonShutdown();
        assertEquals(Collections.singletonList(addon), unregistered);
        assertFalse(addon.initialized());
        assertFalse(addon.decrypting());
        assertNull(host.decryptor);
    }

    @Test
    void aServerWithoutEncryptionSaysThatEvidenceIsOff() throws ReflectiveOperationException {
        useServer(null);

        addon.onAddonInitialize();

        assertTrue(addon.initialized());
        assertFalse(addon.decrypting());
        assertEquals(Collections.singletonList(PlasmoServerAddon.ENCRYPTION_UNAVAILABLE), host.warnings);
    }

    private void useServer(@Nullable Encryption encryption) throws ReflectiveOperationException {
        Map<String, Function<Object[], Object>> bus = Fakes.answers();
        bus.put("register", args -> {
            registered.add(args[1].getClass());
            return null;
        });
        bus.put("unregister", args -> {
            unregistered.add(args[0]);
            return null;
        });
        EventBus events = Fakes.of(EventBus.class, bus);
        Map<String, Function<Object[], Object>> manager = Fakes.answers();
        manager.put("getPlayers", args -> Collections.singletonList(online));
        VoiceServerPlayerManager players = Fakes.of(VoiceServerPlayerManager.class, manager);
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getEventBus", args -> events);
        answers.put("getPlayerManager", args -> players);
        answers.put("getDefaultEncryption", args -> encryption);
        Field injected = PlasmoServerAddon.class.getDeclaredField("voiceServer");
        injected.setAccessible(true);
        injected.set(addon, Fakes.of(PlasmoVoiceServer.class, answers));
    }
}
