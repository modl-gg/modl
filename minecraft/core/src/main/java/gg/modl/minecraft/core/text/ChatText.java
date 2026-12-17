package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

public final class ChatText {
    private static final char LINE_BREAK = '\n';
    private static final String ERROR_COLOR = "&c";
    private static final ChatText EMPTY = new ChatText(Collections.<TextRun>emptyList());

    private final List<TextRun> runs;

    private ChatText(List<TextRun> runs) {
        this.runs = Collections.unmodifiableList(runs);
    }

    public static ChatText empty() {
        return EMPTY;
    }

    public static ChatText literal(String text) {
        if (text.isEmpty()) return EMPTY;
        return new ChatText(Collections.singletonList(new TextRun(text, TextStyle.PLAIN, null, null)));
    }

    public static ChatText fromLegacy(String legacyText) {
        return new ChatText(WebLinks.link(LegacyCodes.parse(legacyText)));
    }

    public static ChatText fromMarkup(String markup) {
        return new ChatText(WebLinks.link(Markup.parse(markup)));
    }

    public static ChatText fromMarkup(String markup, Map<String, String> literalValues) {
        ChatText parsed = new ChatText(Markup.parse(markup));
        if (!literalValues.isEmpty()) parsed = parsed.mapText(text -> Placeholders.substitute(text, literalValues));
        return new ChatText(WebLinks.link(parsed.runs));
    }

    public static ChatText error(String legacyText) {
        return fromLegacy(ERROR_COLOR + legacyText);
    }

    public List<TextRun> runs() {
        return runs;
    }

    public boolean isEmpty() {
        for (TextRun run : runs) {
            if (!run.text().isEmpty()) return false;
        }
        return true;
    }

    public String plainText() {
        StringBuilder plain = new StringBuilder();
        for (TextRun run : runs) plain.append(run.text());
        return plain.toString();
    }

    public String legacyText() {
        return LegacyCodes.write(runs);
    }

    public ChatText append(ChatText next) {
        if (next.runs.isEmpty()) return this;
        if (runs.isEmpty()) return next;
        List<TextRun> joined = new ArrayList<>(runs.size() + next.runs.size());
        joined.addAll(runs);
        joined.addAll(next.runs);
        return new ChatText(joined);
    }

    public ChatText colored(NamedColor color) {
        RunColor fallback = RunColor.of(color);
        return mapRuns(run -> run.withStyle(run.style().withDefaultColor(fallback)));
    }

    public ChatText decorated(Decoration decoration) {
        return mapRuns(run -> run.withStyle(run.style().with(decoration)));
    }

    public ChatText onClick(TextClick click) {
        return mapRuns(run -> run.withClick(click));
    }

    public ChatText withHover(ChatText hover) {
        @Nullable ChatText shown = hover.isEmpty() ? null : hover;
        return mapRuns(run -> run.withHover(shown));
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

    private ChatText mapText(UnaryOperator<String> mapping) {
        return mapRuns(run -> {
            TextClick click = run.click();
            ChatText hover = run.hover();
            return run.withText(mapping.apply(run.text()))
                    .withClick(click == null ? null : click.withValue(mapping.apply(click.value())))
                    .withHover(hover == null ? null : hover.mapText(mapping));
        });
    }

    private ChatText mapRuns(UnaryOperator<TextRun> mapping) {
        if (runs.isEmpty()) return this;
        List<TextRun> mapped = new ArrayList<>(runs.size());
        for (TextRun run : runs) mapped.add(mapping.apply(run));
        return new ChatText(mapped);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        return other instanceof ChatText && runs.equals(((ChatText) other).runs);
    }

    @Override
    public int hashCode() {
        return runs.hashCode();
    }

    @Override
    public String toString() {
        return "ChatText" + runs;
    }
}
