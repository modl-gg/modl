package gg.modl.minecraft.spigot.features.command;

import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.spigot.TestChats;
import gg.modl.minecraft.spigot.ReceivedChat;
import gg.modl.minecraft.spigot.command.CommandBlockExecutors;
import gg.modl.minecraft.spigot.command.SignCommands;
import gg.modl.minecraft.spigot.command.SpigotCommandOrigins;
import gg.modl.minecraft.spigot.command.TestOnlinePlayers;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SMART_NULLS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProxyCmdCommandTest {
    private static final String[] ARGS = {"blacklist", "Owner", "x"};

    private final FeaturesLocaleManager locale = mock(FeaturesLocaleManager.class, RETURNS_SMART_NULLS);
    private final CoreLink coreLink = mock(CoreLink.class);
    private final FeatureScheduler scheduler = mock(FeatureScheduler.class);
    private final ConsoleCommandSender serverConsole = mock(ConsoleCommandSender.class);
    private final TestOnlinePlayers online = new TestOnlinePlayers();
    private final ProxyCmdCommand command = new ProxyCmdCommand(locale, mock(PluginLogger.class), scheduler, coreLink,
            new SpigotCommandOrigins(CommandBlockExecutors.withoutExecuteAs(), SignCommands.byFrames(), online), () -> serverConsole, TestChats.chat());

    ProxyCmdCommandTest() {
        when(locale.text(anyString(), any())).thenReturn(ChatText.empty());
        when(locale.text("command.proxycmd.console_only")).thenReturn(ChatText.literal("console only"));
        when(coreLink.isConnected()).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
    }

    @Test
    void commandBlocksAndPlayersCannotForwardCommands() {
        CommandSender commandBlock = mock(BlockCommandSender.class);
        Player player = online.join(UUID.randomUUID());
        ReceivedChat received = ReceivedChat.of(player);

        command.onCommand(commandBlock, mock(Command.class), "proxycmd", ARGS);
        command.onCommand(player, mock(Command.class), "proxycmd", ARGS);

        verify(commandBlock).sendMessage("console only");
        assertEquals(Collections.singletonList("console only"), received.plainLines());
        verify(coreLink, never()).send(any(), any());
    }

    @Test
    void theServerConsoleAndRconCanForwardCommands() {
        command.onCommand(mock(ConsoleCommandSender.class), mock(Command.class), "proxycmd", ARGS);
        command.onCommand(mock(RemoteConsoleCommandSender.class), mock(Command.class), "proxycmd", ARGS);

        verify(coreLink, times(2)).send(any(), any());
    }

    @Test
    void aRateLimitedCommandSaysSoInsteadOfBlamingTheConnection() {
        when(locale.text("command.proxycmd.rate_limited")).thenReturn(ChatText.literal("one per second"));
        doAnswer(invocation -> {
            invocation.<Consumer<MemberActionOutcome>>getArgument(1).accept(MemberActionOutcome.RATE_LIMITED);
            return null;
        }).when(coreLink).send(any(), any());
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        command.onCommand(console, mock(Command.class), "proxycmd", ARGS);

        verify(console).sendMessage("one per second");
    }

    @Test
    void aCommandTheProxyRefusesIsReportedAsRefused() {
        when(locale.text("command.proxycmd.refused", mapOf("command", "modl status"))).thenReturn(ChatText.literal("refused"));
        answerWith(MemberActionOutcome.DENIED);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        command.onCommand(console, mock(Command.class), "proxycmd", new String[]{"modl", "status"});

        verify(console).sendMessage("refused");
    }

    @Test
    void aCommandNoProxyRanIsReportedWithTheCommand() {
        when(locale.text("command.proxycmd.no_answer", mapOf("command", "modl status"))).thenReturn(ChatText.literal("no proxy ran it"));
        answerWith(MemberActionOutcome.NO_CORE);

        command.onCommand(serverConsole, mock(Command.class), "proxycmd", new String[]{"modl", "status"});

        verify(serverConsole).sendMessage("no proxy ran it");
    }

    @Test
    void rconIsToldAtOnceAndTheAnswerReachesTheServerConsole() {
        when(locale.text("command.proxycmd.forwarded", mapOf("command", "modl status"))).thenReturn(ChatText.literal("forwarded"));
        when(locale.text("command.proxycmd.refused", mapOf("command", "modl status"))).thenReturn(ChatText.literal("refused"));
        answerWith(MemberActionOutcome.DENIED);
        RemoteConsoleCommandSender rcon = mock(RemoteConsoleCommandSender.class);

        command.onCommand(rcon, mock(Command.class), "proxycmd", new String[]{"modl", "status"});

        verify(rcon).sendMessage("forwarded");
        verify(rcon, never()).sendMessage("refused");
        verify(serverConsole).sendMessage("refused");
    }

    @Test
    void theServerConsoleGetsTheAnswerWithoutAForwardingNotice() {
        when(locale.text("command.proxycmd.sent", mapOf("command", "modl"))).thenReturn(ChatText.literal("sent"));
        answerWith(MemberActionOutcome.ACCEPTED);

        command.onCommand(serverConsole, mock(Command.class), "proxycmd", new String[]{"modl"});

        verify(serverConsole).sendMessage("sent");
        verify(locale, never()).text(eq("command.proxycmd.forwarded"), any());
    }

    private void answerWith(MemberActionOutcome outcome) {
        doAnswer(invocation -> {
            invocation.<Consumer<MemberActionOutcome>>getArgument(1).accept(outcome);
            return null;
        }).when(coreLink).send(any(), any());
    }
}
