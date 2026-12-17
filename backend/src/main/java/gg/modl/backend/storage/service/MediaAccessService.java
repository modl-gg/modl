package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.PublicRecordAccessService;
import gg.modl.backend.ticket.service.TicketService;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MediaAccessService {
    public static final String ACCESS_DENIED_CODE = "UPLOAD_ACCESS_DENIED";
    public static final String RECORD_NOT_FOUND_CODE = "UPLOAD_RECORD_NOT_FOUND";
    private static final String RECORD_NOT_FOUND_MESSAGE = "The ticket or appeal was not found";
    private static final String WRONG_RECORD_MESSAGE = "The upload does not belong to this ticket or appeal";
    private static final String PUBLIC_CATEGORIES_MESSAGE = "Public uploads are only allowed for tickets and appeals";
    private static final Set<MediaCategory> PUBLIC_CATEGORIES = EnumSet.of(MediaCategory.TICKET, MediaCategory.APPEAL);

    private final TicketService ticketService;
    private final PublicRecordAccessService publicRecordAccessService;

    public static Optional<MediaCategory> publicCategoryNamed(String uploadType) {
        return MediaCategory.fromKeyFolder(uploadType).filter(PUBLIC_CATEGORIES::contains);
    }

    public static Optional<MediaCategory> publicCategoryOfKey(String key) {
        return StorageKeyUtils.categoryOf(key).filter(PUBLIC_CATEGORIES::contains);
    }

    public MediaCategory publicUploadCategory(
        Server server,
        MediaCategory requested,
        @Nullable String entityId,
        @Nullable String accessToken
    ) {
        if (!PUBLIC_CATEGORIES.contains(requested)) {
            throw denied(PUBLIC_CATEGORIES_MESSAGE);
        }
        if (entityId == null || entityId.isBlank()) {
            throw denied("entityId is required for public uploads");
        }

        String normalizedEntityId = entityId.trim();
        if (TempUploadKeys.isAnonymousTempEntity(normalizedEntityId)) {
            return requested;
        }
        return categoryOf(authorizedRecord(server, normalizedEntityId, accessToken));
    }

    public void requirePublicConfirmAccess(
        Server server,
        MediaCategory requested,
        @Nullable String entityId,
        @Nullable String accessToken
    ) {
        if (publicUploadCategory(server, requested, entityId, accessToken) != requested) {
            throw denied(WRONG_RECORD_MESSAGE);
        }
    }

    private Ticket authorizedRecord(Server server, String entityId, @Nullable String accessToken) {
        Ticket ticket = ticketService.getTicketRaw(server, entityId).orElseThrow(MediaAccessService::recordNotFound);
        PublicRecordAccessService.AccessResult access = publicRecordAccessService.authorize(server, ticket, accessToken);
        if (access.access() == PublicRecordAccessService.Access.NOT_FOUND) {
            throw recordNotFound();
        }
        if (access.access() == PublicRecordAccessService.Access.TOKEN_REQUIRED) {
            throw denied(access.accessRequiredMessage());
        }
        return ticket;
    }

    private static MediaCategory categoryOf(Ticket ticket) {
        return ticket.getType() == TicketCategory.APPEAL ? MediaCategory.APPEAL : MediaCategory.TICKET;
    }

    private static ForbiddenException denied(String message) {
        return new ForbiddenException(message, ACCESS_DENIED_CODE);
    }

    private static ResourceNotFoundException recordNotFound() {
        return new ResourceNotFoundException(RECORD_NOT_FOUND_MESSAGE, RECORD_NOT_FOUND_CODE);
    }
}
