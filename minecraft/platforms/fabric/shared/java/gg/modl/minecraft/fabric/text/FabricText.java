package gg.modl.minecraft.fabric.text;

import dev.simplix.cirrus.text.LegacyColorCodes;
import net.minecraft.network.chat.Component;

public final class FabricText {
    private FabricText() {
    }

    public static Component plain(String text) {
        return Component.literal(text);
    }

    public static Component colored(String text) {
        return Component.literal(LegacyColorCodes.translateAmpersandCodes(text));
    }
}
