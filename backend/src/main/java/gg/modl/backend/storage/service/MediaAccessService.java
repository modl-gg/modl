package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.PublicRecordAccessService;
import gg.modl.backend.ticket.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MediaAccessService {
    public static final String ACCESS_DENIED_CODE = "UPLOAD_ACCESS_DENIED";
    public static final String RECORD_NOT_FOUND_CODE = "UPLOAD_RECORD_NOT_FOUND";
    private static final String RECORD_NOT_FOUND_MESSAGE = "The ticket or appeal was not found";

    private final TicketService ticketService;
    private final PublicRecordAccessService publicRecordAccessService;

    public void requirePublicUploadAccess(
        Server server,
        String uploadType,
        @Nullable String entityId,
        @Nullable String accessToken
    ) {
        if (entityId == null || entityId.isBlank()) {
            throw denied("entityId is required for public uploads");
        }

        String normalizedEntityId = entityId.trim();
        String normalizedType = StorageKeyUtils.normalizeUploadType(uploadType);

        if (TempUploadKeys.isAnonymousTempEntity(normalizedEntityId)) {
            if ("ticket".equals(normalizedType) || "appeal".equals(normalizedType)) {
                return;
            }
            throw denied("Temporary uploads are only allowed for ticket and appeal types");
        }

        Ticket ticket = ticketService.getTicketRaw(server, normalizedEntityId).orElseThrow(MediaAccessService::recordNotFound);
        PublicRecordAccessService.AccessResult access = publicRecordAccessService.authorize(server, ticket, accessToken);
        if (access.access() == PublicRecordAccessService.Access.NOT_FOUND) {
            throw recordNotFound();
        }
        if (access.access() == PublicRecordAccessService.Access.TOKEN_REQUIRED) {
            throw denied(access.accessRequiredMessage());
        }

        boolean isAppealTicket = ticket.getType() == TicketCategory.APPEAL;
        if ("appeal".equals(normalizedType) && !isAppealTicket) {
            throw denied("Entity is not an appeal ticket");
        }
        if ("ticket".equals(normalizedType) && isAppealTicket) {
            throw denied("Appeal uploads must use uploadType=appeal");
        }
    }

    private static ForbiddenException denied(String message) {
        return new ForbiddenException(message, ACCESS_DENIED_CODE);
    }

    private static ResourceNotFoundException recordNotFound() {
        return new ResourceNotFoundException(RECORD_NOT_FOUND_MESSAGE, RECORD_NOT_FOUND_CODE);
    }
}
