package gg.modl.minecraft.features.reporter.detection;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class DetectionSource {
    private final String name;
    private final String key;

    private DetectionSource(String name) {
        this.name = name;
        this.key = keyOf(name);
    }

    public static DetectionSource named(String name) {
        return new DetectionSource(name);
    }

    public static String keyOf(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    public String name() {
        return name;
    }

    public String key() {
        return key;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DetectionSource && ((DetectionSource) other).key.equals(key);
    }

    @Override
    public int hashCode() {
        return key.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}
