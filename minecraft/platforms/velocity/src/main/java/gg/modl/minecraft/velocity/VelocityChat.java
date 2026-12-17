package gg.modl.minecraft.velocity;

import gg.modl.minecraft.adventurechat.AdventureComponents;
import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.Component;

public final class VelocityChat {
    private VelocityChat() {}

    public static Component component(String legacyText) {
        return component(ChatText.fromLegacy(legacyText));
    }

    public static Component component(ChatText text) {
        return AdventureComponents.of(text);
    }
}
