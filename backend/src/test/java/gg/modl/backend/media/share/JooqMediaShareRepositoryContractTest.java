package gg.modl.backend.media.share;

import static gg.modl.backend.database.jooq.Tables.MEDIA_SHARES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.failure.ValueTooLongException;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.JooqReplayRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class JooqMediaShareRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aShareRoundTripsAndIsFoundByTokenHashAndMedia(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            MediaShare share = share("s1", "replay", "a".repeat(64), NOW, NOW.plusSeconds(86_400));

            assertThat(database.unitOfWork().write(() -> shares.insertWithinLimit(share, 25, 25, NOW))).isTrue();

            assertThat(shares.findByTokenHash("a".repeat(64))).contains(share);
            assertThat(shares.findFor(MediaKind.REPLAY, "replay", "s1")).contains(share);
            assertThat(shares.findFor(MediaKind.VOICE, "replay", "s1")).isEmpty();
            assertThat(shares.findFor(MediaKind.REPLAY, "other", "s1")).isEmpty();
            assertThat(shares.findByTokenHash("b".repeat(64))).isEmpty();
        }
    }

    @SqlContractTest
    void sharesAreListedNewestFirstWithAUniqueTieBreak(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            insertReplay(database, "other");
            database.unitOfWork().write(() -> {
                insert(shares, share("s1", "replay", "a".repeat(64), NOW, null));
                insert(shares, share("s3", "replay", "b".repeat(64), NOW, null));
                insert(shares, share("s2", "replay", "c".repeat(64), NOW.plusSeconds(1), null));
                insert(shares, share("s4", "other", "d".repeat(64), NOW.plusSeconds(2), null));
            });

            assertThat(shares.listFor(MediaKind.REPLAY, "replay")).extracting(MediaShare::id).containsExactly("s2", "s3", "s1");
            assertThat(shares.listFor(MediaKind.REPLAY, "other")).extracting(MediaShare::id).containsExactly("s4");
        }
    }

    @SqlContractTest
    void revokingIsOnceAndViewsAreCounted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            database.unitOfWork().write(() -> insert(shares, share("s1", "replay", "a".repeat(64), NOW, null)));
            Instant viewed = NOW.plusSeconds(30);

            database.unitOfWork().write(() -> shares.addViews("s1", 1, NOW.plusSeconds(10)));
            database.unitOfWork().write(() -> shares.addViews("s1", 2, viewed));
            assertThat(database.unitOfWork().write(() -> shares.revoke("s1", NOW.plusSeconds(60)))).isTrue();
            assertThat(database.unitOfWork().write(() -> shares.revoke("s1", NOW.plusSeconds(90)))).isFalse();

            MediaShare stored = shares.findFor(MediaKind.REPLAY, "replay", "s1").orElseThrow();
            assertThat(stored.viewCount()).isEqualTo(3);
            assertThat(stored.lastViewedAt()).isEqualTo(viewed);
            assertThat(stored.revokedAt()).isEqualTo(NOW.plusSeconds(60));
        }
    }

    @SqlContractTest
    void deletingTheSharesOfMediaCountsThemAndLeavesOtherKindsAlone(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            database.unitOfWork().write(() -> {
                insert(shares, share("s1", "replay", "a".repeat(64), NOW, null));
                insert(shares, share("s2", "replay", "b".repeat(64), NOW, null));
                insert(shares, voiceShare("v1", "replay", "c".repeat(64)));
            });

            long deleted = database.unitOfWork().write(() -> shares.deleteFor(MediaKind.REPLAY, List.of("replay")));

            assertThat(deleted).isEqualTo(2);
            assertThat(shares.listFor(MediaKind.REPLAY, "replay")).isEmpty();
            assertThat(shares.listFor(MediaKind.VOICE, "replay")).extracting(MediaShare::id).containsExactly("v1");
        }
    }

    @SqlContractTest
    void voiceSharesCountTowardTheirOwnClipOnly(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "clip");
            database.unitOfWork().write(() -> insert(shares, share("r1", "clip", "a".repeat(64), NOW, null)));

            assertThat(database.unitOfWork().write(() -> shares.insertWithinLimit(voiceShare("v1", "clip", "b".repeat(64)), 1, 25, NOW)))
                .isTrue();
            assertThat(database.unitOfWork().write(() -> shares.insertWithinLimit(voiceShare("v2", "clip", "c".repeat(64)), 1, 25, NOW)))
                .isFalse();

            assertThat(shares.findByTokenHash("b".repeat(64))).map(MediaShare::kind).contains(MediaKind.VOICE);
            assertThat(shares.findFor(MediaKind.VOICE, "clip", "r1")).isEmpty();
            assertThat(shares.findMediaIdsWithOpenShare(MediaKind.VOICE, List.of("clip"), NOW)).containsExactly("clip");
        }
    }

    @SqlContractTest
    void lookupsOverTheColumnLimitMatchNothingAndWritesAreRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            String tooLong = "x".repeat(TextLimits.limit(MEDIA_SHARES.TOKEN_HASH) + 1);

            assertThat(shares.findByTokenHash(tooLong)).isEmpty();
            assertThat(shares.listFor(MediaKind.REPLAY, "r".repeat(TextLimits.limit(MEDIA_SHARES.MEDIA_ID) + 1))).isEmpty();
            assertThatThrownBy(() -> database.unitOfWork().write(() -> insert(shares, share("s1", "replay", tooLong, NOW, null))))
                .isInstanceOf(ValueTooLongException.class);
        }
    }

    @SqlContractTest
    void onlyOpenLinksCountTowardTheLimitAndOldClosedLinksArePruned(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            insertReplay(database, "replay");
            Instant later = NOW.plusSeconds(3600);
            database.unitOfWork().write(() -> {
                insert(shares, share("open", "replay", "a".repeat(64), NOW, null));
                insert(shares, share("expired", "replay", "b".repeat(64), NOW.plusSeconds(1), NOW.plusSeconds(60)));
                insert(shares, share("revoked", "replay", "c".repeat(64), NOW.plusSeconds(2), null));
                shares.revoke("revoked", NOW.plusSeconds(3));
            });

            assertThat(database.unitOfWork().write(() -> shares.insertWithinLimit(share("full", "replay", "d".repeat(64), later, null),
                1, 5, later))).isFalse();
            assertThat(database.unitOfWork().write(() -> shares.insertWithinLimit(share("next", "replay", "e".repeat(64), later, null),
                2, 1, later))).isTrue();

            assertThat(shares.listFor(MediaKind.REPLAY, "replay")).extracting(MediaShare::id).containsExactly("next", "revoked", "open");
        }
    }

    @SqlContractTest
    void onlyMediaWithALinkThatStillOpensIsFoundAsShared(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            JooqMediaShareRepository shares = shares(database);
            List.of("never", "later", "expired", "revoked", "unshared").forEach(id -> insertReplay(database, id));
            database.unitOfWork().write(() -> {
                insert(shares, share("s1", "never", "a".repeat(64), NOW, null));
                insert(shares, share("s2", "later", "b".repeat(64), NOW, NOW.plusSeconds(60)));
                insert(shares, share("s3", "expired", "c".repeat(64), NOW, NOW));
                insert(shares, share("s4", "revoked", "d".repeat(64), NOW, null));
                insert(shares, share("s5", "never", "e".repeat(64), NOW, NOW));
            });
            database.unitOfWork().write(() -> shares.revoke("s4", NOW));

            assertThat(shares.findMediaIdsWithOpenShare(MediaKind.REPLAY,
                List.of("never", "later", "expired", "revoked", "unshared", "x".repeat(200)), NOW))
                .containsExactlyInAnyOrder("never", "later");
            assertThat(shares.findMediaIdsWithOpenShare(MediaKind.VOICE, List.of("never"), NOW)).isEmpty();
            assertThat(shares.findMediaIdsWithOpenShare(MediaKind.REPLAY, List.of("later"), NOW.plusSeconds(60))).isEmpty();
            assertThat(shares.findMediaIdsWithOpenShare(MediaKind.REPLAY, List.of(), NOW)).isEmpty();
        }
    }

    private static void insert(JooqMediaShareRepository shares, MediaShare share) {
        assertThat(shares.insertWithinLimit(share, Integer.MAX_VALUE, Integer.MAX_VALUE, share.createdAt())).isTrue();
    }

    private static JooqMediaShareRepository shares(SqlTestDatabase database) {
        return new JooqMediaShareRepository(database.dsl());
    }

    private static void insertReplay(SqlTestDatabase database, String id) {
        ReplayDocument replay = new ReplayDocument();
        replay.setId(id);
        replay.setStatus(MediaStatus.COMPLETE);
        replay.setCreatedAt(NOW);
        replay.setStorageKey("modl_instance/replays/" + id + ".modlreplay");
        JooqReplayRepository replays = new JooqReplayRepository(database.dsl(), database.jsonColumns(), database.dialect(), database.childRows());
        database.unitOfWork().write(() -> replays.insert(replay));
    }

    private static MediaShare share(String id, String replayId, String tokenHash, Instant createdAt, @Nullable Instant expiresAt) {
        return new MediaShare(id, MediaKind.REPLAY, replayId, tokenHash, "Moderator", createdAt, expiresAt, null, 0L, null);
    }

    private static MediaShare voiceShare(String id, String clipId, String tokenHash) {
        return new MediaShare(id, MediaKind.VOICE, clipId, tokenHash, "Moderator", NOW, NOW.plusSeconds(86_400), null, 0L, null);
    }
}
