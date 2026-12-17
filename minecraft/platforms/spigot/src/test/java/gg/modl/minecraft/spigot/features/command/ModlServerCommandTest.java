package gg.modl.minecraft.spigot.features.command;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.spigot.TestChats;
import gg.modl.minecraft.spigot.ReceivedChat;
import gg.modl.minecraft.spigot.command.CommandBlockExecutors;
import gg.modl.minecraft.spigot.command.SignCommands;
import gg.modl.minecraft.spigot.command.SpigotCommandOrigins;
import gg.modl.minecraft.spigot.command.TestOnlinePlayers;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModlServerCommandTest {
    private static final String[] RELOAD = {"reload"};

    private final FeaturesReloadPresenter presenter = mock(FeaturesReloadPresenter.class);
    private final TestOnlinePlayers online = new TestOnlinePlayers();
    private final ModlServerCommand command = new ModlServerCommand(presenter,
            new SpigotCommandOrigins(CommandBlockExecutors.withoutExecuteAs(), SignCommands.byFrames(), online), TestChats.chat());

    ModlServerCommandTest() {
        when(presenter.noPermission()).thenReturn(ChatText.literal("no permission"));
    }

    @Test
    void playersWithThePermissionAndRconReload() {
        Player player = permitted(online.join(UUID.randomUUID()));

        command.onCommand(player, mock(Command.class), "modlserver", RELOAD);
        command.onCommand(permitted(mock(RemoteConsoleCommandSender.class)), mock(Command.class), "modlserver", RELOAD);

        verify(presenter, times(2)).reload(any());
    }

    @Test
    void commandBlocksAndOtherPluginsCannotReloadEvenWithThePermission() {
        BlockCommandSender commandBlock = permitted(mock(BlockCommandSender.class));
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(Material.COMMAND);
        when(commandBlock.getBlock()).thenReturn(block);
        ConsoleCommandSender pluginConsole = permitted(mock(ConsoleCommandSender.class));

        command.onCommand(commandBlock, mock(Command.class), "modlserver", RELOAD);
        command.onCommand(pluginConsole, mock(Command.class), "modlserver", RELOAD);

        verify(commandBlock).sendMessage("no permission");
        verify(pluginConsole).sendMessage("no permission");
        verify(presenter, never()).reload(any());
    }

    @Test
    void aPlayerWithoutThePermissionCannotReload() {
        Player player = online.join(UUID.randomUUID());
        ReceivedChat received = ReceivedChat.of(player);

        command.onCommand(player, mock(Command.class), "modlserver", RELOAD);

        assertEquals(List.of("no permission"), received.plainLines());
        verify(presenter, never()).reload(any());
    }

    @Test
    void aFakePlayerWithThePermissionCannotReload() {
        Player npc = permitted(TestOnlinePlayers.notConnected(UUID.randomUUID()));
        ReceivedChat received = ReceivedChat.of(npc);

        command.onCommand(npc, mock(Command.class), "modlserver", RELOAD);

        assertEquals(List.of("no permission"), received.plainLines());
        verify(presenter, never()).reload(any());
    }

    private static <T extends CommandSender> T permitted(T sender) {
        when(sender.hasPermission("modl.server.reload")).thenReturn(true);
        return sender;
    }
}
