package gg.modl.backend.appeal.service;

import static gg.modl.backend.ticket.TicketHarness.NOW;
import static gg.modl.backend.ticket.TicketHarness.UPLOAD_KEY;
import static gg.modl.backend.ticket.TicketHarness.UPLOAD_URL;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.repository.TicketAttachmentLimits;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.proto.modl.v1.SyncStaffNotification;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class AppealServiceTest {
    private static final int BAN_TYPE_ORDINAL = 2;
    private static final String PUNISHMENT = "BANAAAAA";
    private static final String PLAYER_UUID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String VICTIM_UUID = "11111111-2222-3333-4444-555555555555";

    private final Server server = TestServers.server("Demo", "admin@example.com");
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentMutationService mutations = mock(PunishmentMutationService.class);
    private final PunishmentTypeService appealTypes = mock(PunishmentTypeService.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void playerAnswersCannotShadowTheSystemDataOfAnAppeal(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            Map<String, Object> hostileAnswers = new HashMap<>();
            hostileAnswers.put("punishmentId", "victim-ban");
            hostileAnswers.put("playerUuid", VICTIM_UUID);
            hostileAnswers.put("contactEmail", "attacker@example.com");
            hostileAnswers.put("creatorEmail", "attacker@example.com");
            hostileAnswers.put("whatHappened", "I was framed");

            String id = service(harness).createAppeal(server, request("player@example.com", hostileAnswers, List.of())).id();

            Ticket appeal = harness.stored(id);
            assertThat(appeal.getData())
                .containsEntry("punishmentId", PUNISHMENT)
                .containsEntry("playerUuid", PLAYER_UUID)
                .containsEntry("contactEmail", "player@example.com")
                .doesNotContainKey("creatorEmail")
                .doesNotContainKey("whatHappened");
            assertThat(appeal.getFormData()).containsEntry("whatHappened", "I was framed").containsEntry("punishmentId", "victim-ban");
            assertThat(appeal.getReplies().getFirst().getContent()).contains("I was framed");
            assertEquals(1, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId("victim-ban").size());
            verify(punishments, atLeastOnce()).patch(PUNISHMENT, 3, PunishmentPatch.NONE);
            verify(mutations, atLeastOnce()).linkAppealToPunishment(eq(server), eq(PLAYER_UUID), eq(PUNISHMENT), eq(id), any());
        }
    }

    @SqlContractTest
    void appealsWithoutAnEmailAreAcceptedWhenDeliveryIsOff(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness).createAppeal(server, request(null, Map.of(), List.of())).id();

            assertThat(harness.stored(id).getData()).doesNotContainKey("contactEmail");
        }
    }

    @SqlContractTest
    void anAppealKeepsALocalUpload(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness)
                .createAppeal(server, request(null, Map.of(), List.of(Map.of("url", UPLOAD_URL)))).id();

            assertThat(harness.stored(id).getReplies().getFirst().getAttachments())
                .singleElement()
                .satisfies(attachment -> assertEquals(UPLOAD_URL, ((Map<?, ?>) attachment).get("url")));
            verify(harness.storageFiles(), atLeastOnce()).markAttached(eq(Set.of(UPLOAD_KEY)));
        }
    }

    @SqlContractTest
    void appealAnswersKeepLocalUploads(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            String listedKey = StorageNamespace.KEY_PREFIX + "appeal/new/listed.png";
            String listed = TicketHarness.OBJECTS_PREFIX + listedKey;

            String id = service(harness).createAppeal(server, request(null,
                Map.of("proof_file", UPLOAD_URL, "field-1", List.of(Map.of("url", listed, "fileName", "listed.png"))),
                List.of())).id();

            Ticket appeal = harness.stored(id);
            assertEquals(UPLOAD_URL, appeal.getFormData().get("proof_file"));
            assertEquals(List.of(Map.of("url", listed, "fileName", "listed.png")), appeal.getFormData().get("field-1"));
            assertEquals(UPLOAD_URL, ((Map<?, ?>) appeal.getReplies().getFirst().getAttachments().getFirst()).get("url"));
            verify(harness.storageFiles(), atLeastOnce())
                .markAttached(eq(Set.of(UPLOAD_KEY, listedKey)));
        }
    }

    @SqlContractTest
    void appealAttachmentsAreBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            List<Object> tooLarge = List.of(Map.of(
                "url", "https://cdn.example/a", "fileName", "n".repeat(TicketAttachmentLimits.MAX_ITEM_BYTES)));
            harness.insert(appeal());

            assertThrows(ValidationException.class,
                () -> service(harness).addPublicReply(server, "APPEAL-100001", "reply", tooLarge));
            assertEquals(List.of(), harness.stored("APPEAL-100001").getReplies());
        }
    }

    @SqlContractTest
    void everyPublicAppealFieldIsBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            harness.insert(appeal());
            String tooLong = "x".repeat(TicketInputLimits.MAX_MESSAGE_CHARACTERS + 1);
            Map<String, Object> tooManyBytes = Map.of("answer", "x".repeat(TicketInputLimits.MAX_FORM_BYTES));
            Map<String, String> longLabels = Map.of("answer", "x".repeat(TicketInputLimits.MAX_FORM_BYTES));
            List<CreateAppealRequest> oversized = List.of(
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, tooLong, null, null, null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", tooLong, null, null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, tooManyBytes, null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, Map.of("answer", tooLong), null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, null, null, longLabels));

            for (CreateAppealRequest request : oversized) {
                assertThrows(ValidationException.class, () -> service(harness).createAppeal(server, request));
            }
            assertThrows(ValidationException.class,
                () -> service(harness).addPublicReply(server, "APPEAL-100001", tooLong, null));
            assertEquals(List.of(), harness.stored("APPEAL-100001").getReplies());
            verify(punishments, never()).patch(any(), anyInt(), any());
        }
    }

    @SqlContractTest
    void aNewAppealsAttachmentsAreBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            List<Object> tooLarge = List.of(Map.of(
                "url", "https://cdn.example/a", "fileName", "n".repeat(TicketAttachmentLimits.MAX_ITEM_BYTES)));

            assertThrows(ValidationException.class,
                () -> service(harness).createAppeal(server, request(null, Map.of(), tooLarge)));
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void anUnstartedPunishmentCannotBeAppealed(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            stubPunishment(punishment(false));

            PunishmentNotStartedException rejection = assertThrows(PunishmentNotStartedException.class,
                () -> service(harness).createAppeal(server, request(null, Map.of(), List.of())));

            assertEquals("PUNISHMENT_NOT_STARTED", rejection.getMachineCode());
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void anotherPlayersPunishmentIsNotFound(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            assertThrows(ResourceNotFoundException.class, () -> service(harness).createAppeal(server,
                new CreateAppealRequest(PUNISHMENT, VICTIM_UUID, null, "reason", null, null, List.of(), null)));
        }
    }

    @SqlContractTest
    void aNewAppealIsAnnouncedOnceAfterCommit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness).createAppeal(server, request(null, Map.of(), List.of())).id();

            verify(harness.webhooks()).publish(eq(WebhookEvent.NEW_TICKETS), any());
            ArgumentCaptor<List<SyncStaffNotification>> pushed = ArgumentCaptor.captor();
            verify(harness.realtime()).pushStaffNotifications(eq(server), pushed.capture());
            assertThat(pushed.getValue()).extracting(SyncStaffNotification::getId).containsExactly("ticket_" + id);
        }
    }

    @SqlContractTest
    void aSecondAppealInProgressIsAConflict(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            service(harness).createAppeal(server, request(null, Map.of(), List.of()));

            assertThrows(ConflictException.class, () -> service(harness).createAppeal(server, request(null, Map.of(), List.of())));
            assertEquals(1, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void aPunishmentNoLongerInForceCannotBeAppealed(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            when(appealTypes.isAppealable(any(), anyInt())).thenReturn(true);
            List<Punishment> ended = List.of(
                timed(Duration.ofDays(2), Duration.ofDays(1)),
                endedBy(PunishmentModificationType.MANUAL_PARDON),
                endedBy(PunishmentModificationType.APPEAL_ACCEPT));

            for (Punishment punishment : ended) {
                stubPunishment(punishment);

                PunishmentNotActiveException rejection = assertThrows(PunishmentNotActiveException.class,
                    () -> service(harness).createAppeal(server, request(null, Map.of(), List.of())));

                assertEquals("PUNISHMENT_NOT_ACTIVE", rejection.getMachineCode());
            }

            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
            verify(punishments, never()).patch(any(), anyInt(), any());
            verify(mutations, never()).linkAppealToPunishment(any(), any(), any(), any(), any());
        }
    }

    @SqlContractTest
    void aTimedPunishmentStillInForceCanBeAppealed(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            when(appealTypes.isAppealable(any(), anyInt())).thenReturn(true);
            stubPunishment(timed(Duration.ofHours(1), Duration.ofDays(1)));

            String id = service(harness).createAppeal(server, request(null, Map.of(), List.of())).id();

            assertEquals(AppealWorkflowStatus.OPEN, harness.stored(id).getAppealWorkflowStatus());
        }
    }

    private void startedPunishment(boolean altBlocking) {
        when(appealTypes.isAppealable(any(), anyInt())).thenReturn(true);
        Punishment punishment = punishment(altBlocking);
        punishment.setStarted(NOW);
        stubPunishment(punishment);
    }

    private void stubPunishment(Punishment punishment) {
        when(punishments.findById(PUNISHMENT))
            .thenReturn(Optional.of(new PunishmentRecord("player-1", PLAYER_UUID, "Player", punishment, 3)));
    }

    private static Punishment punishment(boolean altBlocking) {
        Punishment punishment = new Punishment();
        punishment.setId(PUNISHMENT);
        punishment.setTypeOrdinal(BAN_TYPE_ORDINAL);
        punishment.setIssued(NOW);
        punishment.setModifications(new ArrayList<>());
        punishment.setNotes(new ArrayList<>());
        punishment.replaceData(new HashMap<>(Map.of("altBlocking", altBlocking)));
        return punishment;
    }

    private static Punishment timed(Duration sinceStart, Duration length) {
        Punishment punishment = punishment(false);
        punishment.setStarted(NOW.minus(sinceStart));
        punishment.replaceData(new HashMap<>(Map.of("altBlocking", false, "duration", length.toMillis())));
        return punishment;
    }

    private static Punishment endedBy(PunishmentModificationType type) {
        Punishment punishment = punishment(false);
        punishment.setStarted(NOW);
        punishment.getModifications().add(new PunishmentModification(
            "M1", type.name(), NOW, "Mod", null, "Ended", null, null, null));
        return punishment;
    }

    private static Ticket.TicketBuilder appeal() {
        return ticket("APPEAL-100001")
            .type(TicketCategory.APPEAL)
            .appealWorkflowStatus(AppealWorkflowStatus.OPEN)
            .data(Map.of("punishmentId", PUNISHMENT, "playerUuid", PLAYER_UUID));
    }

    private AppealService service(TicketHarness harness) {
        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(
            appealTypes, mock(OffenderThresholdSettingsService.class), harness.database().clock());
        return new AppealService(harness.tickets(), punishments, mutations, statusCalculator, harness.inserter(), harness.announcer(),
            harness.transitions(), harness.content(), harness.messages(), harness.appender(), harness.uploads(), harness.assembler(),
            new ContactEmailPolicy(() -> false), appealTypes, harness.database().unitOfWork(), harness.database().clock());
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }

    private static CreateAppealRequest request(String email, Map<String, Object> answers, List<Object> attachments) {
        return new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, email, "Please unban me", null, answers, attachments, null);
    }
}
