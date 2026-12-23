package gg.modl.chat.text;

final class ScriptMix {
    private static final UnicodeTables TABLES = UnicodeTables.INSTANCE;
    private static final int NO_SET = -1;

    private ScriptMix() {
    }

    static boolean isMixed(CodePointBuffer text, int start, int end) {
        int first = NO_SET;
        int second = NO_SET;
        for (int i = start; i < end; i++) {
            int codePoint = text.get(i);
            if (!hasOwnScript(codePoint)) {
                continue;
            }
            int set = TABLES.scriptSet(codePoint);
            if (set == UnicodeTables.EVERY_SCRIPT || set == first) {
                continue;
            }
            if (first == NO_SET) {
                first = set;
            } else {
                second = set;
                break;
            }
        }
        return second != NO_SET && !intersects(text, start, end, first);
    }

    private static boolean hasOwnScript(int codePoint) {
        return CharacterClasses.isWordCharacter(codePoint) && !TABLES.isNonspacingMark(codePoint);
    }

    private static boolean intersects(CodePointBuffer text, int start, int end, int first) {
        for (int word = 0; word < TABLES.scriptWords(); word++) {
            long common = TABLES.scriptWord(first, word);
            for (int i = start; i < end && common != 0; i++) {
                int codePoint = text.get(i);
                if (hasOwnScript(codePoint)) {
                    int set = TABLES.scriptSet(codePoint);
                    if (set != UnicodeTables.EVERY_SCRIPT) {
                        common &= TABLES.scriptWord(set, word);
                    }
                }
            }
            if (common != 0) {
                return true;
            }
        }
        return false;
    }
}
