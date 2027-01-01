package gg.modl.minecraft.spigot.features.handler;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.freeze.FrozenPlayers;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.spigot.TestChats;
import gg.modl.minecraft.spigot.ReceivedChat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberChatGuardTest {

    @Test
    void frozenChatIsCancelledWithoutASecondFrozenChatLine() {
        FakeFrozenPlayers frozenPlayers = new FakeFrozenPlayers();
        MemberChatGuard handler = new MemberChatGuard(
                mock(JavaPlugin.class), mock(FeaturesLocaleManager.class), frozenPlayers, nobodyMuted(), TestChats.chat());

        Player frozenPlayer = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(frozenPlayer);
        UUID frozenUuid = UUID.randomUUID();
        when(frozenPlayer.getUniqueId()).thenReturn(frozenUuid);
        frozenPlayers.frozen.add(frozenUuid);

        AsyncPlayerChatEvent event = mock(AsyncPlayerChatEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            handler.onChat(event);

            bukkit.verifyNoInteractions();
        }

        verify(event).setCancelled(true);
        verify(frozenPlayer, never()).sendMessage(anyString());
        assertTrue(received.messages().isEmpty());
    }

    @Test
    void chatOfPlayersWhoAreNotFrozenPasses() {
        MemberChatGuard handler = new MemberChatGuard(
                mock(JavaPlugin.class), mock(FeaturesLocaleManager.class), new FakeFrozenPlayers(), nobodyMuted(), TestChats.chat());

        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        AsyncPlayerChatEvent event = mock(AsyncPlayerChatEvent.class);
        when(event.getPlayer()).thenReturn(player);

        handler.onChat(event);

        verify(event, never()).setCancelled(anyBoolean());
    }

    @Test
    void frozenPlayerCannotRunCommands() {
        FeaturesLocaleManager localeManager = mock(FeaturesLocaleManager.class);
        FakeFrozenPlayers frozenPlayers = new FakeFrozenPlayers();
        MemberChatGuard handler = new MemberChatGuard(
                mock(JavaPlugin.class), localeManager, frozenPlayers, nobodyMuted(), TestChats.chat());

        Player frozenPlayer = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(frozenPlayer);
        UUID frozenUuid = UUID.randomUUID();
        when(frozenPlayer.getUniqueId()).thenReturn(frozenUuid);
        when(localeManager.text("freeze.no_commands")).thenReturn(ChatText.literal("No commands while frozen"));
        frozenPlayers.frozen.add(frozenUuid);

        PlayerCommandPreprocessEvent event = mock(PlayerCommandPreprocessEvent.class);
        when(event.getPlayer()).thenReturn(frozenPlayer);

        handler.onCommand(event);

        verify(event).setCancelled(true);
        assertEquals(Collections.singletonList("No commands while frozen"), received.plainLines());
    }

    @Test
    void aMutedCommandIsRefusedWithTheMuteMessageOnce() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        MutedCommandGuard muted = nobodyMuted();
        when(muted.refusal(uuid, "/tell tigerbong hi")).thenReturn(ChatText.literal("You are muted"));
        MemberChatGuard handler = new MemberChatGuard(
                mock(JavaPlugin.class), mock(FeaturesLocaleManager.class), new FakeFrozenPlayers(), muted, TestChats.chat());
        PlayerCommandPreprocessEvent refused = new PlayerCommandPreprocessEvent(player, "/tell tigerbong hi", new HashSet<>());
        PlayerCommandPreprocessEvent allowed = new PlayerCommandPreprocessEvent(player, "/spawn", new HashSet<>());

        handler.onCommand(refused);
        handler.onCommand(allowed);

        assertTrue(refused.isCancelled());
        assertFalse(allowed.isCancelled());
        assertEquals(Collections.singletonList("You are muted"), received.plainLines());
    }

    @Test
    void chatTheProxyAlreadyRefusedIsNotHandledAgain() throws NoSuchMethodException {
        EventHandler handler = MemberChatGuard.class
                .getMethod("onChat", AsyncPlayerChatEvent.class).getAnnotation(EventHandler.class);

        assertTrue(handler.ignoreCancelled());
    }

    @Test
    void commandsAreCheckedBeforeOtherPluginsActOnThemUnlessTheProxyAlreadyRefused() throws NoSuchMethodException {
        EventHandler handler = MemberChatGuard.class
                .getMethod("onCommand", PlayerCommandPreprocessEvent.class).getAnnotation(EventHandler.class);

        assertTrue(handler.ignoreCancelled());
        assertEquals(EventPriority.LOWEST, handler.priority());
    }

    @Test
    void unregisteringRemovesTheGuard() {
        MemberChatGuard guard = new MemberChatGuard(mock(JavaPlugin.class),
                mock(FeaturesLocaleManager.class), new FakeFrozenPlayers(), nobodyMuted(), TestChats.chat());
        RegisteredListeners.register(guard, PlayerCommandPreprocessEvent.getHandlerList());

        guard.unregister();

        assertFalse(RegisteredListeners.isRegistered(guard, PlayerCommandPreprocessEvent.getHandlerList()));
    }

    private static MutedCommandGuard nobodyMuted() {
        return mock(MutedCommandGuard.class);
    }

    private static final class FakeFrozenPlayers implements FrozenPlayers {
        private final Set<UUID> frozen = new HashSet<>();

        @Override
        public boolean isFrozen(UUID uuid) {
            return frozen.contains(uuid);
        }

        @Override
        public Set<UUID> frozenPlayers() {
            return new HashSet<>(frozen);
        }
    }
}
