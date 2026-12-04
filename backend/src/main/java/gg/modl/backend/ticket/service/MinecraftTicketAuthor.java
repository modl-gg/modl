package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import org.jspecify.annotations.Nullable;

record MinecraftTicketAuthor(@Nullable String playerUuid, @Nullable String name) {
    static final String ONE_AUTHOR_REQUIRED = "A ticket names either its creator or its automated source";
    static final String AUTOMATED_PLAYER_REPORTS_ONLY = "Only player reports can come from an automated source";
    private static final String DEFAULT_PLAYER_NAME = "Player";

    static MinecraftTicketAuthor of(MinecraftCreateTicketRequest request, TicketCategory category, boolean unfinished) {
        boolean hasCreator = request.creatorUuid() != null;
        boolean automated = request.automatedSource() != null;
        if (hasCreator == automated) {
            throw new ValidationException(ONE_AUTHOR_REQUIRED);
        }
        if (automated && (category != TicketCategory.PLAYER || unfinished)) {
            throw new ValidationException(AUTOMATED_PLAYER_REPORTS_ONLY);
        }
        return automated
            ? new MinecraftTicketAuthor(null, request.automatedSource())
            : new MinecraftTicketAuthor(UuidUtils.normalizeIfPresent(request.creatorUuid()), request.creatorName());
    }

    String replyName() {
        return name != null ? name : DEFAULT_PLAYER_NAME;
    }
}
