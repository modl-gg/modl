package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.List;

final class FixedVoiceTexts implements VoiceTexts {
    final List<Long> remaining = new ArrayList<>();

    @Override
    public ChatText mutedNotice(long remainingMillis) {
        remaining.add(remainingMillis);
        return ChatText.literal("muted");
    }

    @Override
    public ChatText processingNotice() {
        return ChatText.literal("processing");
    }
}
