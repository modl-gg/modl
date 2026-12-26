package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.TextCut;
import gg.modl.minecraft.api.http.request.TicketLimits;
import gg.modl.minecraft.core.report.AnticheatReportLayout;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.detection.ViolationRecord;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

final class AutoReportText {
    static final int MAX_LISTED_VIOLATIONS = 50;
    static final int MAX_VIOLATION_LINE_LENGTH = 300;
    static final int MAX_LABEL_LENGTH = 64;
    private static final int OMITTED_LINE_RESERVE = 32;
    private static final String VIOLATIONS_CLOSE = "\n```";

    private AutoReportText() {
    }

    static String subject(String anticheatName, String checkName, String playerName, int vl) {
        return TextCut.cut("[" + label(anticheatName) + "] " + label(checkName) + " - " + label(playerName)
                + " (VL: " + vl + ")", TicketLimits.SUBJECT);
    }

    static String description(String playerName, DetectionSource source, String checkName, int vl,
                              List<ViolationRecord> records) {
        String head = AnticheatReportLayout.head(label(playerName),
                label(source.name()) + " " + label(checkName) + " (VL: " + vl + ")")
                + "**Recent violations:**\n```\n";
        int budget = TicketLimits.DESCRIPTION - head.length() - VIOLATIONS_CLOSE.length();
        return head + violations(records, budget) + VIOLATIONS_CLOSE;
    }

    private static String violations(List<ViolationRecord> records, int budget) {
        Deque<String> lines = new ArrayDeque<>();
        int lineBudget = budget - OMITTED_LINE_RESERVE;
        int used = 0;
        int oldestListed = Math.max(0, records.size() - MAX_LISTED_VIOLATIONS);
        int next = records.size() - 1;
        while (next >= oldestListed) {
            String line = TextCut.cut(records.get(next).toString(), MAX_VIOLATION_LINE_LENGTH);
            int cost = lines.isEmpty() ? line.length() : line.length() + 1;
            if (used + cost > lineBudget) break;
            lines.addFirst(line);
            used += cost;
            next--;
        }
        int omitted = next + 1;
        if (omitted > 0) lines.addFirst("... (" + omitted + " earlier)");
        return String.join("\n", lines);
    }

    private static String label(String value) {
        return TextCut.cut(value, MAX_LABEL_LENGTH);
    }
}
