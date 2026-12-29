package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;

class PlayerCommandSourcesTest {
    @Test
    void aSourceStackWithoutAServerHasNoPlayer() {
        assertNull(PlayerCommandSources.playerOf(CommandSource.NULL, null));
    }
}
