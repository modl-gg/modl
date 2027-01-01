package gg.modl.minecraft.features.staffmode;

import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class NameMention {
    private static final Pattern COLOR_CODE = Pattern.compile("§[0-9A-FK-ORXa-fk-orx]");

    private NameMention() {
    }

    public static Predicate<String> in(@Nullable String text) {
        if (text == null) return name -> false;
        String plain = COLOR_CODE.matcher(text).replaceAll("");
        return name -> mentions(plain, name);
    }

    private static boolean mentions(String text, String name) {
        if (name.isEmpty()) return false;
        for (int start = text.indexOf(name); start >= 0; start = text.indexOf(name, start + 1)) {
            int end = start + name.length();
            boolean startsWord = start == 0 || !isNamePart(text.charAt(start - 1));
            boolean endsWord = end == text.length() || !isNamePart(text.charAt(end));
            if (startsWord && endsWord) return true;
        }
        return false;
    }

    private static boolean isNamePart(char character) {
        return character == '_' || Character.isLetterOrDigit(character);
    }
}
