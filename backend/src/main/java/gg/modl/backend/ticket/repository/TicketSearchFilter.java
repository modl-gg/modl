package gg.modl.backend.ticket.repository;

import gg.modl.backend.media.MediaKind;
import org.jspecify.annotations.Nullable;
import java.util.List;

public record TicketSearchFilter(
    @Nullable String search,
    @Nullable String status,
    List<String> types,
    @Nullable String author,
    List<String> labels,
    List<String> assignees,
    List<MediaKind> media
) {
    public TicketSearchFilter(@Nullable String search, @Nullable String status, List<String> types, @Nullable String author,
                              List<String> labels, List<String> assignees) {
        this(search, status, types, author, labels, assignees, List.of());
    }
}
