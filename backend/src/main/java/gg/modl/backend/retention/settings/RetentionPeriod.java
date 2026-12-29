package gg.modl.backend.retention.settings;

public record RetentionPeriod(int minDays, int maxDays) {
    public int clamp(int days) {
        return Math.clamp(days, minDays, maxDays);
    }

    public boolean admits(int days) {
        return days >= minDays && days <= maxDays;
    }
}
