package gg.modl.backend.ticket.access;

import gg.modl.backend.email.EmailCapability;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.service.PlayerTicketVisibility;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PublicRecordVerificationService {
    private final TicketEmailVerificationService verificationService;
    private final EmailCapability emailCapability;
    private final PlayerTicketVisibility visibility;
    private final TicketAccessKeys ticketAccessKeys;

    public Ticket requireVerifiableRecord(@Nullable Ticket record) {
        if (record == null || !visibility.visibleToPlayer(record)) {
            throw new ResourceNotFoundException("Not found");
        }
        return record;
    }

    public VerificationCodeSent sendVerificationCode(Server server, Ticket record, @Nullable String presentedToken,
                                                     ClientNetwork clientNetwork) {
        if (!emailCapability.isDeliveryEnabled()) {
            throw new ValidationException("Email verification is not available on this server; open the link you received when you created this record");
        }
        if (TicketContactEmail.stored(record) == null) {
            throw new ValidationException("No email associated with this record");
        }
        return verificationService.sendVerificationCode(server, record, ticketAccessKeys.matches(record, presentedToken), clientNetwork);
    }

    public String verifyCode(Server server, Ticket record, String code, String clientNetwork) {
        return verificationService.verifyCode(server, record, code, clientNetwork);
    }
}
