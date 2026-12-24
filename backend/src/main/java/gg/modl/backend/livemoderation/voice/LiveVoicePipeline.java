package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.ai.analysis.VoiceSegmentTrust;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.episode.EpisodePacing;
import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.episode.EpisodeTrackers;
import gg.modl.backend.livemoderation.episode.LiveSignal;
import gg.modl.backend.livemoderation.ingest.EpisodeDispatcher;
import gg.modl.backend.livemoderation.ingest.FlaggedSpeech;
import gg.modl.backend.livemoderation.ingest.SpokenLine;
import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.outcome.LiveAlerts;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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
    private final LiveAlerts alerts;
    private final LiveStats stats;
    private final Clock clock;
    private volatile boolean episodesOpen;

    public LiveVoicePipeline(LiveModerationSettingsStore settingsStore, WatchedSpeakers speakers, VoiceExemptionService exemptions,
                             SpeakerDirectory directory, LiveSpeechTranscriber transcriber, SpeechScreen screen, SegmentPromoter promoter,
                             SpeechContext context, VoiceLogs logs, FlaggedSpeech flaggedSpeech,
                             @Qualifier(EpisodeTrackers.VOICE) EpisodeTracker tracker, EpisodeDispatcher dispatcher,
                             LiveAlerts alerts, LiveStats stats, Clock clock) {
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
        this.alerts = alerts;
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
            dispatcher.abandon(tracker);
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
        boolean offered = !flags.isEmpty() && offer(segment, speaker, transcript, flags, clipId);
        if (clipId != null && !offered) {
            promoter.discard(List.of(clipId));
            clipId = null;
        }
        logs.spoken(speaker, context.toLog(segment.speakerUuid(), new VoiceLogs.HeardSegment(segment.serverName(), segment.startedAt(),
            transcript.lines(), clipId), !flags.isEmpty()));
    }

    private boolean needsClip(LiveModerationSettings settings, Speaker speaker, List<SpokenFlag> flags) {
        if (flags.isEmpty()) {
            return false;
        }
        int severity = flags.stream().mapToInt(SpokenFlag::severity).reduce(0, Math::max);
        Set<LiveAlertKind> alertKinds = flags.stream().flatMap(flag -> flag.alertKinds().stream()).collect(Collectors.toUnmodifiableSet());
        return tracker.mayOpenEpisode(speaker.playerId(), severity, alertKinds, clock.instant(), EpisodePacing.of(settings, alerts));
    }

    private boolean offer(LiveSegment segment, Speaker speaker, SpeechTranscript transcript, List<SpokenFlag> flags,
                          @Nullable String clipId) {
        List<WindowLine> lines = transcript.lines().stream()
            .map(line -> WindowLine.spoken(speaker.playerId(), speaker.username(), line.text(), segment.startedAt().plusMillis(line.startMs()),
                new SpokenLine(clipId, segment.speakerUuid(), line.key(), line.startMs(), line.endMs(), trust(segment, transcript, line))))
            .toList();
        if (clipId != null) {
            flaggedSpeech.remember(clipId, lines);
        }
        return tracker.offer(flags.stream()
            .map(flag -> new LiveSignal(speaker.playerId(), speaker.minecraftUuid(), speaker.username(), segment.serverName(), flag.source(),
                flag.screenedBy(), flag.outcomeTarget(), flag.category(), flag.score(), flag.severity(), lines.get(flag.lineIndex())))
            .toList(), clock.instant());
    }

    private static VoiceSegmentTrust trust(LiveSegment segment, SpeechTranscript transcript, TranscriptLine line) {
        return new VoiceSegmentTrust(segment.uploaderScope() == ServerKeyScope.FULL, transcript.segmentTimestamps(),
            transcript.speechProbability(), transcript.modelTranscriber(), line.noSpeechProbability(), line.lowConfidence(),
            line.mostlyHintTerms());
    }
}
