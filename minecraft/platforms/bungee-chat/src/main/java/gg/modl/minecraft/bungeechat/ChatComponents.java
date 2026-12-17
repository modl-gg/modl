package gg.modl.minecraft.bungeechat;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.core.util.PublicMethods;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;

public final class ChatComponents {
    private static final @Nullable Method RGB_CHAT_COLOR =
            PublicMethods.staticWithParameters(ChatColor.class, "of", String.class).orElse(null);

    private ChatComponents() {
    }

    public static BaseComponent[] of(ChatText text) {
        List<TextRun> runs = text.runs();
        if (runs.isEmpty()) return new BaseComponent[]{new TextComponent("")};
        BaseComponent[] components = new BaseComponent[runs.size()];
        for (int index = 0; index < runs.size(); index++) components[index] = component(runs.get(index));
        return components;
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
        if (color.named() == null && RGB_CHAT_COLOR != null) {
            try {
                return (ChatColor) RGB_CHAT_COLOR.invoke(null, color.hex());
            } catch (ReflectiveOperationException | RuntimeException unsupported) {
                return namedChatColor(color);
            }
        }
        return namedChatColor(color);
    }

    private static ChatColor namedChatColor(RunColor color) {
        return ChatColor.getByChar(color.nearestNamed().code());
    }
}
