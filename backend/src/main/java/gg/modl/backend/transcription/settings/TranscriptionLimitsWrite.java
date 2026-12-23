package gg.modl.backend.transcription.settings;

public record TranscriptionLimitsWrite(long expectedVersion, TranscriptionUsageLimits limits, LiveTranscriptionLimits liveLimits,
                                       TranscriptionPrices prices) {
}
