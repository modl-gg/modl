package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.settings.QuickResponseSettings;
import gg.modl.backend.ticket.settings.QuickResponseSettings.Action;
import gg.modl.backend.ticket.settings.QuickResponseSettingsService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReplyActions {
    public static final String UNKNOWN = "TICKET_REPLY_ACTION_UNKNOWN";
    private static final String LEGACY_APPEAL_TYPE = "punishment_appeal";
    static final String COMMENT = "Comment";
    static final String CLOSE = "Close";
    static final String REOPEN = "Reopen";

    private final QuickResponseSettingsService quickResponses;

    private enum Effect {
        NONE, CLOSES, REOPENS, DECIDES_APPEAL
    }

    @Nullable
    public TicketStatus statusAfter(Server server, TicketCategory type, @Nullable AddReplyRequest reply,
                                    @Nullable TicketStatus requested) {
        if (reply == null) {
            return requested;
        }
        return switch (effectOf(server, type, reply.action())) {
            case NONE -> requested;
            case CLOSES -> {
                if (requested != null && !requested.isTerminal()) {
                    throw new ValidationException("This reply closes the ticket, so it cannot open it too", UNKNOWN);
                }
                yield TicketStatus.CLOSED;
            }
            case REOPENS -> {
                if (requested == null || requested.isTerminal()) {
                    throw new ValidationException("A reopen reply has to reopen the ticket", UNKNOWN);
                }
                yield requested;
            }
            case DECIDES_APPEAL -> throw new ValidationException("An appeal is decided by changing its punishment", UNKNOWN);
        };
    }

    public void requireOffered(Server server, TicketCategory type, @Nullable String action) {
        effectOf(server, type, action);
    }

    private Effect effectOf(Server server, TicketCategory type, @Nullable String action) {
        if (action == null || action.equals(COMMENT)) {
            return Effect.NONE;
        }
        if (action.equals(CLOSE)) {
            return Effect.CLOSES;
        }
        List<Effect> offered = quickResponsesFor(server, type)
            .filter(response -> action.equals(response.getName()))
            .map(ReplyActions::effectOf)
            .distinct()
            .toList();
        if (offered.isEmpty()) {
            if (action.equals(REOPEN)) {
                return Effect.REOPENS;
            }
            throw new ValidationException("This ticket has no such quick response", UNKNOWN);
        }
        return offered.contains(Effect.NONE) ? Effect.NONE : offered.getFirst();
    }

    private Stream<Action> quickResponsesFor(Server server, TicketCategory type) {
        QuickResponseSettings settings = quickResponses.getQuickResponseSettingsState(server).data();
        return settings.getCategories().stream()
            .filter(category -> Objects.requireNonNullElse(category.getTicketTypes(), List.<String>of()).stream()
                .map(ReplyActions::typeOf)
                .flatMap(Optional::stream)
                .anyMatch(type::equals))
            .flatMap(category -> Objects.requireNonNullElse(category.getActions(), List.<Action>of()).stream());
    }

    private static Optional<TicketCategory> typeOf(@Nullable String name) {
        return LEGACY_APPEAL_TYPE.equals(name) ? Optional.of(TicketCategory.APPEAL) : TicketCategory.find(name);
    }

    private static Effect effectOf(Action response) {
        if (response.decidesAppeal()) {
            return Effect.DECIDES_APPEAL;
        }
        return Boolean.TRUE.equals(response.getCloseTicket()) ? Effect.CLOSES : Effect.NONE;
    }
}
