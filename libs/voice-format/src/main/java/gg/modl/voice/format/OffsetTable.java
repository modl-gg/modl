package gg.modl.voice.format;

import java.util.Arrays;

public final class OffsetTable {
    private final long[] requestStarts;
    private final long[] clipStarts;
    private final long[] lengths;
    private final long requestSamples;

    OffsetTable(long[] requestStarts, long[] clipStarts, long[] lengths, long requestSamples) {
        this.requestStarts = requestStarts;
        this.clipStarts = clipStarts;
        this.lengths = lengths;
        this.requestSamples = requestSamples;
    }

    public int sections() {
        return requestStarts.length;
    }

    public long requestDurationMs() {
        return VoiceClipFormat.samplesToMs(requestSamples);
    }

    public long speechMs() {
        long total = 0;
        for (long length : lengths) total += length;
        return VoiceClipFormat.samplesToMs(total);
    }

    public long toClipMs(long requestMs) {
        if (requestStarts.length == 0) return 0L;
        long request = Math.max(0L, requestMs) * VoiceClipFormat.SAMPLES_PER_MS;
        int found = Arrays.binarySearch(requestStarts, request);
        int section = found >= 0 ? found : Math.max(0, -found - 2);
        long into = request - requestStarts[section];
        if (into < lengths[section]) return VoiceClipFormat.samplesToMs(clipStarts[section] + into);
        long sectionEnd = clipStarts[section] + lengths[section];
        if (section + 1 >= requestStarts.length) return VoiceClipFormat.samplesToMs(sectionEnd);
        long pastEnd = into - lengths[section];
        long beforeNext = requestStarts[section + 1] - request;
        return VoiceClipFormat.samplesToMs(pastEnd <= beforeNext ? sectionEnd : clipStarts[section + 1]);
    }
}
