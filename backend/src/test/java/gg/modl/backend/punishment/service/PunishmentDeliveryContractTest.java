package gg.modl.backend.punishment.service;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.STAFF;
import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.MUTE;
import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.PunishmentFlows.DAY;
import static gg.modl.backend.punishment.service.PunishmentFlows.MOD;
import static gg.modl.backend.punishment.service.PunishmentFlows.MODERATOR;
import static gg.modl.backend.punishment.service.PunishmentFlows.OWNER_ISSUER;
import static gg.modl.backend.punishment.service.PunishmentFlows.idsOf;
import static gg.modl.backend.punishment.service.PunishmentFlows.request;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.DELETABLE;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.SINGLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.database.jooq.tables.records.StaffRecord;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.sync.MinecraftSyncService;
import gg.modl.backend.player.sync.Staff2faVerificationView;
import gg.modl.backend.player.sync.SyncPunishmentEntry;
import gg.modl.backend.player.sync.SyncResult;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentPhase;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.JooqStaffRepository;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jooq.DSLContext;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.junit.jupiter.api.io.TempDir;

class PunishmentDeliveryContractTest {
    private static final String STAFF_IP = "203.0.113.7";

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();
    private final PunishmentFlows flows = new PunishmentFlows(server, types);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void anOfflinePlayerIsStillDeniedAfterTheNominalExpiryUntilTheBanStarts(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("offline");
            String id = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(BAN, null, null, DAY));

            database.clock().advance(Duration.ofDays(2));
            assertThat(flows.login(services, player)).extracting(SimplePunishmentView::id).containsExactly(id);

