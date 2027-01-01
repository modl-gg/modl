package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.data.NoteEntry;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record PlayerNotesPage(List<NoteEntry> notes, @Nullable String nextCursor) {
}
