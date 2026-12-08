package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.login.LoginCheck;

import java.util.function.Consumer;
import java.util.function.Function;

public interface CoreBootstrap {
    void prepare(CoreAvailability availability);

    LoginCheck connect(BackendSession session);

    void stop();

    static CoreBootstrap of(Consumer<CoreAvailability> prepare, Function<BackendSession, LoginCheck> connect,
                            Runnable stop) {
        return new CoreBootstrap() {
            @Override
            public void prepare(CoreAvailability availability) {
                prepare.accept(availability);
            }

            @Override
            public LoginCheck connect(BackendSession session) {
                return connect.apply(session);
            }

            @Override
            public void stop() {
                stop.run();
            }
        };
    }
}
