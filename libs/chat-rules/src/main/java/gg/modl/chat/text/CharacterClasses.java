package gg.modl.chat.text;

public final class CharacterClasses {
    private static final UnicodeTables TABLES = UnicodeTables.INSTANCE;

    private CharacterClasses() {
    }

    public static boolean isLetter(int codePoint) {
        int characterClass = TABLES.characterClass(codePoint);
        return characterClass == UnicodeTables.CLASS_LETTER || characterClass == UnicodeTables.CLASS_UPPER_LETTER;
    }

    public static boolean isUpperCaseLetter(int codePoint) {
        return TABLES.characterClass(codePoint) == UnicodeTables.CLASS_UPPER_LETTER;
    }

    public static boolean isMark(int codePoint) {
        return TABLES.characterClass(codePoint) == UnicodeTables.CLASS_MARK;
    }

    public static boolean isDigit(int codePoint) {
        return TABLES.characterClass(codePoint) == UnicodeTables.CLASS_DIGIT;
    }

    public static boolean isWordCharacter(int codePoint) {
        return TABLES.characterClass(codePoint) != UnicodeTables.CLASS_SEPARATOR;
    }

    public static boolean isAsciiDigit(int codePoint) {
        return codePoint >= '0' && codePoint <= '9';
    }

    public static String unicodeVersion() {
        return TABLES.unicodeVersion();
    }

    public static String tablesSha256() {
        return TABLES.sha256();
    }
}
