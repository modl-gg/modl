package gg.modl.backend.player.config;

import static gg.modl.backend.player.repository.PlayerFixtures.NOW;
import static gg.modl.backend.player.repository.PlayerFixtures.login;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.ExpiredRowSweeper;
import gg.modl.backend.player.data.PlayerNotification;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.io.TempDir;

class PlayerNotificationRetentionContractTest {
    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theCurrentNotificationPeriodAppliesToNotificationsCreatedBeforeItChanged(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepository players = PlayerRepositories.on(database).players();
            String id = login(players, "Steve", null, NOW);
            players.addNotification(id, notice("old", NOW.minus(Duration.ofDays(10))));
            players.addNotification(id, notice("days", NOW.minus(Duration.ofDays(2))));
            players.addNotification(id, notice("recent", NOW.minus(Duration.ofHours(1))));
            AtomicReference<Duration> period = new AtomicReference<>(Duration.ofDays(90));
            ExpiredRowSweeper sweeper = new ExpiredRowSweeper(
                List.of(new PlayerNotificationRetentionConfiguration().expiringPlayerNotifications(period::get)),
                database.unitOfWork(), database.dsl(), database.clock());

            assertThat(sweeper.sweep()).isZero();

            period.set(Duration.ofDays(1));
            assertThat(sweeper.sweep()).isEqualTo(2);
            assertThat(players.findNotifications(List.of(id)).get(id))
                .extracting(PlayerNotification::id).containsExactly("recent");

            period.set(Duration.ofDays(30));
            database.clock().advance(Duration.ofDays(2));
            assertThat(sweeper.sweep()).isZero();
            assertThat(players.findNotifications(List.of(id)).get(id))
                .extracting(PlayerNotification::id).containsExactly("recent");
        }
    }

    @SqlContractTest
    void notificationsPastTheNotificationPeriodAreNotDeliveredBeforeTheSweep(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            AtomicReference<Duration> period = new AtomicReference<>(Duration.ofDays(90));
            PlayerRepository players = PlayerRepositories.on(database, period::get).players();
            String id = login(players, "Steve", null, NOW);
            players.addNotification(id, notice("old", NOW.minus(Duration.ofDays(10))));
            players.addNotification(id, notice("edge", NOW.minus(Duration.ofDays(1))));
            players.addNotification(id, notice("recent", NOW.minus(Duration.ofHours(1))));

            period.set(Duration.ofDays(1));

            assertThat(players.findNotifications(List.of(id)).get(id))
                .extracting(PlayerNotification::id).containsExactly("edge", "recent");
            database.clock().advance(Duration.ofHours(2));
            assertThat(players.findNotifications(List.of(id)).get(id))
                .extracting(PlayerNotification::id).containsExactly("recent");
        }
    }

    private static PlayerNotification notice(String id, Instant createdAt) {
        return new PlayerNotification(id, PlayerNotification.GENERIC_TYPE, "Notice", Map.of(), createdAt);
    }
}
