package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.adapter.GameBootstrap;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeathMessagesTest {
    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @Test
    void aMonsterInTheMessageIsNotThePlayerOfTheSameName() {
        Predicate<String> named = DeathMessages.namedIn(Component.translatable("death.attack.mob",
                inserting("Observer", "Observer"), inserting("Zombie", UUID.randomUUID().toString())));

        assertTrue(named.test("Observer"));
        assertFalse(named.test("Zombie"));
    }

    @Test
    void aMessageAnotherModWroteIsReadAsText() {
        Predicate<String> named = DeathMessages.namedIn(Component.literal("Observer fell while escaping \u00a7cStaffer"));

        assertTrue(named.test("Staffer"));
        assertFalse(named.test("Staff"));
    }

    private static Component inserting(String text, String insertion) {
        return Component.literal(text).withStyle(style -> style.withInsertion(insertion));
    }
}
