package gg.modl.backend.ticket.service;

import static gg.modl.backend.ticket.TicketHarness.UPLOAD_KEY;
import static gg.modl.backend.ticket.TicketHarness.UPLOAD_URL;
import static gg.modl.backend.ticket.TicketHarness.reply;
import static gg.modl.backend.ticket.TicketHarness.ticket;
import static gg.modl.backend.ticket.form.FormExamples.field;
import static gg.modl.backend.ticket.form.FormExamples.form;
import static gg.modl.backend.ticket.form.FormExamples.textForm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.repository.StaffPorts;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.assignment.TicketAssigneeReplacement;
import gg.modl.backend.ticket.assignment.TicketAssigneeUtil;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.AddNoteRequest;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.CreateTicketRequest;
import gg.modl.backend.ticket.dto.request.SubmitTicketFormRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.repository.JooqTicketRepository;
import gg.modl.backend.ticket.repository.TicketAttachmentLimits;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.proto.modl.v1.PanelResource;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

class TicketServiceTest {
    private static final String REPORTED = "11111111-2222-3333-4444-555555555555";
    private static final String SOMEONE_ELSE = "66666666-7777-8888-9999-000000000000";

    private static final TicketAuthor MOD = new TicketAuthor("Mod", null);

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void createTicketRejectsAnInvalidCreatorEmail(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            ValidationException rejection = assertThrows(ValidationException.class,
                () -> harness.ticketService().createTicket(server, create("support", "Help", "not-an-email", null, null)));

            assertEquals("A valid email address is required", rejection.getMessage());
            assertEquals(0, harness.tickets().findMinecraftTickets(null, null, 10).size());
        }
    }

    @SqlContractTest
    void createTicketRejectsAnUnknownTypeAsInvalidArgument(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            ValidationException rejection = assertThrows(ValidationException.class,
                () -> harness.ticketService().createTicket(server, create("<script>", "Help", null, null, null)));

            assertEquals("INVALID_ARGUMENT", rejection.getMachineCode());
            assertFalse(rejection.getMessage().contains("<script>"));
            assertEquals(0, harness.tickets().findMinecraftTickets(null, null, 10).size());
        }
    }

    @SqlContractTest
    void createTicketStoresTheTicketOnceAndAnnouncesItOnce(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            String id = harness.ticketService()
                .createTicket(server, create("support", "Help", " Player@Example.com ", null, null)).id();

            Ticket stored = harness.stored(id);
            assertTrue(id.matches("SUPPORT-\\d{6}"));
            assertEquals("player@example.com", stored.getData().get("creatorEmail"));
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertEquals(1, stored.getReplies().size());
            assertEquals(1, harness.tickets().findMinecraftTickets(null, null, 10).size());
            verify(harness.webhooks(), times(1)).publish(eq(WebhookEvent.NEW_TICKETS), any());
        }
    }

    @SqlContractTest
    void createTicketAcceptsLegacyTypeSpacingAndPriorityAliases(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            String id = harness.ticketService().createTicket(server, new CreateTicketRequest("staff application", "",
                "Legacy alias submit", null, "Applicant", null, null, null, null, null, List.of("legacy"), "medium",
                null, null)).id();

            Ticket stored = harness.stored(id);
            assertEquals(TicketCategory.APPLICATION, stored.getType());
            assertEquals(TicketPriority.NORMAL, stored.getPriority());
            assertEquals(TicketStatus.UNFINISHED, stored.getStatus());
        }
    }

    @SqlContractTest
    void createTicketKeepsLocalUploadsFromAttachmentsAndFormFields(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            String formUploadKey = StorageNamespace.KEY_PREFIX + "tickets/new/log.txt";
            String formUpload = TicketHarness.OBJECTS_PREFIX + formUploadKey;
            harness.offerForm("support", form(field("file_upload", "file_upload")));

            String id = harness.ticketService().createTicket(server, create("support", "Help", null,
                Map.of("file_upload", formUpload), List.of(Map.of("url", UPLOAD_URL)))).id();

            assertEquals(List.of(UPLOAD_URL, formUpload), attachedUrls(harness.stored(id)));
            assertEquals(formUpload, harness.stored(id).getFormData().get("file_upload"));
            verify(harness.storageFiles(), atLeastOnce())
                .markAttached(eq(Set.of(UPLOAD_KEY, formUploadKey)));
        }
    }

    @SqlContractTest
    void aVisitorOpensATicketOnlyWithUploadedFiles(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED));
            harness.offerForm("support", form(field("file_upload", "file_upload")));
            TicketService service = harness.ticketService();
            String otherTicket = TicketHarness.OBJECTS_PREFIX + "modl_instance/tickets/SUPPORT-9/shot.png";

            for (String url : List.of("https://example.com/evidence.png", otherTicket)) {
                List<Object> files = List.of(Map.of("url", url));
                for (String subject : new String[]{"Help", null}) {
                    assertNotUploaded(() -> service.createTicket(server, create("support", subject, null, null, files)));
                    assertNotUploaded(() -> service.createTicket(server,
                        create("support", subject, null, Map.of("file_upload", url), null)));
                }
                assertNotUploaded(() -> service.submitTicketForm(server, "SUPPORT-2",
                    new SubmitTicketFormRequest("Subject", null, Map.of(), files, null, null), false));
            }
            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-2").getStatus());

            String own = TicketHarness.OBJECTS_PREFIX + "modl_instance/tickets/SUPPORT-2/shot.png";
            service.submitTicketForm(server, "SUPPORT-2", new SubmitTicketFormRequest(
                "Subject", null, Map.of(), List.of(Map.of("url", UPLOAD_URL), Map.of("url", own)), null, null), false);
            assertEquals(List.of(UPLOAD_URL, own), attachedUrls(harness.stored("SUPPORT-2")));
        }
    }

    private static void assertNotUploaded(Executable submission) {
        assertEquals(TicketContentService.NOT_UPLOADED_CODE, assertThrows(ValidationException.class, submission).getMachineCode());
    }

    @SqlContractTest
    void aSweptUploadIsNotShownAsAttached(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            doReturn(0).when(harness.storageFiles()).markAttached(any());
            doReturn(List.of()).when(harness.storageFiles()).findByKeys(any());
            harness.offerForm("support", form(field("file_upload", "file_upload"), field("details", "text")));

            String id = harness.ticketService().createTicket(server, create("support", "Help", null,
                Map.of("file_upload", UPLOAD_URL, "details", "kept"), List.of(Map.of("url", UPLOAD_URL)))).id();

            Ticket stored = harness.stored(id);
            assertEquals(List.of(), attachedUrls(stored));
            assertEquals(Map.of("details", "kept"), stored.getFormData());

            String draft = harness.ticketService().createTicket(server, create("support", null, null, null,
                List.of(Map.of("url", UPLOAD_URL)))).id();
            assertEquals(List.of(), attachedUrls(harness.stored(draft)));
        }
    }

    @SqlContractTest
    void submittedFormKeepsLocalUploads(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED));

            harness.ticketService().submitTicketForm(server, "SUPPORT-2", new SubmitTicketFormRequest(
                "Subject", null, Map.of(), List.of(Map.of("url", UPLOAD_URL)), null, null), false);

            assertEquals(List.of(UPLOAD_URL), attachedUrls(harness.stored("SUPPORT-2")));
            verify(harness.storageFiles(), atLeastOnce()).markAttached(eq(Set.of(UPLOAD_KEY)));
        }
    }

    @SqlContractTest
    void submittedFormFieldsNeverShadowTheSystemDataOfATicket(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-3").status(TicketStatus.UNFINISHED)
                .data(Map.of("creatorIdentifier", "creator-1")));
            harness.offerForm("support", textForm("punishmentId", "playerUuid", "contactEmail"));

            harness.ticketService().submitTicketForm(server, "SUPPORT-3", new SubmitTicketFormRequest("Appeal", null,
                Map.of("punishmentId", "victim-ban", "playerUuid", "victim-uuid", "contactEmail", "attacker@example.com"),
                List.of(), null, null), false);

            Ticket stored = harness.stored("SUPPORT-3");
            assertEquals(Map.of("creatorIdentifier", "creator-1"), stored.getData());
            assertEquals("victim-ban", stored.getFormData().get("punishmentId"));
            assertTrue(stored.appealedPunishmentId().isEmpty());
            assertEquals(List.of(), harness.tickets().findAppealSummariesByPunishmentId("victim-ban"));
        }
    }

    @SqlContractTest
    void anAppealCannotBeRewrittenThroughTheTicketForm(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("APPEAL-3").type(TicketCategory.APPEAL).status(TicketStatus.UNFINISHED));

            assertThrows(ConflictException.class, () -> harness.ticketService().submitTicketForm(server, "APPEAL-3",
                new SubmitTicketFormRequest("Appeal for Punishment: victim-ban", null, Map.of(), List.of(), null, null), false));
            assertEquals("Need help", harness.stored("APPEAL-3").getSubject());
        }
    }

    @SqlContractTest
    void submitTicketFormPromotesUnfinishedTicketAndAddsOneInitialReply(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED).creatorName("PlayerOne"));
            harness.offerForm("support", textForm("issue_type"));

            harness.ticketService().submitTicketForm(server, "SUPPORT-2", new SubmitTicketFormRequest("Updated subject",
                "player@example.com", Map.of("issue_type", "Bug report", "emailAuthEnabled", true), List.of(),
                "creator-1", null), true);

            Ticket stored = harness.stored("SUPPORT-2");
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertEquals("Updated subject", stored.getSubject());
            assertTrue(stored.isEmailAuthEnabled());
            assertFalse(stored.getData().containsKey("emailAuthEnabled"));
            assertEquals(Map.of("issue_type", "Bug report"), stored.getFormData());
            assertEquals("player@example.com", stored.getData().get("creatorEmail"));
            assertEquals("creator-1", stored.getData().get("creatorIdentifier"));
            assertEquals(1, stored.getReplies().size());
            assertTrue(stored.getReplies().getFirst().getContent().contains("**issue_type:** Bug report"));
            assertFalse(stored.getReplies().getFirst().getContent().contains("mail"));
        }
    }

    @SqlContractTest
    void theOptInFieldEnablesEmailAuthWithoutAnyFormAnswers(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED));

            harness.ticketService().submitTicketForm(server, "SUPPORT-2", new SubmitTicketFormRequest(
                "Subject", "player@example.com", null, List.of(), null, true), false);

            assertTrue(harness.stored("SUPPORT-2").isEmailAuthEnabled());
            assertEquals("player@example.com", harness.stored("SUPPORT-2").getData().get("creatorEmail"));
        }
    }

    @SqlContractTest
    void aFormThatRequiresEmailAuthProtectsTicketsWithoutAnswers(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED));
            when(harness.forms().getFormByType(server, "support"))
                .thenReturn(TicketFormSettings.TicketForm.builder().requireEmailAuth(true).build());

            harness.ticketService().submitTicketForm(server, "SUPPORT-2", new SubmitTicketFormRequest(
                "Subject", "player@example.com", null, List.of(), null, null), false);

            assertTrue(harness.stored("SUPPORT-2").isEmailAuthEnabled());
        }
    }

    @SqlContractTest
    void submitTicketFormCannotDisableExistingEmailAuth(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-3").status(TicketStatus.UNFINISHED).emailAuthEnabled(true));

            harness.ticketService().submitTicketForm(server, "SUPPORT-3", new SubmitTicketFormRequest("Updated subject",
                "player@example.com", Map.of("emailAuthEnabled", false), List.of(), null, false), false);

            Ticket stored = harness.stored("SUPPORT-3");
            assertTrue(stored.isEmailAuthEnabled());
            assertEquals("player@example.com", stored.getData().get("creatorEmail"));
            assertEquals(Map.of(), stored.getFormData());
        }
    }

    @SqlContractTest
    void aLinkHolderCannotProtectAnOpenTicketWithTheirOwnEmail(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-4"));

            assertThrows(ConflictException.class, () -> harness.ticketService().submitTicketForm(server, "SUPPORT-4",
                new SubmitTicketFormRequest("Subject", "attacker@example.com", null, List.of(), null, true), false));

            Ticket stored = harness.stored("SUPPORT-4");
            assertFalse(stored.isEmailAuthEnabled());
            assertNull(stored.getData());
        }
    }

    @SqlContractTest
    void aClosedTicketCannotBeResubmitted(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-5").status(TicketStatus.CLOSED).locked(true));

            assertThrows(ConflictException.class, () -> harness.ticketService().submitTicketForm(server, "SUPPORT-5",
                new SubmitTicketFormRequest("Subject", null, null, List.of(), null, null), false));
            assertEquals("Need help", harness.stored("SUPPORT-5").getSubject());
        }
    }

    @SqlContractTest
    void aLinkHolderCannotTakeOverTheCreatorIdentifierOfAnOpenTicket(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-6").data(Map.of("creatorIdentifier", "creator-1")));

            assertThrows(ConflictException.class, () -> harness.ticketService().submitTicketForm(server, "SUPPORT-6",
                new SubmitTicketFormRequest("Subject", null, null, List.of(), "attacker", null), false));

            assertEquals("creator-1", harness.stored("SUPPORT-6").getData().get("creatorIdentifier"));
        }
    }

    @SqlContractTest
    void updateDataCannotChangeProtectedKeys(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Map<String, Object> system = Map.of(
                "creatorEmail", "player@example.com",
                "contactEmail", "appeal@example.com",
                "creatorIdentifier", "creator-1",
                "emailAuthEnabled", true,
                "resolution", "Reduced",
                "createdServer", "survival",
                "linkedPunishmentId", "BANBBBBB",
                "punishmentId", "BANAAAAA",
                "playerUuid", "0f8fad5b-d9cb-469f-a165-70867728950e");
            harness.insert(ticket("APPEAL-1").type(TicketCategory.APPEAL).data(system), ticket("SUPPORT-1"));

            for (String key : system.keySet()) {
                assertThrows(ValidationException.class, () -> harness.ticketService()
                    .updateTicket(server, "APPEAL-1", dataUpdate(Map.of(key, "attacker")), "mod@example.com"), key);
                assertThrows(ValidationException.class, () -> harness.ticketService()
                    .updateTicket(server, "APPEAL-1", dataUpdate(Collections.singletonMap(key, null)), "mod@example.com"), key);
                assertThrows(ValidationException.class, () -> harness.ticketService()
                    .updateTicket(server, "SUPPORT-1", dataUpdate(Map.of(key, "attacker")), "mod@example.com"), key);
            }

            assertEquals(system, harness.stored("APPEAL-1").getData());
            assertEquals(1, harness.tickets().findAppealSummariesByPunishmentId("BANAAAAA").size());
            assertNull(harness.stored("SUPPORT-1").getData());
        }
    }

    @SqlContractTest
    void updateDataAcceptsOtherKeysAndUnchangedProtectedOnes(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").data(Map.of("creatorEmail", "player@example.com")));

            harness.ticketService().updateTicket(server, "SUPPORT-1",
                dataUpdate(Map.of("creatorEmail", "player@example.com", "handledIn", "voice")), "mod@example.com");

            assertEquals(Map.of("creatorEmail", "player@example.com", "handledIn", "voice"),
                harness.stored("SUPPORT-1").getData());
        }
    }

    @SqlContractTest
    void openingAndUpdateReplyAttachmentsAreBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED));
            List<Object> tooLarge = List.of(Map.of(
                "url", UPLOAD_URL, "fileName", "n".repeat(TicketAttachmentLimits.MAX_ITEM_BYTES) + ".png"));

            assertThrows(ValidationException.class,
                () -> harness.ticketService().createTicket(server, create("support", "Help", null, null, tooLarge)));
            assertThrows(ValidationException.class, () -> harness.ticketService().submitTicketForm(server, "SUPPORT-1",
                new SubmitTicketFormRequest("Subject", null, null, tooLarge, null, null), false));
            assertThrows(ValidationException.class, () -> harness.ticketService().updateTicket(server, "SUPPORT-1",
                update(null, new AddReplyRequest(new TicketAuthor("Mod", null), "reply", tooLarge, null, null), null, null),
                "mod@example.com"));

            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-1").getStatus());
            assertEquals(List.of(), harness.stored("SUPPORT-1").getReplies());
        }
    }

    @SqlContractTest
    void publicFormsAreBoundedWithoutBeanValidation(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED));
            TicketService service = harness.ticketService();
            Map<String, Object> tooManyBytes = Map.of("log", "x".repeat(TicketInputLimits.MAX_FORM_BYTES));
            Map<String, Object> tooManyFields = IntStream.rangeClosed(0, TicketInputLimits.MAX_FORM_ENTRIES).boxed()
                .collect(Collectors.toMap(index -> "field" + index, index -> "x"));
            String longSubject = "x".repeat(TicketInputLimits.MAX_LINE_BYTES + 1);
            Map<String, Object> longAnswer = Map.of("details", "x".repeat(TicketInputLimits.MAX_MESSAGE_CHARACTERS + 1));
            Map<String, Object> longList = Map.of("details", Collections.nCopies(50, "x".repeat(100)));

            for (Map<String, Object> form : List.of(tooManyBytes, tooManyFields, longAnswer, longList)) {
                assertThrows(ValidationException.class,
                    () -> service.createTicket(server, create("support", "Help", null, form, null)));
                assertThrows(ValidationException.class,
                    () -> service.submitTicketForm(server, "SUPPORT-1", submission("Help", form), false));
            }
            assertThrows(ValidationException.class,
                () -> service.createTicket(server, create("support", longSubject, null, null, null)));
            assertThrows(ValidationException.class,
                () -> service.submitTicketForm(server, "SUPPORT-1", submission(longSubject, null), false));
            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-1").getStatus());
        }
    }

    @SqlContractTest
    void nestedAnswersAreRefusedOnEveryPublicPath(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED));
            TicketService service = harness.ticketService();
            Map<String, Object> hiddenInBlanks = Map.of("details", Collections.nCopies(3, " ".repeat(TicketInputLimits.MAX_MESSAGE_CHARACTERS)));

            for (Map<String, Object> form : List.<Map<String, Object>>of(Map.of("details", Map.of("a", "b")),
                Map.of("details", List.of(Map.of("a", "b"))), Map.of("details", List.of(List.of("a"))), hiddenInBlanks)) {
                for (String subject : Arrays.asList("Help", null)) {
                    assertThrows(ValidationException.class,
                        () -> service.createTicket(server, create("support", subject, null, form, null)));
                }
                assertThrows(ValidationException.class,
                    () -> service.submitTicketForm(server, "SUPPORT-1", submission("Help", form), false));
            }

            assertEquals(List.of(), harness.tickets().findMinecraftTickets(null, null, 10));
            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-1").getStatus());
        }
    }

    @SqlContractTest
    void aFormWithoutAnEmailFieldKeepsNeitherAnAddressNorEmailCodes(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.offerForm("support", TicketFormSettings.TicketForm.builder().allowEmailNotifications(false).build());
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED));
            TicketService service = harness.ticketService();

            String opened = service.createTicket(server, withEmailCodes("Help")).id();
            String draft = service.createTicket(server, withEmailCodes(null)).id();
            service.submitTicketForm(server, "SUPPORT-1", new SubmitTicketFormRequest("Help", "player@example.com",
                Map.of("email", "player@example.com", "emailAuthEnabled", true), null, null, true), false);

            for (String id : List.of(opened, draft, "SUPPORT-1")) {
                assertFalse(harness.stored(id).isEmailAuthEnabled(), id);
                assertFalse(harness.stored(id).getData().containsKey("creatorEmail"), id);
            }
        }
    }

    private static CreateTicketRequest withEmailCodes(@Nullable String subject) {
        return new CreateTicketRequest("support", subject, "body", null, "Player", "player@example.com", null, null, null, null,
            null, null, null, true);
    }

    @SqlContractTest
    void aSubmittedDraftCountsFromItsSubmissionAndKeepsWhatTheDraftHeld(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Instant drafted = TicketHarness.NOW.minusSeconds(3_600);
            harness.insert(ticket("SUPPORT-2").status(TicketStatus.UNFINISHED).created(drafted).updatedAt(drafted)
                .formData(Map.of("kept", "from the draft", "changed", "old"))
                .replies(List.of(reply("opening").attachments(List.of(Map.of("url", UPLOAD_URL))).build())));
            harness.offerForm("support", textForm("kept", "changed"));

            harness.ticketService().submitTicketForm(server, "SUPPORT-2", submission("Help", Map.of("changed", "new")), false);

            Ticket stored = harness.stored("SUPPORT-2");
            assertEquals(harness.database().clock().instant(), stored.getCreated());
            assertEquals(Map.of("kept", "from the draft", "changed", "new"), stored.getFormData());
            assertEquals(List.of(UPLOAD_URL), attachedUrls(stored));
            assertThat(stored.getReplies()).hasSize(2);
            assertThat(stored.getReplies().getLast().getContent()).contains("from the draft", "new");
            verify(harness.storageFiles(), atLeastOnce()).markAttached(eq(Set.of(UPLOAD_KEY)));
        }
    }

    @SqlContractTest
    void theFormOfADraftAndItsSubmissionTogetherStayBounded(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            String draft = "x".repeat(TicketInputLimits.MAX_FORM_BYTES - 100);
            String answer = "x".repeat(TicketInputLimits.MAX_MESSAGE_CHARACTERS);
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED).formData(Map.of("first", draft)));

            assertThrows(ValidationException.class, () -> harness.ticketService()
                .submitTicketForm(server, "SUPPORT-1", submission("Help", Map.of("second", answer)), false));

            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-1").getStatus());
        }
    }

    @SqlContractTest
    void contactDetailsNeverReachTheVisibleTicketText(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.offerForm("support", textForm("contact_email", "details"));
            String id = harness.ticketService().createTicket(server, create("support", "Help", "player@example.com",
                Map.of("contact_email", "player@example.com", "details", "It broke"), null)).id();

            Ticket stored = harness.stored(id);
            assertFalse(stored.getReplies().getFirst().getContent().contains("player@example.com"));
            assertTrue(stored.getReplies().getFirst().getContent().contains("It broke"));
            assertEquals("player@example.com", stored.getData().get("creatorEmail"));
            assertFalse(stored.getData().containsKey("emailAuthEnabled"));
        }
    }

    @SqlContractTest
    void aSubmittedTicketCannotBeResubmittedToGrowItsForm(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED));
            harness.offerForm("support", textForm("first", "second"));
            TicketService service = harness.ticketService();

            service.submitTicketForm(server, "SUPPORT-1", submission("Help", Map.of("first", "answer")), false);

            assertThrows(ConflictException.class,
                () -> service.submitTicketForm(server, "SUPPORT-1", submission("Help", Map.of("second", "answer")), false));
            assertEquals(Set.of("first"), harness.stored("SUPPORT-1").getFormData().keySet());
        }
    }

    @SqlContractTest
    void aLargeRealisticFormIsStillAccepted(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            Map<String, Object> form = IntStream.range(0, 40).boxed()
                .collect(Collectors.toMap(index -> "field" + index, index -> "answer ".repeat(550)));
            harness.offerForm("support", textForm(form.keySet().toArray(String[]::new)));

            String id = harness.ticketService().createTicket(server, create("support", "Help", null, form, null)).id();

            assertEquals(40, harness.stored(id).getFormData().size());
        }
    }

    @SqlContractTest
    void aSubmittedTicketNeedsEveryRequiredAnswerWhileADraftDoesNot(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            FormField details = field("details", "textarea");
            details.setRequired(true);
            harness.offerForm("support", form(details));
            TicketService service = harness.ticketService();

            FieldValidationException refusal = assertThrows(FieldValidationException.class,
                () -> service.createTicket(server, create("support", "Help", null, Map.of(), null)));
            String draft = service.createTicket(server, create("support", null, null, Map.of(), null)).id();
            assertThrows(FieldValidationException.class,
                () -> service.submitTicketForm(server, draft, submission("Help", Map.of()), false));

            assertEquals(List.of(new FieldProblem("details", "details is required", "REQUIRED")), refusal.problems());
            assertEquals(TicketStatus.UNFINISHED, harness.stored(draft).getStatus());
            service.submitTicketForm(server, draft, submission("Help", Map.of("details", "It broke")), false);
            assertEquals(TicketStatus.OPEN, harness.stored(draft).getStatus());
        }
    }

    @SqlContractTest
    void aSubmittedTicketNeedsASubjectAndANameLikeThePage(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED),
                ticket("STAFF-1").type(TicketCategory.APPLICATION).status(TicketStatus.UNFINISHED));
            TicketService service = harness.ticketService();

            FieldValidationException noSubject = assertThrows(FieldValidationException.class,
                () -> service.submitTicketForm(server, "SUPPORT-1", submission(" ", Map.of()), false));
            FieldValidationException noName = assertThrows(FieldValidationException.class, () -> service.createTicket(server,
                new CreateTicketRequest("support", "Help", null, null, " ", null, null, null, null, null, null, null, null, null)));
            service.submitTicketForm(server, "STAFF-1", submission("", Map.of()), false);

            assertEquals("subject", noSubject.problems().getFirst().field());
            assertEquals("creatorName", noName.problems().getFirst().field());
            assertEquals(TicketStatus.OPEN, harness.stored("STAFF-1").getStatus());
        }
    }

    @SqlContractTest
    void aFormThatNeedsAnEmailAcceptsTheOneOfTheDraft(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.offerForm("support", TicketFormSettings.TicketForm.builder().requireEmail(true).build());
            harness.insert(ticket("SUPPORT-1").status(TicketStatus.UNFINISHED),
                ticket("SUPPORT-2").status(TicketStatus.UNFINISHED).data(Map.of("creatorEmail", "player@example.com")));
            TicketService service = harness.ticketService();

            assertThrows(FieldValidationException.class,
                () -> service.submitTicketForm(server, "SUPPORT-1", submission("Help", Map.of()), false));
            service.submitTicketForm(server, "SUPPORT-2", submission("Help", Map.of()), false);

            assertEquals(TicketStatus.UNFINISHED, harness.stored("SUPPORT-1").getStatus());
            assertEquals(TicketStatus.OPEN, harness.stored("SUPPORT-2").getStatus());
        }
    }

    @SqlContractTest
    void playersAndChatAreOnlyReportedInGame(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            for (String type : List.of("player", "chat", "report", "chat_report")) {
                ValidationException refusal = assertThrows(ValidationException.class,
                    () -> harness.ticketService().createTicket(server, create(type, "Help", null, null, null)));
                assertEquals("REPORT_NEEDS_GAME", refusal.getMachineCode());
            }
            assertEquals(List.of(), harness.tickets().findMinecraftTickets(null, null, 10));
        }
    }

    private static SubmitTicketFormRequest submission(String subject, Map<String, Object> form) {
        return new SubmitTicketFormRequest(subject, null, form, null, null, null);
    }

    @SqlContractTest
    void aReplySentAgainAfterAnUnansweredRequestIsStoredOnce(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            String replyId = "0123456789abcdef01234567";
            AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "on it", null, null, replyId);

            harness.ticketService().updateTicket(server, "A-1", update(null, reply, null, null), "mod@example.com");
            harness.ticketService().updateTicket(server, "A-1", update(null, reply, null, null), "mod@example.com");
            AddReplyRequest changed = new AddReplyRequest(new TicketAuthor("Mod", null), "on it, one sec", null, null, replyId);
            assertThrows(ConflictException.class, () ->
                harness.ticketService().updateTicket(server, "A-1", update(null, changed, null, null), "mod@example.com"));

            assertEquals(List.of(replyId), harness.stored("A-1").getReplies().stream().map(TicketReply::getId).toList());
        }
    }

    @SqlContractTest
    void anotherFileUnderTheSameReplyIsRefused(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            String replyId = "0123456789abcdef01234567";
            AddReplyRequest first = new AddReplyRequest(new TicketAuthor("Mod", null), "", List.of(Map.of("url", UPLOAD_URL)), null, replyId);
            AddReplyRequest swapped = new AddReplyRequest(new TicketAuthor("Mod", null), "", List.of(Map.of("url", "https://example.com/b.png")), null, replyId);

            harness.ticketService().updateTicket(server, "A-1", update(null, first, null, null), "mod@example.com");
            harness.ticketService().updateTicket(server, "A-1", update(null, first, null, null), "mod@example.com");
            assertThrows(ConflictException.class, () ->
                harness.ticketService().updateTicket(server, "A-1", update(null, swapped, null, null), "mod@example.com"));

            assertEquals(List.of(UPLOAD_URL), attachedUrls(harness.stored("A-1")));
        }
    }

    @SqlContractTest
    void theLastAssigneeCanBeCleared(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").assignedTo(List.of("amy")));

            harness.ticketService().updateTicket(server, "A-1", update(null, null, null, List.of()), "mod@example.com");

            assertEquals(List.of(), harness.stored("A-1").getAssignedTo());
            assertEquals(0, harness.stored("A-1").getVersion());
        }
    }

    @SqlContractTest
    void updateTicketStoresReplyNoteAndCloseInOneUnit(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "done", List.of(Map.of("url", UPLOAD_URL)), "Close", null);
            AddNoteRequest note = new AddNoteRequest("see file", List.of(Map.of("url", UPLOAD_URL, "fileName", "shot.png")));

            harness.ticketService().updateTicket(server, "A-1", update("closed", reply, note, null), "mod@example.com");

            Ticket stored = harness.stored("A-1");
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertTrue(stored.isLocked());
            assertEquals(1, stored.getReplies().size());
            assertEquals(1, stored.getNotes().size());
            assertEquals(UPLOAD_URL, ((Map<?, ?>) stored.getNotes().getFirst().getAttachments().getFirst()).get("url"));
            assertEquals(List.of(UPLOAD_URL), attachedUrls(stored));
            verify(harness.notifications(), times(1)).notifyTicketReply(eq(server), any(), any());
            verify(harness.notifications(), times(1)).notifyTicketClosed(eq(server), any());
        }
    }

    @SqlContractTest
    void onlyATicketThatClosesTellsTheClosureListenerWhoClosedIt(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            PunishmentIssuer mod = PunishmentIssuer.staff("Mod", "staff-1");
            when(harness.issuerNames().panelIssuer(server, "mod@example.com")).thenReturn(mod);
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).creatorName("Reporter"),
                ticket("PLAYER-2").type(TicketCategory.PLAYER).creatorName("Reporter"),
                ticket("PLAYER-3").type(TicketCategory.PLAYER).status(TicketStatus.CLOSED).locked(true));
            TicketService service = harness.ticketService();

            service.updateTicket(server, "PLAYER-1", update("closed", null, null, null), "mod@example.com");
            service.updateTicket(server, "PLAYER-3", update("closed", null, null, null), "mod@example.com");
            service.updateTicket(server, "PLAYER-3", update("open", null, null, null), "mod@example.com");
            service.bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("PLAYER-1", "PLAYER-2"), true, null, null, null, null), "mod@example.com");

            verify(harness.closures(), atLeastOnce())
                .closedWithoutAction(new ClosedTicket("PLAYER-1", TicketCategory.PLAYER, "Reporter"), mod);
            verify(harness.closures(), atLeastOnce())
                .closedWithoutAction(new ClosedTicket("PLAYER-2", TicketCategory.PLAYER, "Reporter"), mod);
            verify(harness.closures(), never()).closedWithoutAction(argThat(closed -> "PLAYER-3".equals(closed.id())), any());
        }
    }

    @SqlContractTest
    void aReportClosedByAPunishmentIsNotReportedAsClosedWithoutAction(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED));

            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));

            verifyNoInteractions(harness.closures());
        }
    }

    @SqlContractTest
    void aPatchReplyToALockedTicketIsRefusedUnlessThePatchReopensIt(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").status(TicketStatus.CLOSED).locked(true),
                ticket("A-2").status(TicketStatus.CLOSED).locked(true));
            AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "late", null, null, null);

            ConflictException refused = assertThrows(ConflictException.class,
                () -> harness.ticketService().updateTicket(server, "A-1", update(null, reply, null, null), "mod@example.com"));
            assertThrows(ConflictException.class,
                () -> harness.ticketService().updateTicket(server, "A-1", update("closed", reply, null, null), "mod@example.com"));
            harness.ticketService().updateTicket(server, "A-2", update("open", reply, null, null), "mod@example.com");

            assertEquals(TicketReplyAppender.TICKET_LOCKED, refused.getMessage());
            assertTrue(harness.stored("A-1").getReplies().isEmpty());
            assertTrue(harness.stored("A-1").isLocked());
            Ticket reopened = harness.stored("A-2");
            assertEquals(TicketStatus.OPEN, reopened.getStatus());
            assertFalse(reopened.isLocked());
            assertEquals(List.of("late"), reopened.getReplies().stream().map(TicketReply::getContent).toList());
            verify(harness.notifications(), times(1)).notifyTicketReply(eq(server), any(), any());
        }
    }

    @SqlContractTest
    void aPatchReplyThatAlsoClosesAnOpenTicketIsStored(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));

            harness.ticketService().updateTicket(server, "A-1",
                update("closed", new AddReplyRequest(new TicketAuthor("Mod", null), "closing", null, null, null), null, null), "mod@example.com");

            Ticket stored = harness.stored("A-1");
            assertTrue(stored.isLocked());
            assertEquals(List.of("closing"), stored.getReplies().stream().map(TicketReply::getContent).toList());
        }
    }

    @SqlContractTest
    void aReplyOnlyPatchMovesTheTicketVersion(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));

            harness.ticketService().updateTicket(server, "A-1",
                update(null, new AddReplyRequest(new TicketAuthor("Mod", null), "hello", null, null, null), null, null), "mod@example.com");

            assertEquals(1, harness.stored("A-1").getVersion());
        }
    }

    @SqlContractTest
    void aPatchReplyIsRefusedWhenTheTicketWasLockedAfterItWasLoaded(DialectTarget target) {
        try (TicketHarness harness = TicketHarness.start(target, dataDirectory)) {
            harness.insert(ticket("A-1"));
            Ticket loadedBeforeTheLock = harness.stored("A-1");
            harness.ticketService().updateTicket(server, "A-1", update("closed", null, null, null), "mod@example.com");
            JooqTicketRepository racing = spy(harness.tickets());
            doReturn(Optional.of(loadedBeforeTheLock)).doCallRealMethod().when(racing).findById("A-1");
            TicketService service = harness.withTickets(racing).ticketService();

            ConflictException refused = assertThrows(ConflictException.class, () -> service.updateTicket(server, "A-1",
                update(null, new AddReplyRequest(new TicketAuthor("Mod", null), "late", null, null, null), null, null), "mod@example.com"));

            assertEquals(TicketReplyAppender.TICKET_LOCKED, refused.getMessage());
            Ticket stored = harness.stored("A-1");
            assertTrue(stored.isLocked());
            assertTrue(stored.getReplies().isEmpty());
            verify(racing, times(2)).findById("A-1");
        }
    }

    @SqlContractTest
    void anEmptyDataPatchIsRefusedWithoutAuthorizingOrAuditing(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            TicketChangeAuthorizer authorizer = mock(TicketChangeAuthorizer.class);

            ValidationException refused = assertThrows(ValidationException.class, () -> harness.ticketService(authorizer)
                .updateTicket(server, "A-1", dataUpdate(Map.of()), "mod@example.com"));

            assertEquals("INVALID_ARGUMENT", refused.getMachineCode());
            assertEquals(0, harness.stored("A-1").getVersion());
            verifyNoInteractions(authorizer, harness.auditor(), harness.webhooks());
        }
    }

    @SqlContractTest
    void anEmptyPatchIsRefusedWithoutAuthorizingOrAuditing(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));
            TicketChangeAuthorizer authorizer = mock(TicketChangeAuthorizer.class);

            ValidationException refused = assertThrows(ValidationException.class, () -> harness.ticketService(authorizer)
                .updateTicket(server, "A-1", update(null, null, null, null), "mod@example.com"));

            assertEquals("INVALID_ARGUMENT", refused.getMachineCode());
            assertEquals(0, harness.stored("A-1").getVersion());
            verifyNoInteractions(authorizer, harness.auditor());
        }
    }

    @SqlContractTest
    void theAuditEntryOfAPatchNamesTheChangesItMade(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1"));

            harness.ticketService().updateTicket(server, "A-1", new UpdateTicketRequest(
                "closed", null, new AddReplyRequest(new TicketAuthor("Mod", null), "done", null, null, null), null, null, null, null, new TicketAuthor("Mod", null)),
                "mod@example.com");

            verify(harness.auditor(), atLeastOnce()).recordStaffAction(server, "mod@example.com", "Updated ticket A-1 (reply, status)");
        }
    }

    @SqlContractTest
    void bulkUpdateAppliesEveryChangeAndNotifiesOnlyNewlyClosed(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "Amy", "Bob")) {
            harness.insert(ticket("A-1").tags(List.of("old")), ticket("A-2").status(TicketStatus.CLOSED).locked(true));

            int updated = harness.ticketService().bulkUpdateTickets(server, new BulkTicketUpdateRequest(
                List.of("A-2", "A-1", "A-404"), true, List.of("new"), List.of("old"), List.of("Amy", "Bob"), null), "mod@example.com");

            assertEquals(2, updated);
            Ticket closed = harness.stored("A-1");
            assertEquals(TicketStatus.CLOSED, closed.getStatus());
            assertEquals(List.of("new"), closed.getTags());
            assertEquals(List.of("amy", "bob"), closed.getAssignedTo());
            verify(harness.notifications(), times(1)).notifyTicketClosed(eq(server), any());
        }
    }

    @SqlContractTest
    void aStaffNameWithACommaIsOneAssignee(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "Smith, John")) {
            harness.insert(ticket("A-1"), ticket("A-2"));

            harness.ticketService().updateTicket(server, "A-1", update(null, null, null, List.of("Smith, John")), "mod@example.com");
            harness.ticketService().bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("A-2"), null, null, null, List.of("Smith, John"), null), "mod@example.com");

            assertEquals(List.of("smith, john"), harness.stored("A-1").getAssignedTo());
            assertEquals(List.of("smith, john"), harness.stored("A-2").getAssignedTo());
        }
    }

    @SqlContractTest
    void onlyStaffMembersCanBeAddedAsAssignees(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "Amy")) {
            harness.insert(ticket("A-1"), ticket("A-2"));
            TicketService service = harness.ticketService();

            ValidationException single = assertThrows(ValidationException.class, () -> service.updateTicket(server, "A-1",
                update("closed", null, null, List.of("Amy", "Nobody")), "mod@example.com"));
            ValidationException bulk = assertThrows(ValidationException.class, () -> service.bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("A-1", "A-2"), true, null, null, List.of("Nobody"), null), "mod@example.com"));

            assertEquals(TicketAssigneeReplacement.ASSIGNEE_NOT_STAFF, single.getMachineCode());
            assertEquals(TicketAssigneeReplacement.ASSIGNEE_NOT_STAFF, bulk.getMachineCode());
            for (String id : List.of("A-1", "A-2")) {
                assertEquals(TicketStatus.OPEN, harness.stored(id).getStatus());
                assertEquals(List.of(), harness.stored(id).getAssignedTo());
            }
        }
    }

    @SqlContractTest
    void aNameAlreadyOnTheTicketMayStayButIsNotAddedToAnotherTicket(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "Amy")) {
            harness.insert(ticket("A-1").assignedTo(List.of("former")), ticket("A-2"));
            TicketService service = harness.ticketService();

            service.updateTicket(server, "A-1", update(null, null, null, List.of("Former", "Amy")), "mod@example.com");
            ValidationException refused = assertThrows(ValidationException.class, () -> service.bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("A-1", "A-2"), null, null, null, List.of("former"), null), "mod@example.com"));

            assertEquals(TicketAssigneeReplacement.ASSIGNEE_NOT_STAFF, refused.getMachineCode());
            assertEquals(List.of("amy", "former"), harness.stored("A-1").getAssignedTo());
            assertEquals(List.of(), harness.stored("A-2").getAssignedTo());
        }
    }

    @SqlContractTest
    void theOwnerCanBeAssignedBeforeTheyHaveAStaffRecord(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "Amy")) {
            harness.insert(ticket("A-1"));

            harness.ticketService().updateTicket(server, "A-1", update(null, null, null, List.of("Admin")), "mod@example.com");

            assertEquals(List.of("admin"), harness.stored("A-1").getAssignedTo());
            assertTrue(harness.staff().findByEmail("admin@example.com").isPresent());
        }
    }

    @SqlContractTest
    void anAddedAssigneeStaysLockedUntilTheAssignmentIsCommitted(DialectTarget target) throws Exception {
        try (TicketHarness harness = withStaff(TicketHarness.start(target, dataDirectory), "Amy")) {
            harness.insert(ticket("A-1"));
            String amy = harness.staff().findByUsername("Amy").orElseThrow().requireId();
            TicketService service = harness.ticketService();

            boolean assigned = StaffPorts.whileUncommitted(harness.database(),
                () -> service.updateTicket(server, "A-1", update(null, null, null, List.of("Amy")), "mod@example.com"),
                () -> harness.database().unitOfWork().write(() -> {
                    harness.staff().findByIdForUpdate(amy);
                    return harness.tickets().isAssignee("amy");
                }));

            assertTrue(assigned);
        }
    }

    @SqlContractTest
    void aBulkUpdateWithAnEmptyListClearsTheAssignees(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("A-1").assignedTo(List.of("amy")), ticket("A-2").assignedTo(List.of("bob")));

            harness.ticketService().bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("A-1"), null, null, null, List.of(), null), "mod@example.com");
            harness.ticketService().bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("A-2"), null, List.of("seen"), null, null, null), "mod@example.com");

            assertEquals(List.of(), harness.stored("A-1").getAssignedTo());
            assertEquals(List.of("bob"), harness.stored("A-2").getAssignedTo());
        }
    }

    @SqlContractTest
    void anUpdateOverItsLimitsIsRefusedBeforeAnythingChanges(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"));
            TicketService service = harness.ticketService();
            Map<String, Object> tooMuchData = IntStream.rangeClosed(0, TicketInputLimits.MAX_DATA_ENTRIES).boxed()
                .collect(Collectors.toMap(index -> "field" + index, index -> "x"));
            String longAssignee = "a".repeat(RequestValidationLimits.TICKET_ASSIGNEE_MAX_LENGTH + 1);

            assertThrows(ValidationException.class,
                () -> service.updateTicket(server, "SUPPORT-1", dataUpdate(tooMuchData), "mod@example.com"));
            assertThrows(ValidationException.class, () -> service.updateTicket(server, "SUPPORT-1",
                dataUpdate(Map.of("field", "x".repeat(TicketInputLimits.MAX_DATA_BYTES))), "mod@example.com"));
            assertThrows(ValidationException.class, () -> service.updateTicket(server, "SUPPORT-1",
                update(null, null, null, List.of(longAssignee)), "mod@example.com"));

            Ticket stored = harness.stored("SUPPORT-1");
            assertNull(stored.getData());
            assertTrue(stored.getAssignedTo().isEmpty());
        }
    }

    @SqlContractTest
    void theStoredDataOfATicketStaysBoundedOverSeveralUpdates(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"));
            TicketService service = harness.ticketService();
            Map<String, Object> full = IntStream.range(0, TicketInputLimits.MAX_DATA_ENTRIES).boxed()
                .collect(Collectors.toMap(index -> "field" + index, index -> "x"));

            service.updateTicket(server, "SUPPORT-1", dataUpdate(full), "mod@example.com");
            assertThrows(ValidationException.class,
                () -> service.updateTicket(server, "SUPPORT-1", dataUpdate(Map.of("another", "x")), "mod@example.com"));
            service.updateTicket(server, "SUPPORT-1", dataUpdate(Map.of("field0", "changed")), "mod@example.com");

            assertEquals(TicketInputLimits.MAX_DATA_ENTRIES, harness.stored("SUPPORT-1").getData().size());
        }
    }

    @SqlContractTest
    void theStaffTextOfATicketIsBoundedForRepliesAndNotes(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").replies(List.of(
                reply("long").staff(true).type("staff").content("x".repeat(TicketInputLimits.MAX_STAFF_THREAD_CHARACTERS - 10)).build())));
            AddReplyRequest reply = new AddReplyRequest(MOD, "more than ten characters", null, null, null);
            AddNoteRequest note = new AddNoteRequest("more than ten characters", null);

            List<Executable> refused = List.of(
                () -> harness.ticketService().reply(server, "SUPPORT-1", reply, "mod@example.com"),
                () -> harness.ticketService().updateTicket(server, "SUPPORT-1", update(null, null, note, null), "mod@example.com"),
                () -> harness.replyService().addNote(server, "SUPPORT-1", note, MOD, "mod@example.com"));
            for (Executable write : refused) {
                assertEquals(TicketInputLimits.STAFF_TEXT_FULL, assertThrows(ConflictException.class, write).getMachineCode());
            }
            harness.ticketService().reply(server, "SUPPORT-1", new AddReplyRequest(MOD, "ok", null, null, null), "mod@example.com");

            assertEquals(2, harness.stored("SUPPORT-1").getReplies().size());
            assertTrue(harness.stored("SUPPORT-1").getNotes().isEmpty());
        }
    }

    @SqlContractTest
    void aClosingQuickResponseReallyClosesAndNeedsTheClosePermission(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"), ticket("SUPPORT-2"), ticket("SUPPORT-3"));
            AddReplyRequest closing = new AddReplyRequest(MOD, "done", null, "Close", null);
            TicketChangeAuthorizer authorizer = mock(TicketChangeAuthorizer.class);
            doThrow(new ForbiddenException("denied")).when(authorizer)
                .requirePermitted(eq(server), eq("helper@example.com"), argThat(changes -> changes.contains(TicketChange.STATUS)));
            TicketService service = harness.ticketService(authorizer);

            assertThrows(ForbiddenException.class, () -> service.reply(server, "SUPPORT-1", closing, "helper@example.com"));
            assertThrows(ForbiddenException.class,
                () -> service.updateTicket(server, "SUPPORT-1", update(null, closing, null, null), "helper@example.com"));
            service.reply(server, "SUPPORT-2", closing, "mod@example.com");
            service.updateTicket(server, "SUPPORT-3", update(null, closing, null, null), "mod@example.com");

            assertEquals(TicketStatus.OPEN, harness.stored("SUPPORT-1").getStatus());
            assertTrue(harness.stored("SUPPORT-1").getReplies().isEmpty());
            for (String closed : List.of("SUPPORT-2", "SUPPORT-3")) {
                assertEquals(TicketStatus.CLOSED, harness.stored(closed).getStatus());
                assertTrue(harness.stored(closed).isLocked());
            }
        }
    }

    @SqlContractTest
    void aReplyWithAnActionTheTicketDoesNotOfferIsRefused(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1"));
            AddReplyRequest made = new AddReplyRequest(MOD, "hi", null, "Banned forever", null);

            for (Executable write : List.<Executable>of(
                () -> harness.ticketService().reply(server, "SUPPORT-1", made, "mod@example.com"),
                () -> harness.ticketService().updateTicket(server, "SUPPORT-1", update(null, made, null, null), "mod@example.com"))) {
                assertEquals(ReplyActions.UNKNOWN, assertThrows(ValidationException.class, write).getMachineCode());
            }
            assertTrue(harness.stored("SUPPORT-1").getReplies().isEmpty());
        }
    }

    @SqlContractTest
    void aNameTypedOnThePageIsWrittenLikeAMinecraftNameAlsoForADraft(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            TicketService service = harness.ticketService();

            for (String refused : List.of("Admin on latest", "Ste\u200Bve", "Стив", "a".repeat(17), "[x](y)", "a.b")) {
                for (boolean draft : List.of(false, true)) {
                    FieldValidationException refusal = assertThrows(FieldValidationException.class,
                        () -> service.createTicket(server, named(refused, draft)), refused);
                    assertEquals("creatorName", refusal.problems().getFirst().field());
                }
            }

            assertEquals("Pixel_Panda2", harness.stored(service.createTicket(server, named("Pixel_Panda2", true)).id()).getCreatorName());
        }
    }

    private static CreateTicketRequest named(String creatorName, boolean draft) {
        return new CreateTicketRequest("support", draft ? null : "Help", "body", null, creatorName, null, null, null, null, null, null,
            null, null, null);
    }

    @SqlContractTest
    void aBulkAssignmentOverTheAssigneeLimitChangesNoTicket(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").assignedTo(List.of("amy")), ticket("SUPPORT-2"));
            List<String> overLimit = IntStream.range(0, TicketAssigneeUtil.MAX_ASSIGNEES + 1)
                .mapToObj(index -> "staff" + index).toList();

            ValidationException rejection = assertThrows(ValidationException.class, () -> harness.ticketService()
                .bulkUpdateTickets(server, new BulkTicketUpdateRequest(
                    List.of("SUPPORT-1", "SUPPORT-2"), true, null, null, overLimit, null), "mod@example.com"));

            assertEquals(TicketAssigneeUtil.TOO_MANY_ASSIGNEES, rejection.getMachineCode());
            assertEquals(List.of("amy"), harness.stored("SUPPORT-1").getAssignedTo());
            assertTrue(harness.stored("SUPPORT-2").getAssignedTo().isEmpty());
            assertFalse(harness.stored("SUPPORT-1").isLocked());
        }
    }

    @SqlContractTest
    void patchAndBulkClosingNeverApproveAnAppeal(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("APPEAL-1").type(TicketCategory.APPEAL).appealWorkflowStatus(AppealWorkflowStatus.OPEN),
                ticket("APPEAL-2").type(TicketCategory.APPEAL).appealWorkflowStatus(AppealWorkflowStatus.OPEN));

            harness.ticketService().updateTicket(server, "APPEAL-1", update("closed", null, null, null), "helper@example.com");
            harness.ticketService().bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("APPEAL-2"), true, null, null, null, null), "helper@example.com");

            assertEquals(AppealWorkflowStatus.CLOSED, harness.stored("APPEAL-1").getAppealWorkflowStatus());
            assertEquals(AppealWorkflowStatus.CLOSED, harness.stored("APPEAL-2").getAppealWorkflowStatus());
        }
    }

    @SqlContractTest
    void everyPanelStatusChangeAsksTheChangeAuthorizer(DialectTarget target) {
        try (TicketHarness harness = withStaff(start(target), "bob")) {
            harness.insert(ticket("SUPPORT-1"));
            TicketChangeAuthorizer authorizer = mock(TicketChangeAuthorizer.class);
            TicketService service = harness.ticketService(authorizer);

            service.updateTicket(server, "SUPPORT-1", update("closed", null, null, null), "mod@example.com");
            service.bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("SUPPORT-1"), false, null, null, null, true), "mod@example.com");
            service.bulkUpdateTickets(server,
                new BulkTicketUpdateRequest(List.of("SUPPORT-1"), null, null, null, List.of("bob"), null), "mod@example.com");

            verify(authorizer).requirePermitted(server, "mod@example.com", Set.of(TicketChange.STATUS));
            verify(authorizer).requirePermitted(server, "mod@example.com", Set.of(TicketChange.STATUS, TicketChange.VISIBILITY));
            verify(authorizer).requirePermitted(server, "mod@example.com", Set.of(TicketChange.ASSIGNMENT));
        }
    }

    @SqlContractTest
    void closingForAPunishmentIsIdempotent(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED));

            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().closeTicketForPunishment(server, "PLAYER-404", REPORTED, new TicketAuthor("Mod", null));

            assertEquals(TicketStatus.CLOSED, harness.stored("PLAYER-1").getStatus());
            assertTrue(harness.stored("PLAYER-1").isLocked());
            assertEquals(1, harness.stored("PLAYER-1").getReplies().size());
            verify(harness.notifications(), times(1)).notifyTicketReply(eq(server),
                argThat(ticket -> "PLAYER-1".equals(ticket.getId()) && ticket.isLocked()),
                argThat(reply -> "report_accepted".equals(reply.getAction()) && reply.isStaff()));
            verify(harness.notifications(), times(1))
                .notifyTicketClosed(eq(server), argThat(ticket -> "PLAYER-1".equals(ticket.getId()) && ticket.isLocked()));
            verify(harness.realtime(), times(1)).invalidatePanel(eq(server), any(), any());
            verify(harness.realtime()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, "PLAYER-1");
        }
    }

    @SqlContractTest
    void aReportClosedWithAReplyCarriesTheStaffReplyInPlaceOfTheAcceptanceLine(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED));
            AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "Thank you, we have accepted this report.",
                List.of(Map.of("url", UPLOAD_URL)), "Accept", null);

            harness.ticketService().closeReportWithReply(server, "PLAYER-1", REPORTED, reply);

            Ticket stored = harness.stored("PLAYER-1");
            assertEquals(TicketStatus.CLOSED, stored.getStatus());
            assertTrue(stored.isLocked());
            assertEquals(1, stored.getReplies().size());
            assertEquals("Thank you, we have accepted this report.", stored.getReplies().getFirst().getContent());
            assertEquals("Accept", stored.getReplies().getFirst().getAction());
            assertTrue(stored.getReplies().getFirst().isStaff());
            assertEquals(List.of(UPLOAD_URL), attachedUrls(stored));
            verify(harness.storageFiles(), atLeastOnce()).markAttached(eq(Set.of(UPLOAD_KEY)));
            verify(harness.notifications(), times(1)).notifyTicketReply(eq(server),
                argThat(ticket -> "PLAYER-1".equals(ticket.getId())),
                argThat(sent -> "Accept".equals(sent.getAction())));
            verify(harness.notifications(), times(1))
                .notifyTicketClosed(eq(server), argThat(ticket -> "PLAYER-1".equals(ticket.getId())));
        }
    }

    @SqlContractTest
    void aReportReplyIsRefusedForAClosedReportOrAnotherPlayer(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED)
                .status(TicketStatus.CLOSED).locked(true));
            harness.insert(ticket("PLAYER-2").type(TicketCategory.PLAYER).reportedPlayerUuid(SOMEONE_ELSE));
            AddReplyRequest reply = new AddReplyRequest(new TicketAuthor("Mod", null), "Accepted.", List.of(), "Accept", null);

            ConflictException closed = assertThrows(ConflictException.class,
                () -> harness.ticketService().closeReportWithReply(server, "PLAYER-1", REPORTED, reply));
            ConflictException other = assertThrows(ConflictException.class,
                () -> harness.ticketService().closeReportWithReply(server, "PLAYER-2", REPORTED, reply));

            assertEquals(TicketService.REPORT_NOT_OPEN, closed.getMachineCode());
            assertEquals(TicketService.REPORT_NOT_OPEN, other.getMachineCode());
            assertTrue(harness.stored("PLAYER-1").getReplies().isEmpty());
            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-2").getStatus());
            verify(harness.notifications(), never()).notifyTicketReply(any(), any(), any());
        }
    }

    @SqlContractTest
    void aPunishmentNotifiesNoOneForATicketThatIsNotAReport(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("SUPPORT-1").reportedPlayerUuid(REPORTED));

            harness.ticketService().closeTicketForPunishment(server, "SUPPORT-1", REPORTED, new TicketAuthor("Mod", null));

            assertEquals(TicketStatus.OPEN, harness.stored("SUPPORT-1").getStatus());
            verify(harness.notifications(), never()).notifyTicketReply(any(), any(), any());
            verify(harness.notifications(), never()).notifyTicketClosed(any(), any());
        }
    }

    @SqlContractTest
    void aPunishmentLeavesAClosedReportAndItsReporterAlone(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED)
                .status(TicketStatus.CLOSED).locked(true));

            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));

            assertTrue(harness.stored("PLAYER-1").getReplies().isEmpty());
            assertEquals(0, harness.stored("PLAYER-1").getVersion());
            verify(harness.notifications(), never()).notifyTicketReply(any(), any(), any());
            verify(harness.notifications(), never()).notifyTicketClosed(any(), any());
            verify(harness.realtime(), never()).invalidatePanel(any(), any(), any());
        }
    }

    @SqlContractTest
    void aPunishmentClosesOnlyReportsAboutThePunishedPlayer(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(SOMEONE_ELSE),
                ticket("PLAYER-2").type(TicketCategory.PLAYER),
                ticket("PLAYER-3").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED.toUpperCase(Locale.ROOT)));

            harness.ticketService().closeTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().closeTicketForPunishment(server, "PLAYER-2", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().closeTicketForPunishment(server, "PLAYER-3", REPORTED, new TicketAuthor("Mod", null));

            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-1").getStatus());
            assertTrue(harness.stored("PLAYER-1").getReplies().isEmpty());
            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-2").getStatus());
            assertEquals(TicketStatus.CLOSED, harness.stored("PLAYER-3").getStatus());
        }
    }

    @SqlContractTest
    void removingAReportFromAPunishmentReopensOnlyAClosedReportAboutThatPlayerAndSaysSo(DialectTarget target) {
        try (TicketHarness harness = start(target)) {
            harness.insert(
                ticket("PLAYER-1").type(TicketCategory.PLAYER).reportedPlayerUuid(SOMEONE_ELSE).status(TicketStatus.CLOSED).locked(true),
                ticket("PLAYER-2").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED).status(TicketStatus.CLOSED).locked(true),
                ticket("PLAYER-3").type(TicketCategory.PLAYER).reportedPlayerUuid(REPORTED));

            harness.ticketService().reopenTicketForPunishment(server, "PLAYER-1", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().reopenTicketForPunishment(server, "PLAYER-2", REPORTED, new TicketAuthor("Mod", null));
            harness.ticketService().reopenTicketForPunishment(server, "PLAYER-3", REPORTED, new TicketAuthor("Mod", null));

            assertEquals(TicketStatus.CLOSED, harness.stored("PLAYER-1").getStatus());
            assertTrue(harness.stored("PLAYER-1").getReplies().isEmpty());
            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-2").getStatus());
            assertFalse(harness.stored("PLAYER-2").isLocked());
            assertEquals("REOPENED", harness.stored("PLAYER-2").getReplies().getFirst().getAction());
            assertEquals(TicketStatus.OPEN, harness.stored("PLAYER-3").getStatus());
            assertTrue(harness.stored("PLAYER-3").getReplies().isEmpty());
            verify(harness.realtime(), times(1)).invalidatePanel(eq(server), any(), any());
            verify(harness.realtime()).invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, "PLAYER-2");
        }
    }

    private TicketHarness start(DialectTarget target) {
        return TicketHarness.start(target, dataDirectory, new RetryInjection());
    }

    private static TicketHarness withStaff(TicketHarness harness, String... usernames) {
        StaffRepository staff = StaffPorts.on(harness.database()).staff();
        for (int index = 0; index < usernames.length; index++) {
            staff.insert(StaffPorts.member("staff" + index + "@example.com", usernames[index]));
        }
        return harness.withStaff(staff);
    }

    private static CreateTicketRequest create(String type, String subject, String email, Map<String, Object> formData,
                                              List<Object> attachments) {
        return new CreateTicketRequest(type, subject, "body", null, "Player", email, null, null, formData,
            attachments, null, null, null, null);
    }

    private static UpdateTicketRequest update(String status, AddReplyRequest reply, AddNoteRequest note, List<String> assignees) {
        return new UpdateTicketRequest(status, null, reply, note, null, null, assignees, new TicketAuthor("Mod", null));
    }

    private static UpdateTicketRequest dataUpdate(Map<String, Object> data) {
        return new UpdateTicketRequest(null, null, null, null, data, null, null, new TicketAuthor("Mod", null));
    }

    private static List<Object> attachedUrls(Ticket ticket) {
        return ticket.getReplies().stream()
            .flatMap(reply -> reply.getAttachments().stream())
            .<Object>map(attachment -> ((Map<?, ?>) attachment).get("url"))
            .toList();
    }
}
