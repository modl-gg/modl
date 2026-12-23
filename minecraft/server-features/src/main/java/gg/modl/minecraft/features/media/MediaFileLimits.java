package gg.modl.minecraft.features.media;

import lombok.Value;

@Value
public class MediaFileLimits {
    public static final long HOUR_MILLIS = 60L * 60_000L;
    public static final long MEBIBYTE = 1024L * 1024L;
    public static final MediaFileLimits REPLAYS = new MediaFileLimits(24L * HOUR_MILLIS, HOUR_MILLIS, 256L * MEBIBYTE);
    public static final MediaFileLimits VOICE = new MediaFileLimits(24L * HOUR_MILLIS, HOUR_MILLIS, 128L * MEBIBYTE);

    long leftoverTtlMillis;
    long partialTtlMillis;
    long maxTotalBytes;
}
