package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.minecart.CommandMinecart;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpigotCommandOriginsTest {
    private static final String EXECUTOR = "getBukkitEntity";

    private final SpigotCommandOrigins origins = new SpigotCommandOrigins(CommandBlockExecutors.withoutExecuteAs());

    @Test
    void eachDirectSenderHasItsOrigin() {
        UUID id = UUID.randomUUID();

        assertEquals(CommandOrigin.player(id), origins.of(player(id)));
        assertEquals(CommandOrigin.serverConsole(), origins.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.remoteConsole(), origins.of(mock(RemoteConsoleCommandSender.class)));
        assertEquals(CommandOrigin.commandBlock(), origins.of(mock(BlockCommandSender.class)));
        assertEquals(CommandOrigin.commandBlock(), origins.of(mock(CommandMinecart.class)));
        assertEquals(CommandOrigin.unrecognized(), origins.of(mock(CommandSender.class)));
        assertEquals(CommandOrigin.unrecognized(), origins.of(mock(Zombie.class)));
    }

    @Test
    void legacyExecuteAsAPlayerRunsAsThatPlayerForItsIssuer() {
        UUID target = UUID.randomUUID();

        CommandOrigin origin = origins.of(proxied(mock(ConsoleCommandSender.class), player(target)));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target), origin);
        assertEquals(CommandOrigin.serverConsole(), origin.issuer());
        assertEquals(target, origin.actingPlayer());
    }

    @Test
    void legacyExecuteAsAnEntityHasNoPlayer() {
        CommandOrigin origin = origins.of(proxied(mock(BlockCommandSender.class), mock(Zombie.class)));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), origin);
    }

    @Test
    void legacyExecuteAsTheIssuerItselfIsTheIssuer() {
        UUID id = UUID.randomUUID();
        Player player = player(id);

        assertEquals(CommandOrigin.player(id), origins.of(proxied(player, player)));
        assertEquals(CommandOrigin.player(id), origins.of(proxied(player, player(id))));
    }

    @Test
    void nestedLegacyExecuteAsKeepsTheFirstIssuer() {
        UUID target = UUID.randomUUID();
        ProxiedCommandSender inner = proxied(mock(RemoteConsoleCommandSender.class), mock(Zombie.class));

        CommandOrigin origin = origins.of(proxied(inner, player(target)));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), target), origin);
    }

    @Test
    void aPaperCommandBlockRunningExecuteAsRunsAsItsExecutor() {
        UUID target = UUID.randomUUID();
        SpigotCommandOrigins paper = new SpigotCommandOrigins(
                CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, EXECUTOR));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), target),
                paper.of(craftBlockSender(player(target))));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null),
                paper.of(craftBlockSender(mock(Zombie.class))));
        assertEquals(CommandOrigin.commandBlock(), paper.of(craftBlockSender(null)));
        assertEquals(CommandOrigin.unrecognized(), paper.of(mock(BlockCommandSender.class)));
    }

    @Test
    void anExecutorThatCannotBeReadIsUnrecognized() {
        SpigotCommandOrigins paper = new SpigotCommandOrigins(
                CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, EXECUTOR));
        FakeCraftBlockSender withoutStack = mock(FakeCraftBlockSender.class);
        FakeCraftBlockSender failing = mock(FakeCraftBlockSender.class);
        when(failing.getSourceStack()).thenThrow(new IllegalStateException("closed"));

        assertEquals(CommandOrigin.unrecognized(), paper.of(withoutStack));
        assertEquals(CommandOrigin.unrecognized(), paper.of(failing));
    }

    @Test
    void aPaperBuildWithoutTheExecutorApiRefusesCommandBlocks() {
        SpigotCommandOrigins missingApi = new SpigotCommandOrigins(
                CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, "getExecutor"));

        assertEquals(CommandOrigin.unrecognized(), missingApi.of(craftBlockSender(null)));
        assertEquals(CommandOrigin.serverConsole(), missingApi.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aServerWithoutExecuteAsInCommandBlocksSeesAPlainCommandBlock() {
        assertEquals(CommandOrigin.commandBlock(), origins.of(craftBlockSender(player(UUID.randomUUID()))));
    }

    @Test
    void aSenderTypeWithoutACommandSourceRefusesCommandBlocks() {
        SpigotCommandOrigins unreadable = new SpigotCommandOrigins(
                CommandBlockExecutors.of(BlockCommandSender.class, FakeSourceStack.class, EXECUTOR));

        assertEquals(CommandOrigin.unrecognized(), unreadable.of(craftBlockSender(player(UUID.randomUUID()))));
    }

    private static Player player(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }

    private static FakeCraftBlockSender craftBlockSender(@Nullable Entity executor) {
        FakeCraftBlockSender sender = mock(FakeCraftBlockSender.class);
        when(sender.getSourceStack()).thenReturn(() -> executor);
        return sender;
    }

    private static ProxiedCommandSender proxied(CommandSender caller, CommandSender callee) {
        ProxiedCommandSender sender = mock(ProxiedCommandSender.class);
        when(sender.getCaller()).thenReturn(caller);
        when(sender.getCallee()).thenReturn(callee);
        return sender;
    }

    public interface FakeSourceStack {
        Entity getBukkitEntity();
    }

    public abstract static class FakeCraftBlockSender implements BlockCommandSender {
        public abstract FakeSourceStack getSourceStack();
    }
}
