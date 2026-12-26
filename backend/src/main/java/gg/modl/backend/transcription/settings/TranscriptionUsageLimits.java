package gg.modl.backend.transcription.settings;

public record TranscriptionUsageLimits(
    int minutesPerHour,
    int minutesPerDay,
    int concurrentJobs,
    int maxMinutesPerClip,
    int autoPerReporterPerHour,
    int manualPerStaffPerHour
) {
    public static final int MAX_CONCURRENT_CALLS = 8;
    public static final TranscriptionUsageLimits DEFAULTS = new TranscriptionUsageLimits(60, 600, 1, 10, 5, 10);

    public boolean withinBounds() {
        return within(minutesPerHour, 1, 6_000)
            && within(minutesPerDay, 1, 100_000)
            && within(concurrentJobs, 1, MAX_CONCURRENT_CALLS)
            && within(maxMinutesPerClip, 1, 60)
            && within(autoPerReporterPerHour, 1, 1_000)
            && within(manualPerStaffPerHour, 1, 1_000);
    }

    static boolean within(int value, int min, int max) {
        return value >= min && value <= max;
    }
}
