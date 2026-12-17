package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class TextRun {
    private final String text;
    private final TextStyle style;
    private final @Nullable TextClick click;
    private final @Nullable ChatText hover;

    TextRun(String text, TextStyle style, @Nullable TextClick click, @Nullable ChatText hover) {
        this.text = text;
        this.style = style;
        this.click = click;
        this.hover = hover;
    }

    public String text() {
        return text;
    }

    public TextStyle style() {
        return style;
    }

    public @Nullable TextClick click() {
        return click;
    }

    public @Nullable ChatText hover() {
        return hover;
    }

    TextRun withText(String replacement) {
        return new TextRun(replacement, style, click, hover);
    }

    TextRun withStyle(TextStyle replacement) {
        return new TextRun(text, replacement, click, hover);
    }

    TextRun withClick(@Nullable TextClick replacement) {
        return new TextRun(text, style, replacement, hover);
    }

    TextRun withHover(@Nullable ChatText replacement) {
        return new TextRun(text, style, click, replacement);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TextRun)) return false;
        TextRun that = (TextRun) other;
        return text.equals(that.text) && style.equals(that.style) && Objects.equals(click, that.click)
                && Objects.equals(hover, that.hover);
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, style, click, hover);
    }

    @Override
    public String toString() {
        return "TextRun{text='" + text + "', style=" + style + (click == null ? "" : ", click=" + click)
                + (hover == null ? "" : ", hover='" + hover.plainText() + "'") + "}";
    }
}
