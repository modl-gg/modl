package gg.modl.chat.text;

final class Leet {
    static final int NONE = -1;

    private static final String DIGITS = "0123456789";
    private static final String DIGIT_LETTERS = "oi-eas-tbg";
    private static final String LEADING_SYMBOLS = "@$";
    private static final String LEADING_SYMBOL_LETTERS = "as";
    private static final String INNER_SYMBOLS = "!|+";
    private static final String INNER_SYMBOL_LETTERS = "iit";
    private static final char UNMAPPED = '-';

    private Leet() {
    }

    static boolean isSymbol(int codePoint) {
        return LEADING_SYMBOLS.indexOf(codePoint) >= 0 || INNER_SYMBOLS.indexOf(codePoint) >= 0;
    }

    static boolean isLeadingSymbol(int codePoint) {
        return LEADING_SYMBOLS.indexOf(codePoint) >= 0;
    }

    static int digitLetter(int codePoint) {
        int digit = DIGITS.indexOf(codePoint);
        if (digit < 0) {
            return NONE;
        }
        char letter = DIGIT_LETTERS.charAt(digit);
        return letter == UNMAPPED ? NONE : letter;
    }

    static int symbolLetter(int codePoint) {
        int leading = LEADING_SYMBOLS.indexOf(codePoint);
        if (leading >= 0) {
            return LEADING_SYMBOL_LETTERS.charAt(leading);
        }
        int inner = INNER_SYMBOLS.indexOf(codePoint);
        return inner >= 0 ? INNER_SYMBOL_LETTERS.charAt(inner) : NONE;
    }
}
