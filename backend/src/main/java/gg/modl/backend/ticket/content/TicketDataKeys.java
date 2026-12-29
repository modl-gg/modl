package gg.modl.backend.ticket.content;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.ticket.data.AppealSubject;
import gg.modl.backend.ticket.data.Ticket;
import org.jspecify.annotations.Nullable;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class TicketDataKeys {
    public static final String CREATOR_EMAIL = "creatorEmail";
    public static final String CONTACT_EMAIL = "contactEmail";
    public static final String CREATOR_IDENTIFIER = "creatorIdentifier";
    public static final String EMAIL_AUTH_ENABLED = "emailAuthEnabled";
    public static final String RESOLUTION = "resolution";

    public static final String PUNISHMENT_ID = AppealSubject.PUNISHMENT_ID_KEY;
    public static final String PLAYER_UUID = AppealSubject.PLAYER_UUID_KEY;
    public static final String DISMISS_REASON = "dismissReason";
    public static final String DISMISSED_BY = "dismissedBy";
    public static final String DISMISSED_AT = "dismissedAt";
    public static final String RESOLVED_BY = "resolvedBy";
    public static final String RESOLVED_AT = "resolvedAt";
    public static final String LINKED_PUNISHMENT_ID = "linkedPunishmentId";
    public static final String IMPORTED_ORIGINAL = "importedOriginal";

    static final String FORM_EMAIL = "email";
    static final String FORM_CONTACT_EMAIL = "contact_email";
    static final Set<String> CONTACT_FORM_KEYS =
        Set.of(FORM_EMAIL, FORM_CONTACT_EMAIL, CREATOR_EMAIL, CONTACT_EMAIL, EMAIL_AUTH_ENABLED);

    private static final Set<String> PROTECTED = Stream.concat(
            Stream.of(CREATOR_EMAIL, CONTACT_EMAIL, CREATOR_IDENTIFIER, EMAIL_AUTH_ENABLED, RESOLUTION,
                DISMISS_REASON, DISMISSED_BY, DISMISSED_AT, RESOLVED_BY, RESOLVED_AT, LINKED_PUNISHMENT_ID,
                Ticket.CREATED_SERVER, Ticket.AUTOMATED_SOURCE),
            AppealSubject.DATA_KEYS.stream())
        .collect(Collectors.toUnmodifiableSet());

    private TicketDataKeys() {
    }

    public static void requireProtectedUnchanged(@Nullable Map<String, Object> stored, Map<String, Object> changes) {
        changes.forEach((key, value) -> {
            if (PROTECTED.contains(key) && !Objects.equals(stored == null ? null : stored.get(key), value)) {
                throw new ValidationException("Ticket data field '" + key + "' cannot be changed");
            }
        });
    }
}
