package gg.modl.minecraft.core.embedded.payload;

import java.util.Locale;

public final class Megabytes {
    private static final double BYTES_PER_MEGABYTE = 1_000_000.0;

    private Megabytes() {
    }

    public static String of(long bytes) {
        return amount(bytes) + " MB";
    }

    public static String amount(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / BYTES_PER_MEGABYTE);
    }
}
