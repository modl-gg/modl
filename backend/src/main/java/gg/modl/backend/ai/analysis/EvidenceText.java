package gg.modl.backend.ai.analysis;

import java.util.Locale;
import java.util.regex.Pattern;

public final class EvidenceText {
    private static final Pattern COLOUR_CODES = Pattern.compile("[§&][0-9A-FK-ORXa-fk-orx]");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\u00a0\\u2028\\u2029]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int MIN_PARTIAL_QUOTE_CODE_POINTS = 3;

    private EvidenceText() {
    }

    public static String displayable(String text) {
        String cleaned = COLOUR_CODES.matcher(text).replaceAll("");
        cleaned = INVISIBLE.matcher(cleaned).replaceAll(" ");
        return WHITESPACE.matcher(cleaned).replaceAll(" ").strip();
    }

    public static String capped(String text, int maxCodePoints) {
        if (text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }

    public static boolean quotes(String lineText, String quotedText) {
        String line = comparable(lineText);
        String quote = comparable(quotedText);
        if (quote.isEmpty()) {
            return false;
        }
        if (quote.equals(line)) {
            return true;
        }
        return quote.codePointCount(0, quote.length()) >= MIN_PARTIAL_QUOTE_CODE_POINTS && line.contains(quote);
    }

    private static String comparable(String text) {
        return displayable(text).toLowerCase(Locale.ROOT);
    }
}
