package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.voice.VoiceTexts;

final class PlainVoiceTexts implements VoiceTexts {
    @Override
    public ChatText mutedNotice(long remainingMillis) {
        return ChatText.literal("muted");
    }

    @Override
    public ChatText processingNotice() {
        return ChatText.literal("processing");
    }
}
