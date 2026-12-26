package gg.modl.backend.status.facts;

import java.util.List;

final class ListedValues {
    private ListedValues() {
    }

    static String of(List<String> entries, String separator, int limit) {
        String complete = String.join(separator, entries);
        if (entries.size() <= 1 || length(complete) <= limit) {
            return complete;
        }
        int shown = 1;
        while (shown + 1 < entries.size() && length(shortened(entries, shown + 1, separator)) <= limit) {
            shown++;
        }
        return shortened(entries, shown, separator);
    }

    private static String shortened(List<String> entries, int shown, String separator) {
        return String.join(separator, entries.subList(0, shown)) + ", and " + (entries.size() - shown) + " more";
    }

    private static int length(String text) {
        return text.codePointCount(0, text.length());
    }
}
