package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;

public final class HandedInteraction extends PlayerInteractAtEntityEvent {
    static final EquipmentSlot OTHER_HAND = EquipmentSlot.FEET;

    private final EquipmentSlot hand;

    HandedInteraction(Player player, Entity clicked, EquipmentSlot hand) {
        super(player, clicked, new Vector());
        this.hand = hand;
    }

    public EquipmentSlot getHand() {
        return hand;
    }
}
