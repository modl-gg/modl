package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

public final class RunColor {
    private static final int RGB_MASK = 0xFFFFFF;

    private final @Nullable NamedColor named;
    private final int rgb;

    private RunColor(@Nullable NamedColor named, int rgb) {
        this.named = named;
        this.rgb = rgb & RGB_MASK;
    }

    public static RunColor of(NamedColor named) {
        return new RunColor(named, named.rgb());
    }

    public static RunColor rgb(int rgb) {
        return new RunColor(null, rgb);
    }

    public @Nullable NamedColor named() {
        return named;
    }

    public NamedColor nearestNamed() {
        return named != null ? named : NamedColor.nearest(rgb);
    }

    public int rgb() {
        return rgb;
    }

    public String hex() {
        return String.format(Locale.ROOT, "#%06x", rgb);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof RunColor)) return false;
        RunColor that = (RunColor) other;
        return named == that.named && rgb == that.rgb;
    }

    @Override
    public int hashCode() {
        return Objects.hash(named, rgb);
    }

    @Override
    public String toString() {
        return named != null ? named.name() : hex();
    }
}
