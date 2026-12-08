package gg.modl.minecraft.core.login;

import org.jspecify.annotations.Nullable;

public final class LoginVerdict {
    private static final LoginVerdict ADMITTED = new LoginVerdict(null);

    private final @Nullable String refusal;

    private LoginVerdict(@Nullable String refusal) {
        this.refusal = refusal;
    }

    public static LoginVerdict admitted() {
        return ADMITTED;
    }

    public static LoginVerdict refused(String message) {
        return new LoginVerdict(message);
    }

    public boolean isAdmitted() {
        return refusal == null;
    }

    public String refusal() {
        String message = refusal;
        if (message == null) throw new IllegalStateException("an admitted login has no refusal");
        return message;
    }
}
