package gg.modl.backend.server.connection;

import gg.modl.backend.content.CappedText;
import org.jspecify.annotations.Nullable;

final class ReportedText {
    static final int MAX_LENGTH = 128;

    private ReportedText() {
    }

    static String clean(@Nullable String value) {
        return value == null ? "" : CappedText.of(value.strip(), MAX_LENGTH);
    }
}
