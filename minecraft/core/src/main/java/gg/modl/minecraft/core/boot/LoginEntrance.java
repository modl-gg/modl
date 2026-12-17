package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginCheck;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.text.ChatText;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class LoginEntrance {
    public static final String LOCALE_UNAVAILABLE_REFUSAL = "modl is not ready yet. Please try again in a moment.";

    private volatile Door door = new Door(false, ChatText.literal(LOCALE_UNAVAILABLE_REFUSAL), null);

    LoginEntrance() {
    }

    public CompletableFuture<LoginVerdict> admit(LoginAttempt attempt) {
        Door current = door;
        LoginCheck check = current.check;
        if (!current.open || check == null) {
            if (check != null) check.forget(attempt.getUuid());
            return CompletableFuture.completedFuture(LoginVerdict.refused(current.refusal));
        }
        return check.check(attempt);
    }

    public void skip(UUID uuid) {
        LoginCheck check = door.check;
        if (check != null) check.forget(uuid);
    }

    public ChatText refusalTextAfterFailure() {
        Door current = door;
        LoginCheck check = current.check;
        return check == null ? current.refusal : check.unverifiable();
    }

    public String refusalAfterFailure() {
        return refusalTextAfterFailure().legacyText();
    }

    synchronized void close(ChatText refusal) {
        door = new Door(false, refusal, door.check);
    }

    synchronized void open() {
        door = new Door(true, door.refusal, door.check);
    }

    synchronized void attach(LoginCheck check) {
        door = new Door(door.open, door.refusal, check);
    }

    synchronized void detach() {
        door = new Door(false, door.refusal, null);
    }

    @Value
    private static class Door {
        boolean open;
        ChatText refusal;
        @Nullable LoginCheck check;
    }
}
