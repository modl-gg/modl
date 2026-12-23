package gg.modl.backend.transcription.provider;

public record TranscriptionLimitsOfProvider(long maxRequestBytes, int maxRequestSeconds, int minimumBilledSeconds) {
    public static final long MEGABYTE = 1024L * 1024L;
}
