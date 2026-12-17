package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class BungeeConsoleInputTest {
    private static final String PLUGIN_MANAGER = "net.md_5.bungee.api.plugin.PluginManager";
    private static final String LAUNCHER = "net.md_5.bungee.BungeeCordLauncher";
    private static final String WATERFALL_CONSOLE = "io.github.waterfallmc.waterfall.console.WaterfallConsole";
    private static final String TERMINAL_CONSOLE = "net.minecrell.terminalconsole.SimpleTerminalConsole";
    private static final StackTraceElement[] ENABLED_BY_THE_LAUNCHER = {
            frame("net.md_5.bungee.api.plugin.PluginManager", "enablePlugins"), frame("net.md_5.bungee.BungeeCord", "start"),
            frame(LAUNCHER, "main")};

    @Test
    void bungeeCordReadsItsConsoleInTheLauncher() {
        assertTrue(BungeeConsoleInput.recognizes(without(WATERFALL_CONSOLE, TERMINAL_CONSOLE), ENABLED_BY_THE_LAUNCHER));
    }

    @Test
    void waterfallAndItsForksReadTheirConsoleInWaterfallsConsole() {
        assertTrue(BungeeConsoleInput.recognizes(without(), ENABLED_BY_THE_LAUNCHER));
    }

    @Test
    void anotherTerminalConsoleIsNotRecognized() {
        PluginLogger logger = mock(PluginLogger.class);

        BungeeConsoleInput.probe(without(WATERFALL_CONSOLE), ENABLED_BY_THE_LAUNCHER, logger);

        verify(logger).warning(ConsoleInputNotice.PROXY.message());
    }

    @Test
    void aProxyThatTheLauncherDidNotStartIsAnnounced() {
        assertFalse(BungeeConsoleInput.recognizes(without(), new StackTraceElement[] {frame("com.example.Bootstrap", "main")}));
    }

    @Test
    void aProxyWithoutThePluginManagerIsAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        BungeeConsoleInput.probe(new URLClassLoader(new URL[0], null), ENABLED_BY_THE_LAUNCHER, logger);

        verify(logger).warning(ConsoleInputNotice.PROXY.message());
    }

    @Test
    void aRecognizedProxyIsNotAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        BungeeConsoleInput.probe(without(), ENABLED_BY_THE_LAUNCHER, logger);

        verify(logger, never()).warning(anyString());
    }

    @Test
    void aLineTypedInWaterfallsConsoleIsTheConsoleInput() {
        BungeeConsoleInput waterfall = new BungeeConsoleInput(() -> new StackTraceElement[] {
                frame("revxrsal.commands.bungee.BungeeCommand", "execute"), frame(PLUGIN_MANAGER, "dispatchCommand"),
                frame(WATERFALL_CONSOLE, "runCommand"), frame(TERMINAL_CONSOLE, "processInput"), frame(LAUNCHER, "main")});

        assertEquals(ConsoleDispatch.CONSOLE_INPUT, waterfall.dispatch());
    }

    @Test
    void aDispatchFromAnotherTerminalConsoleIsNotTheConsoleInput() {
        BungeeConsoleInput other = new BungeeConsoleInput(() -> new StackTraceElement[] {
                frame(PLUGIN_MANAGER, "dispatchCommand"), frame("com.example.WebConsole", "runCommand"),
                frame(TERMINAL_CONSOLE, "processInput"), frame(LAUNCHER, "main")});

        assertEquals(ConsoleDispatch.OTHER, other.dispatch());
    }

    private static ClassLoader without(String... hidden) {
        Set<String> names = new HashSet<>(Arrays.asList(hidden));
        return new ClassLoader(BungeeConsoleInputTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (names.contains(name)) throw new ClassNotFoundException(name);
                return super.loadClass(name, resolve);
            }
        };
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }
}
