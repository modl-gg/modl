package gg.modl.backend.livemoderation.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.instance.ParallelCalls;
import gg.modl.backend.instance.ParallelCalls.Outcome;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.repository.JooqLiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.player.repository.PlayerFixtures;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;

class WatchLimitsContractTest {
    private static final int CALLERS = 6;
    private static final WatchRequest ONE_DAY = new WatchRequest(24, "reason");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void simultaneousAddsNeverWatchMoreThanTheCap(DialectTarget target) throws Exception {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            fixture.watchOthers(WatchService.MAX_WATCHED - 1);

            List<Outcome<WatchEntry>> outcomes = ParallelCalls.run(CALLERS,
                caller -> fixture.add(PunishmentIssuer.staff("Staff" + caller, "staff-" + caller), caller));

            assertOneAddRefusedOthersWith(outcomes, LiveModerationFailures.LIVE_WATCH_FULL);
            assertThat(fixture.watches.countActive(fixture.now())).isEqualTo(WatchService.MAX_WATCHED);
        }
    }

    @SqlContractTest
    void simultaneousAddsOfOneStaffMemberNeverPassTheDailyQuota(DialectTarget target) throws Exception {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            PunishmentIssuer alice = PunishmentIssuer.staff("Alice", "staff-alice");
            fixture.recordAdds("staff-alice", WatchService.MAX_ADDS_PER_STAFF_PER_DAY - 1);

            List<Outcome<WatchEntry>> outcomes = ParallelCalls.run(CALLERS, caller -> fixture.add(alice, caller));

            assertOneAddRefusedOthersWith(outcomes, LiveModerationFailures.LIVE_WATCH_LIMIT);
            assertThat(fixture.watches.countAddsSince("staff-alice", fixture.now())).isEqualTo(WatchService.MAX_ADDS_PER_STAFF_PER_DAY);
            assertThat(fixture.watches.countActive(fixture.now())).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aWatchChangesOnlyTogetherWithItsAuditEntry(DialectTarget target) {
        try (Fixture fixture = Fixture.start(target, dataDirectory)) {
            PunishmentIssuer alice = PunishmentIssuer.staff("Alice", "staff-alice");
            String player = PlayerFixtures.uuid("Player0").toString();
            doThrow(new IllegalStateException("no audit entry")).when(fixture.audit).recordStaffAction(any(), any(), anyString());

            assertThatThrownBy(() -> fixture.add(alice, 0)).isInstanceOf(IllegalStateException.class);
            assertThat(fixture.watches.countActive(fixture.now())).isZero();
            assertThat(fixture.watches.countAddsSince("staff-alice", fixture.now())).isZero();

            doNothing().when(fixture.audit).recordStaffAction(any(), any(), anyString());
            fixture.add(alice, 0);
            doThrow(new IllegalStateException("no audit entry")).when(fixture.audit).recordStaffAction(any(), any(), anyString());
            assertThatThrownBy(() -> fixture.service.remove(fixture.kit.server(), "Alice", player)).isInstanceOf(IllegalStateException.class);
            assertThat(fixture.watches.countActive(fixture.now())).isEqualTo(1);
        }
    }

    private static void assertOneAddRefusedOthersWith(List<Outcome<WatchEntry>> outcomes, String code) {
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded())
            .hasSize(CALLERS - 1)
            .allSatisfy(outcome -> assertThat(outcome.failure()).isInstanceOfSatisfying(ConflictException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(code)));
    }

    private record Fixture(InstanceTestKit kit, JooqLiveWatchRepository watches, LogService audit, WatchService service)
        implements AutoCloseable {
        static Fixture start(DialectTarget target, Path dataDirectory) {
            InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory);
            PlayerRepositories repositories = PlayerRepositories.on(kit.database());
            for (int caller = 0; caller < CALLERS; caller++) {
                PlayerFixtures.login(repositories.players(), "Player" + caller, null, kit.clock().instant());
            }
            JooqLiveWatchRepository watches = new JooqLiveWatchRepository(kit.database().dsl(), kit.database().upserts());
            LogService audit = mock(LogService.class);
            return new Fixture(kit, watches, audit, new WatchService(kit.instanceRepository(), watches, repositories.players(),
                mock(MinecraftIssuerAuthorizer.class), mock(IssuerNameResolver.class), audit, kit.unitOfWork(), kit.clock()));
        }

        Instant now() {
            return kit.clock().instant();
        }

        WatchEntry add(PunishmentIssuer staff, int player) {
            return service.addFromPanel(kit.server(), staff, PlayerFixtures.uuid("Player" + player).toString(), ONE_DAY);
        }

        void watchOthers(int count) {
            kit.unitOfWork().write(() -> {
                for (int index = 0; index < count; index++) {
                    watches.put(new LiveWatchRow("other-" + index, PlayerFixtures.uuid("other-" + index).toString(), "reason", "Alice", now(),
                        now().plus(Duration.ofHours(1))));
                }
            });
        }

        void recordAdds(String staffKey, int count) {
            kit.unitOfWork().write(() -> {
                for (int index = 0; index < count; index++) {
                    watches.recordAdd(staffKey, now(), now().plus(WatchService.QUOTA_RETENTION));
                }
            });
        }

        @Override
        public void close() {
            kit.close();
        }
    }
}
