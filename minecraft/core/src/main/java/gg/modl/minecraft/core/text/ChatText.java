package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

public final class ChatText {
    private static final char LINE_BREAK = '\n';
    private static final Pattern LINE_SEPARATOR = Pattern.compile("\r\n|[\n\r\u2028\u2029]");
    private static final ChatText EMPTY = new ChatText(Collections.<TextRun>emptyList());

    private final List<TextRun> runs;

    private ChatText(List<TextRun> runs) {
        this.runs = Collections.unmodifiableList(runs);
    }

    public static ChatText empty() {
        return EMPTY;
    }

    public static ChatText literal(String text) {
        String shown = UnsafeCharacters.withoutSectionCodes(text);
        if (shown.isEmpty()) return EMPTY;
        return new ChatText(Collections.singletonList(new TextRun(shown, TextStyle.PLAIN, null, null)));
    }

    public static ChatText value(@Nullable String text) {
        return text == null ? EMPTY : literal(UnsafeCharacters.removed(text));
    }

    public static ChatText valueLines(@Nullable String text) {
        if (text == null) return EMPTY;
        List<ChatText> lines = new ArrayList<>();
        for (String line : LINE_SEPARATOR.split(text, -1)) lines.add(value(line));
        return joinLines(lines);
    }

    public static ChatText colorMark(NamedColor color) {
        return new ChatText(Collections.singletonList(new TextRun("", TextStyle.colored(RunColor.of(color)), null, null)));
    }

    public static ChatText fromLegacy(String legacyText) {
        return new ChatText(WebLinks.link(LegacyCodes.parse(legacyText)));
    }

    public static ChatText fromMarkup(String markup) {
        return MarkupTemplate.parse(markup).render(Collections.<String, Object>emptyMap());
    }

    public static ChatText fromMarkup(String markup, Map<String, ?> values) {
        return MarkupTemplate.parse(markup).render(values);
    }

    public static ChatText joinLines(List<ChatText> lines) {
        ChatText joined = EMPTY;
        for (int index = 0; index < lines.size(); index++) {
            if (index > 0) joined = joined.append(literal(String.valueOf(LINE_BREAK)));
            joined = joined.append(lines.get(index));
        }
        return joined;
    }

    static ChatText of(List<TextRun> runs) {
        return runs.isEmpty() ? EMPTY : new ChatText(runs);
    }

    public static ChatText error(String legacyText) {
        return fromLegacy(legacyText).colored(NamedColor.RED);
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

    public ChatText withValues(Map<String, ?> values) {
        return of(PlaceholderValues.insert(runs, values));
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
