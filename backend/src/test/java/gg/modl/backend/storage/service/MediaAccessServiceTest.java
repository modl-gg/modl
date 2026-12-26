package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.TicketHarness;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.PublicRecordAccessService;
import gg.modl.backend.ticket.service.TicketAccessKeys;
import gg.modl.backend.ticket.service.TicketEmailVerificationService;
import gg.modl.backend.ticket.service.TicketService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MediaAccessServiceTest {
    private static final String ACCESS_KEY = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";
    private static final String APPEAL_ID = "APPEAL-100001";
    private static final String SUPPORT_ID = "SUPPORT-100002";

    private final Server server = TestServers.server("Demo", "admin@example.com");
    private final TicketService ticketService = mock(TicketService.class);
    private MediaAccessService service;

    @BeforeEach
    void setUp() {
        PublicRecordAccessService accessService = new PublicRecordAccessService(
            new TicketAccessKeys(new IdGenerator()), mock(TicketEmailVerificationService.class), () -> false, TicketHarness.visibility());
        service = new MediaAccessService(ticketService, accessService);
        stubRecord(APPEAL_ID, TicketCategory.APPEAL);
        stubRecord(SUPPORT_ID, TicketCategory.SUPPORT);
    }

    @Test
    void uploadsWithoutTheKeyAreDeniedBeforeTheRecordTypeIsRevealed() {
        ForbiddenException asTicket = denial(MediaCategory.TICKET, null);
        ForbiddenException asAppeal = denial(MediaCategory.APPEAL, null);

        assertThat(asTicket.getMachineCode()).isEqualTo(MediaAccessService.ACCESS_DENIED_CODE);
        assertThat(asTicket.getMessage()).isEqualTo(asAppeal.getMessage());
        assertThat(asTicket.getMessage()).doesNotContain("appeal");
    }

    @Test
    void anAppealTakesAppealUploadsWhicheverTypeItsPageRequested() {
        assertThat(service.publicUploadCategory(server, MediaCategory.TICKET, APPEAL_ID, ACCESS_KEY)).isEqualTo(MediaCategory.APPEAL);
        assertThat(service.publicUploadCategory(server, MediaCategory.APPEAL, APPEAL_ID, ACCESS_KEY)).isEqualTo(MediaCategory.APPEAL);
    }

    @Test
    void anyOtherTicketTakesTicketUploadsWhicheverTypeItsPageRequested() {
        assertThat(service.publicUploadCategory(server, MediaCategory.APPEAL, SUPPORT_ID, ACCESS_KEY)).isEqualTo(MediaCategory.TICKET);
        assertThat(service.publicUploadCategory(server, MediaCategory.TICKET, SUPPORT_ID, ACCESS_KEY)).isEqualTo(MediaCategory.TICKET);
    }

    @Test
    void anUploadForARecordNotCreatedYetKeepsTheRequestedType() {
        assertThat(service.publicUploadCategory(server, MediaCategory.APPEAL, "new", null)).isEqualTo(MediaCategory.APPEAL);
        assertThat(service.publicUploadCategory(server, MediaCategory.TICKET, " NEW ", null)).isEqualTo(MediaCategory.TICKET);
    }

    @Test
    void onlyTicketAndAppealUploadsArePublic() {
        assertThatThrownBy(() -> service.publicUploadCategory(server, MediaCategory.EVIDENCE, APPEAL_ID, ACCESS_KEY))
            .isInstanceOfSatisfying(ForbiddenException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(MediaAccessService.ACCESS_DENIED_CODE));
    }

    @Test
    void aConfirmNeedsTheKeyFolderOfTheRecordItNames() {
        assertThatCode(() -> service.requirePublicConfirmAccess(server, MediaCategory.APPEAL, APPEAL_ID, ACCESS_KEY))
            .doesNotThrowAnyException();
        assertThatCode(() -> service.requirePublicConfirmAccess(server, MediaCategory.TICKET, SUPPORT_ID, ACCESS_KEY))
            .doesNotThrowAnyException();
        assertThatCode(() -> service.requirePublicConfirmAccess(server, MediaCategory.APPEAL, "new", null))
            .doesNotThrowAnyException();

        assertThatThrownBy(() -> service.requirePublicConfirmAccess(server, MediaCategory.TICKET, APPEAL_ID, ACCESS_KEY))
            .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.requirePublicConfirmAccess(server, MediaCategory.APPEAL, SUPPORT_ID, ACCESS_KEY))
            .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void everyNameOfATicketOrAppealFolderIsPublicAndNothingElseIs() {
        assertThat(MediaAccessService.publicCategoryNamed("ticket")).contains(MediaCategory.TICKET);
        assertThat(MediaAccessService.publicCategoryNamed("tickets")).contains(MediaCategory.TICKET);
        assertThat(MediaAccessService.publicCategoryNamed("appeal")).contains(MediaCategory.APPEAL);
        assertThat(MediaAccessService.publicCategoryNamed("appeals")).contains(MediaCategory.APPEAL);
        assertThat(MediaAccessService.publicCategoryNamed("evidence")).isEmpty();
        assertThat(MediaAccessService.publicCategoryNamed("replays")).isEmpty();
        assertThat(MediaAccessService.publicCategoryNamed("other")).isEmpty();
    }

    @Test
    void aKeyIsPublicOnlyWhenItsFolderAfterTheNamespaceIsATicketOrAppealFolder() {
        assertThat(MediaAccessService.publicCategoryOfKey("modl_instance/tickets/T-1/shot.png")).contains(MediaCategory.TICKET);
        assertThat(MediaAccessService.publicCategoryOfKey("modl_instance/ticket/T-1/shot.png")).contains(MediaCategory.TICKET);
        assertThat(MediaAccessService.publicCategoryOfKey("modl_instance/appeal/A-1/shot.png")).contains(MediaCategory.APPEAL);
        assertThat(MediaAccessService.publicCategoryOfKey("modl_instance/appeals/A-1/shot.png")).contains(MediaCategory.APPEAL);
        assertThat(MediaAccessService.publicCategoryOfKey("modl_instance/evidence/tickets/shot.png")).isEmpty();
        assertThat(MediaAccessService.publicCategoryOfKey("elsewhere/tickets/T-1/shot.png")).isEmpty();
    }

    @Test
    void anUnknownRecordIsNotFound() {
        when(ticketService.getTicketRaw(server, "SUPPORT-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publicUploadCategory(server, MediaCategory.TICKET, "SUPPORT-404", ACCESS_KEY))
            .isInstanceOfSatisfying(ResourceNotFoundException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(MediaAccessService.RECORD_NOT_FOUND_CODE));
    }

    private void stubRecord(String id, TicketCategory type) {
        Ticket ticket = Ticket.builder().id(id).type(type).publicAccessKey(ACCESS_KEY).build();
        when(ticketService.getTicketRaw(server, id)).thenReturn(Optional.of(ticket));
    }

    private ForbiddenException denial(MediaCategory uploadType, String accessKey) {
        return assertThrows(ForbiddenException.class,
            () -> service.publicUploadCategory(server, uploadType, APPEAL_ID, accessKey));
    }
}
