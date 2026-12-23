package gg.modl.backend.player.service;

import java.util.List;

public record ChatLinesStored(List<StoredChatLine> lines) {
    public ChatLinesStored {
        lines = List.copyOf(lines);
    }
}
