package gg.modl.minecraft.spigot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColorsTest {
    @Test
    void convertsClosingMiniMessageTagsAndHexColors() {
        assertEquals("§cError", Colors.convert("<red>Error</red>"));
        assertEquals("§x§1§2§a§b§E§FText", Colors.convert("<#12abEF>Text"));
    }
}
