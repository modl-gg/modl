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
import gg.modl.backend.support.TestServers;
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

    private final Server server = TestServers.server("Demo", "admin@example.com");
    private final TicketService ticketService = mock(TicketService.class);
    private MediaAccessService service;

    @BeforeEach
    void setUp() {
        PublicRecordAccessService accessService = new PublicRecordAccessService(
            new TicketAccessKeys(new IdGenerator()), mock(TicketEmailVerificationService.class), () -> false);
        service = new MediaAccessService(ticketService, accessService);
        Ticket appeal = Ticket.builder().id("APPEAL-100001").type(TicketCategory.APPEAL).publicAccessKey(ACCESS_KEY).build();
        when(ticketService.getTicketRaw(server, "APPEAL-100001")).thenReturn(Optional.of(appeal));
    }

    @Test
    void uploadsWithoutTheKeyAreDeniedBeforeTheRecordTypeIsRevealed() {
        ForbiddenException asTicket = denial("ticket", null);
        ForbiddenException asAppeal = denial("appeal", null);

        assertThat(asTicket.getMachineCode()).isEqualTo(MediaAccessService.ACCESS_DENIED_CODE);
        assertThat(asTicket.getMessage()).isEqualTo(asAppeal.getMessage());
        assertThat(asTicket.getMessage()).doesNotContain("appeal");
    }

    @Test
    void keyHoldersGetTheTypeCheck() {
        assertThatCode(() -> service.requirePublicUploadAccess(server, "appeal", "APPEAL-100001", ACCESS_KEY))
            .doesNotThrowAnyException();
        assertThat(denial("ticket", ACCESS_KEY).getMessage()).isEqualTo("Appeal uploads must use uploadType=appeal");
    }

    @Test
    void anUnknownRecordIsNotFound() {
        when(ticketService.getTicketRaw(server, "SUPPORT-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requirePublicUploadAccess(server, "ticket", "SUPPORT-404", ACCESS_KEY))
            .isInstanceOfSatisfying(ResourceNotFoundException.class, refused ->
                assertThat(refused.getMachineCode()).isEqualTo(MediaAccessService.RECORD_NOT_FOUND_CODE));
    }

    private ForbiddenException denial(String uploadType, String accessKey) {
        return assertThrows(ForbiddenException.class,
            () -> service.requirePublicUploadAccess(server, uploadType, "APPEAL-100001", accessKey));
    }
}
