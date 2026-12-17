package gg.modl.minecraft.core.text;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Placeholders {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    private Placeholders() {
    }

    public static Map<String, Object> merged(Map<String, ?> first, Map<String, ?> second) {
        Map<String, Object> merged = new HashMap<>(first);
        merged.putAll(second);
        return merged;
    }

    public static String substitute(String template, Map<String, String> values) {
        if (values.isEmpty()) return template;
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
}
