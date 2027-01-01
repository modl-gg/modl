package gg.modl.backend.appeal.service;

import static gg.modl.backend.appeal.service.AppealServices.NO_CODE;
import static gg.modl.backend.ticket.TicketHarness.NOW;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.appeal.data.AppealCodeOffer;
import gg.modl.backend.appeal.data.TypedAppealCode;
import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.database.expiry.ShortLivedCredentials;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.AppealWorkflowTransitionService;
import gg.modl.proto.modl.v1.SyncAppealCode;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class AppealCodeServiceTest {
    private static final int MUTE = 1;
    private static final int BAN = 2;
    private static final String PUNISHMENT = "ABCDEFGH";
    private static final String OTHER_PUNISHMENT = "HGFEDCBA";
    private static final String PLAYER_UUID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String OTHER_UUID = "11111111-2222-3333-4444-555555555555";
    private static final ClientNetwork PLAYER_NETWORK = ClientNetwork.identifiedBy("203.0.113.7");
    private static final ClientNetwork STRANGER_NETWORK = ClientNetwork.identifiedBy("198.51.100.1");

    private final Server server = TestServers.server("Demo", "admin@example.com");
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final AppealSettings settings = AppealSettings.defaults();

    @TempDir
    Path dataDirectory;

    @Test
    void codesHaveSixLettersWithoutLookalikes() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(AppealCodeFormat.generate()).matches("[2-9A-HJKMNP-Z]{6}");
        }
        assertThat(AppealCodeFormat.ALPHABET).hasSize(31).doesNotContain("0", "O", "1", "I", "L");
        assertThat(AppealCodeFormat.ALPHABET.chars().distinct().count()).isEqualTo(AppealCodeFormat.ALPHABET.length());
    }

    @SqlContractTest
    void aCodeStaysTheSameForFifteenMinutesHoweverOftenItIsAskedFor(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);

            AppealCodeOffer first = services.codes.offer(server, PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);
            harness.database().clock().advance(Duration.ofMinutes(14));
            AppealCodeOffer later = services.codes.offer(server, PUNISHMENT);

            assertThat(first).isEqualTo(new AppealCodeOffer(Duration.ofMinutes(15), false, false));
            assertThat(later.validFor()).isEqualTo(Duration.ofMinutes(1));
            assertThat(codeOf(harness, services, PUNISHMENT)).isEqualTo(code);

            harness.database().clock().advance(Duration.ofMinutes(1));
            assertThat(services.storedCodes.findValid(PUNISHMENT, harness.database().clock().instant())).isEmpty();
            assertThat(services.codes.offer(server, PUNISHMENT).validFor()).isEqualTo(Duration.ofMinutes(15));
            assertThat(codeOf(harness, services, PUNISHMENT)).isNotEqualTo(code);
        }
    }

    @SqlContractTest
    void theRightCodeSendsTheAppealAndIsUsedUp(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            settings.setAppealsPerPunishment(AppealSettings.UNLIMITED);
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);
            services.codes.offer(server, PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);

            String id = services.appeals.createAppeal(server, appeal(), typed(" " + code.toLowerCase(Locale.ROOT) + " ")).id();

            assertThat(harness.stored(id).toString()).doesNotContain(code);
            close(harness, id);
            assertRefused(AppealCodeService.EXPIRED, () -> services.appeals.createAppeal(server, appeal(), typed(code)));
            assertThat(appealsOf(harness)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aMissingWrongForeignOrExpiredCodeCreatesNoAppeal(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            punished(OTHER_PUNISHMENT, OTHER_UUID, BAN);
            AppealServices services = services(harness);

            assertRefused(AppealCodeService.REQUIRED, () -> services.appeals.createAppeal(server, appeal(), NO_CODE));
            assertRefused(AppealCodeService.REQUIRED, () -> services.appeals.createAppeal(server, appeal(), typed("  ")));
            assertRefused(AppealCodeService.EXPIRED, () -> services.appeals.createAppeal(server, appeal(), typed("K7M2QX")));

            services.codes.offer(server, PUNISHMENT);
            services.codes.offer(server, OTHER_PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);
            String foreign = codeOf(harness, services, OTHER_PUNISHMENT);
            assertRefused(WrongAppealCodeException.MACHINE_CODE,
                () -> services.appeals.createAppeal(server, appeal(), typed(foreign)));
            assertRefused(WrongAppealCodeException.MACHINE_CODE,
                () -> services.appeals.createAppeal(server, appeal(), typed(code.substring(1))));

            harness.database().clock().advance(AppealCodeService.LIFETIME);
            assertRefused(AppealCodeService.EXPIRED, () -> services.appeals.createAppeal(server, appeal(), typed(code)));
            assertThat(appealsOf(harness)).isZero();
        }
    }

    @SqlContractTest
    void twoSubmitsAtOnceWithOneCodeCreateOneAppeal(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            settings.setAppealsPerPunishment(AppealSettings.UNLIMITED);
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);
            services.codes.offer(server, PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);
            CountDownLatch together = new CountDownLatch(2);

            List<CompletableFuture<String>> submits = List.of(1, 2).stream().map(submit -> CompletableFuture.supplyAsync(() -> {
                together.countDown();
                try {
                    together.await();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return services.appeals.createAppeal(server, appeal(), typed(code)).id();
            })).toList();

            long refused = submits.stream().filter(submit -> {
                try {
                    submit.join();
                    return false;
                } catch (CompletionException e) {
                    assertThat(e.getCause()).isInstanceOf(BaseApplicationException.class);
                    return true;
                }
            }).count();
            assertThat(refused).isEqualTo(1);
            assertThat(appealsOf(harness)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void wrongCodesFromStrangersNeverLockThePlayerOut(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);
            services.codes.offer(server, PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);
            TypedAppealCode guess = new TypedAppealCode(wrong(code), STRANGER_NETWORK);

            for (int i = 0; i < AppealCodeBudgets.GUESSES_PER_NETWORK.capacity(); i++) {
                assertRefused(WrongAppealCodeException.MACHINE_CODE, () -> services.appeals.createAppeal(server, appeal(), guess));
            }
            assertThatThrownBy(() -> services.appeals.createAppeal(server, appeal(), guess))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                    locked -> assertThat(locked.getMachineCode()).isEqualTo(AppealCodeService.LOCKED));
            assertRefused(AppealCodeService.LOCKED,
                () -> services.appeals.createAppeal(server, appeal(), new TypedAppealCode(code, STRANGER_NETWORK)));

            services.appeals.createAppeal(server, appeal(), typed(code));
            assertThat(appealsOf(harness)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void anIdWithSpacesSharesTheBudgetsOfItsPunishment(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);
            services.codes.offer(server, PUNISHMENT + " ");
            String code = codeOf(harness, services, PUNISHMENT);
            TypedAppealCode guess = new TypedAppealCode(wrong(code), STRANGER_NETWORK);

            for (int i = 0; i < AppealCodeBudgets.GUESSES_PER_NETWORK.capacity(); i++) {
                String padded = PUNISHMENT + " ".repeat(i);
                assertRefused(WrongAppealCodeException.MACHINE_CODE, () -> services.appeals.createAppeal(server, appealFor(padded), guess));
            }
            assertRefused(AppealCodeService.LOCKED,
                () -> services.appeals.createAppeal(server, appealFor(PUNISHMENT + "      "), guess));
        }
    }

    @SqlContractTest
    void onlyWrongCodesThatCouldHaveBeenRightAreCounted(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);
            for (int i = 0; i < 10; i++) {
                assertRefused(AppealCodeService.EXPIRED, () -> services.appeals.createAppeal(server, appeal(), typed("K7M2QX")));
            }
            services.codes.offer(server, PUNISHMENT);
            for (int i = 0; i < 10; i++) {
                assertRefused(WrongAppealCodeException.MACHINE_CODE,
                    () -> services.appeals.createAppeal(server, appeal(), typed("O0IL1")));
            }

            services.appeals.createAppeal(server, appeal(), typed(codeOf(harness, services, PUNISHMENT)));
            assertThat(appealsOf(harness)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void aNewCodeOfAMutedPlayerIsPushedToChatOnceAndAtMostFiveTimesADay(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, MUTE);
            AppealServices services = services(harness);

            assertThat(services.codes.offer(server, PUNISHMENT).shownInChat()).isTrue();
            services.codes.offer(server, PUNISHMENT);

            ArgumentCaptor<SyncAppealCode> pushed = ArgumentCaptor.captor();
            verify(harness.realtime(), times(2)).pushAppealCode(eq(server), pushed.capture());
            assertThat(pushed.getAllValues()).containsOnly(SyncAppealCode.newBuilder().setMinecraftUuid(PLAYER_UUID)
                .setPunishmentId(PUNISHMENT).setCode(codeOf(harness, services, PUNISHMENT)).build());

            for (int sent = 2; sent < AppealCodeBudgets.CHAT_CODES_PER_PUNISHMENT.capacity(); sent++) {
                harness.database().clock().advance(AppealCodeService.LIFETIME);
                assertThat(services.codes.offer(server, PUNISHMENT).rejoinNeeded()).isFalse();
            }
            assertThat(services.codes.offer(server, PUNISHMENT).rejoinNeeded()).isTrue();
            verify(harness.realtime(), times(AppealCodeBudgets.CHAT_CODES_PER_PUNISHMENT.capacity())).pushAppealCode(any(), any());
        }
    }

    @SqlContractTest
    void aMutedPlayerWhoIsAlsoBannedFindsTheCodeOnTheBanScreen(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Punishment mute = punished(PUNISHMENT, PLAYER_UUID, MUTE);
            Punishment ban = punished(OTHER_PUNISHMENT, PLAYER_UUID, BAN);
            when(punishments.findEnforcementRelevant(eq(playerId(PLAYER_UUID)), any())).thenReturn(List.of(mute, ban));

            assertThat(services(harness).codes.offer(server, PUNISHMENT).shownInChat()).isFalse();
            verify(harness.realtime(), never()).pushAppealCode(any(), any());
        }
    }

    @SqlContractTest
    void aCodeIsOnlyOfferedWhenTheAppealWouldBeAccepted(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            AppealServices services = services(harness);
            assertThatThrownBy(() -> services.codes.offer(server, "UNKNOWN1")).isInstanceOf(BaseApplicationException.class);

            Punishment punishment = punished(PUNISHMENT, PLAYER_UUID, BAN);
            punishment.setStarted(null);
            assertRefused(PunishmentNotStartedException.MACHINE_CODE, () -> services.codes.offer(server, PUNISHMENT));
            punishment.setStarted(NOW.minusSeconds(60));
            punishment.data().setDuration(1_000L);
            assertRefused(PunishmentNotActiveException.MACHINE_CODE, () -> services.codes.offer(server, PUNISHMENT));

            punished(PUNISHMENT, PLAYER_UUID, BAN);
            when(types.isAppealable(any(), anyInt())).thenReturn(false);
            assertRefused(AppealRules.NOT_APPEALABLE, () -> services.codes.offer(server, PUNISHMENT));
            when(types.isAppealable(any(), anyInt())).thenReturn(true);

            harness.insert(storedAppeal("APPEAL-1", AppealWorkflowStatus.OPEN));
            assertRefused(AppealWorkflowTransitionService.APPEAL_IN_PROGRESS, () -> services.codes.offer(server, PUNISHMENT));

            settings.setCodeRequired(false);
            assertRefused(AppealCodeService.NOT_NEEDED, () -> services.codes.offer(server, PUNISHMENT));
            assertThat(services.storedCodes.findValidOfPlayer(PLAYER_UUID, NOW)).isEmpty();
        }
    }

    @SqlContractTest
    void everyEarlierAppealCountsAgainstTheLimit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            settings.setCodeRequired(false);
            punished(PUNISHMENT, PLAYER_UUID, BAN);
            AppealServices services = services(harness);

            close(harness, services.appeals.createAppeal(server, appeal(), NO_CODE).id());
            assertRefused(AppealRules.LIMIT_REACHED, () -> services.appeals.createAppeal(server, appeal(), NO_CODE));

            settings.setAppealsPerPunishment(3);
            harness.insert(storedAppeal("APPEAL-HIDDEN", AppealWorkflowStatus.REJECTED).hidden(true));
            close(harness, services.appeals.createAppeal(server, appeal(), NO_CODE).id());
            assertRefused(AppealRules.LIMIT_REACHED, () -> services.appeals.createAppeal(server, appeal(), NO_CODE));

            settings.setAppealsPerPunishment(AppealSettings.UNLIMITED);
            services.appeals.createAppeal(server, appeal(), NO_CODE);
            assertRefused(AppealWorkflowTransitionService.APPEAL_IN_PROGRESS,
                () -> services.appeals.createAppeal(server, appeal(), NO_CODE));
            assertThat(appealsOf(harness)).isEqualTo(4);
        }
    }

    @SqlContractTest
    void aLoginFindsEveryWaitingCodeOfItsPlayerAndNoOther(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, MUTE);
            punished(OTHER_PUNISHMENT, PLAYER_UUID, BAN);
            punished("SOMEONE1", OTHER_UUID, BAN);
            AppealServices services = services(harness);
            for (String id : List.of(PUNISHMENT, OTHER_PUNISHMENT, "SOMEONE1")) {
                services.codes.offer(server, id);
            }
            WaitingAppealCodes waiting = new WaitingAppealCodes(services.rules, services.storedCodes, harness.database().clock());

            assertThat(waiting.of(server, UUID.fromString(PLAYER_UUID))).extracting(AppealCode::punishmentId)
                .containsExactlyInAnyOrder(PUNISHMENT, OTHER_PUNISHMENT);

            settings.setCodeRequired(false);
            assertThat(waiting.of(server, UUID.fromString(PLAYER_UUID))).isEmpty();
            settings.setCodeRequired(true);
            harness.database().clock().advance(AppealCodeService.LIFETIME);
            assertThat(waiting.of(server, UUID.fromString(PLAYER_UUID))).isEmpty();
        }
    }

    @SqlContractTest
    void noLogLineContainsACode(DialectTarget target) {
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.addAppender(captured);
        try (TicketHarness harness = start(target)) {
            punished(PUNISHMENT, PLAYER_UUID, MUTE);
            AppealServices services = services(harness);
            services.codes.offer(server, PUNISHMENT);
            String code = codeOf(harness, services, PUNISHMENT);
            assertRefused(WrongAppealCodeException.MACHINE_CODE,
                () -> services.appeals.createAppeal(server, appeal(), typed(wrong(code))));
            services.appeals.createAppeal(server, appeal(), typed(code));

            assertThat(captured.list).noneMatch(line -> line.getFormattedMessage().contains(code)
                || line.getFormattedMessage().contains(wrong(code)));
            assertThat(new AppealCode(PUNISHMENT, PLAYER_UUID, code, NOW).toString()).doesNotContain(code);
            assertThat(typed(code).toString()).doesNotContain(code);
        } finally {
            root.detachAppender(captured);
        }
    }

    @Test
    void expiredCodesAreSweptAway() {
        assertThat(ShortLivedCredentials.ROWS).anyMatch(rows -> rows.table().getName().equals("modl_appeal_codes"));
    }

    private Punishment punished(String id, String playerUuid, int ordinal) {
        when(types.isAppealable(any(), anyInt())).thenReturn(true);
        Punishment punishment = new Punishment();
        punishment.setId(id);
        punishment.setTypeOrdinal(ordinal);
        punishment.setIssued(NOW);
        punishment.setStarted(NOW);
        punishment.setModifications(new ArrayList<>());
        punishment.setNotes(new ArrayList<>());
        punishment.replaceData(new HashMap<>());
        punishment.data().setEnforcementCategory(ordinal == BAN ? ResolvedCategory.BAN : ResolvedCategory.MUTE);
        when(punishments.findById(argThat(asked -> asked != null && asked.stripTrailing().equals(id))))
            .thenReturn(Optional.of(new PunishmentRecord(playerId(playerUuid), playerUuid, "Player", punishment, 3)));
        when(punishments.findEnforcementRelevant(eq(playerId(playerUuid)), any())).thenReturn(List.of(punishment));
        return punishment;
    }

    private static String playerId(String playerUuid) {
        return "player-" + playerUuid;
    }

    private AppealServices services(TicketHarness harness) {
        return new AppealServices(harness, punishments, mock(PunishmentMutationService.class), types, settings);
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }

    private static CreateAppealRequest appeal() {
        return appealFor(PUNISHMENT);
    }

    private static CreateAppealRequest appealFor(String punishmentId) {
        return new CreateAppealRequest(punishmentId, PLAYER_UUID, null, null, null, Map.of("reason", "Please unban me"), List.of());
    }

    private static TypedAppealCode typed(String code) {
        return new TypedAppealCode(code, PLAYER_NETWORK);
    }

    private static String wrong(String code) {
        return (code.charAt(0) == '2' ? "3" : "2") + code.substring(1);
    }

    private static String codeOf(TicketHarness harness, AppealServices services, String punishmentId) {
        return services.storedCodes.findValid(punishmentId, harness.database().clock().instant()).orElseThrow().code();
    }

    private static int appealsOf(TicketHarness harness) {
        return harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size();
    }

    private static Ticket.TicketBuilder storedAppeal(String id, AppealWorkflowStatus status) {
        return ticket(id).type(TicketCategory.APPEAL).appealWorkflowStatus(status)
            .data(Map.of("punishmentId", PUNISHMENT, "playerUuid", PLAYER_UUID));
    }

    private void close(TicketHarness harness, String appealId) {
        harness.transitions().applyOutcomeForPunishment(server, appealId, PUNISHMENT, AppealWorkflowStatus.REJECTED, new TicketAuthor("Mod", null), null);
    }

    private static void assertRefused(String machineCode, ThrowingCallable attempt) {
        assertThatThrownBy(attempt).isInstanceOfSatisfying(BaseApplicationException.class,
            refusal -> assertThat(refusal.getMachineCode()).isEqualTo(machineCode));
    }
}
