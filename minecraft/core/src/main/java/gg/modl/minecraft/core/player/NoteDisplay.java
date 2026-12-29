package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;

public final class NoteDisplay {
    public static final String WARNING_BADGE_KEY = "print.notes.warning_badge";

    private NoteDisplay() {
    }

    public static ChatText renderedText(LocaleManager locale, Note note) {
        ChatText text = ChatText.value(note.getText());
        return note.isWarning() ? locale.text(WARNING_BADGE_KEY).append(text) : text;
    }
}
