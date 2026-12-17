package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public class MapLocaleManager extends LocaleManager {
    private final Map<String, String> messages = new HashMap<>();
    private Function<String, String> fallback = path -> null;

    public MapLocaleManager put(String path, String message) {
        messages.put(path, message);
        return this;
    }

    public MapLocaleManager withFallback(Function<String, String> fallback) {
        this.fallback = fallback;
        return this;
    }

    private String resolve(String path) {
        return messages.containsKey(path) ? messages.get(path) : fallback.apply(path);
    }

    @Override
    public ChatText text(String path, Map<String, ?> values) {
        String message = resolve(path);
        return message == null ? ChatText.empty() : ChatText.fromMarkup(message, values);
    }

    @Override
    public String getMessage(String path) {
        return resolve(path);
    }

    @Override
    public String getMessage(String path, Map<String, ?> placeholders) {
        String message = resolve(path);
        if (message == null) return null;
        for (Map.Entry<String, ?> entry : placeholders.entrySet()) {
            Object value = entry.getValue();
            String shown = value instanceof ChatText text ? text.legacyText() : String.valueOf(value);
            message = message.replace("{" + entry.getKey() + "}", shown);
        }
        return message;
    }
}
