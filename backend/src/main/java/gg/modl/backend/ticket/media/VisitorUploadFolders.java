package gg.modl.backend.ticket.media;

import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageKeySegments;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.TempUploadKeys;
import gg.modl.backend.ticket.data.TicketCategory;
import java.util.Set;

public record VisitorUploadFolders(Set<String> prefixes) {
    public static VisitorUploadFolders forReply(TicketCategory type, String ticketId) {
        return new VisitorUploadFolders(Set.of(folder(type, ticketId)));
    }

    public static VisitorUploadFolders forOpening(TicketCategory type) {
        return forReply(type, TempUploadKeys.NEW_ENTITY_ID);
    }

    public static VisitorUploadFolders forSubmission(TicketCategory type, String ticketId) {
        return new VisitorUploadFolders(Set.of(folder(type, ticketId), folder(type, TempUploadKeys.NEW_ENTITY_ID)));
    }

    public static MediaCategory mediaCategoryOf(TicketCategory type) {
        return type == TicketCategory.APPEAL ? MediaCategory.APPEAL : MediaCategory.TICKET;
    }

    public boolean contain(String key) {
        return StorageKeySegments.isCanonical(key) && prefixes.stream().anyMatch(key::startsWith);
    }

    private static String folder(TicketCategory type, String entityId) {
        return StorageKeyUtils.entityPrefix(mediaCategoryOf(type), entityId);
    }
}
