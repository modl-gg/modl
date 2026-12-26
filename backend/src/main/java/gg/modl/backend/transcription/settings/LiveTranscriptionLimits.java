package gg.modl.backend.transcription.settings;

public record LiveTranscriptionLimits(int minutesPerHour, int minutesPerDay, int concurrentJobs) {
    public static final int MAX_CONCURRENT_CALLS = 8;
    public static final LiveTranscriptionLimits DEFAULTS = new LiveTranscriptionLimits(30, 300, 1);

    public boolean withinBounds() {
        return TranscriptionUsageLimits.within(minutesPerHour, 1, 6_000)
            && TranscriptionUsageLimits.within(minutesPerDay, 1, 100_000)
            && TranscriptionUsageLimits.within(concurrentJobs, 1, MAX_CONCURRENT_CALLS);
    }
}
