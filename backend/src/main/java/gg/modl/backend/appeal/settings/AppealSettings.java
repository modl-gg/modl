package gg.modl.backend.appeal.settings;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppealSettings {
    public static final int UNLIMITED = 0;
    public static final int MOST_APPEALS = 100;

    private boolean codeRequired;
    private int appealsPerPunishment;

    public static AppealSettings defaults() {
        return new AppealSettings(true, 1);
    }

    public boolean allowsAnotherAfter(int appeals) {
        return appealsPerPunishment == UNLIMITED || appeals < appealsPerPunishment;
    }
}
