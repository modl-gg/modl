package gg.modl.minecraft.spigot.features.handler;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ComponentInsertionsTest {
    private static final String MOB_ID = "11111111-2222-3333-4444-555555555555";

    @Test
    void theArgumentsOfAVanillaMessageTellPlayersFromMobs() throws ReflectiveOperationException {
        Component message = Component.translatable("death.attack.mob",
                Component.text("Observer").insertion("Observer"),
                Component.translatable("entity.minecraft.zombie").insertion(MOB_ID));

        assertEquals(new HashSet<>(Arrays.asList("Observer", MOB_ID)), ComponentInsertions.of(message));
    }

    @Test
    void aTextOfAnotherPluginNamesNobodyByItself() throws ReflectiveOperationException {
        assertEquals(Collections.emptySet(), ComponentInsertions.of(Component.text("Observer was slain by Staffer")));
        assertEquals(Collections.emptySet(), ComponentInsertions.of(null));
    }
}
