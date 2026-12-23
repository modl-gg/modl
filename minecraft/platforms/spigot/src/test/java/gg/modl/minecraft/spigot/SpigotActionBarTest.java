package gg.modl.minecraft.spigot;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.protocol.chat.ChatTypes;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.settings.PacketEventsSettings;
import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.command.SignCommands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpigotActionBarTest {
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger(SpigotActionBarTest.class.getName()));

    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final UUID playerId = UUID.randomUUID();

    @Test
    @SuppressWarnings("deprecation")
    void theSpigot188ApiSendsTheActionBarThroughPacketEvents() {
        Player player = mock(Player.class);
        User user = mock(User.class);
        PacketEventsAPI<?> api = mock(PacketEventsAPI.class);
        PlayerManager players = mock(PlayerManager.class);
        when(api.getPlayerManager()).thenReturn(players);
        when(api.getSettings()).thenReturn(new PacketEventsSettings());
        when(players.getUser(player)).thenReturn(user);
        try (MockedStatic<PacketEvents> packetEvents = mockStatic(PacketEvents.class)) {
            packetEvents.when(PacketEvents::getAPI).thenReturn(api);

            SpigotChat.detect(LOGGER).sendActionBar(player, ChatText.fromLegacy("&cMuted in voice chat"));
        }

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(user).sendMessage(sent.capture(), eq(ChatTypes.GAME_INFO));
        assertEquals("\u00a7cMuted in voice chat", LegacyComponentSerializer.legacySection().serialize(sent.getValue()));
        verify(player, never()).sendMessage(any(String.class));
    }

    @Test
    void paperAndFoliaSendTheActionBarThroughTheirComponentApi() throws NoSuchMethodException {
        PaperPlayer player = mock(PaperPlayer.class);
        SpigotChat chat = new SpigotChat(ChatComponents.detect(LOGGER),
                PaperPlayer.class.getMethod("sendActionBar", Component.class));

        chat.sendActionBar(player, ChatText.literal("Muted in voice chat"));

        verify(player).sendActionBar(Component.text("Muted in voice chat"));
    }

    @Test
    void aPlayerTaskRunsAtOnceOnTheMainThreadAndIsScheduledFromOtherThreads() {
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(plugin.isEnabled()).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        List<String> ran = new ArrayList<>();
        SpigotPlatform platform = platform();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);

            platform.runForPlayer(playerId, () -> ran.add("main"));

            bukkit.when(Bukkit::isPrimaryThread).thenReturn(false);
            platform.runForPlayer(playerId, () -> ran.add("scheduled"));
            platform.runForPlayer(UUID.randomUUID(), () -> ran.add("gone"));
        }

        ArgumentCaptor<Runnable> scheduled = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(eq(plugin), scheduled.capture());
        assertEquals(Collections.singletonList("main"), ran);
        scheduled.getValue().run();
        assertEquals(List.of("main", "scheduled"), ran);
    }

    @Test
    void aPlayerTaskForAPlayerWhoLeftBeforeTheTickIsDropped() {
        Player player = mock(Player.class);
        when(plugin.isEnabled()).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        List<String> ran = new ArrayList<>();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(player);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(false);

            platform().runForPlayer(playerId, () -> ran.add("late"));
        }

        ArgumentCaptor<Runnable> scheduled = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(eq(plugin), scheduled.capture());
        when(player.isOnline()).thenReturn(false);
        scheduled.getValue().run();
        assertTrue(ran.isEmpty());
    }

    private SpigotPlatform platform() {
        return new SpigotPlatform(plugin, Logger.getLogger(SpigotActionBarTest.class.getName()), new File("build"), "test",
                ProxyForwarding.NONE, TestChats.chat(), TestChats.disconnects(), SignCommands.byFrames());
    }

    public interface PaperPlayer extends Player {
        void sendActionBar(Component message);
    }
}
