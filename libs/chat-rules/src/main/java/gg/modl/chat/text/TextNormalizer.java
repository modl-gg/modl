package gg.modl.chat.text;

public final class TextNormalizer {
    public static final int MAX_CODE_POINTS = 2048;
    public static final int NO_SINGLE_CODE_POINT = -1;
    public static final int NO_BASE = -1;

    private static final UnicodeTables TABLES = UnicodeTables.INSTANCE;
    private static final int SPACE = NormalizedText.WORD_SEPARATOR;
    private static final int MIN_JOINED_LETTERS = 3;

    private TextNormalizer() {
    }

    public static String fold(String text) {
        return folded(text).toString();
    }

    public static int foldedCodePoint(int codePoint) {
        int entry = TABLES.foldEntry(codePoint);
        if (entry == UnicodeTables.IDENTITY) {
            return codePoint;
        }
        return UnicodeTables.mappingLength(entry) == 1 ? TABLES.mappingAt(entry, 0) : NO_SINGLE_CODE_POINT;
    }

    public static boolean isNonspacingMark(int codePoint) {
        return TABLES.isNonspacingMark(codePoint);
    }

    public static boolean keepsMark(int base, int mark) {
        return base != NO_BASE && TABLES.isNonspacingMark(mark) && !TABLES.isNonspacingMark(base) && !TABLES.takesOptionalMarks(base)
                && TABLES.shareScript(base, mark);
    }

    public static boolean keepsMarkApart(int base, int mark) {
        return keepsMark(base, mark) && TABLES.composite(base, mark) == UnicodeTables.NO_COMPOSITE;
    }

    public static boolean composesJamo(int base, int codePoint) {
        return HangulSyllables.composed(base, codePoint) != HangulSyllables.NONE;
    }

    public static NormalizedText normalize(String text) {
        CodePointBuffer folded = folded(text);
        WordList words = new WordList();
        CodePointBuffer run = new CodePointBuffer(MAX_CODE_POINTS);
        int position = 0;
        while (position < folded.size()) {
            if (!inRun(folded.get(position))) {
                position++;
                continue;
            }
            int end = position;
            while (end < folded.size() && inRun(folded.get(end))) {
                end++;
            }
            readRun(folded, position, end, run);
            splitRun(run, words);
            position = end;
        }
        return NormalizedText.of(folded.toString(), words.joined());
    }

    private static CodePointBuffer folded(String text) {
        CodePointBuffer folded = new CodePointBuffer(MAX_CODE_POINTS);
        int base = NO_BASE;
        int index = 0;
        while (index < text.length() && !folded.isFull()) {
            int codePoint = text.codePointAt(index);
            index += Character.charCount(codePoint);
            int entry = TABLES.foldEntry(codePoint);
            if (entry == UnicodeTables.IDENTITY) {
                base = appendFolded(folded, codePoint, base);
                continue;
            }
            int length = UnicodeTables.mappingLength(entry);
            for (int i = 0; i < length; i++) {
                base = appendFolded(folded, TABLES.mappingAt(entry, i), base);
            }
        }
        if (!folded.isEmpty() && folded.last() == SPACE) {
            folded.removeLast();
        }
        return folded;
    }

    private static int appendFolded(CodePointBuffer folded, int codePoint, int base) {
        if (TABLES.isNonspacingMark(codePoint)) {
            return keepsMark(base, codePoint) ? appendKeptMark(folded, codePoint, base) : base;
        }
        int syllable = folded.isEmpty() ? HangulSyllables.NONE : HangulSyllables.composed(folded.last(), codePoint);
        if (syllable != HangulSyllables.NONE) {
            folded.replaceLast(syllable);
            return syllable;
        }
        if (codePoint != SPACE || !(folded.isEmpty() || folded.last() == SPACE)) {
            folded.add(codePoint);
        }
        return codePoint;
    }

    private static int appendKeptMark(CodePointBuffer folded, int mark, int base) {
        int composite = !folded.isEmpty() && folded.last() == base ? TABLES.composite(base, mark) : UnicodeTables.NO_COMPOSITE;
        if (composite == UnicodeTables.NO_COMPOSITE) {
            folded.add(mark);
            return base;
        }
        folded.replaceLast(composite);
        return composite;
    }

