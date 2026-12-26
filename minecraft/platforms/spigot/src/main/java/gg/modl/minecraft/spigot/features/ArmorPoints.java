package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.core.util.PublicMethods;
import lombok.Value;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class ArmorPoints {
    private static final String ATTRIBUTE = "org.bukkit.attribute.Attribute";
    private static final List<String> ARMOR_ATTRIBUTES = Arrays.asList("GENERIC_ARMOR", "ARMOR");
    private static final Map<String, Integer> PIECES = pieces();

    private final Optional<ArmorAttribute> attribute;

    private ArmorPoints(Optional<ArmorAttribute> attribute) {
        this.attribute = attribute;
    }

    static ArmorPoints ofServer() {
        try {
            return of(Player.class, Class.forName(ATTRIBUTE));
        } catch (ClassNotFoundException beforeAttributeApi) {
            return new ArmorPoints(Optional.empty());
        }
    }

    static ArmorPoints of(Class<? extends Player> playerType, Class<?> attributeType) {
        return new ArmorPoints(PublicMethods.instanceWithParameters(playerType, "getAttribute", attributeType)
                .flatMap(accessor -> armorOf(attributeType).flatMap(armor -> valueOf(accessor.getReturnType())
                        .map(value -> new ArmorAttribute(accessor, armor, value)))));
    }

    int read(Player player) {
        return attribute.map(armor -> armor.read(player)).orElseGet(() -> worn(player));
    }

    private static Optional<Object> armorOf(Class<?> attributeType) {
        return Arrays.stream(attributeType.getFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()) && ARMOR_ATTRIBUTES.contains(field.getName()))
                .findFirst()
                .flatMap(ArmorPoints::constant);
    }

    private static Optional<Object> constant(Field field) {
        try {
            return Optional.ofNullable(field.get(null));
        } catch (ReflectiveOperationException unreadable) {
            return Optional.empty();
        }
    }

    private static Optional<Method> valueOf(Class<?> instanceType) {
        return PublicMethods.withoutParameters(instanceType, "getValue").stream().findFirst();
    }

    private static int worn(Player player) {
        int points = 0;
        for (@Nullable ItemStack piece : player.getInventory().getArmorContents()) {
            if (piece != null) points += PIECES.getOrDefault(piece.getType().name(), 0);
        }
        return points;
    }

    private static Map<String, Integer> pieces() {
        Map<String, Integer> points = new HashMap<>();
        points.put("LEATHER_HELMET", 1);
        points.put("LEATHER_CHESTPLATE", 3);
        points.put("LEATHER_LEGGINGS", 2);
        points.put("LEATHER_BOOTS", 1);
        points.put("CHAINMAIL_HELMET", 2);
        points.put("CHAINMAIL_CHESTPLATE", 5);
        points.put("CHAINMAIL_LEGGINGS", 4);
        points.put("CHAINMAIL_BOOTS", 1);
        points.put("IRON_HELMET", 2);
        points.put("IRON_CHESTPLATE", 6);
        points.put("IRON_LEGGINGS", 5);
        points.put("IRON_BOOTS", 2);
        points.put("GOLD_HELMET", 2);
        points.put("GOLD_CHESTPLATE", 5);
        points.put("GOLD_LEGGINGS", 3);
        points.put("GOLD_BOOTS", 1);
        points.put("DIAMOND_HELMET", 3);
        points.put("DIAMOND_CHESTPLATE", 8);
        points.put("DIAMOND_LEGGINGS", 6);
        points.put("DIAMOND_BOOTS", 3);
        return points;
    }

    @Value
    private static class ArmorAttribute {
        Method accessor;
        Object armor;
        Method value;

        int read(Player player) {
            try {
                Object instance = accessor.invoke(player, armor);
                Object points = instance == null ? null : value.invoke(instance);
                return points instanceof Number ? ((Number) points).intValue() : 0;
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                return 0;
            }
        }
    }
}
