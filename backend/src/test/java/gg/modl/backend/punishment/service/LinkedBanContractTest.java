package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.MUTE;
import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static gg.modl.backend.punishment.service.PunishmentFlows.DAY;
import static gg.modl.backend.punishment.service.PunishmentFlows.MODERATOR;
import static gg.modl.backend.punishment.service.PunishmentFlows.OWNER_ISSUER;
import static gg.modl.backend.punishment.service.PunishmentFlows.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.audit.dto.response.StaffDetailsResponse;
import gg.modl.backend.audit.repository.StaffActivityRepository;
import gg.modl.backend.audit.service.StaffPerformanceService;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentPhase;
import gg.modl.backend.punishment.data.PunishmentState;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.type.TestPunishmentDefaults;
import gg.modl.backend.punishment.view.PunishmentMapper;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffService;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.webhook.WebhookEvent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;

class LinkedBanContractTest {
    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final PunishmentTypesFixture types = new PunishmentTypesFixture();
    private final PunishmentFlows flows = new PunishmentFlows(server, types);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void aSingleRollbackUnblocksThePlayerAndTheLinkedAltButCountsAsARollback(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String main = store.addPlayer("main");
            String alt = store.addPlayer("alt");
            store.link(main, alt);
            Punishment ban = draft("PARENTID", BAN, null, NOW, null);
            ban.data().setAltBlocking(true);
            ban.getAttachedTicketIds().add("REPORT-1");
            store.issue(main, ban, ResolvedCategory.BAN);

            assertThat(flows.login(services, main)).hasSize(1);
            String linkedId = flows.login(services, alt).getFirst().id();

            database.clock().advance(Duration.ofSeconds(5));
            assertThat(flows.audit(database, services).rollbackPunishment(server, "PARENTID", "mistake", OWNER_ISSUER)).isTrue();

            Instant now = database.clock().instant();
            assertThat(flows.login(services, main)).isEmpty();
            assertThat(flows.login(services, alt)).isEmpty();
            assertThat(store.punishments().countByCategory(PunishmentPhase.ACTIVE, now).values()).containsOnly(0L);
            assertThat(store.punishments().countByCategory(PunishmentPhase.UNSTARTED, now).values()).containsOnly(0L);
            assertThat(store.players().findEnforcedBanHolders(List.of(main, alt), now)).isEmpty();
            assertThat(store.punishments().findTicketIdsHeldByActiveOrUnstarted(List.of("REPORT-1"), now)).isEmpty();
            assertThat(store.modifiedAt("PARENTID")).isEqualTo(now);

            Punishment rolledBack = store.punishment("PARENTID");
            assertThat(rolledBack.isPardoned()).isFalse();
            assertThat(rolledBack.data().status()).isNull();
            assertThat(rolledBack.getModifications()).singleElement()
                .satisfies(modification -> assertThat(modification.type()).isEqualTo("ROLLBACK"));
            assertThat(store.punishment(linkedId).isPardoned()).isTrue();

            verify(services.realtime()).punishmentModified(eq(server),
                argThat(changed -> changed.punishment().getId().equals("PARENTID")));
            verify(services.realtime()).punishmentsPardoned(eq(server),
                argThat(changed -> changed.size() == 1 && changed.getFirst().punishment().getId().equals(linkedId)));

            assertThat(staffDetails(database, services, "PARENTID").punishments()).singleElement()
                .satisfies(detail -> assertThat(detail.rolledBack()).isTrue());
        }
    }

    @SqlContractTest
    void concurrentLoginsCreateOneLinkedBan(DialectTarget target) throws Exception {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String main = store.addPlayer("main");
            String alt = store.addPlayer("alt");
            store.link(main, alt);
            Punishment parent = draft("PARENTID", BAN, 3 * DAY, NOW, null);
            parent.data().setAltBlocking(true);
            store.issue(main, parent, ResolvedCategory.BAN);
            Player snapshot = Player.builder().id(alt).minecraftUuid(PunishmentStore.uuidOf(alt)).build();

            int logins = 8;
            CountDownLatch start = new CountDownLatch(1);
            List<Future<List<String>>> results = new ArrayList<>();
            List<String> created = new ArrayList<>();
            try (ExecutorService executor = Executors.newFixedThreadPool(logins)) {
                for (int index = 0; index < logins; index++) {
                    results.add(executor.submit(() -> {
                        start.await();
                        return services.linkedBans().enforceAltBlockingBans(server, snapshot);
                    }));
                }
                start.countDown();
                for (Future<List<String>> result : results) {
                    created.addAll(result.get());
                }
            }

            assertThat(created).hasSize(1);
            assertThat(store.punishments().findLinkedBans("PARENTID")).singleElement().satisfies(linked -> {
                assertThat(linked.punishment().getId()).isEqualTo(created.getFirst());
                assertThat(linked.punishment().enforcementCategory()).isEqualTo(ResolvedCategory.BAN);
                assertThat(linked.punishment().data().duration()).isEqualTo(3 * DAY);
                assertThat(linked.punishment().data().linkedBanParentUuid()).isEqualTo(PunishmentStore.uuidOf(main).toString());
            });
        }
    }

    @SqlContractTest
    void linkedBanIdTakesTheBareIdOfAnExistingPunishmentAndCascades(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String main = store.addPlayer("main");
            String alt = store.addPlayer("alt");
            Punishment parent = draft("PARENTID", BAN, null, NOW, null);
            parent.data().setAltBlocking(true);
            store.issue(main, parent, ResolvedCategory.BAN);
            UUID altUuid = PunishmentStore.uuidOf(alt);

            for (Object invalid : List.<Object>of("PARENTID - Player_main", "MISSING1", "x".repeat(500), 42)) {
                assertThatThrownBy(() -> services.issueFromPanel(server, altUuid, MODERATOR,
                    request(Punishment.LINKED_BAN_TYPE_ORDINAL, null, Map.of("linkedBanId", invalid), null)))
                    .isInstanceOf(ValidationException.class);
            }
            assertThat(store.punishments().findByPlayer(alt)).isEmpty();

            String linked = services.issueFromPanel(server, altUuid, MODERATOR,
                request(Punishment.LINKED_BAN_TYPE_ORDINAL, null, Map.of("linkedBanId", "PARENTID"), null));
            assertThat(store.punishments().findLinkedBans("PARENTID")).singleElement()
                .satisfies(found -> assertThat(found.punishment().getId()).isEqualTo(linked));

            services.lifecycle().pardonPunishment(server, "PARENTID", "Moderator", null, "appeal", null);
            assertThat(store.punishment(linked).isPardoned()).isTrue();
        }
    }

    @SqlContractTest
    void aStaffLinkedBanTakesTheRemainingTimeOfItsParent(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.issue(store.addPlayer("timed"), draft("TIMEDBAN", BAN, 3 * DAY, NOW, null), ResolvedCategory.BAN);
            store.issue(store.addPlayer("waiting"), draft("WAITSBAN", BAN, 5 * DAY, null, null), ResolvedCategory.BAN);
            store.issue(store.addPlayer("forever"), draft("FOREVER1", BAN, null, NOW, null), ResolvedCategory.BAN);
            database.clock().advance(Duration.ofDays(1));

            assertThat(store.punishment(linkTo(services, "TIMEDBAN", null)).data().duration()).isEqualTo(2 * DAY);
            assertThat(store.punishment(linkTo(services, "WAITSBAN", null)).data().duration()).isEqualTo(5 * DAY);
            assertThat(store.punishment(linkTo(services, "FOREVER1", null)).data().duration()).isNull();
            assertThat(store.punishment(linkTo(services, "FOREVER1", DAY)).data().duration()).isEqualTo(DAY);
            assertThat(store.punishment(linkTo(services, "TIMEDBAN", 0L)).data().duration()).isNull();
        }
    }

    @SqlContractTest
    void aParentThatHasEndedOrIsNoBanGivesNoLength(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            store.issue(store.addPlayer("expired"), draft("EXPIRED1", BAN, DAY, NOW, null), ResolvedCategory.BAN);
            store.issue(store.addPlayer("muted"), draft("MUTED001", MUTE, null, NOW, null), ResolvedCategory.MUTE);
            database.clock().advance(Duration.ofDays(2));

            for (String parentId : List.of("EXPIRED1", "MUTED001")) {
                assertThatThrownBy(() -> linkTo(services, parentId, null))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage("linkedBanId must be the id of a ban that has not ended");
                assertThat(store.punishments().findByPlayer("alt-of-" + parentId)).isEmpty();
                assertThat(store.punishment(linkTo(services, parentId, DAY)).data().duration()).isEqualTo(DAY);
            }
        }
    }

    @SqlContractTest
    void aStaffLinkedBanFollowsAParentWithoutAltBlocking(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            for (String parentId : List.of("PARDON01", "ROLLBACK", "CHANGED1")) {
                store.issue(store.addPlayer("main-of-" + parentId), draft(parentId, BAN, null, NOW, null), ResolvedCategory.BAN);
            }
            String pardoned = linkTo(services, "PARDON01", null);
            String rolledBack = linkTo(services, "ROLLBACK", null);
            String changed = linkTo(services, "CHANGED1", null);

            services.lifecycle().pardonPunishment(server, "PARDON01", "Moderator", "staff-1", "appeal", null);
            services.lifecycle().rollbackPunishment(server, "ROLLBACK", MODERATOR, "mistake");
            assertThat(services.mutations().changeDuration(server, "CHANGED1", 2 * DAY, "Moderator", "staff-1",
                Shortenings.PERMITTED, "Reviewed").affectedCount()).isEqualTo(2);

            assertThat(store.punishment(pardoned).isPardoned()).isTrue();
            assertThat(store.punishment(rolledBack).isPardoned()).isTrue();
            assertThat(store.punishment(changed).data().duration()).isEqualTo(2 * DAY);
        }
    }

    @SqlContractTest
    void aLinkedBanThatStaffShortenedIsNotIssuedAgainAfterItRanOut(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            LinkedPair byStaff = givenLinkedBan(services, "staff");
            LinkedPair byConsole = givenLinkedBan(services, "console");

            services.mutations().changeDuration(server, byStaff.linkedId(), DAY, "Moderator", "staff-1", Shortenings.PERMITTED, null);
            services.mutations().changeDuration(server, byConsole.linkedId(), DAY, "Console", null, Shortenings.PERMITTED, null);
            database.clock().advance(Duration.ofDays(3));

            assertThat(flows.login(services, byStaff.alt())).isEmpty();
            assertThat(flows.login(services, byConsole.alt())).isEmpty();
        }
    }

    @SqlContractTest
    void anAutomaticLinkedBanIsRecordedOnceEvenWhenItsUnitIsRetried(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String main = store.addPlayer("main");
            String alt = store.addPlayer("alt");
            store.link(main, alt);
            Punishment parent = draft("PARENTID", BAN, DAY, NOW, null);
            parent.data().setAltBlocking(true);
            store.issue(main, parent, ResolvedCategory.BAN);

            String linked = flows.login(services, alt).getFirst().id();
            flows.login(services, alt);

            verify(services.webhooks(), times(1)).publish(eq(WebhookEvent.NEW_PUNISHMENTS), argThat(variables ->
                variables.get("id").equals(linked)
                    && variables.get("issuer").equals(PunishmentEntries.SYSTEM_ISSUER)
                    && variables.get("duration").equals(PunishmentMapper.formatDuration(DAY, false))));
            verify(services.logs(), atLeastOnce()).recordModerationAction(eq(server), any(), eq("Linked Ban issued for Player_alt"));
        }
    }

    @SqlContractTest
    void anAutomaticLinkedBanIsSilentUntilItsTypeIsMadePublic(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();

            assertThat(store.punishment(givenLinkedBan(services, "missing").linkedId()).data().silent()).isTrue();

            types.silentByDefault(Punishment.LINKED_BAN_TYPE_ORDINAL, false);
            assertThat(store.punishment(givenLinkedBan(services, "public").linkedId()).data().silent()).isFalse();

            types.silentByDefault(Punishment.LINKED_BAN_TYPE_ORDINAL, true);
            assertThat(store.punishment(givenLinkedBan(services, "silent").linkedId()).data().silent()).isTrue();
        }
    }

    @SqlContractTest
    void theSavedNetworkSettingDecidesInsideTheWriteThatIssuesAndLaterChangesLeaveThePunishment(DialectTarget target) {
        types.silentByDefault(Punishment.LINKED_BAN_TYPE_ORDINAL, false);
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            TestPunishmentDefaults.save(TestPunishmentDefaults.on(database), true);
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();

            LinkedPair whileSilent = givenLinkedBan(services, "silent");
            TestPunishmentDefaults.save(services.punishmentDefaults(), false);
            LinkedPair whilePublic = givenLinkedBan(services, "public");

            assertThat(store.punishment(whileSilent.linkedId()).data().silent()).isTrue();
            assertThat(store.punishment(whilePublic.linkedId()).data().silent()).isFalse();
        }
    }

    @SqlContractTest
    void aManualBanIssuedOnAColdCacheTakesTheSavedNetworkSetting(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            TestPunishmentDefaults.save(TestPunishmentDefaults.on(database), true);
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            UUID player = PunishmentStore.uuidOf(store.addPlayer("main"));

            String punishment = services.issueFromPanel(server, player, MODERATOR, request(BAN, null, null, null));

            assertThat(store.punishment(punishment).data().silent()).isTrue();
        }
    }

    @SqlContractTest
    void aPanelPardonCascadesToLinkedBans(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            for (PunishmentModificationType type : List.of(PunishmentModificationType.MANUAL_PARDON,
                PunishmentModificationType.APPEAL_ACCEPT, PunishmentModificationType.SYSTEM_PARDON)) {
                LinkedPair pair = givenLinkedBan(services, type.name());

                services.mutations().addModification(server, PunishmentStore.uuidOf(pair.main()), pair.parentId(),
                    new AddModificationRequest(type, "Moderator", "staff-1", null, "Reviewed", null),
                    Shortenings.PERMITTED);

                Punishment parent = services.store().punishment(pair.parentId());
                assertThat(parent.data().status()).isEqualTo(PunishmentStatus.PARDONED);
                assertThat(parent.getModifications()).singleElement().satisfies(modification -> {
                    assertThat(modification.type()).isEqualTo(type.name());
                    assertThat(modification.reason()).isEqualTo("Reviewed");
                });
                assertThat(services.store().punishment(pair.linkedId()).isPardoned()).isTrue();
                assertThat(flows.login(services, pair.main())).isEmpty();
                assertThat(flows.login(services, pair.alt())).isEmpty();
            }
            verify(services.realtime(), times(3)).punishmentsPardoned(eq(server), any());
            verify(services.realtime(), times(3)).punishmentPardoned(eq(server), any());
        }
    }

    @SqlContractTest
    void aPanelDurationChangeCascadesToLinkedBans(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            List<AddModificationRequest> changes = List.of(
                new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Moderator", null, 3 * DAY, "Reviewed", null),
                new AddModificationRequest(PunishmentModificationType.APPEAL_DURATION_CHANGE, "Moderator", null, 2 * DAY, "Appealed", null),
                new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Moderator", null, 0L, "Permanent", null));
            for (int index = 0; index < changes.size(); index++) {
                LinkedPair pair = givenLinkedBan(services, "case" + index);
                AddModificationRequest change = changes.get(index);

                services.mutations().addModification(server, PunishmentStore.uuidOf(pair.main()), pair.parentId(), change, Shortenings.PERMITTED);

                long effective = Objects.requireNonNull(change.effectiveDuration());
                Instant expected = effective > 0 ? database.clock().instant().plusMillis(effective) : PunishmentState.MAX;
                assertThat(services.store().activeUntil(pair.parentId())).isEqualTo(expected);
                assertThat(services.store().activeUntil(pair.linkedId())).isEqualTo(expected);
                assertThat(services.store().punishment(pair.parentId()).data().duration()).isEqualTo(effective);
                assertThat(services.store().punishment(pair.linkedId()).data().duration()).isEqualTo(effective);
            }
        }
    }

    @SqlContractTest
    void aPanelModificationLeavesLinkedBansOfOtherKindsAlone(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            LinkedPair pair = givenLinkedBan(services, "rejected");

            services.mutations().addModification(server, PunishmentStore.uuidOf(pair.main()), pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.APPEAL_REJECT, "Moderator", null, null, "Upheld", null),
                Shortenings.PERMITTED);

            assertThat(services.store().punishment(pair.linkedId()).getModifications()).isEmpty();
            assertThat(flows.login(services, pair.alt())).hasSize(1);
        }
    }

    @SqlContractTest
    void switchingOffAltBlockingLiftsAutomaticLinkedBansAndSwitchingItOnBansAltsAgain(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            LinkedPair pair = givenLinkedBan(services, "option");
            PunishmentStore store = services.store();
            UUID main = PunishmentStore.uuidOf(pair.main());

            services.mutations().addModification(server, main, pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.SET_ALT_BLOCKING_FALSE, "Moderator", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(store.punishment(pair.parentId()).data().altBlocking()).isFalse();
            assertThat(store.punishment(pair.parentId()).hasEndedEnforcement()).isFalse();
            assertThat(store.punishment(pair.linkedId()).isPardoned()).isTrue();
            assertThat(flows.login(services, pair.alt())).isEmpty();
            assertThat(flows.login(services, pair.main())).hasSize(1);

            services.mutations().addModification(server, main, pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.SET_ALT_BLOCKING_TRUE, "Moderator", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(store.punishment(pair.parentId()).data().altBlocking()).isTrue();
            assertThat(flows.login(services, pair.alt())).hasSize(1);
        }
    }

    @SqlContractTest
    void liftingLinkedBansByTheOptionIsAShorteningAndNeedsThePardon(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            LinkedPair pair = givenLinkedBan(services, "guarded");

            assertThatThrownBy(() -> services.mutations().toggleOption(server, pair.parentId(), "ALT_BLOCKING", false,
                "Moderator", null, Shortenings.REFUSED))
                .isInstanceOfSatisfying(ForbiddenException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentShortening.NEEDS_PARDON));

            assertThat(services.store().punishment(pair.parentId()).data().altBlocking()).isTrue();
            assertThat(services.store().punishment(pair.linkedId()).isPardoned()).isFalse();
            assertThat(flows.login(services, pair.alt())).hasSize(1);
        }
    }

    @SqlContractTest
    void thePluginToggleLiftsAutomaticLinkedBansToo(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            LinkedPair pair = givenLinkedBan(services, "toggle");

            services.mutations().toggleOption(server, pair.parentId(), "ALT_BLOCKING", false, "Moderator", null, Shortenings.PERMITTED);

            assertThat(services.store().punishment(pair.parentId()).data().altBlocking()).isFalse();
            assertThat(services.store().punishment(pair.linkedId()).isPardoned()).isTrue();
        }
    }

    @SqlContractTest
    void thePluginToggleAndThePanelRecordTheSameOptionModification(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            PunishmentServices services = flows.services(database);
            LinkedPair pair = givenLinkedBan(services, "record");

            services.mutations().toggleOption(server, pair.parentId(), "ALT_BLOCKING", false, "InGame", null, Shortenings.PERMITTED);
            services.mutations().addModification(server, PunishmentStore.uuidOf(pair.main()), pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.SET_ALT_BLOCKING_TRUE, "Panel", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            Punishment parent = services.store().punishment(pair.parentId());
            assertThat(parent.getModifications())
                .extracting(PunishmentModification::type, PunishmentModification::issuerName, PunishmentModification::reason)
                .containsExactly(
                    tuple("SET_ALT_BLOCKING_FALSE", "InGame", ""),
                    tuple("SET_ALT_BLOCKING_TRUE", "Panel", "Reviewed"));
            assertThat(parent.getNotes()).isEmpty();
            assertThat(parent.data().altBlocking()).isTrue();
        }
    }

    @SqlContractTest
    void switchingOffAltBlockingKeepsALinkedBanThatStaffIssued(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);
            PunishmentStore store = services.store();
            String main = store.addPlayer("main");
            String alt = store.addPlayer("alt");
            Punishment parent = draft("PARENTID", BAN, null, NOW, null);
            parent.data().setAltBlocking(true);
            store.issue(main, parent, ResolvedCategory.BAN);
            Punishment manual = draft("MANUAL01", Punishment.LINKED_BAN_TYPE_ORDINAL, null, NOW, null);
            manual.data().setLinkedBanId("PARENTID");
            store.issue(alt, manual, ResolvedCategory.BAN);

            services.mutations().addModification(server, PunishmentStore.uuidOf(main), "PARENTID",
                new AddModificationRequest(PunishmentModificationType.SET_ALT_BLOCKING_FALSE, "Moderator", null, null, "Reviewed", null),
                Shortenings.PERMITTED);

            assertThat(store.punishment("MANUAL01").isPardoned()).isFalse();
        }
    }

    @SqlContractTest
    void thePanelAndTheGameRecordTheSamePardonAndTheSameDurationChange(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            PunishmentServices services = flows.services(database);

            Recorded panelPardon = recordedAfter(services, "panel-pardon", pair -> services.mutations().addModification(server,
                PunishmentStore.uuidOf(pair.main()), pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.MANUAL_PARDON, "Moderator", "staff-1", null, "Reviewed", null),
                Shortenings.PERMITTED));
            Recorded gamePardon = recordedAfter(services, "game-pardon", pair -> services.lifecycle().pardonPunishment(server,
                pair.parentId(), "Moderator", "staff-1", "Reviewed", null));
            Recorded panelChange = recordedAfter(services, "panel-change", pair -> services.mutations().addModification(server,
                PunishmentStore.uuidOf(pair.main()), pair.parentId(),
                new AddModificationRequest(PunishmentModificationType.MANUAL_DURATION_CHANGE, "Moderator", "staff-1", DAY, "Reviewed",
                    null),
                Shortenings.PERMITTED));
            Recorded gameChange = recordedAfter(services, "game-change", pair -> services.mutations().changeDuration(server,
                pair.parentId(), DAY, "Moderator", "staff-1", Shortenings.PERMITTED, "Reviewed"));

            assertThat(gamePardon).isEqualTo(panelPardon);
            assertThat(gameChange).isEqualTo(panelChange);
            assertThat(panelPardon.parent().modifications()).containsExactly("MANUAL_PARDON null staff-1 Reviewed null");
            assertThat(panelChange.parent().modifications())
                .containsExactly("MANUAL_DURATION_CHANGE null staff-1 Reviewed " + DAY);
            assertThat(panelPardon.published()).containsExactlyInAnyOrder("punishmentPardoned", "punishmentsPardoned");
            assertThat(panelChange.published()).containsExactlyInAnyOrder("punishmentModified", "punishmentsModified");
        }
    }

    private Recorded recordedAfter(PunishmentServices services, String name, Consumer<LinkedPair> change) {
        LinkedPair pair = givenLinkedBan(services, name);
        clearInvocations(services.realtime());
        change.accept(pair);
        return new Recorded(headerOf(services.store(), pair.parentId(), pair), headerOf(services.store(), pair.linkedId(), pair),
            mockingDetails(services.realtime()).getInvocations().stream().map(call -> call.getMethod().getName()).toList());
    }

    private static Header headerOf(PunishmentStore store, String id, LinkedPair pair) {
        Punishment punishment = store.punishment(id);
        return new Header(punishment.data().status(), punishment.data().duration(), store.activeUntil(id), store.modifiedAt(id),
            store.version(id),
            punishment.getModifications().stream()
                .map(entry -> String.join(" ", entry.type(), entry.issuerName(), entry.issuerId(),
                    withoutNames(entry.reason(), pair), String.valueOf(entry.effectiveDuration())))
                .toList(),
            punishment.getNotes().stream()
                .map(note -> note.issuerName() + " " + withoutNames(note.text(), pair))
                .toList());
    }

    private static String withoutNames(@Nullable String text, LinkedPair pair) {
        return String.valueOf(text).replace(pair.parentId(), "PARENT").replace(pair.main(), "MAIN").replace(pair.alt(), "ALT");
    }

    private record Recorded(Header parent, Header linked, List<String> published) {
    }

    private record Header(@Nullable String status, @Nullable Long duration, Instant activeUntil, @Nullable Instant modifiedAt,
                          int version, List<String> modifications, List<String> notes) {
    }

    private StaffDetailsResponse staffDetails(SqlTestDatabase database, PunishmentServices services, String punishmentId) {
        StaffActivityRepository activity = mock(StaffActivityRepository.class);
        when(activity.findPunishmentDetails(any(), any(), any()))
            .thenReturn(List.of(services.store().punishments().findById(punishmentId).orElseThrow()));
        StaffService staff = mock(StaffService.class);
        when(staff.getStaffByUsername(any(), any())).thenReturn(Optional.empty());
        return new StaffPerformanceService(activity, services.store().punishments(), mock(StaffRepository.class), types.types(),
            staff, mock(EffectiveStaffRoles.class), database.clock())
            .getStaffDetails(server, "Mod", "all");
    }

    private LinkedPair givenLinkedBan(PunishmentServices services, String name) {
        PunishmentStore store = services.store();
        String main = store.addPlayer("main-" + name);
        String alt = store.addPlayer("alt-" + name);
        store.link(main, alt);
        String parentId = "PARENT-" + name;
        Punishment parent = draft(parentId, BAN, null, NOW, null);
        parent.data().setAltBlocking(true);
        store.issue(main, parent, ResolvedCategory.BAN);
        List<String> linked = services.linkedBans().enforceAltBlockingBans(server,
            Player.builder().id(alt).minecraftUuid(PunishmentStore.uuidOf(alt)).build());
        return new LinkedPair(main, alt, parentId, linked.getFirst());
    }

    private String linkTo(PunishmentServices services, String parentId, @Nullable Long duration) {
        String alt = "alt-of-" + parentId + (duration == null ? "" : "-" + duration);
        services.store().addPlayer(alt);
        return services.issueFromPanel(server, PunishmentStore.uuidOf(alt), MODERATOR,
            request(Punishment.LINKED_BAN_TYPE_ORDINAL, null, Map.of("linkedBanId", parentId), duration));
    }

    private record LinkedPair(String main, String alt, String parentId, String linkedId) {
    }
}
