package gg.modl.minecraft.core.command;

import org.jspecify.annotations.Nullable;

public final class CommandOriginPolicy {
    public static final String COMMAND_BLOCKS_OFF = "command_sources.command_blocks_off";
    public static final String EXECUTE_AS_OFF = "command_sources.execute_as_off";
    public static final String EXECUTE_AS_NOT_PLAYER = "command_sources.execute_as_not_player";
    public static final String UNRECOGNIZED = "command_sources.unrecognized";
    public static final String OWN_ACCOUNT_ONLY = "command_sources.own_account_only";

    private volatile CommandSourceSettings settings;

    public CommandOriginPolicy(CommandSourceSettings settings) {
        this.settings = settings;
    }

    public void apply(CommandSourceSettings settings) {
        this.settings = settings;
    }

    public CommandSourceSettings settings() {
        return settings;
    }

    public @Nullable String refusal(CommandOrigin origin) {
        return refusal(settings, origin);
    }

    private static @Nullable String refusal(CommandSourceSettings settings, CommandOrigin origin) {
        switch (origin.kind()) {
            case PLAYER:
            case SERVER_CONSOLE:
            case REMOTE_CONSOLE:
            case NETWORK_CONSOLE:
            case INDIRECT_CONSOLE:
            case FUNCTION:
                return null;
            case COMMAND_BLOCK:
                return settings.isCommandBlocks() ? null : COMMAND_BLOCKS_OFF;
            case EXECUTE_AS:
                return executeAsRefusal(settings, origin);
            case UNRECOGNIZED:
                return UNRECOGNIZED;
        }
        throw new IllegalArgumentException("Unknown command origin " + origin.kind());
    }

    private static @Nullable String executeAsRefusal(CommandSourceSettings settings, CommandOrigin origin) {
        String issuerRefusal = refusal(settings, origin.issuer());
        if (issuerRefusal != null) return issuerRefusal;
        if (!settings.isExecuteAs()) return EXECUTE_AS_OFF;
        return origin.actingPlayer() == null ? EXECUTE_AS_NOT_PLAYER : null;
    }
}
