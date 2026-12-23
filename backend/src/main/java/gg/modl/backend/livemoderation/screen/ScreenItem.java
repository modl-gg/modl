package gg.modl.backend.livemoderation.screen;

import java.util.List;

public record ScreenItem(String subjectPlayerId, List<String> lines) {
    public ScreenItem {
        lines = List.copyOf(lines);
    }

    public String joined() {
        return String.join("\n", lines);
    }
}
