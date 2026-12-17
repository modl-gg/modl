package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.CommandOrigin;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConsoleAwareBungeeActorTest {
    private static final String PLUGIN_MANAGER = "net.md_5.bungee.api.plugin.PluginManager";
    private static final String LAUNCHER = "net.md_5.bungee.BungeeCordLauncher";

    private final CommandSender console = mock(CommandSender.class);

    @Test
    void aPlayerIsThatPlayer() {
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);

        assertEquals(CommandOrigin.player(id), ConsoleAwareBungeeActor.originOf(player, console, typedAtTheConsole()));
    }

    @Test
    void aCommandTypedInTheProxyConsoleIsTheServerConsole() {
        assertEquals(CommandOrigin.serverConsole(), ConsoleAwareBungeeActor.originOf(console, console, typedAtTheConsole()));
    }

    @Test
    void aCommandTypedInTheConsoleThatRunsAnotherPluginsCommandStaysTheServerConsole() {
        BungeeConsoleInput macro = stack(frame("com.example.Macro", "run"), frame(PLUGIN_MANAGER, "dispatchCommand"),
                frame("com.example.Macro", "execute"), frame(PLUGIN_MANAGER, "dispatchCommand"), frame(LAUNCHER, "main"));

        assertEquals(CommandOrigin.serverConsole(), ConsoleAwareBungeeActor.originOf(console, console, macro));
    }

    @Test
    void anotherPluginsConsoleCommandActsAsTheConsoleButNeverAsTheLocalConsole() {
        BungeeConsoleInput scheduled = stack(frame(PLUGIN_MANAGER, "dispatchCommand"), frame("com.example.AntiCheat", "punish"),
                frame("java.lang.Thread", "run"));

        CommandOrigin origin = ConsoleAwareBungeeActor.originOf(console, console, scheduled);

        assertEquals(CommandOrigin.indirectConsole(), origin);
        assertEquals(false, origin.isLocalConsole());
    }

    @Test
    void aPluginDispatchingWhileTheProxyStartsIsNotTheConsoleInput() {
        BungeeConsoleInput enabling = stack(frame(PLUGIN_MANAGER, "dispatchCommand"), frame("com.example.Plugin", "onEnable"),
                frame("net.md_5.bungee.api.plugin.PluginManager", "enablePlugins"), frame("net.md_5.bungee.BungeeCord", "start"),
                frame(LAUNCHER, "main"));

        assertEquals(CommandOrigin.indirectConsole(), ConsoleAwareBungeeActor.originOf(console, console, enabling));
    }

    @Test
    void anyOtherSenderIsUnrecognized() {
        assertEquals(CommandOrigin.unrecognized(),
                ConsoleAwareBungeeActor.originOf(mock(CommandSender.class), console, typedAtTheConsole()));
    }

    private static BungeeConsoleInput typedAtTheConsole() {
        return stack(frame("revxrsal.commands.bungee.BungeeCommand", "execute"), frame(PLUGIN_MANAGER, "dispatchCommand"),
                frame(PLUGIN_MANAGER, "dispatchCommand"), frame(LAUNCHER, "main"));
    }

    private static BungeeConsoleInput stack(StackTraceElement... frames) {
        return new BungeeConsoleInput(() -> frames);
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }
}
