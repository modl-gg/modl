package gg.modl.backend.storage.service;

import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageUrlEligibility;
import gg.modl.backend.storage.StoredObjectRoute;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StoredMediaLinks {
    private static final String LINK_CHARACTERS = "[^\\s<>()\\[\\]{}\"'`|\\\\]+";
    private static final Pattern ABSOLUTE_LINK = Pattern.compile("https?://" + LINK_CHARACTERS, Pattern.CASE_INSENSITIVE);
    private static final Pattern ABSOLUTE_OR_STORAGE_LINK = Pattern.compile(
        "(?:https?://|" + Pattern.quote(StoredObjectRoute.PREFIX) + ")" + LINK_CHARACTERS, Pattern.CASE_INSENSITIVE);
    private static final String TRAILING_PUNCTUATION = ".,;:!?*_~";

    private final ObjectStorage objectStorage;

    public static List<String> linksIn(String text) {
        return ABSOLUTE_OR_STORAGE_LINK.matcher(text).results()
            .map(link -> withoutTrailingPunctuation(link.group()))
            .toList();
    }

    public String current(String url) {
        if (url.isBlank()) {
            return url;
        }
        return objectStorage.keyFromPublicUrl(url)
            .filter(StorageUrlEligibility::servedByStorageUrl)
            .map(StoredObjectRoute::of)
            .orElse(url);
    }

    public @Nullable String inTextIfPresent(@Nullable String text) {
        return text == null ? null : inText(text);
    }

    public String inText(String text) {
        if (text.isEmpty()) {
            return text;
        }
        Matcher matcher = ABSOLUTE_LINK.matcher(text);
        StringBuilder rewritten = null;
        int copied = 0;
        while (matcher.find()) {
            String link = withoutTrailingPunctuation(matcher.group());
            String current = current(link);
            if (current.equals(link)) {
                continue;
            }
            if (rewritten == null) {
                rewritten = new StringBuilder(text.length());
            }
            rewritten.append(text, copied, matcher.start()).append(current);
            copied = matcher.start() + link.length();
        }
        if (rewritten == null) {
            return text;
        }
        return rewritten.append(text, copied, text.length()).toString();
    }

    public List<Object> inList(@Nullable List<?> values) {
        List<Object> mapped = new ArrayList<>();
        if (values != null) {
            values.forEach(value -> mapped.add(inValue(value)));
        }
        return mapped;
    }

    public @Nullable Map<String, Object> inMap(@Nullable Map<String, ?> values) {
        if (values == null) {
            return null;
        }
        Map<String, Object> mapped = new LinkedHashMap<>();
        values.forEach((key, value) -> mapped.put(key, inValue(value)));
        return mapped;
    }

    private @Nullable Object inValue(@Nullable Object value) {
        if (value instanceof String text) {
            return inText(text);
        }
        if (value instanceof List<?> list) {
            return inList(list);
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> mapped = new LinkedHashMap<>();
            map.forEach((key, entry) -> mapped.put(key, inValue(entry)));
            return mapped;
        }
        return value;
    }

    private static String withoutTrailingPunctuation(String link) {
        int end = link.length();
        while (end > 0 && TRAILING_PUNCTUATION.indexOf(link.charAt(end - 1)) >= 0) {
            end--;
        }
        return link.substring(0, end);
    }
}
