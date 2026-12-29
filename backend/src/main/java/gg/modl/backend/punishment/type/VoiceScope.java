package gg.modl.backend.punishment.type;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum VoiceScope {
    CHAT,
    CHAT_AND_VOICE,
    VOICE;

    public static final VoiceScope DEFAULT = CHAT_AND_VOICE;

    public static VoiceScope orDefault(@Nullable VoiceScope scope) {
        return scope != null ? scope : DEFAULT;
    }

    public static Optional<VoiceScope> named(String name) {
        return Arrays.stream(values()).filter(scope -> scope.name().equals(name)).findFirst();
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

    public Optional<Boolean> voiceToggleDefault() {
        return offersVoiceToggle() ? Optional.of(mutesVoiceByDefault()) : Optional.empty();
    }
}
