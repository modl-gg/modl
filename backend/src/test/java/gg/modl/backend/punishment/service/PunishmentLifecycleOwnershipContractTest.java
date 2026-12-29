package gg.modl.backend.punishment.service;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.KICK;
import static gg.modl.backend.punishment.repository.PunishmentStore.MUTE;
import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CHAT_MUTE;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.CONFIGURED;
import static gg.modl.backend.punishment.service.PunishmentTypesFixture.VOICE_MUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentData;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentOperationStatus;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.request.CreateEvidenceRequest;
import gg.modl.backend.punishment.dto.request.CreateNoteRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.enforcement.QueuedPunishmentPromotionJob;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.type.VoiceScope;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.io.TempDir;

class PunishmentLifecycleOwnershipContractTest {
    private static final PunishmentIssuer MOD = PunishmentIssuer.staff("Mod", null);
    private static final long DAY = Duration.ofDays(1).toMillis();
    private static final PunishmentIssuer OWNER = PunishmentIssuer.staff("Owner", null);

    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();
    private final PunishmentFlows flows = new PunishmentFlows(server, types);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aStaffPardonedLinkedBanIsNotIssuedAgainAtTheNextLogin(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String alt = givenAltBlockedParent(store, "main", "alt", "PARENTID");
            String linkedId = flows.login(services, alt).getFirst().id();

            services.lifecycle().pardonPunishment(server, linkedId, "Moderator", null, "shared house", null);

            assertThat(flows.login(services, alt)).isEmpty();
            assertThat(store.punishments().findLinkedBans("PARENTID")).singleElement()
                .satisfies(linked -> assertThat(linked.punishment().isPardoned()).isTrue());
        }
    }

    @SqlContractTest
    void theLoginOfAnAltWhoseLinkedBanStaffPardonedTakesNoWriteUnit(DialectTarget target) {
        AtomicInteger commits = new AtomicInteger();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, attempt -> commits.incrementAndGet())) {
            PunishmentServices services = flows.services(database);
            String alt = givenAltBlockedParent(services.store(), "main", "alt", "PARENTID");
            String linkedId = flows.login(services, alt).getFirst().id();
            services.lifecycle().pardonPunishment(server, linkedId, "Moderator", null, "shared house", null);
            Player snapshot = Player.builder().id(alt).minecraftUuid(PunishmentStore.uuidOf(alt)).build();
            int before = commits.get();

            assertThat(services.linkedBans().enforceAltBlockingBans(server, snapshot)).isEmpty();

            assertThat(commits.get()).isEqualTo(before);
        }
    }

    @SqlContractTest
    void aLoginRacingAParentPardonNeverLeavesTheAltBanned(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            for (int round = 0; round < 8; round++) {
                String parentId = "PARENT0" + round;
                String alt = givenAltBlockedParent(store, "main" + round, "alt" + round, parentId);
                Player snapshot = Player.builder().id(alt).minecraftUuid(PunishmentStore.uuidOf(alt)).build();
                CountDownLatch start = new CountDownLatch(1);
                try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                    Future<?> login = executor.submit(() -> {
                        start.await();
                        return services.linkedBans().enforceAltBlockingBans(server, snapshot);
                    });
                    Future<?> pardon = executor.submit(() -> {
                        start.await();
                        return services.lifecycle().pardonPunishment(server, parentId, "Moderator", null, "appeal", null);
                    });
                    start.countDown();
                    login.get();
                    pardon.get();
                }

                assertThat(store.punishments().findLinkedBans(parentId))
                    .allSatisfy(linked -> assertThat(services.statusCalculator().isPunishmentActive(linked.punishment())).isFalse());
                assertThat(flows.login(services, alt)).isEmpty();
            }
        }
    }

    @SqlContractTest
    void aParentPardonAlsoPardonsTheLinkedBanQueuedBehindTheAltsOwnBan(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String alt = givenAltBlockedParent(store, "main", "alt", "PARENTID");
            store.issue(alt, draft("ALTSBANS", BAN, DAY, NOW, null), ResolvedCategory.BAN);
            String linkedId = services.issueFromPanel(server, PunishmentStore.uuidOf(alt), MOD, linkedBanTo("PARENTID"));
            assertThat(store.punishment(linkedId).isUnstarted()).isTrue();

            services.lifecycle().pardonPunishment(server, "PARENTID", "Moderator", null, "appeal", null);

            Punishment linked = store.punishment(linkedId);
            assertThat(linked.isPardoned()).isTrue();
            assertThat(linked.getModifications()).extracting(PunishmentModification::type)
                .containsExactly(PunishmentModificationType.SYSTEM_PARDON.name());

            services.lifecycle().pardonPunishment(server, "ALTSBANS", "Moderator", null, "served", null);

            assertThat(store.punishment(linkedId).isPardoned()).isTrue();
            assertThat(store.punishment(linkedId).getStarted()).isNull();
            assertThat(flows.login(services, alt)).isEmpty();
        }
    }

    @SqlContractTest
    void aParentDurationChangeReachesTheLinkedBanQueuedBehindTheAltsOwnBan(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String alt = givenAltBlockedParent(store, "main", "alt", "PARENTID");
            store.issue(alt, draft("ALTSBANS", BAN, DAY, NOW, null), ResolvedCategory.BAN);
            String linkedId = services.issueFromPanel(server, PunishmentStore.uuidOf(alt), MOD, linkedBanTo("PARENTID"));

            services.mutations().changeDuration(server, "PARENTID", 3 * DAY, "Moderator", null, Shortenings.PERMITTED, null);

            Punishment linked = store.punishment(linkedId);
            assertThat(linked.getModifications()).singleElement().satisfies(change -> {
                assertThat(change.type()).isEqualTo(PunishmentModificationType.MANUAL_DURATION_CHANGE.name());
                assertThat(change.effectiveDuration()).isEqualTo(3 * DAY);
            });
            assertThat(linked.isUnstarted()).isTrue();
            assertThat(linked.getStarted()).isNull();
        }
    }

    @SqlContractTest
    void aPardonStartsTheQueuedMuteOfAnOnlinePlayer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.addPlayers(List.of("muted"), true);
            store.issue("muted", draft("ACTIVEMU", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            store.issue("muted", draft("WAITINGM", MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);

            services.lifecycle().pardonPunishment(server, "ACTIVEMU", "Moderator", null, "done", null);

            assertThat(store.punishment("WAITINGM").data().status()).isNull();
            verify(services.realtime()).punishmentsTookEffect(eq(server), argThat(promoted -> ids(promoted).equals(List.of("WAITINGM"))));
        }
    }

    @SqlContractTest
    void anExpiredMuteHandsOverToTheQueuedOneWhileThePlayerIsOnline(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.addPlayers(List.of("muted"), true);
            store.issue("muted", draft("ACTIVEMU", MUTE, DAY, NOW, null), ResolvedCategory.MUTE);
            store.issue("muted", draft("WAITINGM", MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);
            QueuedPunishmentPromotionJob job = new QueuedPunishmentPromotionJob(store.punishments(), services.promotion(),
                mock(InstanceContext.class), mock(ScheduledDatabaseJobs.class), database.clock());

            assertThat(job.promoteDue(server)).isZero();
            database.clock().advance(Duration.ofDays(1).plusSeconds(1));

            assertThat(job.promoteDue(server)).isEqualTo(1);
            assertThat(store.punishment("WAITINGM").data().status()).isNull();
            assertThat(job.promoteDue(server)).isZero();
        }
    }

    @SqlContractTest
    void aScopeChangeStartsTheQueuedMuteItFrees(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.addPlayers(List.of("muted"), true);
            store.issue("muted", draft("ACTIVEMU", CHAT_MUTE, 7 * DAY, NOW, null), ResolvedCategory.MUTE);
            store.issue("muted", draft("WAITINGM", VOICE_MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);
            types.scope(CHAT_MUTE, VoiceScope.CHAT_AND_VOICE);
            QueuedPunishmentPromotionJob job = new QueuedPunishmentPromotionJob(store.punishments(), services.promotion(),
                mock(InstanceContext.class), mock(ScheduledDatabaseJobs.class), database.clock());
            assertThat(job.promoteDue(server)).isZero();
            types.scope(CHAT_MUTE, VoiceScope.CHAT);
            assertThat(job.promoteDue(server)).isZero();

            job.muteRulesChanged();

            assertThat(job.promoteDue(server)).isEqualTo(1);
            assertThat(store.punishment("WAITINGM").data().status()).isNull();
            verify(services.realtime()).punishmentsTookEffect(eq(server), argThat(promoted -> ids(promoted).equals(List.of("WAITINGM"))));
            assertThat(job.promoteDue(server)).isZero();
        }
    }

    @SqlContractTest
    void aQueuedMuteIsNeitherPushedNorStartedByAnAcknowledgement(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("muted");
            UUID uuid = PunishmentStore.uuidOf(player);
            String current = services.issueFromPanel(server, uuid, MOD, request(MUTE, DAY));
            services.lifecycle().acknowledgePunishment(server, uuid, current, true);

            String queued = services.issueFromPanel(server, uuid, MOD, request(MUTE, DAY));

            verify(services.realtime(), never()).punishmentIssued(eq(server), argThat(issued -> issued.punishment().getId().equals(queued)));
            verify(services.realtime()).punishmentQueued(eq(server), argThat(issued -> issued.punishment().getId().equals(queued)));
            assertThat(services.lifecycle().acknowledgePunishment(server, uuid, queued, true).status())
                .isEqualTo(PunishmentOperationStatus.NO_OP);
            Punishment waiting = services.store().punishment(queued);
            assertThat(waiting.getStarted()).isNull();
            assertThat(waiting.data().status()).isEqualTo(PunishmentStatus.UNSTARTED);
        }
    }

    @SqlContractTest
    void aQueuedMuteWithAChangedDurationRunsOnlyFromItsPromotion(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.addPlayers(List.of("muted"), true);
            store.issue("muted", draft("ACTIVEMU", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            store.issue("muted", draft("WAITINGM", MUTE, 3 * DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);

            services.mutations().changeDuration(server, "WAITINGM", DAY, "Moderator", null, Shortenings.PERMITTED, null);

            Punishment waiting = store.punishment("WAITINGM");
            assertThat(waiting.getStarted()).isNull();
            assertThat(waiting.data().status()).isEqualTo(PunishmentStatus.UNSTARTED);

            database.clock().advance(Duration.ofDays(2));
            assertThat(services.statusCalculator().getEffectiveExpiry(store.punishment("WAITINGM")))
                .isEqualTo(database.clock().instant().plus(Duration.ofDays(1)));

            services.lifecycle().pardonPunishment(server, "ACTIVEMU", "Moderator", null, "done", null);

            Punishment promoted = store.punishment("WAITINGM");
            assertThat(promoted.data().status()).isNull();
            assertThat(promoted.getStarted()).isNull();
            assertThat(store.activeUntil("WAITINGM")).isEqualTo(PunishmentState.MAX);

            database.clock().advance(Duration.ofHours(1));
            services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf("muted"), "WAITINGM", true);
            assertThat(store.punishment("WAITINGM").getStarted()).isEqualTo(database.clock().instant());
            assertThat(store.activeUntil("WAITINGM")).isEqualTo(database.clock().instant().plus(Duration.ofDays(1)));
        }
    }

    @SqlContractTest
    void aDurationChangeOnABanThatHasNotStartedLeavesItsClockStoppedUntilItIsEnforced(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.addPlayers(List.of("offline"), false);
            store.issue("offline", draft("OFFLINEB", BAN, 7 * DAY, null, null), ResolvedCategory.BAN);

            services.mutations().changeDuration(server, "OFFLINEB", 3 * DAY, "Moderator", null, Shortenings.PERMITTED, null);

            assertThat(store.punishment("OFFLINEB").getStarted()).isNull();
            assertThat(store.activeUntil("OFFLINEB")).isEqualTo(PunishmentState.MAX);

            database.clock().advance(Duration.ofDays(5));
            services.lifecycle().acknowledgePunishment(server, PunishmentStore.uuidOf("offline"), "OFFLINEB", true);
            assertThat(store.punishment("OFFLINEB").getStarted()).isEqualTo(database.clock().instant());
            assertThat(store.activeUntil("OFFLINEB")).isEqualTo(database.clock().instant().plus(Duration.ofDays(3)));
        }
    }

    @SqlContractTest
    void anAcknowledgementCannotOvertakeAnOlderMuteThatHasNotStarted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("muted");
            UUID uuid = PunishmentStore.uuidOf(player);
            services.store().issue(player, draft("AAAAAAAA", MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);
            services.store().issue(player, draft("ZZZZZZZZ", MUTE, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.MUTE);

            assertThat(services.lifecycle().acknowledgePunishment(server, uuid, "ZZZZZZZZ", true).status())
                .isEqualTo(PunishmentOperationStatus.NO_OP);
            assertThat(services.store().punishment("ZZZZZZZZ").getStarted()).isNull();
            assertThat(services.lifecycle().acknowledgePunishment(server, uuid, "AAAAAAAA", true).status())
                .isEqualTo(PunishmentOperationStatus.SUCCESS);
        }
    }

    @SqlContractTest
    void aKickOfAPlayerWhoIsNotOnlineIsRefusedAndLeavesNoRecord(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("offline");
            UUID uuid = PunishmentStore.uuidOf(player);

            assertThatThrownBy(() -> services.issueFromPanel(server, uuid, MOD, request(KICK, null)))
                .isInstanceOfSatisfying(ConflictException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentLifecycleService.TARGET_OFFLINE));
            assertThat(flows.login(services, player)).isEmpty();
        }
    }

    @SqlContractTest
    void aFailedKickIsDeliveredAgainOnlyWithinTheSessionItWasIssuedIn(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = "kicked";
            services.store().addPlayers(List.of(player), true);
            startSession(database, player);
            UUID uuid = PunishmentStore.uuidOf(player);
            String kick = services.issueFromPanel(server, uuid, MOD, request(KICK, null));

            assertThat(services.lifecycle().acknowledgePunishment(server, uuid, kick, false).status())
                .isEqualTo(PunishmentOperationStatus.NO_OP);

            assertThat(services.store().punishment(kick).getStarted()).isNull();
            assertThat(pendingOf(database, services, player)).containsExactly(kick);
            assertThat(services.lifecycle().acknowledgePunishment(server, uuid, kick, true).status())
                .isEqualTo(PunishmentOperationStatus.SUCCESS);
            assertThat(services.store().punishment(kick).getStarted()).isNotNull();

            String missed = services.issueFromPanel(server, uuid, MOD, request(KICK, null));
            assertThat(pendingOf(database, services, player)).containsExactly(missed);
            database.clock().advance(Duration.ofSeconds(20));
            startSession(database, player);

            assertThat(flows.login(services, player)).isEmpty();
            assertThat(pendingOf(database, services, player)).isEmpty();
            assertThat(services.store().punishment(missed).getStarted()).isNull();
        }
    }

    @SqlContractTest
    void aBanPardonLeavesAMuteAlone(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("muted");
            services.store().issue(player, draft("MUTEMUTE", MUTE, null, NOW, null), ResolvedCategory.MUTE);

            assertThatThrownBy(() -> services.lifecycle().pardonPunishment(server, "MUTEMUTE", "Mod", null, null, "ban"))
                .isInstanceOfSatisfying(ValidationException.class,
                    rejection -> assertThat(rejection.getMachineCode()).isEqualTo(PardonTargets.TYPE_MISMATCH));
            assertThat(services.store().punishment("MUTEMUTE").hasEndedEnforcement()).isFalse();

            assertThat(services.lifecycle().pardonPunishment(server, "MUTEMUTE", "Mod", null, null, "mute").success()).isTrue();
        }
    }

    @SqlContractTest
    void aCreationOverItsBoundsWritesNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("target");
            UUID uuid = PunishmentStore.uuidOf(player);
            List<CreateEvidenceRequest> evidence = Collections.nCopies(51,
                new CreateEvidenceRequest("seen", "text", null, null, null, null));
            List<CreatePunishmentRequest> oversized = List.of(
                new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, null, evidence, null, null, null, null, "x", null),
                new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, null, null, Collections.nCopies(51, "REPORT-1"), null, null, null, "x", null),
                new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, BAN, List.of(new CreateNoteRequest("n".repeat(4001))),
                    null, null, null, null, null, "x", null),
                new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, 999, null, null, null, null, null, null, "x", null));

            for (CreatePunishmentRequest request : oversized) {
                assertThatThrownBy(() -> services.issueFromPanel(server, uuid, MOD, request))
                    .isInstanceOf(ValidationException.class);
            }
            assertThat(services.store().punishments().findByPlayer(player)).isEmpty();
        }
    }

    @SqlContractTest
    void thePluginToggleRefusesAnOptionTheTypeDoesNotOffer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("cheater");
            services.store().issue(player, draft("CHEATING", CONFIGURED, DAY, NOW, null), ResolvedCategory.BAN);

            assertThatThrownBy(() -> services.mutations().toggleOption(server, "CHEATING", "ALT_BLOCKING", true, "Mod", null, Shortenings.PERMITTED))
                .isInstanceOf(ValidationException.class);
            assertThat(services.store().punishment("CHEATING").data().altBlocking()).isFalse();
        }
    }

    @SqlContractTest
    void aRolledBackQueuedPunishmentLeavesTheQueue(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("queued");
            services.store().issue(player, draft("QUEUEDBA", BAN, DAY, null, PunishmentStatus.UNSTARTED), ResolvedCategory.BAN);

            services.lifecycle().rollbackPunishment(server, "QUEUEDBA", OWNER, "mistake");

            assertThat(services.store().punishment("QUEUEDBA").data().status()).isNull();
            assertThat(services.store().punishments().findEnforcementRelevant(player, database.clock().instant())).isEmpty();
        }
    }

    @SqlContractTest
    void aDurationOfZeroIsStoredAsPermanentWithoutANote(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            String player = services.store().addPlayer("muted");
            services.store().issue(player, draft("MUTEMUTE", MUTE, DAY, NOW, null), ResolvedCategory.MUTE);

            services.mutations().changeDuration(server, "MUTEMUTE", 0L, "Mod", null, Shortenings.PERMITTED, null);

            Punishment changed = services.store().punishment("MUTEMUTE");
            assertThat(changed.getNotes()).isEmpty();
            assertThat(changed.getModifications()).singleElement()
                .satisfies(change -> assertThat(change.effectiveDuration()).isZero());
            assertThat(services.store().activeUntil("MUTEMUTE")).isEqualTo(PunishmentState.MAX);
        }
    }

    private String givenAltBlockedParent(PunishmentStore store, String main, String alt, String parentId) {
        store.addPlayer(main);
        store.addPlayer(alt);
        store.link(main, alt);
        Punishment parent = draft(parentId, BAN, null, NOW, null);
        parent.data().setAltBlocking(true);
        store.issue(main, parent, ResolvedCategory.BAN);
        return alt;
    }

    private static void startSession(SqlTestDatabase database, String player) {
        database.unitOfWork().write(() -> database.dsl().update(PLAYERS)
            .set(PLAYERS.LAST_LOGIN_AT, database.clock().instant())
            .where(PLAYERS.ID.eq(player))
            .execute());
    }

    private List<String> pendingOf(SqlTestDatabase database, PunishmentServices services, String player) {
        return PunishmentFlows.idsOf(flows.sync(database, services, List.of(player)).data().pendingPunishments());
    }

    private static CreatePunishmentRequest request(int ordinal, Long duration) {
        return new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, ordinal, null, null, null, null, null, null, "Rule broken", duration);
    }

    private static CreatePunishmentRequest linkedBanTo(String parentId) {
        return new CreatePunishmentRequest("Mod", null, PunishmentIssuerKind.STAFF, Punishment.LINKED_BAN_TYPE_ORDINAL, null, null,
            null, null, null, new HashMap<>(Map.of(PunishmentData.LINKED_BAN_ID, parentId)), "Ban evasion", null);
    }

    private static List<String> ids(List<PunishmentRecord> records) {
        List<String> ids = new ArrayList<>();
        records.forEach(record -> ids.add(record.punishment().getId()));
        return ids;
    }
}
