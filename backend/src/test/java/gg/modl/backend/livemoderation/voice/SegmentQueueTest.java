package gg.modl.backend.livemoderation.voice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SegmentQueueTest {
    @Test
    void theQueueHoldsAtMostFourPercentOfTheHeapWithinItsBounds() {
        assertThat(SegmentQueue.capacityFor(2L << 30)).isEqualTo((2L << 30) / 25);
        assertThat(SegmentQueue.capacityFor(1)).isEqualTo(SegmentQueue.MIN_BYTES);
        assertThat(SegmentQueue.capacityFor(Long.MAX_VALUE)).isEqualTo(SegmentQueue.MAX_BYTES);
    }

    @Test
    void segmentsOverTheCapacityAreDroppedAndCounted() {
        LiveSegment segment = LiveVoiceFixtures.segment();
        SegmentQueue queue = new SegmentQueue(segment.oggOpus().size() + 1L);

        assertThat(queue.offer(segment)).isTrue();
        assertThat(queue.offer(segment)).isFalse();

        assertThat(queue.bytes()).isEqualTo(segment.oggOpus().size());
        assertThat(queue.takeDropped()).isEqualTo(1);
        assertThat(queue.oldestReceivedAt()).contains(segment.receivedAt());
    }
}
