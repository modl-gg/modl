package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.text.Placeholders;
import gg.modl.minecraft.core.util.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Map;

public final class YamlMessageResolver {

    public interface Colorizer {
        String colorize(String message);
    }

    private final Colorizer colorizer;

    public YamlMessageResolver(Colorizer colorizer) {
        this.colorizer = colorizer;
    }

    @SuppressWarnings("unchecked")
    public @Nullable Object lookup(Map<String, Object> root, String path) {
        Object current = root;
        for (String key : path.split("\\.")) {
            if (!(current instanceof Map)) return null;
            current = ((Map<String, Object>) current).get(key);
        }
        return current;
    }

    public String applyPlaceholders(String template, @Nullable Map<String, String> placeholders) {
        if (placeholders == null || placeholders.isEmpty()) return template;
        return Placeholders.substitute(template, placeholders);
    }

    String substituteRawValues(String template, Map<String, String> rawValues) {
        return Placeholders.substitute(template, rawValues);
    }

    public String render(String template, Map<String, String> placeholders) {
        return colorizer.colorize(applyPlaceholders(StringUtil.unescapeNewlines(template), placeholders));
    }
}
