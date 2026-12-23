package gg.modl.backend.voice.repository;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.repository.LoginUpdate;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.repository.Presence;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.io.TempDir;

class JooqVoiceExemptionRepositoryContractTest {
    private static final Instant NOW = SqlTestDatabase.START;
    private static final String CHILD = "00000000-0000-4000-8000-000000000001";
    private static final String ADULT = "00000000-0000-4000-8000-000000000002";
    private static final String UNKNOWN = "00000000-0000-4000-8000-000000000003";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void onlyExemptPlayersAreFoundAmongTheAskedOnes(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            JooqVoiceExemptionRepository exemptions = new JooqVoiceExemptionRepository(database.dsl());
            database.unitOfWork().write(() -> {
                players.recordLogin(new LoginUpdate(CHILD, "Child", "203.0.113.7", null, "hub", "skin", NOW, Presence.OPEN));
                players.recordLogin(new LoginUpdate(ADULT, "Adult", "203.0.113.8", null, "hub", "skin", NOW, Presence.OPEN));
            });

            assertThat(database.unitOfWork().write(() -> exemptions.setExempt(CHILD, true, "Owner", NOW))).isTrue();
            assertThat(database.unitOfWork().write(() -> exemptions.setExempt(UNKNOWN, true, "Owner", NOW))).isFalse();

            assertThat(exemptions.findExemptAmong(List.of(CHILD.toUpperCase(Locale.ROOT), ADULT, UNKNOWN, "x".repeat(65))))
                .containsExactly(CHILD);
            assertThat(exemptions.findExemptAmong(List.of())).isEmpty();
            assertThat(exemptions.isExempt(CHILD)).isTrue();

            database.unitOfWork().write(() -> exemptions.setExempt(CHILD, false, "Owner", NOW));
            assertThat(exemptions.findExemptAmong(List.of(CHILD))).isEmpty();
        }
    }
}
