package gg.modl.minecraft.modded.login;

import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

public final class LoginStep {
    private static final LoginStep WAIT = new LoginStep(false, null);
    private static final LoginStep PROCEED = new LoginStep(true, null);

    private final boolean proceeds;
    private final @Nullable ChatText refusal;

    private LoginStep(boolean proceeds, @Nullable ChatText refusal) {
        this.proceeds = proceeds;
        this.refusal = refusal;
    }

    static LoginStep waiting() {
        return WAIT;
    }

    static LoginStep proceeding() {
        return PROCEED;
    }

    static LoginStep refused(ChatText refusal) {
        return new LoginStep(false, refusal);
    }

    public boolean proceeds() {
        return proceeds;
    }

    public @Nullable ChatText refusal() {
        return refusal;
    }
}
