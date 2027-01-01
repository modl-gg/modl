package gg.modl.backend.livemoderation.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LiveVoiceIngestTest {
    private static final Duration PATIENCE = LiveVoiceIngest.TICK.multipliedBy(20);
    private static final int SHORT_SEGMENTS = 2_000;

    private final LiveModerationSettingsStore settings = mock(LiveModerationSettingsStore.class);
    private final LiveVoicePipeline pipeline = mock(LiveVoicePipeline.class);
    private final SegmentQueue queue = new SegmentQueue(1 << 26);
    private final TranscriptionUsage usage = mock(TranscriptionUsage.class);
    private final LiveStats stats = new LiveStats(new MutableClock(LiveVoiceFixtures.NOW));
    private final LiveVoiceIngest ingest = new LiveVoiceIngest(settings, pipeline, queue, usage, stats);

    @AfterEach
    void stop() {
        ingest.stop();
    }

    @Test
    void aBudgetThatCannotBeReadOnceDoesNotEndTheProcessingOfSegments() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE));
        when(usage.budget(TranscriptionLane.LIVE)).thenThrow(new IllegalStateException("unavailable"))
            .thenReturn(new UsageBudget(1, List.of()));

        ingest.instanceCommitted(new InstanceCommittedEvent());
        queue.offer(LiveVoiceFixtures.segment());

        verify(pipeline, timeout(PATIENCE.toMillis())).process(any());
    }

    @Test
    void runningOutOfMemoryOnceDoesNotEndTheProcessingOfSegments() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE));
        when(usage.budget(TranscriptionLane.LIVE)).thenThrow(new OutOfMemoryError("simulated"))
            .thenReturn(new UsageBudget(1, List.of()));

        ingest.instanceCommitted(new InstanceCommittedEvent());
        queue.offer(LiveVoiceFixtures.segment());

        verify(pipeline, timeout(PATIENCE.toMillis())).process(any());
    }

    @Test
    void shortSegmentsAtFullConcurrencyAreNeverDropped() {
        when(settings.current()).thenReturn(LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE));
        when(usage.budget(TranscriptionLane.LIVE)).thenReturn(new UsageBudget(LiveVoiceIngest.MAX_WORKERS, List.of()));
        LiveSegment segment = LiveVoiceFixtures.segment();
        for (int index = 0; index < SHORT_SEGMENTS; index++) {
            assertThat(queue.offer(segment)).isTrue();
        }

        ingest.instanceCommitted(new InstanceCommittedEvent());

        verify(pipeline, timeout(PATIENCE.toMillis()).times(SHORT_SEGMENTS)).process(any());
        assertThat(stats.lastHour(LiveStats.Counter.DROPPED_SEGMENTS)).isZero();
    }
}
