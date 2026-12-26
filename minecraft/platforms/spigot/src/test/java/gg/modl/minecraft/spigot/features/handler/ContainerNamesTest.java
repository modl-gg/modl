package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContainerNamesTest {

    @Test
    void theNameIsWrittenInWords() {
        assertEquals("Chest", ContainerNames.of(Material.CHEST));
        assertEquals("Trapped Chest", ContainerNames.of(Material.TRAPPED_CHEST));
    }

    @Test
    void theLanguageOfTheServerDoesNotChangeTheLetters() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            assertEquals("Brewing Stand", ContainerNames.of(Material.BREWING_STAND));
        } finally {
            Locale.setDefault(before);
        }
    }
}
