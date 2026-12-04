package gg.modl.minecraft.spigot.features;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MinecraftReleaseTest {
    @Test
    void theReleaseIsTheLeadingVersionNumber() {
        assertEquals("1.21.4", MinecraftRelease.of("1.21.4-R0.1-SNAPSHOT"));
        assertEquals("1.8.8", MinecraftRelease.of("1.8.8-R0.1-SNAPSHOT"));
        assertEquals("26.1.2", MinecraftRelease.of("26.1.2-R0.1-SNAPSHOT"));
    }

    @Test
    void aVersionWithoutALeadingNumberIsKeptAsItIs() {
        assertEquals("unknown-build", MinecraftRelease.of("unknown-build"));
    }
}
