package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.command.ModdedCommands;
import gg.modl.minecraft.modded.adapter.compat.TestPlayers;
import gg.modl.minecraft.modded.adapter.menu.ModdedMenus;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModdedPlatformPlayerTasksTest {
    private static final PluginLogger LOGGER =
            PluginLogger.fromJul(Logger.getLogger(ModdedPlatformPlayerTasksTest.class.getName()));

    private final UUID playerId = UUID.randomUUID();
    private final MinecraftServer running = mock(MinecraftServer.class);
    private final ModdedServer server = new ModdedServer(LOGGER);
    private final ModdedPlatform platform = new ModdedPlatform(server, mock(ModdedCommands.class), mock(ModdedMenus.class),
            LOGGER, new File("build"), "test", mock(ModdedLoader.class), 20, ProxyForwarding.NONE);

    @BeforeAll
    static void bootstrapTheGame() {
        GameBootstrap.run();
    }

    @BeforeEach
    void startTheServer() {
        when(running.isSameThread()).thenReturn(true);
        server.attach(running);
    }

    @Test
    void theActionBarIsSentAsTheOverlayMessage() {
        ServerPlayer player = joined();

        platform.sendActionBar(playerId, ChatText.literal("Muted in voice chat"));

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(player).sendSystemMessage(sent.capture(), eq(true));
        assertEquals("Muted in voice chat", sent.getValue().getString());
    }

    @Test
    void aPlayerTaskRunsWhileThePlayerIsOnlineAndIsDroppedOnceTheyLeft() {
        ServerPlayer player = joined();
        List<String> ran = new ArrayList<>();

        platform.runForPlayer(playerId, () -> ran.add("online"));
        server.left(player);
        platform.runForPlayer(playerId, () -> ran.add("left"));

        assertEquals(Collections.singletonList("online"), ran);
    }

    @Test
    void aPlayerTaskQueuedFromAnotherThreadIsDroppedWhenThePlayerLeavesBeforeItRuns() {
        ServerPlayer player = joined();
        when(running.isSameThread()).thenReturn(false);
        List<String> ran = new ArrayList<>();

        platform.runForPlayer(playerId, () -> ran.add("late"));
        ArgumentCaptor<Runnable> queued = ArgumentCaptor.forClass(Runnable.class);
        verify(running).execute(queued.capture());
        server.left(player);
        queued.getValue().run();

        assertTrue(ran.isEmpty());
    }

    private ServerPlayer joined() {
        ServerPlayer player = TestPlayers.withId(playerId);
        ServerGamePacketListenerImpl connection = mock(ServerGamePacketListenerImpl.class);
        connection.player = player;
        player.connection = connection;
        server.joined(player);
        return player;
    }
}
