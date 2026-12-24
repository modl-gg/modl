package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.EpisodeTrackers;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.ingest.EpisodeDispatcher;
import gg.modl.backend.livemoderation.ingest.FlaggedSpeech;
import gg.modl.backend.livemoderation.ingest.SpokenLine;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.transcription.job.LiveSpeech;
import gg.modl.backend.transcription.job.LiveSpeechTranscriber;
import gg.modl.backend.transcription.job.LiveTranscription;
import gg.modl.backend.transcription.job.SpeechTranscript;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.voice.service.VoiceExemptionService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class LiveVoicePipeline {
    private final LiveModerationSettingsStore settingsStore;
    private final WatchedSpeakers speakers;
    private final VoiceExemptionService exemptions;
    private final SpeakerDirectory directory;
    private final LiveSpeechTranscriber transcriber;
    private final SpeechScreen screen;
    private final SegmentPromoter promoter;
    private final SpeechContext context;
    private final VoiceLogs logs;
    private final FlaggedSpeech flaggedSpeech;
    private final EpisodeTracker tracker;
    private final EpisodeDispatcher dispatcher;
    private final LiveStats stats;
    private final Clock clock;
    private volatile boolean episodesOpen;

    public LiveVoicePipeline(LiveModerationSettingsStore settingsStore, WatchedSpeakers speakers, VoiceExemptionService exemptions,
                             SpeakerDirectory directory, LiveSpeechTranscriber transcriber, SpeechScreen screen, SegmentPromoter promoter,
                             SpeechContext context, VoiceLogs logs, FlaggedSpeech flaggedSpeech,
                             @Qualifier(EpisodeTrackers.VOICE) EpisodeTracker tracker, EpisodeDispatcher dispatcher, LiveStats stats,
                             Clock clock) {
        this.settingsStore = settingsStore;
        this.speakers = speakers;
        this.exemptions = exemptions;
        this.directory = directory;
        this.transcriber = transcriber;
        this.screen = screen;
        this.promoter = promoter;
        this.context = context;
        this.logs = logs;
        this.flaggedSpeech = flaggedSpeech;
        this.tracker = tracker;
        this.dispatcher = dispatcher;
        this.stats = stats;
        this.clock = clock;
    }

    void process(LiveSegment segment) {
        if (!settingsStore.current().voiceMode().processes()) {
            return;
        }
        Optional<Speaker> known = speakers.mayBeHeard(segment.speakerUuid()) && !exemptions.exempt(segment.speakerUuid())
            ? directory.find(segment.speakerUuid())
            : Optional.empty();
        if (known.isEmpty()) {
            stats.add(LiveStats.Counter.DROPPED_SEGMENTS, 1);
            return;
        }
        Speaker speaker = known.get();
        Optional<LiveTranscription> heard = transcriber.transcribe(new LiveSpeech(segment.oggOpus(), segment.plugin().getKind(),
            segment.spans(), speaker.username(), segment.serverName()));
        if (heard.isEmpty()) {
            stats.add(LiveStats.Counter.DROPPED_SEGMENTS, 1);
            return;
        }
        stats.add(LiveStats.Counter.VOICE_TRANSCRIBED_MS, segment.speechMs());
        stats.add(LiveStats.Counter.VOICE_BILLED_SECONDS, heard.get().billedSeconds());
        SpeechTranscript transcript = heard.get().transcript();
        if (!transcript.lines().isEmpty()) {
            judge(segment, speaker, transcript);
        }
    }

    void tick() {
        LiveModerationSettings settings = settingsStore.current();
        boolean opens = settings.voiceMode().opensEpisodes();
        if (opens != episodesOpen) {
            episodesOpen = opens;
            tracker.clear();
            context.clear();
        }
        if (opens) {
            dispatcher.dispatchDue(tracker, settings, clock.instant());
        }
    }

    private void judge(LiveSegment segment, Speaker speaker, SpeechTranscript transcript) {
        LiveModerationSettings settings = settingsStore.current();
        List<SpokenFlag> flags = screen.flags(settings, speaker.playerId(), transcript.lines());
        if (!flags.isEmpty()) {
            stats.add(LiveStats.Counter.FLAGS, 1);
        }
        if (!settings.voiceMode().opensEpisodes()) {
            return;
        }
        String clipId = needsClip(settings, speaker, flags) ? promoter.promote(segment, speaker, transcript).orElse(null) : null;
        if (!flags.isEmpty()) {
            offer(segment, speaker, transcript, flags, clipId);
        }
        logs.spoken(speaker, context.toLog(segment.speakerUuid(), new VoiceLogs.HeardSegment(segment.serverName(), segment.startedAt(),
            transcript.lines(), clipId), !flags.isEmpty()));
    }

    private boolean needsClip(LiveModerationSettings settings, Speaker speaker, List<SpokenFlag> flags) {
        Duration cooldown = Duration.ofSeconds(settings.escalation().limits().playerCooldownSeconds());
        return flags.stream().mapToInt(SpokenFlag::severity).max().stream()
            .anyMatch(severity -> tracker.mayOpenEpisode(speaker.playerId(), severity, clock.instant(), cooldown));
    }

    private void offer(LiveSegment segment, Speaker speaker, SpeechTranscript transcript, List<SpokenFlag> flags,
                       @Nullable String clipId) {
        List<WindowLine> lines = transcript.lines().stream()
            .map(line -> WindowLine.spoken(speaker.playerId(), speaker.username(), line.text(), segment.startedAt().plusMillis(line.startMs()),
                new SpokenLine(clipId, segment.speakerUuid(), line.key(), line.startMs(), line.endMs(), trust(segment, transcript, line))))
            .toList();
        if (clipId != null) {
            flaggedSpeech.remember(clipId, lines);
        }
        for (SpokenFlag flag : flags) {
            tracker.offer(new LiveSignal(speaker.playerId(), speaker.minecraftUuid(), speaker.username(), segment.serverName(), flag.source(),
                flag.screenedBy(), flag.outcomeTarget(), flag.category(), flag.score(), flag.severity(), lines.get(flag.lineIndex())),
                clock.instant());
        }
    }

    private static VoiceSegmentTrust trust(LiveSegment segment, SpeechTranscript transcript, TranscriptLine line) {
        return new VoiceSegmentTrust(segment.uploaderScope() == ServerKeyScope.FULL, transcript.segmentTimestamps(),
            transcript.speechProbability(), transcript.modelTranscriber(), line.noSpeechProbability(), line.lowConfidence(),
            line.mostlyHintTerms());
    }
}
