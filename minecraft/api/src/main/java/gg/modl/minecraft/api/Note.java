package gg.modl.minecraft.api;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

@Getter @NoArgsConstructor @AllArgsConstructor
public class Note {
    private String text;
    private @Nullable Instant date;
    private @Nullable String issuerName;
    private @Nullable String issuerId;
    private @Nullable PlayerNoteKind kind;

    public Note(String text, @Nullable Instant date, @Nullable String issuerName, @Nullable String issuerId) {
        this(text, date, issuerName, issuerId, PlayerNoteKind.NOTE);
    }

    public String issuerNameOr(String fallback) {
        return issuerName != null ? issuerName : fallback;
    }

    public PlayerNoteKind getKind() {
        return kind != null ? kind : PlayerNoteKind.NOTE;
    }

    public boolean isWarning() {
        return getKind() == PlayerNoteKind.WARNING;
    }
}
