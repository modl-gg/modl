package gg.modl.backend.livemoderation.voice;

import gg.modl.chat.rules.RuleLimits;
import java.util.ArrayList;
import java.util.List;

final class SpokenWindows {
    private static final int LENGTH = RuleLimits.MAX_INPUT_LENGTH;
    private static final int MAX_CHARS_PER_CODE_POINT = 2;
    private static final int OVERLAP = RuleLimits.MAX_TERM_LENGTH * MAX_CHARS_PER_CODE_POINT;

    private SpokenWindows() {
    }

    static List<String> of(String text) {
        List<String> windows = new ArrayList<>();
        int start = 0;
        while (text.length() - start > LENGTH) {
            int end = endOf(text, start);
            windows.add(text.substring(start, end));
            start = nextStart(text, start, end);
        }
        windows.add(text.substring(start));
        return windows;
    }

    private static int endOf(String text, int start) {
        int limit = start + LENGTH;
        for (int index = limit; index >= start + LENGTH / 2; index--) {
            if (Character.isWhitespace(text.charAt(index))) {
                return index;
            }
        }
        return codePointStart(text, limit);
    }

    private static int nextStart(String text, int start, int end) {
        int latest = end - OVERLAP;
        for (int index = latest; index > start; index--) {
            if (Character.isWhitespace(text.charAt(index - 1))) {
                return index;
            }
        }
        return codePointStart(text, latest);
    }

    private static int codePointStart(String text, int index) {
        return Character.isSurrogatePair(text.charAt(index - 1), text.charAt(index)) ? index - 1 : index;
    }
}
