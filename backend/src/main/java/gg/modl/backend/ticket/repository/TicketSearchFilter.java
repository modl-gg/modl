package gg.modl.backend.ticket.repository;

import gg.modl.backend.media.MediaKind;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record TicketSearchFilter(
    @Nullable String search,
    @Nullable String status,
    List<String> types,
    @Nullable String author,
    List<String> labels,
    List<String> assignees,
    List<MediaKind> media,
    boolean automodOnly
) {
    public TicketSearchFilter(@Nullable String search, @Nullable String status, List<String> types, @Nullable String author,
                              List<String> labels, List<String> assignees) {
        this(search, status, types, author, labels, assignees, List.of(), false);
    }
}
