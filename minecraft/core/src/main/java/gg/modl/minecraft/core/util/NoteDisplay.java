package gg.modl.minecraft.core.util;

import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.locale.PlayerText;

public final class NoteDisplay {
    public static final String WARNING_BADGE_KEY = "print.notes.warning_badge";

    private NoteDisplay() {
    }

    public static String renderedText(LocaleManager locale, Note note) {
        String text = PlayerText.plain(note.getText());
        return note.isWarning() ? locale.getMessage(WARNING_BADGE_KEY) + text : text;
    }
}
