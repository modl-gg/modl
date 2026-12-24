package gg.modl.minecraft.features.voice.live;

import gg.modl.voice.recording.VoiceSegment;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface LiveSpeechSource {
    void listenLive(boolean live);

    boolean liveActive();

    void segmentLengths(long minMs, long maxMs);

    void watch(Set<UUID> players, boolean everyone);

    List<VoiceSegment> segments();
}
