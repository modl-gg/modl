package gg.modl.backend.storage;

import static gg.modl.backend.database.jooq.Tables.STORAGE_FILES;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class StorageKeyMentions {
    private static final int LONGEST_KEY = STORAGE_FILES.STORAGE_KEY.getDataType().length();
    private static final String PUNCTUATION = "._/-";

    private StorageKeyMentions() {
    }

    public static Set<String> in(Stream<? extends @Nullable String> texts) {
        Set<String> keys = new LinkedHashSet<>();
        texts.filter(Objects::nonNull).forEach(text -> collect(text, keys));
        return keys;
    }

    private static void collect(String text, Collection<String> keys) {
        int start = text.indexOf(StorageNamespace.KEY_PREFIX);
        while (start >= 0) {
            int nameStart = start + StorageNamespace.KEY_PREFIX.length();
            int end = nameStart;
            while (end < text.length() && isKeyCharacter(text.charAt(end))) {
                end++;
            }
            if (end > nameStart && end - start <= LONGEST_KEY) {
                keys.add(text.substring(start, end));
                int trimmed = end;
                while (trimmed > nameStart && PUNCTUATION.indexOf(text.charAt(trimmed - 1)) >= 0) {
                    trimmed--;
                }
                if (trimmed > nameStart) {
                    keys.add(text.substring(start, trimmed));
                }
            }
            start = text.indexOf(StorageNamespace.KEY_PREFIX, end);
        }
    }

    private static boolean isKeyCharacter(char character) {
        return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z') || (character >= '0' && character <= '9')
            || PUNCTUATION.indexOf(character) >= 0;
    }
}
