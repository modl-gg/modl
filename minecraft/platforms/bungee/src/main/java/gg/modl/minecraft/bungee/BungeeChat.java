package gg.modl.minecraft.bungee;

import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.chat.TextComponent;

final class BungeeChat {
    private BungeeChat() {
    }

    static TextComponent component(String legacyText) {
        return component(ChatText.fromLegacy(legacyText));
    }

    static TextComponent component(ChatText text) {
        return new TextComponent(ChatComponents.of(text));
    }
}
