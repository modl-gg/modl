package gg.modl.voice.format;

public final class OpusTrackInfo {
    private final int channels;
    private final long samples;
    private final int packets;
    private final int pages;

    OpusTrackInfo(int channels, long samples, int packets, int pages) {
        this.channels = channels;
        this.samples = samples;
        this.packets = packets;
        this.pages = pages;
    }

    public int channels() {
        return channels;
    }

    public long samples() {
        return samples;
    }

    public long durationMs() {
        return VoiceClipFormat.samplesToMs(samples);
    }

    public int packets() {
        return packets;
    }

    public int pages() {
        return pages;
    }
}