    private static boolean inRun(int codePoint) {
        return CharacterClasses.isWordCharacter(codePoint) || Leet.isSymbol(codePoint);
    }

    private static void readRun(CodePointBuffer folded, int start, int end, CodePointBuffer run) {
        run.clear();
        boolean mixed = ScriptMix.isMixed(folded, start, end);
        for (int i = start; i < end; i++) {
            int codePoint = folded.get(i);
            int entry = mixed ? TABLES.skeletonEntry(codePoint) : UnicodeTables.IDENTITY;
            if (entry == UnicodeTables.IDENTITY) {
                run.add(codePoint);
                continue;
            }
            int length = UnicodeTables.mappingLength(entry);
            for (int j = 0; j < length; j++) {
                run.add(TABLES.mappingAt(entry, j));
            }
        }
    }

    private static void splitRun(CodePointBuffer run, WordList words) {
        boolean hasLetter = false;
        for (int i = 0; i < run.size() && !hasLetter; i++) {
            hasLetter = CharacterClasses.isLetter(run.get(i));
        }
        for (int i = 0; i < run.size(); i++) {
            int codePoint = run.get(i);
            int letter = hasLetter ? leetLetter(run, i) : Leet.NONE;
            if (letter != Leet.NONE) {
                words.append(letter);
            } else if (CharacterClasses.isWordCharacter(codePoint)) {
                words.append(codePoint);
            } else {
                words.endWord();
            }
        }
        words.endWord();
    }

    private static int leetLetter(CodePointBuffer run, int index) {
        int codePoint = run.get(index);
        if (CharacterClasses.isAsciiDigit(codePoint)) {
            return Leet.digitLetter(codePoint);
        }
        if (Leet.isLooseSymbol(codePoint)) {
            return Leet.symbolLetter(codePoint);
        }
        if (!Leet.isSymbol(codePoint) || !wordFollows(run, index) || !wordPrecedes(run, index)) {
            return Leet.NONE;
        }
        return Leet.symbolLetter(codePoint);
    }

    private static boolean wordFollows(CodePointBuffer run, int index) {
        for (int i = index + 1; i < run.size(); i++) {
            if (CharacterClasses.isWordCharacter(run.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean wordPrecedes(CodePointBuffer run, int index) {
        for (int i = index - 1; i >= 0; i--) {
            if (CharacterClasses.isWordCharacter(run.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static final class WordList {
        private final CodePointBuffer letters = new CodePointBuffer(MAX_CODE_POINTS);
        private final CodePointBuffer starts = new CodePointBuffer(MAX_CODE_POINTS);
        private int wordStart = -1;

        void append(int codePoint) {
            if (wordStart < 0) {
                wordStart = letters.size();
            }
            letters.add(codePoint);
        }

        void endWord() {
            if (wordStart >= 0 && letters.size() > wordStart) {
                starts.add(wordStart);
            }
            wordStart = -1;
        }

        int[] joined() {
            endWord();
            CodePointBuffer out = new CodePointBuffer(MAX_CODE_POINTS);
            int word = 0;
            while (word < starts.size()) {
                int singles = singleLetterWordsFrom(word);
                if (singles >= MIN_JOINED_LETTERS) {
                    beginWord(out);
                    for (int i = word; i < word + singles; i++) {
                        out.add(letters.get(starts.get(i)));
                    }
                    word += singles;
                    continue;
                }
                beginWord(out);
                for (int i = starts.get(word); i < end(word); i++) {
                    out.add(letters.get(i));
                }
                word++;
            }
            return out.toArray();
        }

        private int singleLetterWordsFrom(int word) {
            int count = 0;
            while (word + count < starts.size() && end(word + count) - starts.get(word + count) == 1) {
                count++;
            }
            return count;
        }

        private int end(int word) {
            return word + 1 < starts.size() ? starts.get(word + 1) : letters.size();
        }

        private static void beginWord(CodePointBuffer out) {
            if (!out.isEmpty()) {
                out.add(SPACE);
            }
        }

    }
}
