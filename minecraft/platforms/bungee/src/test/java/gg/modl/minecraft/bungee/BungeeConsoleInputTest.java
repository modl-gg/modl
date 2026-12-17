package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class BungeeConsoleInputTest {
    @Test
    void aProxyWithoutTheConsoleLoopIsAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        BungeeConsoleInput.probe(new URLClassLoader(new URL[0], null), logger);

        verify(logger).warning(ConsoleInputNotice.MESSAGE);
    }

    @Test
    void aProxyWithTheConsoleLoopIsNotAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        BungeeConsoleInput.probe(BungeeConsoleInputTest.class.getClassLoader(), logger);

        verify(logger, never()).warning(anyString());
    }
}
