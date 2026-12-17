package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class RunWriter {
    private final List<TextRun> runs = new ArrayList<>();
    private final StringBuilder pending = new StringBuilder();
    private TextStyle style = TextStyle.PLAIN;
    private @Nullable TextClick click;
    private @Nullable ChatText hover;

    TextStyle style() {
        return style;
    }

    @Nullable TextClick click() {
        return click;
    }

    @Nullable ChatText hover() {
        return hover;
    }

    void style(TextStyle next) {
        if (next.equals(style)) return;
        flush();
        style = next;
    }

    void events(@Nullable TextClick nextClick, @Nullable ChatText nextHover) {
        if (Objects.equals(nextClick, click) && Objects.equals(nextHover, hover)) return;
        flush();
        click = nextClick;
        hover = nextHover;
    }

    void append(char character) {
        pending.append(character);
    }

    List<TextRun> finish() {
        flush();
        TextStyle written = runs.isEmpty() ? TextStyle.PLAIN : runs.get(runs.size() - 1).style();
        if (!written.equals(style)) runs.add(new TextRun("", style, null, null));
        return runs;
    }

    private void flush() {
        if (pending.length() == 0) return;
        runs.add(new TextRun(pending.toString(), style, click, hover));
        pending.setLength(0);
    }
}
