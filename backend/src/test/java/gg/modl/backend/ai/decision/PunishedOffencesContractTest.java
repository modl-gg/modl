package gg.modl.backend.ai.decision;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.PlayerFixtures;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.io.TempDir;

class PunishedOffencesContractTest {
    private static final Instant NOW = PlayerFixtures.NOW;
    private static final long HOUR = Duration.ofHours(1).toMillis();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void onlyAPunishmentIssuedAfterTheOffenceCoversIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            String player = PlayerFixtures.login(repositories.players(), "Offender", null, NOW);
            String other = PlayerFixtures.login(repositories.players(), "Bystander", null, NOW);
            PunishedOffences offences = new PunishedOffences(repositories.punishments());
            assertThat(offences.covers(player, NOW)).isFalse();

            PlayerFixtures.insert(repositories.punishments(), player, mute(NOW));

            assertThat(offences.covers(player, NOW.minusSeconds(30))).isTrue();
            assertThat(offences.covers(player, NOW.plus(PunishedOffences.CLOCK_TOLERANCE))).isTrue();
            assertThat(offences.covers(player, NOW.plus(PunishedOffences.CLOCK_TOLERANCE).plusMillis(1))).isFalse();
            assertThat(offences.covers(other, NOW)).isFalse();
        }
    }

    @SqlContractTest
    void aPardonedPunishmentStillCoversTheOffence(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            String player = PlayerFixtures.login(repositories.players(), "Offender", null, NOW);
            Punishment pardoned = mute(NOW);
            pardoned.setModifications(List.of(new PunishmentModification("m1", PunishmentModificationType.MANUAL_PARDON.name(), NOW, "Staff",
                null, "", null, null, null)));
            PlayerFixtures.insert(repositories.punishments(), player, pardoned);

            assertThat(new PunishedOffences(repositories.punishments()).covers(player, NOW.minusSeconds(5))).isTrue();
        }
    }

    @ExternalDialectTest
    void twoWritersPunishOneOffenceOnce(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory);
             ExecutorService threads = Executors.newFixedThreadPool(2)) {
            PlayerRepositories repositories = PlayerRepositories.on(database);
            String player = PlayerFixtures.login(repositories.players(), "Offender", null, NOW);
            PunishedOffences offences = new PunishedOffences(repositories.punishments());
            CyclicBarrier together = new CyclicBarrier(2);
            Runnable punish = () -> {
                await(together);
                database.unitOfWork().write(() -> {
                    repositories.lock().lock(player);
                    if (!offences.covers(player, NOW)) {
                        PlayerFixtures.insert(repositories.punishments(), player, mute(NOW));
                    }
                });
            };

            for (Future<?> writer : List.of(threads.submit(punish), threads.submit(punish))) {
                writer.get(30, TimeUnit.SECONDS);
            }

            assertThat(repositories.punishments().findByPlayer(player)).hasSize(1);
        }
    }

    private static Punishment mute(Instant issued) {
        return PlayerFixtures.punishment(6, ResolvedCategory.MUTE, issued, issued, HOUR);
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(30, TimeUnit.SECONDS);
        } catch (Exception failed) {
            throw new IllegalStateException(failed);
        }
    }
}
