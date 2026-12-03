package gg.modl.minecraft.core.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ReportChatLog {
    private static final ReportChatLog EMPTY = new ReportChatLog(Collections.emptyList());

    private final List<String> lines;

    private ReportChatLog(List<String> lines) {
        this.lines = lines;
    }

    static ReportChatLog empty() {
        return EMPTY;
    }

    static ReportChatLog of(List<String> lines) {
        if (lines.isEmpty()) return EMPTY;
        return new ReportChatLog(Collections.unmodifiableList(new ArrayList<>(lines)));
    }

    public List<String> lines() {
        return lines;
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }
}
