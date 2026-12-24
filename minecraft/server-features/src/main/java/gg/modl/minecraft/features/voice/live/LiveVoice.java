package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.core.util.Uuids;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveVoiceMode;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.voice.recording.MicActivityMeter;
import gg.modl.voice.recording.VoiceSegment;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

public final class LiveVoice {
    public static final long TICK_SECONDS = 1L;
    private static final long MILLIS = 1000L;

    private final LiveSpeechSource speech;
    private final MicActivityMeter meter;
    private final LiveSegmentUploader uploader;
    private final DisruptiveMicrophoneReports reports;
    private final LongSupplier clock;
    private LiveWatchListEvent watchList = LiveWatchListEvent.getDefaultInstance();
    private boolean processing;

    public LiveVoice(LiveSpeechSource speech, MicActivityMeter meter, LiveSegmentUploader uploader, DisruptiveMicrophoneReports reports,
                     LongSupplier clock) {
        this.speech = speech;
        this.meter = meter;
        this.uploader = uploader;
        this.reports = reports;
        this.clock = clock;
    }

    public synchronized void apply(LiveSettingsSummary settings) {
        processing = processes(settings.getVoiceMode());
        speech.segmentLengths(settings.getSegmentMinSeconds() * MILLIS, settings.getSegmentMaxSeconds() * MILLIS);
        speech.listenLive(processing);
        watch();
        if (!processing) uploader.discardPending();
    }

    public synchronized void apply(LiveWatchListEvent next) {
        watchList = next;
        watch();
    }

    private void watch() {
        speech.watch(processing ? watchedPlayers() : Collections.<UUID>emptySet(), processing && watchList.getEveryone());
    }

    private Set<UUID> watchedPlayers() {
        Set<UUID> players = new HashSet<>();
        for (String uuid : watchList.getWatchedUuidsList()) {
            UUID player = Uuids.parse(uuid);
            if (player != null) players.add(player);
        }
        return players;
    }

    public void tick() {
        if (!speech.liveActive()) return;
        for (VoiceSegment segment : speech.segments()) uploader.offer(segment);
        reports.send(meter.drain(clock.getAsLong()));
    }

    public void stop() {
        uploader.stop();
    }

    private static boolean processes(LiveVoiceMode mode) {
        return mode == LiveVoiceMode.LIVE_VOICE_MODE_MEASURE || mode == LiveVoiceMode.LIVE_VOICE_MODE_OBSERVE;
    }
}
