package gg.modl.minecraft.spigot;

import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

final class AdventureComponentClass {
    private AdventureComponentClass() {
    }

    static @Nullable Class<?> find() {
        try {
            return Component.class;
        } catch (LinkageError missing) {
            return null;
        }
    }
}
