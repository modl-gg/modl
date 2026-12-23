package gg.modl.backend.settings.data;

import org.jspecify.annotations.Nullable;

public enum VoiceScope {
    CHAT,
    CHAT_AND_VOICE,
    VOICE;

    public static final VoiceScope DEFAULT = CHAT_AND_VOICE;

    public static VoiceScope orDefault(@Nullable VoiceScope scope) {
        return scope != null ? scope : DEFAULT;
    }

    public boolean mutesChat() {
        return this != VOICE;
    }

    public boolean offersVoiceToggle() {
        return this != VOICE;
    }

    public boolean mutesVoiceByDefault() {
        return this != CHAT;
    }
}
