package gg.modl.minecraft.fabric.login;

import org.jspecify.annotations.Nullable;

public final class LoginStep {
    private static final LoginStep WAIT = new LoginStep(false, null);
    private static final LoginStep PROCEED = new LoginStep(true, null);

    private final boolean proceeds;
    private final @Nullable String refusal;

    private LoginStep(boolean proceeds, @Nullable String refusal) {
        this.proceeds = proceeds;
        this.refusal = refusal;
    }

    static LoginStep waiting() {
        return WAIT;
    }

    static LoginStep proceeding() {
        return PROCEED;
    }

    static LoginStep refused(String refusal) {
        return new LoginStep(false, refusal);
    }

    public boolean proceeds() {
        return proceeds;
    }

    public @Nullable String refusal() {
        return refusal;
    }
}
