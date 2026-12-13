package gg.modl.minecraft.fabric.text;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import gg.modl.minecraft.fabric.compat.ComponentEvents;
import gg.modl.minecraft.fabric.compat.TextColors;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class JsonText {
    private static final int MAX_DEPTH = 32;

    private JsonText() {
    }

    public static Component parse(String json) {
        try {
            return component(JsonParser.parseString(json), 0);
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException | ClassCastException
                 | UnsupportedOperationException malformed) {
            throw new IllegalArgumentException("The component JSON could not be parsed", malformed);
        }
    }

    private static MutableComponent component(JsonElement element, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("The component JSON is nested too deeply");
        if (element.isJsonPrimitive()) return Component.literal(element.getAsString());
        if (element.isJsonArray()) return siblings(element.getAsJsonArray(), depth);
        JsonObject object = element.getAsJsonObject();
        MutableComponent component = Component.literal(stringOr(object, "text", ""));
        component.setStyle(style(object, depth));
        if (object.has("extra")) {
            for (JsonElement extra : object.getAsJsonArray("extra")) component.append(component(extra, depth + 1));
        }
        return component;
    }

    private static MutableComponent siblings(JsonArray array, int depth) {
        MutableComponent joined = Component.literal("");
        for (JsonElement element : array) joined.append(component(element, depth + 1));
        return joined;
    }

    private static Style style(JsonObject object, int depth) {
        Style style = Style.EMPTY;
        String color = optional(object, "color");
        if (color != null) {
            TextColor parsed = color(color);
            if (parsed != null) style = style.withColor(parsed);
        }
        if (object.has("bold")) style = style.withBold(object.get("bold").getAsBoolean());
        if (object.has("italic")) style = style.withItalic(object.get("italic").getAsBoolean());
        if (object.has("underlined")) style = style.withUnderlined(object.get("underlined").getAsBoolean());
        if (object.has("strikethrough")) style = style.withStrikethrough(object.get("strikethrough").getAsBoolean());
        if (object.has("obfuscated")) style = style.withObfuscated(object.get("obfuscated").getAsBoolean());
        ClickEvent click = clickEvent(object);
        if (click != null) style = style.withClickEvent(click);
        JsonObject hover = object(object, "hoverEvent", "hover_event");
        if (hover != null && "show_text".equals(stringOr(hover, "action", ""))) {
            JsonElement shown = hover.has("contents") ? hover.get("contents") : hover.get("value");
            if (shown != null) style = style.withHoverEvent(ComponentEvents.showText(component(shown, depth + 1)));
        }
        return style;
    }

    private static @Nullable ClickEvent clickEvent(JsonObject object) {
        JsonObject click = object(object, "clickEvent", "click_event");
        if (click == null) return null;
        String action = stringOr(click, "action", "");
        String value = optional(click, "value");
        return switch (action) {
            case "open_url" -> {
                String url = value != null ? value : optional(click, "url");
                yield url == null ? null : ComponentEvents.openUrl(url);
            }
            case "run_command" -> {
                String command = value != null ? value : optional(click, "command");
                yield command == null ? null : ComponentEvents.runCommand(command);
            }
            case "suggest_command" -> {
                String suggested = value != null ? value : optional(click, "command");
                yield suggested == null ? null : ComponentEvents.suggestCommand(suggested);
            }
            default -> null;
        };
    }

    private static @Nullable TextColor color(String name) {
        return TextColors.parse(name.toLowerCase(Locale.ROOT));
    }

    private static @Nullable JsonObject object(JsonObject object, String legacyKey, String modernKey) {
        JsonElement value = object.has(legacyKey) ? object.get(legacyKey) : object.get(modernKey);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static String stringOr(JsonObject object, String key, String fallback) {
        String value = optional(object, key);
        return value == null ? fallback : value;
    }

    private static @Nullable String optional(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }
}
