package gg.modl.voice.settings;

import gg.modl.voice.format.VoiceLimits;

public enum VoiceNumberSetting {
    WINDOW_SECONDS(30, 300, 120, "The buffer window", "seconds"),
    MAX_CONTEXT_SPEAKERS(1, VoiceLimits.MAX_CONTEXT_SPEAKERS, 8, "The context speaker limit", "speakers"),
    MEMORY_SHARE_MB(8, 512, 32, "The voice memory share", "MB"),
    CLIP_SECONDS(15, 300, 60, "The clip length", "seconds");

    private final int min;
    private final int max;
    private final int defaultValue;
    private final String subject;
    private final String unit;

    VoiceNumberSetting(int min, int max, int defaultValue, String subject, String unit) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.subject = subject;
        this.unit = unit;
    }

    public int min() {
        return min;
    }

    public int max() {
        return max;
    }

    public int defaultValue() {
        return defaultValue;
    }

    public boolean accepts(int value) {
        return value >= min && value <= max;
    }

    public int bounded(int value) {
        return Math.max(min, Math.min(max, value));
    }

    public String outOfBoundsMessage() {
        return subject + " must be between " + min + " and " + max + " " + unit;
    }
}
