package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public final class TextStyle {
    public static final TextStyle PLAIN = new TextStyle(null, EnumSet.noneOf(Decoration.class));

    private final @Nullable RunColor color;
    private final Set<Decoration> decorations;

    private TextStyle(@Nullable RunColor color, Set<Decoration> decorations) {
        this.color = color;
        this.decorations = Collections.unmodifiableSet(decorations);
    }

    static TextStyle colored(RunColor color) {
        return new TextStyle(color, EnumSet.noneOf(Decoration.class));
    }

    TextStyle withColor(RunColor replacement) {
        return new TextStyle(replacement, decorations);
    }

    TextStyle withDefaultColor(RunColor fallback) {
        return color == null ? withColor(fallback) : this;
    }

    TextStyle with(Decoration decoration) {
        if (decorations.contains(decoration)) return this;
        EnumSet<Decoration> added = decorations.isEmpty() ? EnumSet.noneOf(Decoration.class) : EnumSet.copyOf(decorations);
        added.add(decoration);
        return new TextStyle(color, added);
    }

    public @Nullable RunColor color() {
        return color;
    }

    public Set<Decoration> decorations() {
        return decorations;
    }

    public boolean has(Decoration decoration) {
        return decorations.contains(decoration);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TextStyle)) return false;
        TextStyle that = (TextStyle) other;
        return Objects.equals(color, that.color) && decorations.equals(that.decorations);
    }

    @Override
    public int hashCode() {
        return Objects.hash(color, decorations);
    }

    @Override
    public String toString() {
        return "TextStyle{color=" + color + ", decorations=" + decorations + "}";
    }
}
