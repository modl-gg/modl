package gg.modl.minecraft.features.staffmode;

import gg.modl.minecraft.core.text.ChatText;
import lombok.Value;

import java.util.List;

@Value
public class ScoreboardContent {
    ChatText title;
    List<Line> lines;

    @Value
    public static class Line {
        ChatText text;
        int score;
    }
}
