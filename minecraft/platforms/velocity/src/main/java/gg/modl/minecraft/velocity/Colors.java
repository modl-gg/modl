package gg.modl.minecraft.velocity;

import gg.modl.minecraft.core.locale.MinimessageRenderer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Colors {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Colors() {
    }

    public static Component get(String text) {
        return MM.deserialize(MinimessageRenderer.colorize(text));
    }
}