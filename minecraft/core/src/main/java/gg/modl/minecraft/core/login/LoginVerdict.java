package gg.modl.minecraft.core.login;

import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

public final class LoginVerdict {
    private static final LoginVerdict ADMITTED = new LoginVerdict(null);

    private final @Nullable ChatText refusal;

    private LoginVerdict(@Nullable ChatText refusal) {
        this.refusal = refusal;
    }

    public static LoginVerdict admitted() {
        return ADMITTED;
    }

    public static LoginVerdict refused(ChatText message) {
        return new LoginVerdict(message);
    }

    public static LoginVerdict refused(String legacyMessage) {
        return refused(ChatText.fromLegacy(legacyMessage));
    }

    public boolean isAdmitted() {
        return refusal == null;
    }

    public ChatText refusalText() {
        ChatText message = refusal;
        if (message == null) throw new IllegalStateException("an admitted login has no refusal");
        return message;
    }

    public String refusal() {
        return refusalText().legacyText();
    }
}
