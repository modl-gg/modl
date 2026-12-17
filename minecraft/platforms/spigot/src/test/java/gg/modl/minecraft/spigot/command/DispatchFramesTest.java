package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.command.DispatchFrames.Role;
import net.minecraft.server.dedicated.DedicatedServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DispatchFramesTest {
    private static final ClassLoader NO_SERVER_CLASSES = new URLClassLoader(new URL[0], null);

    @Test
    void aMojangMappedServerIsFullyRecognized() {
        assertEquals(EnumSet.noneOf(Role.class), DispatchFrames.unrecognized(Object.class, DedicatedServer.class.getClassLoader()));
    }

    @Test
    void aLegacyCraftServerProvidesTheConsoleInput() {
        assertEquals(EnumSet.of(Role.SIGN, Role.COMMAND_DISPATCHER, Role.FUNCTION),
                DispatchFrames.unrecognized(CraftServer.class, NO_SERVER_CLASSES));
    }

    @Test
    void aServerWithoutAnyKnownClassIsReportedRoleByRole() {
        assertEquals(EnumSet.allOf(Role.class), DispatchFrames.unrecognized(Object.class, NO_SERVER_CLASSES));
    }

    @Test
    void anUnrecognizedConsoleInputIsAnnouncedAndTheOtherClassesOnlyAtDebug() {
        PluginLogger logger = mock(PluginLogger.class);

        DispatchFrames.probe(Object.class, NO_SERVER_CLASSES, logger, ConsoleInputNotice.SERVER);

        verify(logger).warning(ConsoleInputNotice.SERVER.message());
        verify(logger).debug("modl does not recognize the sign classes of this server.");
        verify(logger).debug("modl does not recognize the command dispatcher classes of this server.");
        verify(logger).debug("modl does not recognize the function classes of this server.");
    }

    @Test
    void aServerBehindAProxyNamesOnlyTheReloadCommand() {
        PluginLogger logger = mock(PluginLogger.class);

        DispatchFrames.probe(Object.class, NO_SERVER_CLASSES, logger, ConsoleInputNotice.SERVER_BEHIND_PROXY);

        verify(logger).warning(ConsoleInputNotice.SERVER_BEHIND_PROXY.message());
    }

    @Test
    void aRecognizedConsoleInputIsNotAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        DispatchFrames.probe(CraftServer.class, NO_SERVER_CLASSES, logger, ConsoleInputNotice.SERVER);

        verify(logger, never()).warning(anyString());
    }
}
