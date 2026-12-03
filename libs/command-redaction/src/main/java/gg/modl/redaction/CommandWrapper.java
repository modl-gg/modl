package gg.modl.redaction;

import org.jspecify.annotations.Nullable;

enum CommandWrapper {
    RUN_AS_PLAYER {
        @Override
        boolean wrappedCommandStartsAt(int position, String previousWord) {
            return position == 2;
        }
    },
    EXECUTE_RUN {
        @Override
        boolean wrappedCommandStartsAt(int position, String previousWord) {
            return position > 1 && "run".equalsIgnoreCase(previousWord);
        }
    };

    abstract boolean wrappedCommandStartsAt(int position, String previousWord);

    static @Nullable CommandWrapper named(String commandName) {
        if ("execute".equals(commandName)) return EXECUTE_RUN;
        return "sudo".equals(commandName) || "esudo".equals(commandName) ? RUN_AS_PLAYER : null;
    }
}
