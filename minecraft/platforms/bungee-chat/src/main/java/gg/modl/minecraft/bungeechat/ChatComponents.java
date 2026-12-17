package gg.modl.minecraft.bungeechat;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.PublicMethods;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;

public final class ChatComponents {
    private static final String COPY_TO_CLIPBOARD = "COPY_TO_CLIPBOARD";

    private final @Nullable Method rgbChatColor;
    private final ClickEvent.Action copyAction;

    ChatComponents(@Nullable Method rgbChatColor, ClickEvent.Action copyAction) {
        this.rgbChatColor = rgbChatColor;
        this.copyAction = copyAction;
    }

    public static ChatComponents detect(PluginLogger logger) {
        Method rgbChatColor = PublicMethods.staticWithParameters(ChatColor.class, "of", String.class).orElse(null);
        if (rgbChatColor == null) logger.debug("This server's chat API has no hex colors; hex colors show as the nearest named color.");
        ClickEvent.Action copyAction = copyAction();
        if (copyAction == ClickEvent.Action.SUGGEST_COMMAND) {
            logger.debug("This server's chat API cannot copy to the clipboard; copy clicks suggest the text instead.");
        }
        return new ChatComponents(rgbChatColor, copyAction);
    }

    public BaseComponent[] of(ChatText text) {
        List<TextRun> runs = text.runs();
        if (runs.isEmpty()) return new BaseComponent[]{new TextComponent("")};
        BaseComponent[] components = new BaseComponent[runs.size()];
        for (int index = 0; index < runs.size(); index++) components[index] = component(runs.get(index), true);
        return components;
    }

    private BaseComponent component(TextRun run, boolean interactive) {
        TextComponent component = new TextComponent(run.text());
        RunColor color = run.style().color();
        if (color != null) component.setColor(chatColor(color));
        for (Decoration decoration : run.style().decorations()) decorate(component, decoration);
        if (!interactive) return component;
        TextClick click = run.click();
        if (click != null) component.setClickEvent(clickEvent(click));
        ChatText hover = run.hover();
        if (hover != null && !hover.isEmpty()) component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, shown(hover)));
        return component;
    }

    private BaseComponent[] shown(ChatText hover) {
        List<TextRun> runs = hover.runs();
        BaseComponent[] components = new BaseComponent[runs.size()];
        for (int index = 0; index < runs.size(); index++) components[index] = component(runs.get(index), false);
        return components;
    }

    private ClickEvent clickEvent(TextClick click) {
        return new ClickEvent(action(click.action()), click.value());
    }

    private ClickEvent.Action action(TextClick.Action action) {
        switch (action) {
            case OPEN_URL:
                return ClickEvent.Action.OPEN_URL;
            case RUN_COMMAND:
                return ClickEvent.Action.RUN_COMMAND;
            case SUGGEST_COMMAND:
                return ClickEvent.Action.SUGGEST_COMMAND;
            case COPY_TO_CLIPBOARD:
                return copyAction;
        }
        throw new IllegalArgumentException("Unknown click action " + action);
    }

    private static ClickEvent.Action copyAction() {
        for (ClickEvent.Action action : ClickEvent.Action.values()) {
            if (action.name().equals(COPY_TO_CLIPBOARD)) return action;
        }
        return ClickEvent.Action.SUGGEST_COMMAND;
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

    private ChatColor chatColor(RunColor color) {
        Method rgb = rgbChatColor;
        if (color.named() == null && rgb != null) {
            try {
                return (ChatColor) rgb.invoke(null, color.hex());
            } catch (ReflectiveOperationException | RuntimeException unsupported) {
                return namedChatColor(color.nearestNamed());
            }
        }
        return namedChatColor(color.nearestNamed());
    }

    static ChatColor namedChatColor(NamedColor color) {
        return ChatColor.getByChar(color.code());
    }
}
