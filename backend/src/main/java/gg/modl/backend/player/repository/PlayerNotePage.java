package gg.modl.backend.player.repository;

import gg.modl.backend.player.data.NoteEntry;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record PlayerNotePage(List<NoteEntry> notes, @Nullable PlayerNoteCursor next) {
}
