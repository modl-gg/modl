package gg.modl.backend.ai.capability;

public record UsageCeiling(UsageMetric metric, UsageWindow window, long limit) {
    public static UsageCeiling perHour(UsageMetric metric, long limit) {
        return new UsageCeiling(metric, UsageWindow.HOUR, limit);
    }

    public static UsageCeiling perDay(UsageMetric metric, long limit) {
        return new UsageCeiling(metric, UsageWindow.DAY, limit);
    }
}
