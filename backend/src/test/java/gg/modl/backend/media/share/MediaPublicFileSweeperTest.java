package gg.modl.backend.media.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MediaPublicFileSweeperTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final int SHARED = MediaPublicFileSweeper.PAGE_SIZE * 2 + 1;

    private final Server server = TestServers.server("server", "admin@example.com");
    private final MediaShareService shares = mock(MediaShareService.class);
    private final Map<MediaKind, List<String>> firstOfPage = new EnumMap<>(MediaKind.class);

    @Test
    void everyKindContinuesWhereItsOwnLastSweepStopped() {
        when(shares.kindsWithPublicFiles()).thenReturn(List.of(MediaKind.REPLAY, MediaKind.VOICE));
        stored(MediaKind.REPLAY, IntStream.range(0, SHARED).mapToObj("%05d"::formatted).toList());
        stored(MediaKind.VOICE, List.of("00000"));
        MediaPublicFileSweeper sweeper = new MediaPublicFileSweeper(shares,
            new TimedDrain(TimedDrain.DEFAULT_BATCH_SIZE, 1, Duration.ofMinutes(2), () -> 0L, () -> true));

        for (int run = 0; run < 4; run++) {
            sweeper.purge(server, NOW);
        }

        assertThat(firstOfPage.get(MediaKind.REPLAY)).containsExactly("00000", "00200", "00400", "00000");
        assertThat(firstOfPage.get(MediaKind.VOICE)).containsExactly("00000", "00000", "00000", "00000");
    }

    private void stored(MediaKind kind, List<String> ids) {
        when(shares.mediaWithPublicFiles(eq(kind), any(), anyInt())).thenAnswer(invocation -> {
            String after = invocation.getArgument(1);
            int limit = invocation.getArgument(2);
            int from = after == null ? 0 : Integer.parseInt(after) + 1;
            List<String> page = ids.subList(from, Math.min(from + limit, ids.size()));
            firstOfPage.computeIfAbsent(kind, unused -> new ArrayList<>()).add(page.getFirst());
            return page;
        });
    }
}
