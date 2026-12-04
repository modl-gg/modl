package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.util.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class YamlMessageResolver {

    public interface Colorizer {
        String colorize(String message);
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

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
        return substitute(template, placeholders);
    }

    String substituteRawValues(String template, Map<String, String> rawValues) {
        return substitute(template, rawValues);
    }

    public static String substitute(String template, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder substituted = new StringBuilder(template.length());
        int copiedUpTo = 0;
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            substituted.append(template, copiedUpTo, matcher.start())
                    .append(value != null ? value : matcher.group());
            copiedUpTo = matcher.end();
        }
        return substituted.append(template, copiedUpTo, template.length()).toString();
    }

    public String render(String template, Map<String, String> placeholders) {
        return colorizer.colorize(applyPlaceholders(StringUtil.unescapeNewlines(template), placeholders));
    }
}
