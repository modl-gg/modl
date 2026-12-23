package gg.modl.backend.media.access;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class JooqMediaAccessRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void accessIsListedNewestFirstPerMediaWithAUniqueTieBreak(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaAccessRepository access = new JooqMediaAccessRepository(database.dsl());
            database.unitOfWork().write(() -> {
                access.insert(entry("a1", MediaKind.VOICE, "clip", MediaAccessKind.PLAY, NOW));
                access.insert(entry("a3", MediaKind.VOICE, "clip", MediaAccessKind.DOWNLOAD, NOW));
                access.insert(entry("a2", MediaKind.VOICE, "clip", MediaAccessKind.TRANSCRIPT, NOW.plusSeconds(1)));
                access.insert(entry("a4", MediaKind.REPLAY, "clip", MediaAccessKind.PLAY, NOW.plusSeconds(2)));
                access.insert(entry("a5", MediaKind.VOICE, "other", MediaAccessKind.PLAY, NOW.plusSeconds(3)));
            });

            List<MediaAccessEntry> first = access.list(MediaKind.VOICE, "clip", null, 2);
            assertThat(first).extracting(MediaAccessEntry::id).containsExactly("a2", "a3");
            MediaAccessEntry last = first.getLast();
            assertThat(access.list(MediaKind.VOICE, "clip", new MediaAccessCursor(last.accessedAt(), last.id()), 10))
                .extracting(MediaAccessEntry::id).containsExactly("a1");
            assertThat(access.list(MediaKind.REPLAY, "clip", null, 10)).singleElement()
                .isEqualTo(entry("a4", MediaKind.REPLAY, "clip", MediaAccessKind.PLAY, NOW.plusSeconds(2)));
            assertThat(access.list(MediaKind.VOICE, "x".repeat(65), null, 10)).isEmpty();
        }
    }

    @SqlContractTest
    void oldAccessIsDeletedOldestFirstWithinTheLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaAccessRepository access = new JooqMediaAccessRepository(database.dsl());
            database.unitOfWork().write(() -> {
                access.insert(entry("a1", MediaKind.VOICE, "clip", MediaAccessKind.PLAY, NOW));
                access.insert(entry("a2", MediaKind.VOICE, "clip", MediaAccessKind.PLAY, NOW.plusSeconds(1)));
                access.insert(entry("a3", MediaKind.VOICE, "clip", MediaAccessKind.PLAY, NOW.plusSeconds(10)));
            });

            assertThat(database.unitOfWork().write(() -> access.deleteOlderThan(NOW.plusSeconds(5), 1))).isEqualTo(1L);
            assertThat(access.list(MediaKind.VOICE, "clip", null, 10)).extracting(MediaAccessEntry::id).containsExactly("a3", "a2");
            assertThat(database.unitOfWork().write(() -> access.deleteOlderThan(NOW.plusSeconds(5), 10))).isEqualTo(1L);
            assertThat(access.list(MediaKind.VOICE, "clip", null, 10)).extracting(MediaAccessEntry::id).containsExactly("a3");
        }
    }

    private static MediaAccessEntry entry(String id, MediaKind kind, String mediaId, MediaAccessKind accessKind, Instant at) {
        return new MediaAccessEntry(id, "staff-1", "Moderator", kind, mediaId, accessKind, at);
    }
}
