package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.text.ChatText;

public interface VoiceTexts {
    ChatText mutedNotice(long remainingMillis);

    ChatText processingNotice();
}
