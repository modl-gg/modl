package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class InteractionHandTest {

    @Test
    void theHandOfTheEventDecidesWhereTheServerNamesIt() {
        InteractionHand hand = InteractionHand.of(HandedInteraction.class);

        assertTrue(hand.isMain(new HandedInteraction(mock(Player.class), mock(Player.class), EquipmentSlot.HAND)));
        assertFalse(hand.isMain(new HandedInteraction(mock(Player.class), mock(Player.class), HandedInteraction.OTHER_HAND)));
    }

    @Test
    void aServerWithoutAnOffHandHasOnlyMainHandInteractions() {
        InteractionHand hand = InteractionHand.of(PlayerInteractEntityEvent.class);

        assertTrue(hand.isMain(new PlayerInteractEntityEvent(mock(Player.class), mock(Entity.class))));
    }
}
