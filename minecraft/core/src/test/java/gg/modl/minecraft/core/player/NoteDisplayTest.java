package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.PlayerNoteKind;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NoteDisplayTest {
    private final MapLocaleManager locale = new MapLocaleManager().put(NoteDisplay.WARNING_BADGE_KEY, "[Warning] ");

    @Test
    void aWarningCarriesTheLocalizedBadge() {
        assertEquals("[Warning] stop spamming",
                NoteDisplay.renderedText(locale, new Note("stop spamming", Instant.now(), "Mod", null, PlayerNoteKind.WARNING)).legacyText());
    }

    @Test
    void aNoteThatLooksLikeAWarningIsShownAsTyped() {
        assertEquals("WARNING: just a note",
                NoteDisplay.renderedText(locale, new Note("WARNING: just a note", Instant.now(), "Mod", null, PlayerNoteKind.NOTE)).legacyText());
        assertEquals("plain", NoteDisplay.renderedText(locale, new Note("plain", Instant.now(), "Mod", null)).legacyText());
    }

    @Test
    void theBadgeKeepsItsFormattingWhileTheTypedTextStaysLiteral() {
        MapLocaleManager formatted = new MapLocaleManager().put(NoteDisplay.WARNING_BADGE_KEY, "§c[Warning]§r ");

        assertEquals("§c[Warning]§r &c&lRED <red>mini</red>",
                NoteDisplay.renderedText(formatted, new Note("&c§l&lRED <red>mini</red>", Instant.now(), "Mod", null, PlayerNoteKind.WARNING)).legacyText());
    }
}
