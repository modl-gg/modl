package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import org.bukkit.Material;
import org.bukkit.block.Block;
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

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpigotCommandOriginsTest {
    private static final String EXECUTOR = "getBukkitEntity";
    private static final String PAPER_SIGN = "net.minecraft.world.level.block.entity.SignBlockEntity";
    private static final String PAPER_SIGN_SOURCE = "net.minecraft.world.level.block.entity.SignBlockEntity$1";
    private static final String SPIGOT_SIGN = "net.minecraft.world.level.block.entity.TileEntitySign";
    private static final String LEGACY_SIGN = "net.minecraft.server.v1_8_R3.TileEntitySign";
    private static final String PAPER_FUNCTIONS = "net.minecraft.server.ServerFunctionManager";
    private static final String SPIGOT_FUNCTIONS = "net.minecraft.server.CustomFunctionData";
    private static final String COMMANDS = "net.minecraft.commands.Commands";
    private static final String SPIGOT_COMMANDS = "net.minecraft.commands.CommandDispatcher";
    private static final String LEGACY_COMMANDS = "net.minecraft.server.v1_8_R3.CommandBlockListenerAbstract";
    private static final String CRAFT_SERVER = "org.bukkit.craftbukkit.CraftServer";
    private static final String LEGACY_CRAFT_SERVER = "org.bukkit.craftbukkit.v1_8_R3.CraftServer";
    private static final String DEDICATED_SERVER = "net.minecraft.server.dedicated.DedicatedServer";
    private static final String LEGACY_DEDICATED_SERVER = "net.minecraft.server.v1_8_R3.DedicatedServer";
    private static final String FOLIA_GLOBAL_TICK = "io.papermc.paper.threadedregions.RegionizedServer";
    private static final String CRAFT_SCHEDULER = "org.bukkit.craftbukkit.scheduler.CraftScheduler";
    private static final String PACKET_HANDLER = "net.minecraft.server.network.ServerGamePacketListenerImpl";

    private final TestOnlinePlayers online = new TestOnlinePlayers();
    private final SpigotCommandOrigins origins = classifier(CommandBlockExecutors.withoutExecuteAs());
    private final SpigotCommandOrigins typedAtTheConsole = classifier(CommandBlockExecutors.withoutExecuteAs(),
            stack(frame(COMMANDS, "performPrefixedCommand"), frame(DEDICATED_SERVER, "handleConsoleInputs"),
                    frame(DEDICATED_SERVER, "tickServer")));
    private final SpigotCommandOrigins paper = classifier(
            CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, EXECUTOR));

    @Test
    void eachDirectSenderHasItsOrigin() {
        UUID id = UUID.randomUUID();

        assertEquals(CommandOrigin.player(id), origins.of(player(id)));
        assertEquals(CommandOrigin.serverConsole(), typedAtTheConsole.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.remoteConsole(), origins.of(mock(RemoteConsoleCommandSender.class)));
        assertEquals(CommandOrigin.commandBlock(), origins.of(commandBlock(mock(BlockCommandSender.class))));
        assertEquals(CommandOrigin.commandBlock(), origins.of(mock(CommandMinecart.class)));
        assertEquals(CommandOrigin.unrecognized(), origins.of(mock(CommandSender.class)));
        assertEquals(CommandOrigin.unrecognized(), origins.of(mock(Zombie.class)));
    }

    @Test
    void aPlayerThatIsNotTheConnectedPlayerIsUnrecognized() {
        UUID id = UUID.randomUUID();
        player(id);

        assertEquals(CommandOrigin.unrecognized(), origins.of(TestOnlinePlayers.notConnected(UUID.randomUUID())));
        assertEquals(CommandOrigin.unrecognized(), origins.of(TestOnlinePlayers.notConnected(id)));
    }

    @Test
    void executeAsAFakePlayerRunsAsNoPlayer() {
        UUID id = UUID.randomUUID();
        player(id);

        assertEquals(CommandOrigin.executedAs(CommandOrigin.remoteConsole(), null),
                origins.of(proxied(mock(RemoteConsoleCommandSender.class), TestOnlinePlayers.notConnected(id))));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null),
                paper.of(craftBlockSender(TestOnlinePlayers.notConnected(id))));
    }

    @Test
    void legacyExecuteAsAPlayerRunsAsThatPlayerForItsIssuer() {
        UUID target = UUID.randomUUID();

        CommandOrigin origin = typedAtTheConsole.of(proxied(mock(ConsoleCommandSender.class), player(target)));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.serverConsole(), target), origin);
        assertEquals(CommandOrigin.serverConsole(), origin.issuer());
        assertEquals(target, origin.actingPlayer());
    }

    @Test
    void legacyExecuteAsAnEntityHasNoPlayer() {
        CommandOrigin origin = origins.of(proxied(commandBlock(mock(BlockCommandSender.class)), mock(Zombie.class)));

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null), origin);
    }

    @Test
    void legacyExecuteAsTheIssuerItselfIsTheIssuer() {
        UUID id = UUID.randomUUID();
        Player player = player(id);

        assertEquals(CommandOrigin.player(id), origins.of(proxied(player, player)));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.player(id), null),
                origins.of(proxied(player, TestOnlinePlayers.notConnected(id))));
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

        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), target),
                paper.of(craftBlockSender(player(target))));
        assertEquals(CommandOrigin.executedAs(CommandOrigin.commandBlock(), null),
                paper.of(craftBlockSender(mock(Zombie.class))));
        assertEquals(CommandOrigin.commandBlock(), paper.of(craftBlockSender(null)));
        assertEquals(CommandOrigin.unrecognized(), paper.of(commandBlock(mock(BlockCommandSender.class))));
    }

    @Test
    void anExecutorThatCannotBeReadIsUnrecognized() {
        FakeCraftBlockSender withoutStack = commandBlock(mock(FakeCraftBlockSender.class));
        FakeCraftBlockSender failing = commandBlock(mock(FakeCraftBlockSender.class));
        when(failing.getSourceStack()).thenThrow(new IllegalStateException("closed"));

        assertEquals(CommandOrigin.unrecognized(), paper.of(withoutStack));
        assertEquals(CommandOrigin.unrecognized(), paper.of(failing));
    }

    @Test
    void aPaperBuildWithoutTheExecutorApiRefusesCommandBlocks() {
        CommandBlockExecutors executors = CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, "getExecutor");
        SpigotCommandOrigins missingApi = classifier(executors);

        assertTrue(executors.targetsUnreadable());
        assertEquals(CommandOrigin.unrecognized(), missingApi.of(craftBlockSender(null)));
        assertEquals(CommandOrigin.remoteConsole(), missingApi.of(mock(RemoteConsoleCommandSender.class)));
    }

    @Test
    void aServerWithoutExecuteAsInCommandBlocksSeesAPlainCommandBlock() {
        assertFalse(CommandBlockExecutors.withoutExecuteAs().targetsUnreadable());
        assertEquals(CommandOrigin.commandBlock(), origins.of(craftBlockSender(player(UUID.randomUUID()))));
    }

    @Test
    void aSenderTypeWithoutACommandSourceRefusesCommandBlocks() {
        SpigotCommandOrigins unreadable = classifier(
                CommandBlockExecutors.of(BlockCommandSender.class, FakeSourceStack.class, EXECUTOR));

        assertEquals(CommandOrigin.unrecognized(), unreadable.of(craftBlockSender(player(UUID.randomUUID()))));
    }

    @Test
    void aPaperSignRunningExecuteAsAStaffMemberIsUnrecognized() {
        SpigotCommandOrigins signClick = classifier(
                CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, EXECUTOR),
                frames(COMMANDS, PAPER_SIGN_SOURCE, COMMANDS, PAPER_SIGN));

        assertEquals(CommandOrigin.unrecognized(), signClick.of(player(UUID.randomUUID())));
    }

    @Test
    void aSignWithoutAPlayerIsUnrecognizedEvenThoughItReachesModlAsABlock() {
        SpigotCommandOrigins signClick = classifier(
                CommandBlockExecutors.of(FakeCraftBlockSender.class, FakeSourceStack.class, EXECUTOR), frames(COMMANDS, PAPER_SIGN));
        FakeCraftBlockSender sign = craftBlockSender(null);

        assertEquals(CommandOrigin.unrecognized(), signClick.of(sign));
    }

    @Test
    void signsOnSpigotMappedAndLegacyServersAreUnrecognized() {
        Player clicker = player(UUID.randomUUID());
        SpigotCommandOrigins spigot = classifier(CommandBlockExecutors.withoutExecuteAs(), frames(SPIGOT_COMMANDS, SPIGOT_SIGN));
        SpigotCommandOrigins legacy = classifier(CommandBlockExecutors.withoutExecuteAs(), frames(LEGACY_COMMANDS, LEGACY_SIGN));

        assertEquals(CommandOrigin.unrecognized(), spigot.of(clicker));
        assertEquals(CommandOrigin.unrecognized(), legacy.of(clicker));
        assertEquals(CommandOrigin.unrecognized(), legacy.of(proxied(clicker, player(UUID.randomUUID()))));
    }

    @Test
    void aBlockThatIsNotACommandBlockIsUnrecognized() {
        BlockCommandSender signBlock = block(mock(BlockCommandSender.class), Material.SIGN_POST);
        FakeCraftBlockSender paperSignBlock = block(mock(FakeCraftBlockSender.class), Material.WALL_SIGN);
        when(paperSignBlock.getSourceStack()).thenReturn(() -> null);

        assertEquals(CommandOrigin.unrecognized(), origins.of(signBlock));
        assertEquals(CommandOrigin.unrecognized(), paper.of(paperSignBlock));
    }

    @Test
    void everyCommandBlockMaterialOfTheServerCounts() {
        assertEquals(CommandOrigin.commandBlock(), origins.of(block(mock(BlockCommandSender.class), Material.COMMAND)));
        assertEquals(CommandOrigin.unrecognized(), origins.of(block(mock(BlockCommandSender.class), Material.COMMAND_MINECART)));
    }

    @Test
    void aCommandAPluginRunsWhileASignIsEditedIsNotASignCommand() {
        UUID id = UUID.randomUUID();
        SpigotCommandOrigins signChangeListener = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(COMMANDS, CRAFT_SERVER, "com.example.SignFilter", "org.bukkit.plugin.SimplePluginManager",
                        PAPER_SIGN, PACKET_HANDLER));

        assertEquals(CommandOrigin.indirectConsole(), signChangeListener.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.player(id), signChangeListener.of(player(id)));
    }

    @Test
    void aCommandAPluginRunsInsideASignsCommandStaysASignCommand() {
        SpigotCommandOrigins nested = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(COMMANDS, CRAFT_SERVER, "com.example.Relay", COMMANDS, COMMANDS, PAPER_SIGN, PACKET_HANDLER));

        assertEquals(CommandOrigin.unrecognized(), nested.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void onlyMinecraftClassesMarkASignOrAFunction() {
        UUID id = UUID.randomUUID();
        SpigotCommandOrigins pluginFrames = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames("com.example.SignBlockEntity", "com.example.ServerFunctionManager", "net.minecraft.world.level.block.SignBlock"));

        assertEquals(CommandOrigin.player(id), pluginFrames.of(player(id)));
        assertEquals(CommandOrigin.indirectConsole(), pluginFrames.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void theConsoleRunningAFunctionIsAFunctionNotTheLocalConsole() {
        SpigotCommandOrigins paperFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(COMMANDS, PAPER_FUNCTIONS, "net.minecraft.world.level.timers.FunctionCallback"));
        SpigotCommandOrigins spigotFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(SPIGOT_FUNCTIONS));

        assertEquals(CommandOrigin.function(), paperFunction.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.function(), spigotFunction.of(mock(ConsoleCommandSender.class)));
        assertFalse(paperFunction.of(mock(ConsoleCommandSender.class)).isLocalConsole());
    }

    @Test
    void aFunctionRunForAPlayerKeepsThatPlayerAndASignInsideAFunctionStaysASign() {
        UUID id = UUID.randomUUID();
        SpigotCommandOrigins advancementReward = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(PAPER_FUNCTIONS));
        SpigotCommandOrigins signAndFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                frames(PAPER_FUNCTIONS, COMMANDS, PAPER_SIGN));

        assertEquals(CommandOrigin.player(id), advancementReward.of(player(id)));
        assertEquals(CommandOrigin.remoteConsole(), advancementReward.of(mock(RemoteConsoleCommandSender.class)));
        assertEquals(CommandOrigin.unrecognized(), signAndFunction.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void theConsoleIsTheLocalConsoleOnlyWhenItsInputIsOnTheStack() {
        assertEquals(CommandOrigin.indirectConsole(), origins.of(mock(ConsoleCommandSender.class)));
        assertTrue(typedAtTheConsole.of(mock(ConsoleCommandSender.class)).isLocalConsole());
    }

    @Test
    void consoleInputIsRecognizedOnPaperFoliaSpigotAndLegacyServers() {
        SpigotCommandOrigins folia = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performPrefixedCommand"), frame(DEDICATED_SERVER, "handleConsoleInputs"),
                        frame(FOLIA_GLOBAL_TICK, "globalTick")));
        SpigotCommandOrigins spigot = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(CRAFT_SERVER, "dispatchCommand"), frame(CRAFT_SERVER, "dispatchServerCommand"),
                        frame(DEDICATED_SERVER, "bf")));
        SpigotCommandOrigins legacy = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(LEGACY_CRAFT_SERVER, "dispatchCommand"), frame(LEGACY_CRAFT_SERVER, "dispatchServerCommand"),
                        frame(LEGACY_DEDICATED_SERVER, "aO")));

        for (SpigotCommandOrigins server : Arrays.asList(folia, spigot, legacy)) {
            assertEquals(CommandOrigin.serverConsole(), server.of(mock(ConsoleCommandSender.class)));
        }
    }

    @Test
    void anotherPluginsConsoleCommandActsAsTheConsoleButNotTheLocalConsole() {
        SpigotCommandOrigins scheduledTask = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(CRAFT_SERVER, "dispatchCommand"), frame("com.example.anticheat.Punisher", "ban"),
                        frame(CRAFT_SCHEDULER, "mainThreadHeartbeat"), frame(DEDICATED_SERVER, "tickServer")));

        CommandOrigin origin = scheduledTask.of(mock(ConsoleCommandSender.class));

        assertEquals(CommandOrigin.indirectConsole(), origin);
        assertTrue(origin.actsAsConsole());
        assertFalse(origin.isLocalConsole());
    }

    @Test
    void onlyTheConsoleInputMethodsOfTheServerClassesCount() {
        SpigotCommandOrigins otherMethods = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(CRAFT_SERVER, "dispatchCommand"), frame(DEDICATED_SERVER, "handleConsoleInput"),
                        frame(DEDICATED_SERVER + "$1", "handleConsoleInputs"),
                        frame("com.example.DedicatedServer", "handleConsoleInputs"),
                        frame("com.example.CraftServer", "dispatchServerCommand")));

        assertEquals(CommandOrigin.indirectConsole(), otherMethods.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aPluginCommandRunByLegacyRconIsNotTheLocalConsole() {
        SpigotCommandOrigins legacyRcon = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(LEGACY_CRAFT_SERVER, "dispatchCommand"), frame("com.example.Macros", "onCommand"),
                        frame(LEGACY_CRAFT_SERVER, "dispatchCommand"), frame(LEGACY_CRAFT_SERVER, "dispatchServerCommand"),
                        frame(LEGACY_DEDICATED_SERVER + "$5", "evaluate"), frame("org.bukkit.craftbukkit.v1_8_R3.util.Waitable", "run")));
        SpigotCommandOrigins lambdaRcon = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(CRAFT_SERVER, "dispatchCommand"), frame(CRAFT_SERVER, "dispatchServerCommand"),
                        frame(DEDICATED_SERVER, "lambda$runCommand$3")));

        assertEquals(CommandOrigin.indirectConsole(), legacyRcon.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.indirectConsole(), lambdaRcon.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aCommandTheConsoleRunsThroughAnotherPluginStaysTheLocalConsole() {
        SpigotCommandOrigins macro = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(CRAFT_SERVER, "dispatchCommand"), frame("com.example.Macros", "onCommand"),
                        frame(COMMANDS, "performPrefixedCommand"), frame(DEDICATED_SERVER, "handleConsoleInputs")));

        assertEquals(CommandOrigin.serverConsole(), macro.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aFunctionTypedAtTheConsoleIsTheConsolesMacro() {
        SpigotCommandOrigins paperFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performCommand"), frame(PAPER_FUNCTIONS, "execute"),
                        frame(COMMANDS, "performPrefixedCommand"), frame(DEDICATED_SERVER, "handleConsoleInputs")));
        SpigotCommandOrigins olderPaperFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performCommand"), frame(PAPER_FUNCTIONS, "execute"),
                        frame(CRAFT_SERVER, "dispatchCommand"), frame(CRAFT_SERVER, "dispatchServerCommand"),
                        frame(DEDICATED_SERVER, "handleConsoleInputs")));
        SpigotCommandOrigins spigotFunction = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(SPIGOT_COMMANDS, "a"), frame(SPIGOT_FUNCTIONS, "a"), frame(CRAFT_SERVER, "dispatchCommand"),
                        frame(CRAFT_SERVER, "dispatchServerCommand"), frame(DEDICATED_SERVER, "bf")));

        for (SpigotCommandOrigins server : Arrays.asList(paperFunction, olderPaperFunction, spigotFunction)) {
            assertEquals(CommandOrigin.serverConsole(), server.of(mock(ConsoleCommandSender.class)));
        }
    }

    @Test
    void aFunctionStartedAnyOtherWayStaysAFunction() {
        SpigotCommandOrigins scheduled = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performCommand"), frame(PAPER_FUNCTIONS, "tick"), frame(DEDICATED_SERVER, "tickServer")));
        SpigotCommandOrigins byRcon = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performCommand"), frame(PAPER_FUNCTIONS, "execute"), frame(CRAFT_SERVER, "dispatchServerCommand"),
                        frame(DEDICATED_SERVER, "lambda$runCommand$3")));

        assertEquals(CommandOrigin.function(), scheduled.of(mock(ConsoleCommandSender.class)));
        assertEquals(CommandOrigin.function(), byRcon.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aSignClickedWhileTheConsoleRunsACommandStaysASign() {
        SpigotCommandOrigins sign = classifier(CommandBlockExecutors.withoutExecuteAs(),
                stack(frame(COMMANDS, "performCommand"), frame(PAPER_SIGN, "executeClickCommands"),
                        frame(DEDICATED_SERVER, "handleConsoleInputs")));

        assertEquals(CommandOrigin.unrecognized(), sign.of(mock(ConsoleCommandSender.class)));
    }

    @Test
    void aCommandMinecartRunsAsACommandBlockBecauseNoServerRevealsItsExecutor() {
        assertEquals(CommandOrigin.commandBlock(), paper.of(mock(CommandMinecart.class)));
    }

    private Player player(UUID id) {
        return online.join(id);
    }

    private static FakeCraftBlockSender craftBlockSender(@Nullable Entity executor) {
        FakeCraftBlockSender sender = commandBlock(mock(FakeCraftBlockSender.class));
        when(sender.getSourceStack()).thenReturn(() -> executor);
        return sender;
    }

    private static <T extends BlockCommandSender> T commandBlock(T sender) {
        return block(sender, Material.COMMAND);
    }

    private static <T extends BlockCommandSender> T block(T sender, Material material) {
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(material);
        when(sender.getBlock()).thenReturn(block);
        return sender;
    }

    private static DispatchFrames frames(String... classNames) {
        StackTraceElement[] stack = new StackTraceElement[classNames.length];
        for (int index = 0; index < classNames.length; index++) {
            stack[index] = frame(classNames[index], "run");
        }
        return stack(stack);
    }

    private static DispatchFrames stack(StackTraceElement... frames) {
        return new DispatchFrames(Thread::currentThread, () -> frames);
    }

    private SpigotCommandOrigins classifier(CommandBlockExecutors executors) {
        return new SpigotCommandOrigins(executors, SignCommands.byFrames(), online);
    }

    private SpigotCommandOrigins classifier(CommandBlockExecutors executors, DispatchFrames frames) {
        return new SpigotCommandOrigins(executors, SignCommands.byFrames(), frames, online);
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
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
