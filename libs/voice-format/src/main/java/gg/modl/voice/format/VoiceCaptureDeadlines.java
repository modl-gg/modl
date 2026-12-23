package gg.modl.voice.format;

public final class VoiceCaptureDeadlines {
    public static final long CLAIM_MILLIS = 120_000L;
    public static final long HUB_MILLIS = CLAIM_MILLIS + 60_000L;
    public static final long CORE_MILLIS = HUB_MILLIS + 20_000L;
    public static final long OFFER_MILLIS = 3_000L;
    public static final long HUB_OFFER_MILLIS = OFFER_MILLIS + 2_000L;

    private VoiceCaptureDeadlines() {
    }
}
