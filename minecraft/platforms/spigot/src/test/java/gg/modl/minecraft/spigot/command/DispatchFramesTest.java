package gg.modl.minecraft.spigot.command;

import net.minecraft.server.dedicated.DedicatedServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
