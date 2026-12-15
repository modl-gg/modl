package gg.modl.minecraft.spigot.features.handler.belongings;

import gg.modl.minecraft.features.staffmode.custody.Vitals;
import org.bukkit.entity.Player;

final class PlayerVitals {
    private PlayerVitals() {
    }

    static Vitals of(Player player) {
        return Vitals.of(player.getTotalExperience(), player.getLevel(), player.getExp(), player.getHealth(),
                player.getFoodLevel(), player.getSaturation(), player.getExhaustion());
    }

    static void apply(Vitals vitals, Player player) {
        player.setTotalExperience(vitals.getTotalExperience());
        player.setLevel(vitals.getLevel());
        player.setExp(vitals.getExperience());
        player.setHealth(Math.min(vitals.getHealth(), player.getMaxHealth()));
        player.setFoodLevel(vitals.getFoodLevel());
        player.setSaturation(vitals.getSaturation());
        player.setExhaustion(vitals.getExhaustion());
    }
}
