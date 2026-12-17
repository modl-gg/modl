package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextRun;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;

import java.util.List;

final class Colors {
    private Colors() {
    }

    static TextComponent get(String text) {
        List<TextRun> runs = ChatText.fromLegacy(text).runs();
        BaseComponent[] parts = new BaseComponent[runs.size()];
        for (int index = 0; index < runs.size(); index++) parts[index] = component(runs.get(index));
        return new TextComponent(parts);
    }

    private static BaseComponent component(TextRun run) {
        TextComponent component = new TextComponent(run.text());
        RunColor color = run.style().color();
        if (color != null) component.setColor(chatColor(color));
        for (Decoration decoration : run.style().decorations()) decorate(component, decoration);
        String link = run.link();
        if (link != null) component.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, link));
        return component;
    }

    private static void decorate(BaseComponent component, Decoration decoration) {
        switch (decoration) {
            case OBFUSCATED:
                component.setObfuscated(true);
                break;
            case BOLD:
                component.setBold(true);
                break;
            case STRIKETHROUGH:
                component.setStrikethrough(true);
                break;
            case UNDERLINED:
                component.setUnderlined(true);
                break;
            case ITALIC:
                component.setItalic(true);
                break;
        }
    }

    private static ChatColor chatColor(RunColor color) {
        NamedColor named = color.named();
        return named != null ? ChatColor.getByChar(named.code()) : ChatColor.of(color.hex());
    }
}
