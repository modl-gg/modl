package gg.modl.minecraft.core.command;

import org.jspecify.annotations.Nullable;
import revxrsal.commands.command.CommandActor;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class CommandOrigin {
    public enum Kind {
        PLAYER,
        SERVER_CONSOLE,
        REMOTE_CONSOLE,
        NETWORK_CONSOLE,
        INDIRECT_CONSOLE,
        FUNCTION,
        COMMAND_BLOCK,
        EXECUTE_AS,
        UNRECOGNIZED;

        private final UUID actorId = UUID.nameUUIDFromBytes(("modl:command-origin:" + name()).getBytes(StandardCharsets.UTF_8));
    }

    private static final CommandOrigin SERVER_CONSOLE = new CommandOrigin(Kind.SERVER_CONSOLE, null, null);
    private static final CommandOrigin REMOTE_CONSOLE = new CommandOrigin(Kind.REMOTE_CONSOLE, null, null);
    private static final CommandOrigin NETWORK_CONSOLE = new CommandOrigin(Kind.NETWORK_CONSOLE, null, null);
    private static final CommandOrigin INDIRECT_CONSOLE = new CommandOrigin(Kind.INDIRECT_CONSOLE, null, null);
    private static final CommandOrigin FUNCTION = new CommandOrigin(Kind.FUNCTION, null, null);
    private static final CommandOrigin COMMAND_BLOCK = new CommandOrigin(Kind.COMMAND_BLOCK, null, null);
    private static final CommandOrigin UNRECOGNIZED = new CommandOrigin(Kind.UNRECOGNIZED, null, null);

    private final Kind kind;
    private final @Nullable UUID player;
    private final @Nullable CommandOrigin issuer;

    private CommandOrigin(Kind kind, @Nullable UUID player, @Nullable CommandOrigin issuer) {
        this.kind = kind;
        this.player = player;
        this.issuer = issuer;
    }

    public static CommandOrigin player(UUID uuid) {
        return new CommandOrigin(Kind.PLAYER, Objects.requireNonNull(uuid, "uuid"), null);
    }

    public static CommandOrigin serverConsole() {
        return SERVER_CONSOLE;
    }

    public static CommandOrigin remoteConsole() {
        return REMOTE_CONSOLE;
    }

    public static CommandOrigin networkConsole() {
        return NETWORK_CONSOLE;
    }

    public static CommandOrigin indirectConsole() {
        return INDIRECT_CONSOLE;
    }

    public static CommandOrigin function() {
        return FUNCTION;
    }

    public static CommandOrigin commandBlock() {
        return COMMAND_BLOCK;
    }

    public static CommandOrigin unrecognized() {
        return UNRECOGNIZED;
    }

    public static CommandOrigin executedAs(CommandOrigin issuer, @Nullable UUID targetPlayer) {
        CommandOrigin original = issuer.issuer();
        if (original.kind == Kind.PLAYER && original.player != null && original.player.equals(targetPlayer)) return original;
        return new CommandOrigin(Kind.EXECUTE_AS, targetPlayer, original);
    }

    public static CommandOrigin of(CommandActor actor) {
        if (actor instanceof CommandOriginActor) return ((CommandOriginActor) actor).origin();
        return UNRECOGNIZED;
    }

    public Kind kind() {
        return kind;
    }

    public CommandOrigin issuer() {
        return issuer == null ? this : issuer;
    }

    public boolean actsAsConsole() {
        return kind == Kind.SERVER_CONSOLE || kind == Kind.REMOTE_CONSOLE || kind == Kind.NETWORK_CONSOLE
                || kind == Kind.INDIRECT_CONSOLE || kind == Kind.FUNCTION || kind == Kind.COMMAND_BLOCK;
    }

    public boolean isLocalConsole() {
        return kind == Kind.SERVER_CONSOLE;
    }

    public boolean isThisServersConsole() {
        return kind == Kind.SERVER_CONSOLE || kind == Kind.REMOTE_CONSOLE || kind == Kind.INDIRECT_CONSOLE;
    }

    public boolean isDirect() {
        return kind == Kind.PLAYER || kind == Kind.SERVER_CONSOLE || kind == Kind.REMOTE_CONSOLE;
    }

    public @Nullable UUID actingPlayer() {
        return player;
    }

    public UUID actorId() {
        UUID acting = player;
        return acting != null ? acting : kind.actorId;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof CommandOrigin)) return false;
        CommandOrigin that = (CommandOrigin) other;
        return kind == that.kind && Objects.equals(player, that.player) && Objects.equals(issuer, that.issuer);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, player, issuer);
    }

    @Override
    public String toString() {
        if (kind == Kind.PLAYER) return "player " + player;
        if (kind == Kind.EXECUTE_AS) return issuer() + " as " + (player == null ? "an entity" : "player " + player);
        return kind.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
