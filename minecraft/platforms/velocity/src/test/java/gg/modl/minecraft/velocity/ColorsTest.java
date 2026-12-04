package gg.modl.minecraft.velocity;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColorsTest {

    @Test
    void ampersandAndSectionCodesBothBecomeColours() {
        assertEquals(Component.text("Banned", NamedTextColor.RED), Colors.get("<red>Banned"));
        assertEquals(Component.text("Banned", NamedTextColor.RED), Colors.get("&cBanned"));
    }
}
