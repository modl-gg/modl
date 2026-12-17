package gg.modl.minecraft.core.command;

import org.jspecify.annotations.Nullable;
import revxrsal.commands.command.CommandActor;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class CommandOrigin {
    public enum Kind {
        PLAYER(Trait.DIRECT),
        SERVER_CONSOLE(Trait.ACTS_AS_CONSOLE, Trait.THIS_SERVERS_CONSOLE, Trait.LOCAL_CONSOLE, Trait.DIRECT),
        REMOTE_CONSOLE(Trait.ACTS_AS_CONSOLE, Trait.THIS_SERVERS_CONSOLE, Trait.DIRECT),
        NETWORK_CONSOLE(Trait.ACTS_AS_CONSOLE),
        INDIRECT_CONSOLE(Trait.ACTS_AS_CONSOLE, Trait.THIS_SERVERS_CONSOLE),
        FUNCTION(Trait.ACTS_AS_CONSOLE),
        COMMAND_BLOCK(Trait.ACTS_AS_CONSOLE),
        EXECUTE_AS,
        UNRECOGNIZED;

        private final UUID actorId = UUID.nameUUIDFromBytes(("modl:command-origin:" + name()).getBytes(StandardCharsets.UTF_8));
        private final EnumSet<Trait> traits;

        Kind(Trait... traits) {
            this.traits = EnumSet.noneOf(Trait.class);
            this.traits.addAll(Arrays.asList(traits));
        }

        private boolean has(Trait trait) {
            return traits.contains(trait);
        }
    }

    private enum Trait {
        ACTS_AS_CONSOLE,
        THIS_SERVERS_CONSOLE,
        LOCAL_CONSOLE,
        DIRECT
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
        return kind.has(Trait.ACTS_AS_CONSOLE);
    }

    public boolean isLocalConsole() {
        return kind.has(Trait.LOCAL_CONSOLE);
    }

    public boolean isThisServersConsole() {
        return kind.has(Trait.THIS_SERVERS_CONSOLE);
    }

    public boolean isDirect() {
        return kind.has(Trait.DIRECT);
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
