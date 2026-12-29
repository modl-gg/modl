package gg.modl.update.plugin;

public final class NumericVersion {
    private static final String PRERELEASE = "-";

    private NumericVersion() {
    }

    public static int compare(String left, String right) {
        String[] leftParts = parts(left);
        String[] rightParts = parts(right);
        for (int i = 0; i < Math.max(leftParts.length, rightParts.length); i++) {
            int difference = Long.compare(part(leftParts, i), part(rightParts, i));
            if (difference != 0) {
                return difference;
            }
        }
        return Boolean.compare(isPrerelease(right), isPrerelease(left));
    }

    private static String[] parts(String version) {
        String trimmed = version.trim();
        return trimmed.substring(0, endOfNumbers(trimmed)).split("\\.");
    }

    private static boolean isPrerelease(String version) {
        String trimmed = version.trim();
        return trimmed.startsWith(PRERELEASE, endOfNumbers(trimmed));
    }

    private static int endOfNumbers(String version) {
        int end = 0;
        while (end < version.length() && (isDigit(version.charAt(end)) || version.charAt(end) == '.')) {
            end++;
        }
        return end;
    }

    private static boolean isDigit(char character) {
        return character >= '0' && character <= '9';
    }

    private static long part(String[] parts, int index) {
        if (index >= parts.length) {
            return 0;
        }
        String part = parts[index];
        if (part.isEmpty() || part.length() > 18) {
            return -1;
        }
        return Long.parseLong(part);
    }
}
