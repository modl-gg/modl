package gg.modl.backend.player.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.web.CanonicalUuidBinding;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.dto.request.AddEvidenceRequest;
import gg.modl.backend.punishment.dto.request.AddModificationRequest;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.player.address.AccountLinkingService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.player.service.PlayerHistoryService;
import gg.modl.backend.player.service.PlayerService;
import gg.modl.backend.punishment.service.PunishmentEvidenceService;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.punishment.service.PunishmentLifecycleService;
import gg.modl.backend.punishment.service.PunishmentModificationAuthorizer;
import gg.modl.backend.punishment.service.PunishmentMutationService;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.replay.service.PlayerReplayListingService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.AddReplyRequest;
import gg.modl.proto.modl.v1.CreatePlayerNoteRequest;
import gg.modl.proto.modl.v1.ModifyPunishmentTicketsRequest;
import gg.modl.proto.modl.v1.PanelAddEvidenceRequest;
import gg.modl.proto.modl.v1.PanelAddModificationRequest;
import gg.modl.proto.modl.v1.PanelAddPunishmentNoteRequest;
import gg.modl.proto.modl.v1.PanelCreatePunishmentRequest;
import gg.modl.proto.modl.v1.PanelReportReply;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PanelPlayerControllerTest {
    private static final String OWNER_EMAIL = "owner@example.com";
    private static final String STAFF_EMAIL = "mod@example.com";
    private static final String PUNISHMENT = "PUNISH01";
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final PunishmentIssuer SESSION_STAFF = PunishmentIssuer.staff("RealMod", "staff-real");

    private final Server server = TestServers.server("server", OWNER_EMAIL);
    private final PlayerService players = mock(PlayerService.class);
    private final StaffRepository staff = mock(StaffRepository.class);
    private final PunishmentLifecycleService lifecycle = mock(PunishmentLifecycleService.class);
    private final PunishmentEvidenceService evidence = mock(PunishmentEvidenceService.class);
    private final PunishmentMutationService mutations = mock(PunishmentMutationService.class);
    private final PanelPlayerController controller = new PanelPlayerController(players, mock(PlayerHistoryService.class), new IssuerNameResolver(staff),
        mock(PunishmentQueryService.class), lifecycle, evidence, mutations, mock(AccountLinkingService.class),
        mock(PlayerReplayListingService.class), mock(PunishmentModificationAuthorizer.class));

    @BeforeEach
    void setUp() {
        when(staff.findByEmail(STAFF_EMAIL)).thenReturn(
            Optional.of(Staff.builder().id("staff-real").email(STAFF_EMAIL).username("RealMod").build()));
    }

    @Test
    void creationTakesTheIssuerFromTheSession() {
        controller.createPunishment(PLAYER, PanelCreatePunishmentRequest.newBuilder()
            .setTypeOrdinal(2).build(), sessionOf(STAFF_EMAIL));

        verify(lifecycle).createPanelPunishment(eq(server), eq(PLAYER), eq(STAFF_EMAIL), eq(SESSION_STAFF), any(), isNull());
    }

    @Test
    void creationCarriesTheLinkedTickets() {
        controller.createPunishment(PLAYER, PanelCreatePunishmentRequest.newBuilder()
            .setTypeOrdinal(2).addAttachedTicketIds("T-1").build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<CreatePunishmentRequest> sent = ArgumentCaptor.forClass(CreatePunishmentRequest.class);
        verify(lifecycle).createPanelPunishment(
            eq(server), eq(PLAYER), eq(STAFF_EMAIL), eq(SESSION_STAFF), sent.capture(), isNull());
        assertThat(sent.getValue().typeOrdinal()).isEqualTo(2);
        assertThat(sent.getValue().attachedTicketIds()).containsExactly("T-1");
    }

    @Test
    void aReportReplyIsCarriedUnderTheSessionStaffName() {
        controller.createPunishment(PLAYER, PanelCreatePunishmentRequest.newBuilder()
            .setTypeOrdinal(2)
            .addAttachedTicketIds("CHAT-1")
            .setReportReply(PanelReportReply.newBuilder()
                .setTicketId("CHAT-1")
                .setReply(AddReplyRequest.newBuilder()
                    .setContent("We accepted your report.")
                    .setAction("Accept")))
            .build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<ReportReplyRequest> sent = ArgumentCaptor.forClass(ReportReplyRequest.class);
        verify(lifecycle).createPanelPunishment(
            eq(server), eq(PLAYER), eq(STAFF_EMAIL), eq(SESSION_STAFF), any(), sent.capture());
        assertThat(sent.getValue().ticketId()).isEqualTo("CHAT-1");
        assertThat(sent.getValue().reply().author().name()).isEqualTo("RealMod");
        assertThat(sent.getValue().reply().content()).isEqualTo("We accepted your report.");
        assertThat(sent.getValue().reply().action()).isEqualTo("Accept");
    }

    @Test
    void modificationsTakeTheIssuerFromTheSession() {
        controller.addModification(PLAYER, PUNISHMENT, PanelAddModificationRequest.newBuilder()
            .setType("MANUAL_PARDON").build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<AddModificationRequest> sent = ArgumentCaptor.forClass(AddModificationRequest.class);
        verify(mutations).addModification(eq(server), eq(PLAYER), eq(PUNISHMENT), sent.capture(), any());
        assertThat(sent.getValue().type()).isEqualTo(PunishmentModificationType.MANUAL_PARDON);
        assertThat(sent.getValue().issuerName()).isEqualTo("RealMod");
        assertThat(sent.getValue().issuerId()).isEqualTo("staff-real");
    }

    @Test
    void anUnknownModificationTypeIsRefusedBeforeAnyService() {
        PanelAddModificationRequest unknown = PanelAddModificationRequest.newBuilder().setType("MANUAL_PARDN").build();
        HttpServletRequest request = sessionOf(STAFF_EMAIL);

        assertThatThrownBy(() -> controller.addModification(PLAYER, PUNISHMENT, unknown, request))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo("INVALID_ARGUMENT"));
        verifyNoInteractions(mutations);
    }

    @Test
    void anAppealDecisionCarriesItsReplyUnderTheSessionStaffName() {
        controller.addModification(PLAYER, PUNISHMENT, PanelAddModificationRequest.newBuilder()
            .setType("APPEAL_ACCEPT")
            .setAppealTicketId("APPEAL-1")
            .setAppealReply(AddReplyRequest.newBuilder()
                .setContent("Your appeal was accepted.")
                .setAction("Pardon"))
            .build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<AddModificationRequest> sent = ArgumentCaptor.forClass(AddModificationRequest.class);
        verify(mutations).addModification(eq(server), eq(PLAYER), eq(PUNISHMENT), sent.capture(), any());
        assertThat(sent.getValue().appealTicketId()).isEqualTo("APPEAL-1");
        assertThat(sent.getValue().appealReply()).isNotNull();
        assertThat(sent.getValue().appealReply().author().name()).isEqualTo("RealMod");
        assertThat(sent.getValue().appealReply().content()).isEqualTo("Your appeal was accepted.");
        assertThat(sent.getValue().appealReply().action()).isEqualTo("Pardon");
    }

    @Test
    void aModificationWithoutAReplyCarriesNone() {
        controller.addModification(PLAYER, PUNISHMENT, PanelAddModificationRequest.newBuilder()
            .setType("APPEAL_REJECT").setAppealTicketId("APPEAL-1").build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<AddModificationRequest> sent = ArgumentCaptor.forClass(AddModificationRequest.class);
        verify(mutations).addModification(eq(server), eq(PLAYER), eq(PUNISHMENT), sent.capture(), any());
        assertThat(sent.getValue().appealReply()).isNull();
    }

    @Test
    void punishmentNotesTakeTheIssuerFromTheSession() {
        controller.addPunishmentNote(PLAYER, PUNISHMENT, PanelAddPunishmentNoteRequest.newBuilder()
            .setText("note").build(), sessionOf(STAFF_EMAIL));

        verify(evidence).addPunishmentNote(server, PLAYER, PUNISHMENT, "note", "RealMod", "staff-real");
    }

    @Test
    void evidenceTakesTheIssuerFromTheSession() {
        controller.addEvidence(PLAYER, PUNISHMENT, PanelAddEvidenceRequest.newBuilder()
            .setType("text").setText("proof").build(), sessionOf(STAFF_EMAIL));

        ArgumentCaptor<AddEvidenceRequest> sent = ArgumentCaptor.forClass(AddEvidenceRequest.class);
        verify(evidence).addEvidence(eq(server), eq(PLAYER), eq(PUNISHMENT), sent.capture());
        assertThat(sent.getValue().issuerName()).isEqualTo("RealMod");
        assertThat(sent.getValue().issuerId()).isEqualTo("staff-real");
    }

    @Test
    void ticketChangesTakeTheIssuerFromTheSession() {
        controller.modifyPunishmentTickets(PLAYER, PUNISHMENT, ModifyPunishmentTicketsRequest.newBuilder()
            .addAddTicketIds("T-1").setIssuerName("Owner").setIssuerId("staff-victim").build(), sessionOf(STAFF_EMAIL));

        verify(mutations).modifyPunishmentTickets(server, PLAYER, PUNISHMENT,
            PanelPlayerProtoMapper.fromModifyTickets(
                ModifyPunishmentTicketsRequest.newBuilder().addAddTicketIds("T-1").build(), SESSION_STAFF),
            STAFF_EMAIL);
    }

    @Test
    void playerNotesTakeTheIssuerFromTheSession() {
        controller.addNote(PLAYER, CreatePlayerNoteRequest.newBuilder()
            .setText("note").setIssuerName("Owner").setIssuerId("staff-victim").build(), sessionOf(STAFF_EMAIL));

        verify(players).addNote(server, PLAYER, "note", "RealMod", "staff-real");
    }

    @Test
    void theOwnerWithoutAStaffRecordIssuesAsAdmin() {
        controller.addPunishmentNote(PLAYER, PUNISHMENT, PanelAddPunishmentNoteRequest.newBuilder()
            .setText("note").build(), sessionOf(OWNER_EMAIL));

        verify(evidence).addPunishmentNote(server, PLAYER, PUNISHMENT, "note", "Admin", null);
    }

    @Test
    void aSessionThatIsNeitherStaffNorOwnerIssuesNothing() {
        HttpServletRequest request = sessionOf("former@example.com");

        assertThatThrownBy(() -> controller.addPunishmentNote(PLAYER, PUNISHMENT,
            PanelAddPunishmentNoteRequest.newBuilder().setText("note").build(), request))
            .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(evidence);
    }

    @Test
    void aMalformedOrNonCanonicalPlayerUuidInThePathIsABadRequestThatReachesNoService() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()), new CanonicalUuidBinding())
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();

        for (String uuid : List.of("not-a-uuid", "1-1-1-1-1")) {
            mvc.perform(get(RESTMappingV1.PANEL_PLAYERS + "/" + uuid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.message").value("A valid player UUID is required"));
        }

        verifyNoInteractions(players);
    }

    private HttpServletRequest sessionOf(String email) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        AuthSessionData session = AuthSessionData.builder().email(email).build();
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, session);
        return request;
    }
}
