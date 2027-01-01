package gg.modl.backend.ticket.service;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.PaginationHelper;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.dto.response.PaginatedTicketsResponse;
import gg.modl.backend.ticket.dto.response.PlayerTicketResponse;
import gg.modl.backend.ticket.dto.response.TicketListItemResponse;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSearchFilter;
import gg.modl.backend.ticket.repository.TicketSearchPage;
import gg.modl.backend.ticket.repository.TicketSortOption;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketSearchService {
    private final TicketRepository ticketRepository;

    public PaginatedTicketsResponse searchTickets(Server server, int page, int limit, @Nullable String search,
                                                  @Nullable String status, @Nullable List<String> types,
                                                  @Nullable String author, @Nullable List<String> labels,
                                                  @Nullable List<String> assignees, @Nullable List<String> media,
                                                  boolean automodOnly, String sort) {
        TicketInputLimits.requireSearch("search", search);
        TicketInputLimits.requireSearch("author", author);
        TicketSearchPage searchPage = ticketRepository.search(
            filter(search, status, types, author, labels, assignees, media, automodOnly), TicketSortOption.from(sort), page, limit);

        List<TicketListItemResponse> ticketItems = searchPage.tickets().stream().map(this::toListItemResponse).toList();
        int totalPages = PaginationHelper.calculateTotalPages(searchPage.total(), limit);

        return new PaginatedTicketsResponse(
            ticketItems,
            new PaginatedTicketsResponse.PaginationInfo(
                searchPage.page(),
                totalPages,
                limit,
                searchPage.total(),
                searchPage.page() < totalPages,
                searchPage.page() > 1
            ),
            new PaginatedTicketsResponse.FiltersInfo(search, status, types),
            searchPage.counts().open(),
            searchPage.counts().closed()
        );
    }

    private static TicketSearchFilter filter(@Nullable String search, @Nullable String status, @Nullable List<String> types,
                                             @Nullable String author, @Nullable List<String> labels,
                                             @Nullable List<String> assignees, @Nullable List<String> media,
                                             boolean automodOnly) {
        return new TicketSearchFilter(search, status, distinct("type", types), author, distinct("labels", labels),
            distinct("assignee", assignees), mediaKinds(media), automodOnly);
    }

    private static List<String> distinct(String filter, @Nullable List<String> values) {
        List<String> distinct = values == null ? List.of() : values.stream().distinct().toList();
        TicketInputLimits.requireFilterValues(filter, distinct);
        return distinct;
    }

    private static List<MediaKind> mediaKinds(@Nullable List<String> media) {
        return distinct("media", media).stream()
            .map(value -> MediaKind.fromId(value.strip().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new ValidationException("Unknown media filter")))
            .distinct()
            .toList();
    }

    private TicketListItemResponse toListItemResponse(TicketSummary ticket) {
        String creatorName = ticket.getCreatorName() != null ? ticket.getCreatorName() : "Unknown";
        return new TicketListItemResponse(
            ticket.getId(),
            ticket.getSubject() != null ? ticket.getSubject() : "No Subject",
            ticket.getStatus().getId(),
            creatorName,
            creatorName,
            ticket.getCreatedAt(),
            ticket.getType().getDisplayName(),
            ticket.isLocked(),
            ticket.getType().getId(),
            ticket.getLastReply(),
            ticket.getReplyCount(),
            ticket.getTags(),
            ticket.getAssignedTo(),
            ticket.isHidden()
        );
    }

    public List<PlayerTicketResponse> getTicketsByPlayer(Server server, String playerUuid) {
        return ticketRepository.findByPlayer(UuidUtils.normalize(playerUuid))
            .stream()
            .map(this::toPlayerTicketResponse)
            .toList();
    }

    private PlayerTicketResponse toPlayerTicketResponse(TicketSummary ticket) {
        return new PlayerTicketResponse(
            ticket.getId(),
            ticket.getSubject(),
            ticket.getStatus().getId(),
            ticket.getType().getId(),
            ticket.getCreatedAt(),
            ticket.getCreatorName(),
            ticket.getCreatorUuid(),
            ticket.getReportedPlayer(),
            ticket.getReportedPlayerUuid(),
            ticket.isLocked(),
            ticket.getTags(),
            ticket.getAssignedTo()
        );
    }
}
