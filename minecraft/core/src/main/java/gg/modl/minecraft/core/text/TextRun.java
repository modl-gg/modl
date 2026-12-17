package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class TextRun {
    private final String text;
    private final TextStyle style;
    private final @Nullable String link;

    TextRun(String text, TextStyle style, @Nullable String link) {
        this.text = text;
        this.style = style;
        this.link = link;
    }

    public String text() {
        return text;
    }

    public TextStyle style() {
        return style;
    }

    public @Nullable String link() {
        return link;
    }

    TextRun withText(String replacement) {
        return new TextRun(replacement, style, link);
    }

    TextRun linkedTo(String url) {
        return new TextRun(text, style, url);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TextRun)) return false;
        TextRun that = (TextRun) other;
        return text.equals(that.text) && style.equals(that.style) && Objects.equals(link, that.link);
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, style, link);
    }

    @Override
    public String toString() {
        return "TextRun{text='" + text + "', style=" + style + (link == null ? "" : ", link=" + link) + "}";
    }
}
