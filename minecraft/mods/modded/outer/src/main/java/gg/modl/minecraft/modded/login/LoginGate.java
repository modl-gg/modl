package gg.modl.minecraft.modded.login;

import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.text.ChatText;

import java.util.UUID;
import java.util.function.Supplier;

public interface LoginGate<K> {
    LoginStep step(K connection, Supplier<LoginAttempt> attempt);

    void skip(K connection, UUID player);

    static <K> LoginGate<K> admitting() {
        return new LoginGate<K>() {
            @Override
            public LoginStep step(K connection, Supplier<LoginAttempt> attempt) {
                return LoginStep.proceeding();
            }

            @Override
            public void skip(K connection, UUID player) {
            }
        };
    }

    static <K> LoginGate<K> refusing(ChatText refusal) {
        return new LoginGate<K>() {
            @Override
            public LoginStep step(K connection, Supplier<LoginAttempt> attempt) {
                return LoginStep.refused(refusal);
            }

            @Override
            public void skip(K connection, UUID player) {
            }
        };
    }
}
