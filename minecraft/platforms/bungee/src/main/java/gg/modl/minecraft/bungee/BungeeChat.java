package gg.modl.minecraft.bungee;

import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.chat.TextComponent;

final class BungeeChat {
    private final ChatComponents components;

    BungeeChat(ChatComponents components) {
        this.components = components;
    }

    static BungeeChat detect(PluginLogger logger) {
        return new BungeeChat(ChatComponents.detect(logger));
    }

    TextComponent component(String legacyText) {
        return component(ChatText.fromLegacy(legacyText));
    }

    TextComponent component(ChatText text) {
        return new TextComponent(components.of(text));
    }
}
