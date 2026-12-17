package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.PlayerNoteKind;
import org.jspecify.annotations.Nullable;
import java.time.Instant;

public record PlayerNoteView(
    @Nullable String id,
    String text,
    Instant date,
    @Nullable String issuerName,
    @Nullable String issuerId,
    PlayerNoteKind kind
) {
    public static PlayerNoteView of(NoteEntry note) {
        return new PlayerNoteView(note.getId(), note.getText(), note.getDate(), note.getIssuerName(), note.getIssuerId(),
            note.getKind());
    }
}
