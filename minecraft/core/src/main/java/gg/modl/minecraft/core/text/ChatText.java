package gg.modl.minecraft.core.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ChatText {
    private static final char LINE_BREAK = '\n';
    private static final String ERROR_COLOR = "&c";

    private final List<TextRun> runs;

    private ChatText(List<TextRun> runs) {
        this.runs = Collections.unmodifiableList(runs);
    }

    public static ChatText fromLegacy(String legacyText) {
        return new ChatText(WebLinks.link(LegacyCodes.parse(legacyText)));
    }

    public static ChatText error(String legacyText) {
        return fromLegacy(ERROR_COLOR + legacyText);
    }

    public List<TextRun> runs() {
        return runs;
    }

    public boolean isEmpty() {
        return runs.isEmpty();
    }

    public String plainText() {
        StringBuilder plain = new StringBuilder();
        for (TextRun run : runs) plain.append(run.text());
        return plain.toString();
    }

    public String legacyText() {
        return LegacyCodes.write(runs);
    }

    public List<ChatText> lines() {
        List<ChatText> lines = new ArrayList<>();
        List<TextRun> line = new ArrayList<>();
        for (TextRun run : runs) {
            String text = run.text();
            int lineStart = 0;
            int lineBreak;
            while ((lineBreak = text.indexOf(LINE_BREAK, lineStart)) >= 0) {
                if (lineBreak > lineStart) line.add(run.withText(text.substring(lineStart, lineBreak)));
                lines.add(new ChatText(line));
                line = new ArrayList<>();
                lineStart = lineBreak + 1;
            }
            if (lineStart == 0) {
                line.add(run);
            } else if (lineStart < text.length()) {
                line.add(run.withText(text.substring(lineStart)));
            }
        }
        lines.add(new ChatText(line));
        return lines;
    }
}
