package gg.modl.minecraft.core.login;

import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

public final class LoginVerdict {
    private static final LoginVerdict ADMITTED = new LoginVerdict(null, null);

    private final @Nullable ChatText refusal;
    private final @Nullable ChatText reason;

    private LoginVerdict(@Nullable ChatText refusal, @Nullable ChatText reason) {
        this.refusal = refusal;
        this.reason = reason;
    }

    public static LoginVerdict admitted() {
        return ADMITTED;
    }

    public static LoginVerdict refused(ChatText message) {
        return refused(message, message);
    }

    public static LoginVerdict refused(ChatText shown, ChatText reason) {
        return new LoginVerdict(shown, reason);
    }

    public boolean isAdmitted() {
        return refusal == null;
    }

    public ChatText refusalText() {
        return ofRefusal(refusal);
    }

    ChatText reasonWithoutCodes() {
        return ofRefusal(reason);
    }

    private static ChatText ofRefusal(@Nullable ChatText text) {
        if (text == null) throw new IllegalStateException("an admitted login has no refusal");
        return text;
    }
}
