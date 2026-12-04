package gg.modl.minecraft.api.http.request;

public final class TicketLimits {
    public static final int SUBJECT = 256;
    public static final int DESCRIPTION = 10_000;
    public static final int CREATED_SERVER = 64;

    private TicketLimits() {
    }

    public static String cut(String value, int maxLength) {
        if (maxLength < 0) throw new IllegalArgumentException("maxLength must not be negative");
        if (value.length() <= maxLength) return value;
        int end = maxLength;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end);
    }
}
