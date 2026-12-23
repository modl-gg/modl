package gg.modl.chat.rules;

import gg.modl.chat.text.NormalizedText;

public enum MatchMode {
    WHOLE_WORD(true, true),
    ANYWHERE(false, false),
    PREFIX(true, false),
    SUFFIX(false, true);

    private final boolean anchoredStart;
    private final boolean anchoredEnd;

    MatchMode(boolean anchoredStart, boolean anchoredEnd) {
        this.anchoredStart = anchoredStart;
        this.anchoredEnd = anchoredEnd;
    }

    boolean accepts(NormalizedText text, int start, int end) {
        return (!anchoredStart || text.startsWord(start)) && (!anchoredEnd || text.endsWord(end));
    }
}
