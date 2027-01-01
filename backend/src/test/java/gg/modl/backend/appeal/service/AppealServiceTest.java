package gg.modl.backend.appeal.service;

import static gg.modl.backend.appeal.service.AppealServices.NO_CODE;
import static gg.modl.backend.ticket.TicketHarness.NOW;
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

import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.repository.PunishmentPatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.type.AppealForm;
import gg.modl.backend.punishment.type.AppealFormField;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.content.TicketContentService;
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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class AppealServiceTest {
    private static final String UPLOAD_KEY = StorageNamespace.KEY_PREFIX + "appeal/new/shot.png";
    private static final String UPLOAD_URL = TicketHarness.OBJECTS_PREFIX + UPLOAD_KEY;
    private static final int BAN_TYPE_ORDINAL = 2;
    private static final String PUNISHMENT = "BANAAAAA";
    private static final String PLAYER_UUID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final Map<String, Object> REASON = Map.of("reason", "Please unban me");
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
            offerForm(textFields("punishmentId", "playerUuid", "contactEmail", "creatorEmail", "whatHappened"));
            Map<String, Object> hostileAnswers = new HashMap<>();
            hostileAnswers.put("punishmentId", "victim-ban");
            hostileAnswers.put("playerUuid", VICTIM_UUID);
            hostileAnswers.put("contactEmail", "attacker@example.com");
            hostileAnswers.put("creatorEmail", "attacker@example.com");
            hostileAnswers.put("whatHappened", "I was framed");

            AppealService appeals = new AppealServices(harness, punishments, mutations, appealTypes,
                new AppealSettings(false, AppealSettings.UNLIMITED), () -> true).appeals;

            String id = appeals.createAppeal(server, request("player@example.com", hostileAnswers, List.of()), NO_CODE).id();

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
    void anAddressIsNeitherAskedForNorKeptWhenDeliveryIsOff(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness).createAppeal(server, request("stranger@example.com", REASON, List.of()), NO_CODE).id();

            assertThat(harness.stored(id).getData()).doesNotContainKey("contactEmail");
        }
    }

    @SqlContractTest
    void anAppealKeepsALocalUpload(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness)
                .createAppeal(server, request(null, REASON, List.of(Map.of("url", UPLOAD_URL))), NO_CODE).id();

            assertThat(harness.stored(id).getReplies().getFirst().getAttachments())
                .singleElement()
                .satisfies(attachment -> assertEquals(UPLOAD_URL, ((Map<?, ?>) attachment).get("url")));
            verify(harness.storageFiles(), atLeastOnce()).markAttached(eq(Set.of(UPLOAD_KEY)));
        }
    }

    @SqlContractTest
    void anAppealAndItsRepliesTakeOnlyTheirOwnUploads(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            AppealService service = service(harness);
            String own = TicketHarness.OBJECTS_PREFIX + "modl_instance/appeal/APPEAL-100001/shot.png";

            for (String url : List.of("https://example.com/evidence.png", TicketHarness.UPLOAD_URL, own)) {
                ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.createAppeal(server, request(null, REASON, List.of(Map.of("url", url))), NO_CODE));
                assertEquals(TicketContentService.NOT_UPLOADED_CODE, refusal.getMachineCode());
            }
            harness.insert(appeal());
            for (String url : List.of("https://example.com/evidence.png", UPLOAD_URL)) {
                ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.addPublicReply(server, "APPEAL-100001", "proof", List.of(url)));
                assertEquals(TicketContentService.NOT_UPLOADED_CODE, refusal.getMachineCode());
            }
            service.addPublicReply(server, "APPEAL-100001", "proof", List.of(own));

            assertEquals(1, harness.stored("APPEAL-100001").getReplies().size());
        }
    }

    @SqlContractTest
    void appealAnswersKeepLocalUploads(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            String listedKey = StorageNamespace.KEY_PREFIX + "appeal/new/listed.png";
            String listed = TicketHarness.OBJECTS_PREFIX + listedKey;
            offerForm(List.of(appealField("proof_file", "file_upload"), appealField("field-1", "file_upload")));

            String id = service(harness).createAppeal(server, request(null,
                Map.of("proof_file", UPLOAD_URL, "field-1", List.of(listed)),
                List.of()), NO_CODE).id();

            Ticket appeal = harness.stored(id);
            assertEquals(UPLOAD_URL, appeal.getFormData().get("proof_file"));
            assertEquals(List.of(listed), appeal.getFormData().get("field-1"));
            assertThat(appeal.getReplies().getFirst().getAttachments())
                .extracting(attachment -> (Object) ((Map<?, ?>) attachment).get("url"))
                .containsExactlyInAnyOrder(UPLOAD_URL, listed);
            verify(harness.storageFiles(), atLeastOnce())
                .markAttached(eq(Set.of(UPLOAD_KEY, listedKey)));
        }
    }

    @SqlContractTest
    void anAppealIsCheckedAgainstTheFormOfItsPunishmentType(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            AppealFormField why = appealField("why", "textarea");
            why.setRequired(true);
            offerForm(List.of(why));

            FieldValidationException refusal = assertThrows(FieldValidationException.class,
                () -> service(harness).createAppeal(server, request(null, Map.of("why", "sorry"), List.of()), NO_CODE));

            assertEquals(List.of(new FieldProblem("why", "why must be at least 10 characters", "TOO_SHORT")), refusal.problems());
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void appealAttachmentsAreBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);
            List<Object> tooLarge = List.of(Map.of(
                "url", TicketHarness.OBJECTS_PREFIX + "modl_instance/appeal/APPEAL-100001/a.png", "fileName", "n".repeat(TicketAttachmentLimits.MAX_ITEM_BYTES) + ".png"));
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
            List<CreateAppealRequest> oversized = List.of(
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, tooLong, null, null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", tooLong, null, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, tooManyBytes, null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, Map.of("answer", tooLong), null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, Map.of("answer", Map.of("a", "b")), null),
                new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, null, "Sorry", null, Map.of("answer", List.of(Map.of("a", "b"))), null));

            for (CreateAppealRequest request : oversized) {
                assertThrows(ValidationException.class, () -> service(harness).createAppeal(server, request, NO_CODE));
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
                "url", UPLOAD_URL, "fileName", "n".repeat(TicketAttachmentLimits.MAX_ITEM_BYTES) + ".png"));

            assertThrows(ValidationException.class,
                () -> service(harness).createAppeal(server, request(null, REASON, tooLarge), NO_CODE));
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void anUnstartedPunishmentCannotBeAppealed(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            stubPunishment(punishment(false));

            PunishmentNotStartedException rejection = assertThrows(PunishmentNotStartedException.class,
                () -> service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE));

            assertEquals("PUNISHMENT_NOT_STARTED", rejection.getMachineCode());
            assertEquals(0, harness.tickets().findAppealSummariesByPunishmentId(PUNISHMENT).size());
        }
    }

    @SqlContractTest
    void anotherPlayersPunishmentIsNotFound(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            assertThrows(ResourceNotFoundException.class, () -> service(harness).createAppeal(server,
                new CreateAppealRequest(PUNISHMENT, VICTIM_UUID, null, "reason", null, null, List.of()), NO_CODE));
        }
    }

    @SqlContractTest
    void aNewAppealIsAnnouncedOnceAfterCommit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            startedPunishment(false);

            String id = service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE).id();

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
            service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE);

            assertThrows(ConflictException.class, () -> service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE));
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
                    () -> service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE));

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

            String id = service(harness).createAppeal(server, request(null, REASON, List.of()), NO_CODE).id();

            assertEquals(AppealWorkflowStatus.OPEN, harness.stored(id).getAppealWorkflowStatus());
        }
    }

    private void offerForm(List<AppealFormField> fields) {
        when(appealTypes.getPunishmentTypeByOrdinal(any(), eq(BAN_TYPE_ORDINAL))).thenReturn(Optional.of(
            PunishmentType.builder().appealForm(AppealForm.builder().fields(fields).build()).build()));
    }

    private static List<AppealFormField> textFields(String... ids) {
        return Arrays.stream(ids).map(id -> appealField(id, "text")).toList();
    }

    private static AppealFormField appealField(String id, String type) {
        return AppealFormField.builder().id(id).type(type).label(id).build();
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
        return new AppealServices(harness, punishments, mutations, appealTypes).appeals;
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }

    private static CreateAppealRequest request(String email, Map<String, Object> answers, List<Object> attachments) {
        return new CreateAppealRequest(PUNISHMENT, PLAYER_UUID, email, "Please unban me", null, answers, attachments);
    }
}