            assertThat(services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf(player), id, true).success()).isTrue();
            assertThat(services.store().activeUntil(id)).isEqualTo(NOW.plusMillis(3 * DAY));

            database.clock().advance(Duration.ofDays(1).plusMillis(1));
            assertThat(flows.login(services, player)).isEmpty();
        }
    }

    @SqlContractTest
    void anUnstartedMuteReachesSyncUntilItStarts(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("muted");
            String id = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(MUTE, null, null, DAY));

            database.clock().advance(Duration.ofDays(2));
            assertThat(idsOf(flows.sync(database, services, List.of(player)).data().pendingPunishments())).containsExactly(id);

            services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf(player), id, true);
            assertThat(flows.login(services, player)).extracting(SimplePunishmentView::id).containsExactly(id);

            database.clock().advance(Duration.ofDays(1).plusMillis(1));
            assertThat(flows.login(services, player)).isEmpty();
            assertThat(idsOf(flows.sync(database, services, List.of(player)).data().pendingPunishments())).isEmpty();
        }
    }

    @SqlContractTest
    void punishmentsInForceIssuedBeforeTheLastSyncReachTheSnapshotWithoutAwaitingDelivery(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("imported");
            store.issue(player, draft("OLDBANID", BAN, null, NOW, null), ResolvedCategory.BAN);
            store.issue(player, draft("OLDMUTEI", MUTE, null, NOW, null), ResolvedCategory.MUTE);

            database.clock().advance(Duration.ofDays(2));
            SyncResult synced = flows.sync(database, services, List.of(player));

            assertThat(synced.data().pendingPunishments()).isEmpty();
            assertThat(synced.data().inForce()).singleElement().satisfies(inForce -> {
                assertThat(inForce.minecraftUuid()).isEqualTo(PunishmentStore.uuidOf(player).toString());
                assertThat(inForce.ban()).extracting(SimplePunishmentView::id).isEqualTo("OLDBANID");
                assertThat(inForce.mutes()).extracting(SimplePunishmentView::id).containsExactly("OLDMUTEI");
            });
        }
    }

    @SqlContractTest
    void aPardonDatedBeforeTheLastSyncLeavesTheSnapshotWithoutTheMute(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("pardoned");
            store.issue(player, draft("IMPMUTE1", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            database.clock().advance(Duration.ofDays(2));
            assertThat(flows.sync(database, services, List.of(player)).data().inForce())
                .singleElement().satisfies(inForce -> assertThat(inForce.mutes()).hasSize(1));

            store.punishments().appendModification("IMPMUTE1", 0,
                PunishmentStore.change("IMPPARDN", "MANUAL_PARDON", NOW.plus(Duration.ofHours(1)), null),
                PunishmentPatch.NONE, List.of());

            SyncResult synced = flows.sync(database, services, List.of(player));
            assertThat(synced.data().recentlyModifiedPunishments()).isEmpty();
            assertThat(synced.data().pendingPunishments()).isEmpty();
            assertThat(synced.data().inForce()).singleElement().satisfies(inForce -> {
                assertThat(inForce.minecraftUuid()).isEqualTo(PunishmentStore.uuidOf(player).toString());
                assertThat(inForce.mutes()).isEmpty();
            });
        }
    }

    @SqlContractTest
    void aShorteningDatedBeforeTheLastSyncReachesTheSnapshotWithItsNewExpiry(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("shortened");
            Instant shortenedAt = NOW.plus(Duration.ofHours(1));
            store.issue(player, draft("IMPMUTE2", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            store.punishments().appendModification("IMPMUTE2", 0,
                PunishmentStore.change("IMPSHORT", PunishmentModificationType.MANUAL_DURATION_CHANGE.name(),
                    shortenedAt, 3 * DAY),
                PunishmentPatch.builder().duration(3 * DAY).build(), List.of());

            database.clock().advance(Duration.ofDays(2));
            SyncResult synced = flows.sync(database, services, List.of(player));

            assertThat(synced.data().recentlyModifiedPunishments()).isEmpty();
            assertThat(synced.data().pendingPunishments()).isEmpty();
            assertThat(synced.data().inForce()).singleElement()
                .satisfies(inForce -> assertThat(inForce.mutes()).extracting(SimplePunishmentView::expiration)
                    .containsExactly(shortenedAt.plusMillis(3 * DAY).toEpochMilli()));
        }
    }

    @SqlContractTest
    void loginAndSyncChooseTheStartedMuteOverAnOlderOneThatNeverStarted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = startedMuteAndOlderUnstartedMute(services.store());
            database.clock().advance(Duration.ofMinutes(1));

            assertThat(flows.login(services, player)).extracting(SimplePunishmentView::id).containsExactly("NEWMUTE1");
            assertThat(flows.sync(database, services, List.of(player)).data().inForce())
                .singleElement().satisfies(inForce ->
                    assertThat(inForce.mutes()).extracting(SimplePunishmentView::id).containsExactly("NEWMUTE1"));
        }
    }

    @SqlContractTest
    void acknowledgingWhatSyncDeliversLeavesOneOfTwoMutesStarted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = startedMuteAndOlderUnstartedMute(services.store());
            database.clock().advance(Duration.ofMinutes(1));

            for (SyncPunishmentEntry pending : flows.sync(database, services, List.of(player)).data().pendingPunishments()) {
                services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf(player), pending.punishment().id(), true);
            }

            assertThat(services.store().punishment("NEWMUTE1").getStarted()).isNotNull();
            assertThat(services.store().punishment("OLDMUTE1").getStarted()).isNull();
        }
    }

    @SqlContractTest
    void aBulkPardonReleasesBansMutesAndQueuedPunishments(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("victim");
            store.issue(player, draft("BANBANBA", BAN, null, NOW, null), ResolvedCategory.BAN);
            store.issue(player, draft("MUTEMUTE", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            store.issue(player, draft("QUEUEDBA", BAN, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.BAN);

            database.clock().advance(Duration.ofSeconds(5));
            assertThat(flows.audit(database, services).bulkPardonByType(server, List.of(BAN, MUTE), "compromised", OWNER_ISSUER))
                .isEqualTo(3);

            SyncResult synced = flows.sync(database, services, List.of(player));
            assertThat(idsOf(synced.data().recentlyModifiedPunishments()))
                .containsExactlyInAnyOrder("BANBANBA", "MUTEMUTE", "QUEUEDBA");
            assertThat(synced.data().pendingPunishments()).isEmpty();
            assertThat(flows.login(services, player)).isEmpty();
            assertThat(store.punishment("QUEUEDBA").isUnstarted()).isFalse();
            verify(services.realtime(), times(3)).punishmentPardoned(eq(server), any());
        }
    }

    @SqlContractTest
    void aRollbackReleasesTheNextQueuedPunishmentInSync(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("queued");
            store.issue(player, draft("ACTIVEMU", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            store.issue(player, draft("WAITINGM", MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);

            database.clock().advance(Duration.ofSeconds(5));
            flows.audit(database, services).rollbackPunishment(server, "ACTIVEMU", "mistake", OWNER_ISSUER);

            assertThat(idsOf(flows.sync(database, services, List.of(player)).data().pendingPunishments())).containsExactly("WAITINGM");
            assertThat(store.punishment("WAITINGM").data().status()).isNull();
        }
    }

    @SqlContractTest
    void syncWithMoreThanTwoChunksMarksOnlyTheMissingPlayerOffline(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            List<String> players = new ArrayList<>();
            for (int index = 0; index < 1_200; index++) {
                players.add("p" + index);
            }
            services.store().addPlayers(players, true);
            database.unitOfWork().write(() -> database.dsl().update(PLAYERS).set(PLAYERS.SESSION_SERVER_NAME, "lobby").execute());
            MinecraftSyncService sync = flows.syncService(database, services, mock(StaffRepository.class));

            flows.runSync(sync, database, players, "lobby");
            assertThat(database.dsl().fetchCount(PLAYERS, PLAYERS.IS_ONLINE.eq(false))).isZero();

            flows.runSync(sync, database, players.subList(0, players.size() - 1), "lobby");
            assertThat(database.dsl().select(PLAYERS.ID).from(PLAYERS).where(PLAYERS.IS_ONLINE.eq(false)).fetch(PLAYERS.ID))
                .containsExactly("p1199");
        }
    }

    @SqlContractTest
    void syncRunsTheSameStatementsForTenAndFourHundredPlayers(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            AtomicInteger statements = new AtomicInteger();
            DSLContext counted = database.dsl().configuration().deriveAppending(new StatementCounter(statements)).dsl();
            PunishmentServices services = PunishmentServices.on(database, PunishmentStore.on(database, counted),
                types.types(), types.thresholds());
            List<String> players = new ArrayList<>();
            addBannedOnlinePlayers(services.store(), players, 10);
            statements.set(0);
            flows.sync(database, services, players);
            int forTen = statements.get();

            addBannedOnlinePlayers(services.store(), players, 400);
            statements.set(0);
            flows.sync(database, services, players);

            assertThat(statements.get()).isEqualTo(forTen);
        }
    }

    @SqlContractTest
    void aTwoFactorDeliveryQueuedAfterTheReadWaitsForTheNextSync(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            UUID first = addStaff(database, "staff-a", true);
            UUID late = addStaff(database, "staff-b", false);
            StaffRepository staff = spy(new JooqStaffRepository(database.dsl(), database.unitOfWork(),
                database.insertIfAbsent(), database.dialect()));
            doAnswer(call -> {
                Object pending = call.callRealMethod();
                database.unitOfWork().write(() -> database.dsl().update(STAFF)
                    .set(STAFF.TWO_FACTOR_PENDING_DELIVERY, true)
                    .where(STAFF.ID.eq("staff-b"))
                    .execute());
                return pending;
            }).doCallRealMethod().when(staff).findWithPendingTwoFactorDelivery();
            MinecraftSyncService sync = flows.syncService(database, services, staff);

            assertThat(flows.runSync(sync, database, List.of()).data().staff2faVerifications())
                .containsExactly(new Staff2faVerificationView(first.toString(), STAFF_IP));
            assertThat(flows.runSync(sync, database, List.of()).data().staff2faVerifications())
                .containsExactly(new Staff2faVerificationView(late.toString(), STAFF_IP));
        }
    }

    @SqlContractTest
    void thePanelOmittingDurationStatusAndLevelGetsTheBackendDecision(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("repeat");
            UUID uuid = PunishmentStore.uuidOf(player);

            String first = services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, null, null, null));
            String second = services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, "single", null, null));

            Punishment firstOffense = services.store().punishment(first);
            assertThat(firstOffense.data().offenseLevel()).isEqualTo("first");
            assertThat(firstOffense.data().status()).isEqualTo("low");
            assertThat(firstOffense.data().duration()).isEqualTo(PunishmentTypesFixture.SINGLE_FIRST);
            assertThat(firstOffense.enforcementCategory()).isEqualTo(ResolvedCategory.BAN);

            Punishment repeated = services.store().punishment(second);
            assertThat(repeated.data().offenseLevel()).isEqualTo("medium");
            assertThat(repeated.data().duration()).isEqualTo(PunishmentTypesFixture.SINGLE_MEDIUM);
            assertThat(repeated.data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
        }
    }

    @SqlContractTest
    void offensesQueuedBehindARunningBanStillEscalate(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            UUID uuid = PunishmentStore.uuidOf(services.store().addPlayer("burst"));

            services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, null, null, null));
            String second = services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, null, null, null));
            String third = services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, null, null, null));
            String fourth = services.issueFromPanel(server, uuid, MODERATOR, request(SINGLE, null, null, null));

            assertThat(services.store().punishment(second).isUnstarted()).isTrue();
            assertThat(services.store().punishment(third).isUnstarted()).isTrue();
            Punishment escalated = services.store().punishment(fourth);
            assertThat(escalated.data().offenseLevel()).isEqualTo("habitual");
            assertThat(escalated.data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
        }
    }

    @SqlContractTest
    void switchingStatWipingChangesWhatTheNextLoginWipes(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String player = store.addPlayer("wiped");
            store.issue(player, draft("EXPIRED1", BAN, DAY, NOW.minusMillis(2 * DAY), null), ResolvedCategory.BAN);
            UUID uuid = PunishmentStore.uuidOf(player);
            assertThat(flows.loginResult(services, player).pendingStatWipes()).isEmpty();

            services.mutations().addModification(server, uuid, "EXPIRED1",
                new AddModificationRequest(PunishmentModificationType.SET_WIPING_TRUE, "Moderator", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(store.punishment("EXPIRED1").data().wipeAfterExpiry()).isTrue();
            assertThat(flows.loginResult(services, player).pendingStatWipes()).singleElement()
                .satisfies(wipe -> assertThat(wipe.punishmentId()).isEqualTo("EXPIRED1"));

            services.mutations().addModification(server, uuid, "EXPIRED1",
                new AddModificationRequest(PunishmentModificationType.SET_WIPING_FALSE, "Moderator", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(store.punishment("EXPIRED1").data().wipeAfterExpiry()).isFalse();
            assertThat(flows.loginResult(services, player).pendingStatWipes()).isEmpty();
            assertThat(services.mutations().completeStatWipe("EXPIRED1").success()).isFalse();
        }
    }

    @SqlContractTest
    void deletingATypeChangesNoPunishment(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String banned = store.addPlayer("banned");
            String alt = store.addPlayer("alt");
            store.link(banned, alt);
            String id = services.issueFromPanel(server, PunishmentStore.uuidOf(banned), MOD,
                request(DELETABLE, "lenient", Map.of("altBlocking", true), null));
            Punishment before = store.punishment(id);
            Instant activeUntil = store.activeUntil(id);

            types.delete(DELETABLE);

            assertThat(store.punishment(id)).isEqualTo(before);
            assertThat(store.activeUntil(id)).isEqualTo(activeUntil);
            assertThat(flows.login(services, banned)).singleElement().satisfies(view -> {
                assertThat(view.category()).isEqualTo("BAN");
                assertThat(view.type()).isEqualTo("Griefing (deleted)");
            });
            assertThat(flows.login(services, alt)).singleElement()
                .satisfies(view -> assertThat(view.category()).isEqualTo("BAN"));
            assertThat(store.punishments().countByCategory(PunishmentPhase.ACTIVE, database.clock().instant()))
                .containsEntry(ResolvedCategory.BAN, 2L);
            assertThat(store.punishments().countByCategory(PunishmentPhase.UNSTARTED, database.clock().instant()))
                .containsEntry(ResolvedCategory.BAN, 0L);
        }
    }

    @SqlContractTest
    void anUnknownTypeIsRejected(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("p1");

            assertThatThrownBy(() -> services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(999, null, null, null))).isInstanceOf(ValidationException.class);
            assertThat(services.store().punishments().findByPlayer(player)).isEmpty();
        }
    }

    @SqlContractTest
    void creationAndDurationChangeTreatZeroAndNegativeAsPermanent(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            int index = 0;
            for (long duration : List.of(0L, -1L, -DAY)) {
                String player = store.addPlayer("player" + index++);
                UUID uuid = PunishmentStore.uuidOf(player);
                String created = services.issueFromPanel(server, uuid, MODERATOR,
                    request(BAN, null, null, duration));
                assertThat(store.activeUntil(created)).isEqualTo(PunishmentState.MAX);

                String timed = services.issueFromPanel(server, uuid, MOD, request(MUTE, null, null, DAY));
                Instant startedBefore = store.punishment(timed).getStarted();
                assertThat(services.mutations().changeDuration(server, timed, duration, "Moderator", null, Shortenings.PERMITTED, null)
                    .success()).isTrue();
                assertThat(store.activeUntil(timed)).isEqualTo(PunishmentState.MAX);
                assertThat(store.punishment(timed).getStarted()).isEqualTo(startedBefore);
            }
        }
    }

    @SqlContractTest
    void aRetriedCreationWritesAndPublishesOnce(DialectTarget target) {
        RetryInjection retries = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, retries)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("retried");

            String id = services.issueFromPanel(server, PunishmentStore.uuidOf(player), MOD,
                request(BAN, null, null, DAY));

            assertThat(retries.injected()).isPositive();
            assertThat(services.store().punishments().findByPlayer(player)).singleElement().satisfies(created -> {
                assertThat(created.getId()).isEqualTo(id);
                assertThat(created.data().reason()).isEqualTo("Rule broken");
                assertThat(created.getNotes()).isEmpty();
            });
            verify(services.realtime()).punishmentIssued(eq(server), argThat(issued -> issued.punishment().getId().equals(id)));
        }
    }

    private static String startedMuteAndOlderUnstartedMute(PunishmentStore store) {
        String player = store.addPlayer("twice");
        store.issue(player, draft("NEWMUTE1", MUTE, null, NOW, null), ResolvedCategory.MUTE);
        store.issue(player, new Punishment("OLDMUTE1", MUTE, "Mod", null, PunishmentIssuerKind.STAFF,
            NOW.minus(Duration.ofDays(1)), null, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
            draft("OLDMUTE1", MUTE, null, null, null).data().asMap()), ResolvedCategory.MUTE);
        return player;
    }

    private static void addBannedOnlinePlayers(PunishmentStore store, List<String> players, int total) {
        List<String> added = new ArrayList<>();
        for (int index = players.size(); index < total; index++) {
            added.add("p" + index);
        }
        store.addPlayers(added, true);
        added.forEach(player -> store.issue(player, draft("B-" + player, BAN, null, NOW, null), ResolvedCategory.BAN));
        players.addAll(added);
    }

    private static UUID addStaff(SqlTestDatabase database, String id, boolean pending) {
        UUID uuid = PunishmentStore.uuidOf(id);
        StaffRecord staff = new StaffRecord();
        staff.setId(id);
        staff.setEmail(id + "@example.com");
        staff.setUsername(id);
        staff.setUsernameLower(id);
        staff.setAssignedMinecraftUuid(uuid.toString());
        staff.setTwoFactorPendingDelivery(pending);
        staff.setTwoFactorSessionIp(STAFF_IP);
        staff.setCreatedAt(NOW);
        staff.setUpdatedAt(NOW);
        database.unitOfWork().write(() -> database.dsl().insertInto(STAFF).set(staff).execute());
        return uuid;
    }

    private static final class StatementCounter implements ExecuteListener {
        private final AtomicInteger statements;

        private StatementCounter(AtomicInteger statements) {
            this.statements = statements;
        }

        @Override
        public void executeStart(ExecuteContext context) {
            statements.incrementAndGet();
        }
    }
}
