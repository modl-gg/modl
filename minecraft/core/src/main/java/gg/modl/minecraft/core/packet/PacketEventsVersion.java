package gg.modl.minecraft.core.packet;

import org.jspecify.annotations.Nullable;

public final class PacketEventsVersion {
    public static final String MINIMUM = PacketEventsMinimum.VERSION;
    private static final int UNREADABLE_PART = -1;

    private PacketEventsVersion() {
    }

    public static boolean isSupported(@Nullable String installedVersion) {
        if (installedVersion == null) return false;
        String release = releaseOf(installedVersion);
        return !release.isEmpty() && isAtLeastTheMinimum(release.split("\\."), MINIMUM.split("\\."));
    }

    public static String unsupportedReason(@Nullable String installedVersion) {
        if (installedVersion == null) return "PacketEvents is not installed, but modl needs PacketEvents " + MINIMUM + " or newer";
        return "PacketEvents " + installedVersion + " is installed, but modl needs PacketEvents " + MINIMUM + " or newer";
    }

    private static boolean isAtLeastTheMinimum(String[] installed, String[] minimum) {
        for (int part = 0; part < minimum.length; part++) {
            int difference = Integer.compare(numberAt(installed, part), numberAt(minimum, part));
            if (difference != 0) return difference > 0;
        }
        return true;
    }

    private static int numberAt(String[] parts, int index) {
        if (index >= parts.length) return 0;
        try {
            return Integer.parseInt(parts[index]);
        } catch (NumberFormatException unreadable) {
            return UNREADABLE_PART;
        }
    }

    private static String releaseOf(String version) {
        String trimmed = version.trim();
        int end = 0;
        while (end < trimmed.length() && (Character.isDigit(trimmed.charAt(end)) || trimmed.charAt(end) == '.')) end++;
        return trimmed.substring(0, end);
    }
}
