package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import net.minecraft.server.dedicated.DedicatedServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DispatchFramesTest {
    private static final ClassLoader NO_SERVER_CLASSES = new URLClassLoader(new URL[0], null);

    @Test
    void aMojangMappedServerIsFullyRecognized() {
        assertEquals(Collections.emptyList(), DispatchFrames.unrecognized(Object.class, DedicatedServer.class.getClassLoader()));
    }

    @Test
    void aLegacyCraftServerProvidesTheConsoleInput() {
        assertEquals(Arrays.asList("sign", "command dispatcher", "data pack function"),
                DispatchFrames.unrecognized(CraftServer.class, NO_SERVER_CLASSES));
    }

    @Test
    void aServerWithoutAnyKnownClassIsReportedRoleByRole() {
        assertEquals(Arrays.asList(DispatchFrames.CONSOLE_INPUT_ROLE, "sign", "command dispatcher", "data pack function"),
                DispatchFrames.unrecognized(Object.class, NO_SERVER_CLASSES));
    }

    @Test
    void anUnrecognizedConsoleInputIsAnnouncedAndTheOtherClassesOnlyAtDebug() {
        PluginLogger logger = mock(PluginLogger.class);

        DispatchFrames.probe(Object.class, NO_SERVER_CLASSES, logger);

        verify(logger).warning(ConsoleInputNotice.MESSAGE);
        verify(logger).debug("modl does not recognize the sign classes of this server.");
    }

    @Test
    void aRecognizedConsoleInputIsNotAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        DispatchFrames.probe(CraftServer.class, NO_SERVER_CLASSES, logger);

        verify(logger, never()).warning(anyString());
    }
}
