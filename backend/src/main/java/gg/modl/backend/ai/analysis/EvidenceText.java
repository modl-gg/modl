package gg.modl.backend.ai.analysis;

import java.lang.Character.UnicodeScript;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class EvidenceText {
    private static final Pattern COLOUR_CODES = Pattern.compile("[§&][0-9A-FK-ORXa-fk-orx]");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\u00a0\\u2028\\u2029]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int MIN_PARTIAL_QUOTE_CODE_POINTS = 3;
    private static final Set<UnicodeScript> SCRIPTS_WITHOUT_WORD_SPACING = Set.of(UnicodeScript.HAN, UnicodeScript.HIRAGANA,
        UnicodeScript.KATAKANA, UnicodeScript.THAI, UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR);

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
        return quote.codePointCount(0, quote.length()) >= MIN_PARTIAL_QUOTE_CODE_POINTS && containsWholeWords(line, quote);
    }

    private static boolean containsWholeWords(String line, String quote) {
        for (int start = line.indexOf(quote); start >= 0; start = line.indexOf(quote, start + 1)) {
            int end = start + quote.length();
            boolean startsAtWord = start == 0 || !joinsWord(line.codePointBefore(start), quote.codePointAt(0));
            boolean endsAtWord = end == line.length() || !joinsWord(quote.codePointBefore(quote.length()), line.codePointAt(end));
            if (startsAtWord && endsAtWord) {
                return true;
            }
        }
        return false;
    }

    private static boolean joinsWord(int left, int right) {
        return spacedWordCharacter(left) && spacedWordCharacter(right);
    }

    private static boolean spacedWordCharacter(int codePoint) {
        return Character.isLetterOrDigit(codePoint) && !SCRIPTS_WITHOUT_WORD_SPACING.contains(UnicodeScript.of(codePoint));
    }

    private static String comparable(String text) {
        return displayable(text).toLowerCase(Locale.ROOT);
    }
}
