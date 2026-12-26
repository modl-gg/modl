package gg.modl.backend.status;

import gg.modl.backend.content.CappedText;

public record StatusFact(StatusItem item, String value, StatusLevel level) {
    public static final int MAX_VALUE_LENGTH = 200;
    private static final String CUT_MARK = "...";

    public StatusFact {
        value = printable(value);
    }

    private static String printable(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        String singleLine = value.replaceAll("\\p{Cntrl}", " ").trim();
        return singleLine.codePointCount(0, singleLine.length()) <= MAX_VALUE_LENGTH
            ? singleLine
            : CappedText.of(singleLine, MAX_VALUE_LENGTH - CUT_MARK.length()) + CUT_MARK;
    }
}
