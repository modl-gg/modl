package gg.modl.backend.player.dto.response;

import java.util.List;

public sealed interface PaginatedNotesResult permits PaginatedNotesResult.Found, PaginatedNotesResult.NotFound {

    record Found(
        List<PlayerNoteView> notes,
        int totalCount,
        int page,
        boolean hasMore
    ) implements PaginatedNotesResult {
    }

    record NotFound(String message) implements PaginatedNotesResult {
    }
}
