package gg.modl.minecraft.api;

public enum VoiceScope {
    UNKNOWN,
    CHAT,
    CHAT_AND_VOICE,
    VOICE;

    public boolean offersVoiceToggle() {
        return this == CHAT || this == CHAT_AND_VOICE;
    }

    public boolean mutesVoiceByDefault() {
        return this == CHAT_AND_VOICE || this == VOICE;
    }
}
