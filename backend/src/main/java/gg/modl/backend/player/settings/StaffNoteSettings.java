package gg.modl.backend.player.settings;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StaffNoteSettings {
    public static final int FEWEST_NOTES_PER_MINUTE = 1;
    public static final int MOST_NOTES_PER_MINUTE = 200;
    public static final int FEWEST_WARNINGS_ON_JOIN = 1;
    public static final int MOST_WARNINGS_ON_JOIN = 50;

    private int notesPerMinute;
    private int warningsOnJoin;

    public static StaffNoteSettings defaults() {
        return new StaffNoteSettings(20, 5);
    }
}
