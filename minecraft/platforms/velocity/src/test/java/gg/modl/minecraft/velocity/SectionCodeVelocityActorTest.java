package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.util.PluginLogger;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SectionCodeVelocityActorTest {
    private static final String CONSOLE = "com.velocitypowered.proxy.console.VelocityConsole";
    private static final String PROXY_MAIN = "com.velocitypowered.proxy.Velocity";

    private final CommandSource source = mock(CommandSource.class);
    private final SectionCodeVelocityActor actor = actorOf(source, idleConsole());

    @Test
    void sectionCodedRepliesRenderAsColoursInsteadOfLiteralCodes() {
        actor.sendRawMessage("§aStaff mode enabled");

        assertEquals(Component.text("Staff mode enabled", NamedTextColor.GREEN), sent());
    }

    @Test
    void ampersandCodedRepliesRenderToo() {
        actor.sendRawMessage("&eClick to inspect");

        assertEquals(Component.text("Click to inspect", NamedTextColor.YELLOW), sent());
    }

    @Test
    void angleBracketsInUsageTextStayLiteral() {
        actor.sendRawMessage("&cUsage: /ban <player> [reason]");

        assertEquals(Component.text("Usage: /ban <player> [reason]", NamedTextColor.RED), sent());
    }

    @Test
    void theNetworkConsoleActorRendersSectionCodesToo() {
        CommandSource console = mock(ConsoleCommandSource.class);
        new VelocityNetworkConsoleActor(console, null, new NetworkConsoleRun()).sendRawMessage("\u00a7aSent to the proxy");

        ArgumentCaptor<ComponentLike> message = ArgumentCaptor.forClass(ComponentLike.class);
        verify(console).sendMessage(message.capture());
        assertEquals(Component.text("Sent to the proxy", NamedTextColor.GREEN), message.getValue().asComponent());
    }

    @Test
    void aCommandTypedInTheProxyConsoleIsTheServerConsole() {
        VelocityConsoleInput typing = console(frame("java.util.concurrent.CompletableFuture", "join"), frame(CONSOLE, "runCommand"),
                frame(CONSOLE, "processInput"), frame(PROXY_MAIN, "main"));

        assertEquals(CommandOrigin.serverConsole(), actorOf(mock(ConsoleCommandSource.class), typing).origin());
    }

    @Test
    void anotherPluginsConsoleCommandActsAsTheConsoleButNeverAsTheLocalConsole() {
        CommandOrigin origin = actorOf(mock(ConsoleCommandSource.class), idleConsole()).origin();

        assertEquals(CommandOrigin.indirectConsole(), origin);
        assertEquals(false, origin.isLocalConsole());
    }

    @Test
    void aConsoleWaitingForATabCompletionIsNotRunningACommand() {
        VelocityConsoleInput completing = console(frame("java.util.concurrent.CompletableFuture", "join"),
                frame(CONSOLE, "lambda$buildReader$0"), frame(PROXY_MAIN, "main"));

        assertEquals(CommandOrigin.indirectConsole(), actorOf(mock(ConsoleCommandSource.class), completing).origin());
    }

    @Test
    void theProxysConsoleThreadIsRecognized() {
        PluginLogger logger = mock(PluginLogger.class);

        idleConsole().probe(SectionCodeVelocityActorTest.class.getClassLoader(), logger);

        verify(logger, never()).warning(anyString());
    }

    @Test
    void aConsoleThreadThatTheProxyDidNotStartIsAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        console(frame("java.lang.Thread", "run")).probe(SectionCodeVelocityActorTest.class.getClassLoader(), logger);

        verify(logger).warning(ConsoleInputNotice.MESSAGE);
    }

    @Test
    void aPlayerIsThatPlayer() {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);

        SectionCodeVelocityActor actor = actorOf(player, idleConsole());

        assertEquals(CommandOrigin.player(id), actor.origin());
        assertEquals(id, actor.uniqueId());
    }

    @Test
    void anyOtherSourceIsUnrecognized() {
        assertEquals(CommandOrigin.unrecognized(), actorOf(source, idleConsole()).origin());
    }

    @Test
    void theNetworkConsoleActorIsTheNetworkConsole() {
        VelocityNetworkConsoleActor console = new VelocityNetworkConsoleActor(mock(ConsoleCommandSource.class), null,
                new NetworkConsoleRun());

        assertEquals(CommandOrigin.networkConsole(), CommandOrigin.of(console));
    }

    private static SectionCodeVelocityActor actorOf(CommandSource source, VelocityConsoleInput console) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, console), null);
    }

    private static VelocityConsoleInput idleConsole() {
        return console(frame("org.jline.reader.impl.LineReaderImpl", "readLine"), frame(PROXY_MAIN, "main"));
    }

    private static VelocityConsoleInput console(StackTraceElement... frames) {
        return new VelocityConsoleInput(() -> frames);
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }

    private Component sent() {
        ArgumentCaptor<ComponentLike> message = ArgumentCaptor.forClass(ComponentLike.class);
        verify(source).sendMessage(message.capture());
        return message.getValue().asComponent();
    }
}
