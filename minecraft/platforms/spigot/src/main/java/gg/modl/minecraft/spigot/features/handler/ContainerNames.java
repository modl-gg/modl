package gg.modl.minecraft.spigot.features.handler;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

final class ContainerNames {
    private ContainerNames() {
    }

    static String of(Material container) {
        return Arrays.stream(container.name().split("_"))
                .map(word -> word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" "));
    }
}
