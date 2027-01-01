package gg.modl.backend.player.service;

import static gg.modl.backend.database.jooq.Tables.APPEAL_CODES;
import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_LINKS;
import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.player.repository.PlayerFixtures.NOW;
import static gg.modl.backend.player.repository.PlayerFixtures.uuid;
import static gg.modl.backend.punishment.repository.PunishmentStore.change;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.appeal.repository.AppealCodeRepository;
import gg.modl.backend.appeal.repository.JooqAppealCodeRepository;
import gg.modl.backend.appeal.service.AppealServices;
import gg.modl.backend.appeal.service.WaitingAppealCodes;
import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.iplookup.http.IpLookupTransport;
import gg.modl.backend.iplookup.model.IpFacts;
import gg.modl.backend.iplookup.model.IpLookup;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import gg.modl.backend.iplookup.model.VpnStatus;
import gg.modl.backend.iplookup.provider.IpLookupClients;
import gg.modl.backend.iplookup.repository.JooqIpLookupRepository;
import gg.modl.backend.iplookup.service.AddressForwardingMonitor;
import gg.modl.backend.iplookup.service.IpLookupBackoff;
import gg.modl.backend.iplookup.service.IpLookupService;
import gg.modl.backend.iplookup.settings.PlayerAddressSettings;
import gg.modl.backend.iplookup.settings.PlayerAddressSettingsStore;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.maintenance.MaintenanceKind;
import gg.modl.backend.maintenance.MaintenanceLease;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.maintenance.TestMaintenance;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.dto.response.LoginCheckResult;
import gg.modl.backend.player.dto.response.PlayerJoinResult;
import gg.modl.backend.player.notification.PlayerNotificationLinks;
import gg.modl.backend.player.notification.PlayerNotificationType;
import gg.modl.backend.player.notification.PlayerNotificationView;
import gg.modl.backend.player.notification.WaitingNotifications;
import gg.modl.backend.player.repository.PlayerFixtures;
import gg.modl.backend.player.repository.PlayerParts;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.sync.SyncProtoFactory;
import gg.modl.backend.player.settings.StaffNoteSettings;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.enforcement.DeliveredPunishments;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.enforcement.PunishmentPromotion;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.enforcement.TestMuteChannelRules;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.AltBlockingParents;
import gg.modl.backend.punishment.service.EvidenceFileAttachments;
import gg.modl.backend.punishment.service.LinkedBans;
import gg.modl.backend.punishment.service.PunishmentAmendments;
import gg.modl.backend.punishment.service.PunishmentChangePushes;
import gg.modl.backend.punishment.service.PunishmentDurationCalculator;
import gg.modl.backend.punishment.service.PunishmentIssuing;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.RestrictionPardons;
import gg.modl.backend.punishment.type.PunishmentDefaultSettingsService;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.MinecraftPunishmentViews;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.MinecraftTicketService;
import gg.modl.backend.ticket.service.TicketService;
import gg.modl.backend.webhook.WebhookPublisher;
import gg.modl.proto.fixtures.NoticeFields;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.jooq.DSLContext;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class PlayerLoginServiceContractTest {
    private static final String HOME = "203.0.113.7";
    private static final int CHECK_STATEMENT_GUARD = 8;
    private static final int JOIN_STATEMENT_GUARD = 15;
    private static final int MUTE = 1;
    private static final int BAN = 2;
    private static final List<PunishmentType> TYPES = List.of(
        PunishmentType.builder().ordinal(0).name("Kick").build(),
        PunishmentType.builder().ordinal(MUTE).name("Mute").build(),
        PunishmentType.builder().ordinal(BAN).name("Ban").build(),
        PunishmentType.builder().ordinal(Punishment.LINKED_BAN_TYPE_ORDINAL).name("Linked Ban").build());

    private final Server server = TestServers.server("server", "admin@example.com");
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final MaintenanceOperations maintenance = TestMaintenance.none();
    private final AtomicInteger statements = new AtomicInteger();
    private final AtomicInteger commits = new AtomicInteger();
    private final WriteAttemptHook countingCommits = attempt -> commits.incrementAndGet();

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aCheckOfAPlayerWithNothingToRefuseWritesNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countingCommits)) {
            Logins logins = logins(database);

            assertThat(logins.check("Steve", HOME).activePunishments()).isEmpty();
            assertThat(commits).hasValue(0);
            assertThat(database.dsl().fetchCount(PLAYERS)).isZero();

            logins.join("Steve", HOME);
            statements.set(0);
            commits.set(0);

            assertThat(logins.check("Steve", HOME).activePunishments()).isEmpty();
            assertThat(commits).hasValue(0);
            assertThat(statements.get()).isPositive().isLessThanOrEqualTo(CHECK_STATEMENT_GUARD);
        }
    }

    @SqlContractTest
    void theCheckCarriesTheWaitingAppealCodesOfABannedPlayer(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("Steve", HOME);
            Punishment ban = altBlockingBan(database, "Steve");
            AppealCodeRepository codes =
                new JooqAppealCodeRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent());
            Instant expiry = database.clock().instant().plus(Duration.ofMinutes(15));
            AppealCode banCode = new AppealCode(ban.getId(), uuid("Steve").toString(), "K7M2QX", expiry);
            AppealCode muteCode = new AppealCode("ZMUTE001", uuid("Steve").toString(), "W9T4RZ", expiry.plusSeconds(1));
            codes.replace(banCode);
            codes.replace(muteCode);
            codes.replace(new AppealCode("OTHERBAN", uuid("Alex").toString(), "H3N8YD", expiry));

            LoginCheckResult refused = logins.check("Steve", HOME);

            assertThat(DeliveredPunishments.refusal(refused.activePunishments())).isPresent();
            assertThat(refused.appealCodes()).containsExactly(banCode, muteCode);
            assertThat(refused.toString()).doesNotContain("K7M2QX", "W9T4RZ");
        }
    }

    @SqlContractTest
    void aFailingCodeLookupDoesNotFailTheLogin(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("Steve", HOME);
            database.unitOfWork().write(() -> {
                database.dsl().dropTable(APPEAL_CODES).execute();
            });

            LoginCheckResult admitted = logins.check("Steve", HOME);

            assertThat(admitted.activePunishments()).isEmpty();
            assertThat(admitted.appealCodes()).isEmpty();
        }
    }

    @SqlContractTest
    void theCheckNamesWhenAKnownPlayerWasFirstSeen(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);

            assertThat(logins.check("Steve", HOME).firstSeen()).isEqualTo(database.clock().instant());
            Instant joinedAt = database.clock().instant();
            logins.join("Steve", HOME);
            database.clock().advance(Duration.ofHours(3));

            assertThat(logins.check("Steve", HOME).firstSeen()).isEqualTo(joinedAt);
        }
    }

    @SqlContractTest
    void anAdmittedJoinNamesWhenThePlayerWasFirstSeen(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            Instant firstJoin = database.clock().instant();

            assertThat(logins.join("Steve", HOME).firstSeenAt()).isEqualTo(firstJoin);
            database.clock().advance(Duration.ofHours(3));
            assertThat(logins.join("Steve", HOME).firstSeenAt()).isEqualTo(firstJoin);
        }
    }

    @SqlContractTest
    void theCheckNamesTheImportedHistoryOfAPlayerWhoNeverJoinedLive(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            Instant firstAddressed = NOW.minus(Duration.ofDays(900));
            Instant named = NOW.minus(Duration.ofDays(400));
            IPEntry address = IPEntry.builder().ipAddress(HOME).firstLogin(firstAddressed).lastLogin(named).build();
            PlayerFixtures.seed(PlayerRepositories.on(database), Player.builder()
                .id("veteran00000001")
                .minecraftUuid(uuid("Veteran"))
                .usernames(new ArrayList<>(List.of(new UsernameEntry("Veteran", named))))
                .ipAddresses(new ArrayList<>(List.of(address)))
                .build());
            assertThat(player(database, "Veteran").getFirstJoinAt()).isNull();

            assertThat(logins.check("Veteran", HOME).firstSeen()).isEqualTo(firstAddressed);
        }
    }

    @SqlContractTest
    void aCheckDuringADatabaseMoveIsRefusedAsMoving(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            try (MaintenanceLease move = maintenance.acquire(MaintenanceKind.DATABASE_MOVE)) {
                assertThatThrownBy(() -> logins.check("Steve", HOME))
                    .isInstanceOfSatisfying(DatabaseUnavailableException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(DatabaseUnavailableException.Reason.MOVING));
            }
        }
    }

    @SqlContractTest
    void onlyTheJoinThatCreatesThePlayerReportsItAsCreated(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);

            PlayerJoinResult first = logins.join("Steve", HOME);
            PlayerJoinResult second = logins.join("Steve", HOME);

            assertThat(first.created()).isTrue();
            assertThat(second.created()).isFalse();
            assertThat(second.sessionStartedAt()).isNotNull();
        }
    }

    @SqlContractTest
    void aCachedLookupIsAppliedToTheAddressAtJoin(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.YES, "US"));

            logins.join("Steve", HOME);

            IPEntry stored = PlayerRepositories.on(database).players()
                .findByMinecraftUuid(uuid("Steve").toString(), PlayerParts.IPS)
                .orElseThrow().getIpAddresses().getFirst();
            assertThat(stored.getCountry()).isEqualTo("US");
            assertThat(stored.isProxy()).isTrue();
        }
    }

    @SqlContractTest
    void anAltSharingOnlyAnUnverifiedAddressIsAllowedWithoutWritesAndLinkedAtJoin(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countingCommits)) {
            Logins logins = logins(database);
            logins.join("Main", HOME);
            altBlockingBan(database, "Main");
            commits.set(0);

            assertThat(logins.check("Alt", HOME).activePunishments()).isEmpty();
            assertThat(commits).hasValue(0);
            assertThat(logins.join("Alt", HOME).activePunishments()).isEmpty();
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void playersArrivingFromALoopbackAddressAreNeverLinked(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("Main", "127.0.0.1");
            altBlockingBan(database, "Main");

            assertThat(logins.check("Other", "127.0.0.1").activePunishments()).isEmpty();
            assertThat(logins.join("Other", "127.0.0.1").activePunishments()).isEmpty();
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isZero();
        }
    }

    @SqlContractTest
    void aNewAltOfAnAltBlockedPlayerIsRefusedAtItsCheckWithOneLinkedBanAndNoPresence(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            String parentId = altBlockingBan(database, "Main").getId();

            LoginCheckResult first = logins.check("Alt", HOME);
            LoginCheckResult second = logins.check("Alt", HOME);

            assertThat(first.activePunishments()).extracting(SimplePunishmentView::category).containsExactly("BAN");
            assertThat(first.activePunishments()).allMatch(SimplePunishmentView::started);
            assertThat(second.activePunishments()).extracting(SimplePunishmentView::category).containsExactly("BAN");
            assertThat(database.dsl().fetchCount(PUNISHMENTS, PUNISHMENTS.LINKED_BAN_ID.eq(parentId))).isEqualTo(1);
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isEqualTo(2);
            PlayersRecord alt = player(database, "Alt");
            assertThat(alt.getIsOnline()).isFalse();
            assertThat(alt.getLastLoginAt()).isNull();
            assertThat(database.dsl().fetchCount(PLAYER_IPS, PLAYER_IPS.PLAYER_ID.eq(alt.getId()))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aLinkedBanThatStaffShortenedIsNotIssuedAgainAfterItEnded(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            String parentId = altBlockingBan(database, "Main").getId();
            String linkedId = logins.check("Alt", HOME).activePunishments().getFirst().id();
            PunishmentRepository punishments = PlayerRepositories.on(database).punishments();
            database.unitOfWork().write(() -> punishments.appendModification(linkedId,
                punishments.findById(linkedId).orElseThrow().version(),
                change("SHORTER1", PunishmentModificationType.MANUAL_DURATION_CHANGE.name(), database.clock().instant(),
                    Duration.ofHours(1).toMillis()),
                PunishmentPatch.NONE, List.of()));
            database.clock().advance(Duration.ofHours(2));

            assertThat(logins.check("Alt", HOME).activePunishments()).isEmpty();
            assertThat(database.dsl().fetchCount(PUNISHMENTS, PUNISHMENTS.LINKED_BAN_ID.eq(parentId))).isEqualTo(1);
        }
    }

    @SqlContractTest
    void anAltWhoseOwnAddressRowIsStillFlaggedAsAProxyIsRefusedByItsLoginAddress(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.YES, "NL"));
            logins.join("Alt", HOME);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            altBlockingBan(database, "Main");

            assertThat(logins.check("Alt", HOME).activePunishments())
                .extracting(SimplePunishmentView::typeOrdinal).containsExactly(Punishment.LINKED_BAN_TYPE_ORDINAL);
        }
    }

    @SqlContractTest
    void aRepeatedRefusedCheckWritesNoLinkRowAndCommitsOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countingCommits)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            altBlockingBan(database, "Main");
            logins.check("Alt", HOME);
            List<?> links = database.dsl().selectFrom(PLAYER_LINKS)
                .orderBy(PLAYER_LINKS.PLAYER_ID).fetch().map(row -> row.intoList());

            database.clock().advance(Duration.ofMinutes(5));
            statements.set(0);
            commits.set(0);
            logins.check("Alt", HOME);

            assertThat(commits).hasValue(1);
            assertThat(statements.get()).isLessThanOrEqualTo(JOIN_STATEMENT_GUARD + CHECK_STATEMENT_GUARD);
            assertThat(database.dsl().selectFrom(PLAYER_LINKS).orderBy(PLAYER_LINKS.PLAYER_ID).fetch().map(row -> row.intoList()))
                .isEqualTo(links);
        }
    }

    @SqlContractTest
    void aBanIssuedBetweenCheckAndJoinRefusesTheJoinAndWithdrawsThePresence(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            PlayerJoinResult earlier = logins.join("Steve", HOME);
            logins.disconnect("Steve", earlier.sessionStartedAt());
            assertThat(logins.check("Steve", HOME).activePunishments()).isEmpty();
            Punishment ban = PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, "Steve").getId(),
                PlayerFixtures.punishment(BAN, ResolvedCategory.BAN, NOW, null, null));

            PlayerJoinResult refused = logins.join("Steve", HOME);

            assertThat(refused.sessionStartedAt()).isNull();
            assertThat(refused.firstSeenAt()).isNull();
            assertThat(refused.pendingNotifications()).isEmpty();
            assertThat(refused.activePunishments()).singleElement().satisfies(view -> {
                assertThat(view.id()).isEqualTo(ban.getId());
                assertThat(view.started()).isTrue();
            });
            assertThat(player(database, "Steve").getIsOnline()).isFalse();
        }
    }

    @SqlContractTest
    void aDisconnectOfAnEarlierSessionKeepsTheNewerOneOpen(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            Instant first = logins.join("Steve", HOME).sessionStartedAt();
            database.clock().advance(Duration.ofSeconds(30));
            Instant second = logins.join("Steve", HOME).sessionStartedAt();

            logins.disconnect("Steve", first);
            assertThat(player(database, "Steve").getIsOnline()).isTrue();

            database.clock().advance(Duration.ofSeconds(30));
            logins.disconnect("Steve", second);
            PlayersRecord stored = player(database, "Steve");
            assertThat(stored.getIsOnline()).isFalse();
            assertThat(stored.getTotalPlaytimeSeconds()).isEqualTo(60L);
        }
    }

    @SqlContractTest
    void aWarningGivenWhileThePlayerIsAwayIsDeliveredAtEachJoinUntilAcknowledged(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            logins.join("Steve", HOME);

            logins.players().createNote(server, uuid("Steve").toString(), PlayerNoteKind.WARNING, "spam", "Console",
                MinecraftIssuer.of(null, true));
            List<PlayerNotificationView> delivered = logins.join("Steve", HOME).pendingNotifications();
            List<PlayerNotificationView> redelivered = logins.join("Steve", HOME).pendingNotifications();
            logins.players().acknowledgeNotifications(server, uuid("Steve").toString(),
                List.of(String.valueOf(delivered.getFirst().id())));

            assertThat(delivered).singleElement().satisfies(notice -> {
                assertThat(notice.type()).isEqualTo(PlayerWarnings.NOTIFICATION_TYPE);
                assertThat(notice.targetPlayerUuid()).isEqualTo(uuid("Steve").toString());
                assertThat(notice.data()).isEqualTo(Map.of(PlayerWarnings.ISSUER, "Console", PlayerWarnings.REASON, "spam"));
            });
            assertThat(redelivered).isEqualTo(delivered);
            assertThat(logins.join("Steve", HOME).pendingNotifications()).isEmpty();
            assertThat(database.dsl().fetchCount(PLAYER_NOTES)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aJoinAndEveryRetryShowTheNewestWarningsUntilThePlayerSawTheCountOfTheRest(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            logins.join("Steve", HOME);
            logins.warn(database, "Steve", 8);

            List<PlayerNotificationView> delivered = logins.join("Steve", HOME).pendingNotifications();
            List<PlayerNotificationView> retried = logins.join("Steve", HOME).pendingNotifications();
            logins.acknowledge("Steve", retried.subList(0, 2));
            List<PlayerNotificationView> afterLeavingEarly = logins.join("Steve", HOME).pendingNotifications();
            logins.acknowledge("Steve", afterLeavingEarly);

            assertThat(reasons(delivered)).containsExactly("spam 4", "spam 5", "spam 6", "spam 7", "spam 8");
            assertThat(delivered.getLast().type()).isEqualTo(PlayerNotificationType.MORE_WARNINGS.name());
            assertThat(delivered.getLast().data()).isEqualTo(Map.of(WaitingNotifications.COUNT, 3))
                .containsOnlyKeys(NoticeFields.playerNotification(PlayerNotificationType.MORE_WARNINGS.name()));
            assertThat(retried).isEqualTo(delivered);
            assertThat(reasons(afterLeavingEarly)).containsExactly("spam 2", "spam 3", "spam 6", "spam 7", "spam 8");
            assertThat(afterLeavingEarly.getLast().data()).isEqualTo(Map.of(WaitingNotifications.COUNT, 1));
            assertThat(logins.join("Steve", HOME).pendingNotifications()).isEmpty();
            assertThat(database.dsl().fetchCount(PLAYER_NOTES)).isEqualTo(8);
        }
    }

    @SqlContractTest
    void aWarningThatCameAfterTheCountLineOutlivesItsAcknowledgement(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            logins.join("Steve", HOME);
            logins.warn(database, "Steve", 8);
            List<PlayerNotificationView> delivered = logins.join("Steve", HOME).pendingNotifications();
            logins.warn(database, "Steve", 1);

            logins.acknowledge("Steve", delivered);

            assertThat(reasons(logins.join("Steve", HOME).pendingNotifications())).containsExactly("spam 1");
        }
    }

    @SqlContractTest
    void anInnocentPlayerOnTheSameProxyIsNotLinkedOrRefused(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup("198.51.100.20", VpnStatus.YES, "DE"));
            logins.join("Main", HOME);
            logins.join("Main", "198.51.100.20");
            altBlockingBan(database, "Main");
            logins.join("Innocent", "192.0.2.9");

            assertThat(logins.check("Innocent", "198.51.100.20").activePunishments()).isEmpty();
            assertThat(logins.join("Innocent", "198.51.100.20").activePunishments()).isEmpty();
            assertThat(database.dsl().fetchCount(PLAYER_LINKS)).isZero();
        }
    }

    @SqlContractTest
    void aBanOfADeletedTypeIsStillDeliveredAndStillBlocksAlts(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            Punishment ban = PlayerFixtures.punishment(18, ResolvedCategory.BAN, NOW, NOW, null);
            ban.data().setAltBlocking(true);
            PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, "Main").getId(), ban);
            when(types.getPunishmentTypeName(server, 18)).thenReturn("Griefing (deleted)");

            assertThat(logins.check("Main", HOME).activePunishments()).singleElement().satisfies(view -> {
                assertThat(view.category()).isEqualTo("BAN");
                assertThat(view.type()).isEqualTo("Griefing (deleted)");
            });
            assertThat(logins.check("Alt", HOME).activePunishments()).extracting(SimplePunishmentView::category)
                .containsExactly("BAN");
        }
    }

    @SqlContractTest
    void anUnstartedTimedBanIsStartedByTheCheckHoweverLateThePlayerReturns(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("Offline", null);
            Punishment ban = PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, "Offline").getId(),
                PlayerFixtures.punishment(BAN, ResolvedCategory.BAN, NOW, null, Duration.ofDays(1).toMillis()));
            database.clock().advance(Duration.ofDays(2));

            assertThat(logins.check("Offline", null).activePunishments()).singleElement().satisfies(view -> {
                assertThat(view.id()).isEqualTo(ban.getId());
                assertThat(view.started()).isTrue();
            });
        }
    }

    @SqlContractTest
    void aMuteStartsAtTheJoinAndAQueuedOneKeepsWaiting(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            Logins logins = logins(database);
            PlayerJoinResult earlier = logins.join("Loud", HOME);
            logins.disconnect("Loud", earlier.sessionStartedAt());
            PunishmentRepository punishments = PlayerRepositories.on(database).punishments();
            String playerId = player(database, "Loud").getId();
            long day = Duration.ofDays(1).toMillis();
            Punishment mute = PlayerFixtures.insert(punishments, playerId,
                PlayerFixtures.punishment(MUTE, ResolvedCategory.MUTE, NOW, null, day));
            Punishment queued = PlayerFixtures.punishment(MUTE, ResolvedCategory.MUTE, NOW.plusSeconds(1), null, day);
            queued.data().setStatus(PunishmentStatus.UNSTARTED);
            PlayerFixtures.insert(punishments, playerId, queued);
            database.clock().advance(Duration.ofDays(2));
            Instant joinedAt = database.clock().instant();

            assertThat(logins.join("Loud", HOME).activePunishments()).singleElement().satisfies(view -> {
                assertThat(view.id()).isEqualTo(mute.getId());
                assertThat(view.started()).isTrue();
                assertThat(view.expiration()).isEqualTo(joinedAt.toEpochMilli() + day);
            });
            assertThat(punishments.findById(mute.getId()).orElseThrow().punishment().getStarted()).isEqualTo(joinedAt);
            assertThat(punishments.findById(queued.getId()).orElseThrow().punishment().getStarted()).isNull();
        }
    }

    @SqlContractTest
    void aSteadyStateJoinCommitsOnceWithinTheStatementGuard(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, countingCommits)) {
            Logins logins = logins(database);
            logins.join("Plain", "192.0.2.1");

            statements.set(0);
            commits.set(0);
            logins.join("Plain", "192.0.2.1");

            assertThat(statements.get()).isPositive().isLessThanOrEqualTo(JOIN_STATEMENT_GUARD);
            assertThat(commits).hasValue(1);
        }
    }

    @SqlContractTest
    void aNameRestrictionRefusesTheSameNameAndEndsWhenTheNameChanges(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("BadName", null);
            Punishment restriction = restriction(database, "BadName");

            assertThat(logins.check("BadName", null).activePunishments())
                .extracting(SimplePunishmentView::id).containsExactly(restriction.getId());

            assertThat(logins.renamedCheck("BadName", "GoodName", null).activePunishments()).isEmpty();
            assertThat(PlayerRepositories.on(database).punishments().findById(restriction.getId()).orElseThrow()
                .punishment().hasEndedEnforcement()).isTrue();
        }
    }

    @SqlContractTest
    void aSkinRestrictionEndsOnlyWhenAnotherSkinIsKnown(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.renamedJoin("Skinned", "Skinned", "bad-skin");
            Punishment restriction = PlayerFixtures.punishment(11, ResolvedCategory.BAN, NOW, NOW, null);
            restriction.data().setBlockedSkin("bad-skin");
            PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, "Skinned").getId(), restriction);

            assertThat(logins.renamedCheck("Skinned", "Skinned", null).activePunishments()).hasSize(1);
            assertThat(logins.renamedCheck("Skinned", "Skinned", "bad-skin").activePunishments()).hasSize(1);
            assertThat(logins.renamedCheck("Skinned", "Skinned", "good-skin").activePunishments()).isEmpty();
        }
    }

    @SqlContractTest
    void aBanQueuedBehindARestrictionStartsAtTheCheckThatLiftsIt(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            logins.join("BadName", null);
            restriction(database, "BadName");
            Punishment queued = PlayerFixtures.punishment(BAN, ResolvedCategory.BAN, NOW, null, Duration.ofDays(1).toMillis());
            queued.data().setStatus("Unstarted");
            PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, "BadName").getId(), queued);

            assertThat(logins.renamedCheck("BadName", "GoodName", null).activePunishments())
                .extracting(SimplePunishmentView::id).containsExactly(queued.getId());
        }
    }

    @SqlContractTest
    void anAltBlockedPlayerWhoLiftsARestrictionIsStillCaughtByAltBlocking(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            Logins logins = logins(database);
            lookups(database).save(lookup(HOME, VpnStatus.NO, "NL"));
            logins.join("Main", HOME);
            logins.join("BadName", HOME);
            altBlockingBan(database, "Main");
            restriction(database, "BadName");

            assertThat(logins.renamedCheck("BadName", "GoodName", null).activePunishments())
                .extracting(SimplePunishmentView::typeOrdinal).containsExactly(Punishment.LINKED_BAN_TYPE_ORDINAL);
        }
    }

    private static PlayersRecord player(SqlTestDatabase database, String name) {
        return database.dsl().selectFrom(PLAYERS).where(PLAYERS.MINECRAFT_UUID.eq(uuid(name).toString())).fetchSingle();
    }

    private Punishment restriction(SqlTestDatabase database, String name) {
        Punishment restriction = PlayerFixtures.punishment(10, ResolvedCategory.BAN, NOW, NOW, null);
        restriction.data().setBlockedName(name);
        return PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, name).getId(), restriction);
    }

    private Punishment altBlockingBan(SqlTestDatabase database, String name) {
        Punishment ban = PlayerFixtures.punishment(BAN, ResolvedCategory.BAN, NOW, NOW, null);
        ban.data().setAltBlocking(true);
        return PlayerFixtures.insert(PlayerRepositories.on(database).punishments(), player(database, name).getId(), ban);
    }

    private Logins logins(SqlTestDatabase database) {
        when(types.getPunishmentTypes(server)).thenReturn(TYPES);
        when(types.getPunishmentTypeByOrdinal(any(), anyInt())).thenAnswer(invocation -> {
            int ordinal = invocation.getArgument(1);
            return TYPES.stream().filter(type -> type.getOrdinal() == ordinal).findFirst();
        });
        when(types.getPunishmentTypeName(any(), anyInt())).thenReturn("Ban");

        DSLContext counted = DSL.using(database.dsl().configuration().deriveAppending(new ExecuteListener() {
            @Override
            public void executeStart(ExecuteContext context) {
                statements.incrementAndGet();
            }
        }));
        PlayerRepositories repositories = PlayerRepositories.on(database, counted);
        PlayerAddressSettingsStore addressSettings = mock(PlayerAddressSettingsStore.class);
        when(addressSettings.current()).thenReturn(PlayerAddressSettings.EMPTY);
        IssuerNameResolver issuers = mock(IssuerNameResolver.class);
        when(issuers.resolve(null, "Console", server)).thenReturn("Console");
        PlayerStatusCalculator calculator = new PlayerStatusCalculator(
            types, mock(OffenderThresholdSettingsService.class), database.clock());
        AltBlockingParents altBlockingParents = new AltBlockingParents(repositories.punishments(), calculator, addressSettings);
        PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
        PunishmentPromotion promotion = new PunishmentPromotion(database.unitOfWork(), database.clock(), repositories.punishments(),
            repositories.lock(), calculator, realtime, types, TestMuteChannelRules.enforcing(calculator), event -> { });
        PunishmentAmendments amendments = new PunishmentAmendments(repositories.punishments(), database.unitOfWork(), promotion,
            event -> { });
        PunishmentIssuing issuing = new PunishmentIssuing(database.unitOfWork(), repositories.punishments(), types,
            mock(PunishmentDefaultSettingsService.class), realtime, mock(LogService.class), mock(WebhookPublisher.class));
        LinkedBans linkedBans = new LinkedBans(database.unitOfWork(), database.clock(), repositories.punishments(),
            repositories.lock(), calculator, types, altBlockingParents, issuing, amendments, promotion, realtime);
        PunishmentChangePushes changePushes =
            new PunishmentChangePushes(database.unitOfWork(), repositories.punishments(), realtime);
        RestrictionPardons restrictionPardons = new RestrictionPardons(database.unitOfWork(), database.clock(),
            repositories.punishments(), repositories.lock(), calculator, amendments, linkedBans, changePushes);
        PunishmentLifecycleService lifecycle = new PunishmentLifecycleService(
            database.unitOfWork(),
            database.clock(),
            repositories.players(),
            repositories.punishments(),
            repositories.lock(),
            mock(EvidenceFileAttachments.class),
            mock(TicketService.class),
            types,
            mock(PunishmentDurationCalculator.class),
            issuers,
            mock(PermissionService.class),
            mock(RoleAuthorization.class),
            mock(MinecraftIssuerAuthorizer.class),
            changePushes,
            promotion,
            amendments,
            issuing,
            linkedBans);
        PlayerPresence presence = new PlayerPresence(database.unitOfWork(), repositories.players(),
            mock(RealtimeEventPublisher.class));
        PlayerNotificationLinks notificationLinks = new PlayerNotificationLinks(mock(PublicUrls.class));
        WaitingNotifications waiting = new WaitingNotifications(repositories.players(), notificationLinks,
            StaffNotes.settings(StaffNoteSettings.defaults()));
        PlayerNotes notes = new PlayerNotes(repositories.players(), database.unitOfWork(), mock(RealtimeEventPublisher.class));
        PlayerWarnings warnings = new PlayerWarnings(repositories.players(), notes, database.unitOfWork(), issuers,
            mock(RealtimeEventPublisher.class), new SyncProtoFactory(), notificationLinks, database.clock());
        LoginEnforcement enforcement = new LoginEnforcement(
            database.clock(),
            presence,
            repositories.punishments(),
            restrictionPardons,
            promotion,
            linkedBans,
            new AccountLinkingService(repositories.players(), addressSettings, mock(AddressForwardingMonitor.class),
                database.clock()),
            new IpLookupService(new JooqIpLookupRepository(counted, database.unitOfWork(), database.upserts()),
                addressSettings, mock(IpLookupTransport.class), new IpLookupBackoff(database.clock()),
                new IpLookupClients(List.of()), List.of(), mock(OperatorNotice.class), database.clock()),
            mock(AddressForwardingMonitor.class));
        PlayerLoginService service = new PlayerLoginService(
            database.unitOfWork(),
            database.clock(),
            maintenance,
            repositories.players(),
            calculator,
            altBlockingParents,
            new DeliveredPunishments(calculator, types, issuers, TestMuteChannelRules.enforcing(calculator)),
            enforcement,
            lifecycle,
            presence,
            waiting,
            new WaitingAppealCodes(AppealServices.rules(calculator, types, mock(TicketRepository.class), AppealSettings.defaults()),
                new JooqAppealCodeRepository(counted, database.unitOfWork(), database.insertIfAbsent()), database.clock()));
        MinecraftPlayerService players = new MinecraftPlayerService(
            mock(PlayerService.class),
            repositories.players(),
            mock(MinecraftTicketService.class),
            calculator,
            types,
            lifecycle,
            issuers,
            mock(MinecraftIssuerAuthorizer.class),
            database.clock(),
            mock(MinecraftPunishmentViews.class),
            notes,
            StaffNotes.rules(database.clock()),
            warnings,
            presence,
            waiting);
        return new Logins(service, players, server);
    }

    private static JooqIpLookupRepository lookups(SqlTestDatabase database) {
        return new JooqIpLookupRepository(database.dsl(), database.unitOfWork(), database.upserts());
    }

    private static IpLookup lookup(String ip, VpnStatus vpn, String country) {
        return new IpLookup(ip, IpLookupProvider.VPNAPI, new IpFacts(country, null, null, vpn, false), NOW);
    }

    private static List<Object> reasons(List<PlayerNotificationView> notices) {
        return notices.stream().filter(notice -> notice.type().equals(PlayerWarnings.NOTIFICATION_TYPE))
            .map(notice -> notice.data().get(PlayerWarnings.REASON)).toList();
    }

    private record Logins(PlayerLoginService service, MinecraftPlayerService players, Server server) {
        void warn(SqlTestDatabase database, String name, int warnings) {
            for (int index = 1; index <= warnings; index++) {
                database.clock().advance(Duration.ofSeconds(1));
                players.createNote(server, uuid(name).toString(), PlayerNoteKind.WARNING, "spam " + index, "Console",
                    MinecraftIssuer.of(null, true));
            }
        }

        void acknowledge(String name, List<PlayerNotificationView> notices) {
            players.acknowledgeNotifications(server, uuid(name).toString(), notices.stream().map(PlayerNotificationView::id).toList());
        }

        LoginCheckResult check(String name, @Nullable String ip) {
            return service.check(server, MinecraftLogin.of(uuid(name), name, ip, null, null));
        }

        LoginCheckResult renamedCheck(String formerName, String name, @Nullable String skinHash) {
            return service.check(server, MinecraftLogin.of(uuid(formerName), name, null, skinHash, null));
        }

        PlayerJoinResult join(String name, @Nullable String ip) {
            return service.join(server, MinecraftLogin.of(uuid(name), name, ip, null, null));
        }

        PlayerJoinResult renamedJoin(String formerName, String name, @Nullable String skinHash) {
            return service.join(server, MinecraftLogin.of(uuid(formerName), name, null, skinHash, null));
        }

        void disconnect(String name, @Nullable Instant sessionStartedAt) {
            service.disconnect(server, uuid(name).toString(), sessionStartedAt);
        }
    }
}
