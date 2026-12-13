package gg.modl.minecraft.fabric.compat;

import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

public final class TextColors {
    private TextColors() {
    }

    public static @Nullable TextColor parse(String name) {
        return TextColor.parseColor(name).result().orElse(null);
    }
}
