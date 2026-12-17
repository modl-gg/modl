package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignCommandsTest {
    private static final String SIGN = "net.minecraft.world.level.block.entity.SignBlockEntity";
    private static final String RENAMED_SIGN = "net.minecraft.world.level.block.entity.ckb";
    private static final String COMMANDS = "net.minecraft.commands.Commands";
    private static final String PACKETS = "net.minecraft.server.network.ServerGamePacketListenerImpl";
    private static final String CHUNK = "net.minecraft.server.level.ServerLevel";
    private static final StackTraceElement[] TICK = {
            frame(CHUNK, "tick", 10), frame("net.minecraft.server.MinecraftServer", "tickServer", 20),
            frame("net.minecraft.server.MinecraftServer", "runServer", 30)};
    private static final CommandOrigin PLAYER = CommandOrigin.player(UUID.randomUUID());

    @Test
    void aDispatchThePaperSignEventPrecedesIsASignCommand() {
        EventMarks signEvents = new EventMarks();
        signEvents.mark(Thread.currentThread(), eventStack(frame(RENAMED_SIGN, "a", 40), frame(PACKETS, "handleUseItemOn", 50)));

        assertTrue(SignCommands.marking(signEvents).refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(RENAMED_SIGN, "a", 41),
                frame(PACKETS, "handleUseItemOn", 50)), PLAYER));
    }

    @Test
    void anotherDispatchOnTheSameThreadIsNotEnclosedByTheSignEvent() {
        EventMarks signEvents = new EventMarks();
        signEvents.mark(Thread.currentThread(), eventStack(frame(RENAMED_SIGN, "a", 40), frame(PACKETS, "handleUseItemOn", 50)));

        assertFalse(SignCommands.marking(signEvents).refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(PACKETS, "handleChatCommand", 60)), PLAYER));
        assertFalse(SignCommands.marking(signEvents).refuses(dispatch(new Thread(() -> { }),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(RENAMED_SIGN, "a", 41),
                frame(PACKETS, "handleUseItemOn", 50)), PLAYER));
    }

    @Test
    void aDispatchCalledFromADifferentLineOfTheSameCallerChainIsNotEnclosed() {
        EventMarks signEvents = new EventMarks();
        signEvents.mark(Thread.currentThread(), eventStack(frame(RENAMED_SIGN, "a", 40), frame(PACKETS, "handleUseItemOn", 50)));

        assertFalse(SignCommands.marking(signEvents).refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(RENAMED_SIGN, "a", 41),
                frame(PACKETS, "handleUseItemOn", 51)), PLAYER));
    }

    @Test
    void aRenamedSignIsASignCommandOnlyThroughTheEvent() {
        assertFalse(SignCommands.byFrames().refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(RENAMED_SIGN, "a", 41), frame(PACKETS, "handleUseItemOn", 50)), PLAYER));
    }

    @Test
    void aSignOnTheStackIsASignCommandWithoutAnEvent() {
        assertTrue(SignCommands.byFrames().refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1), frame(SIGN, "executeClickCommandsIfPresent", 41)), PLAYER));
    }

    @Test
    void withoutSignDetectionOnlyTypedPlayerCommandsAreAccepted() {
        EventMarks typedCommands = new EventMarks();
        typedCommands.mark(Thread.currentThread(), eventStack(frame(PACKETS, "handleCommand", 70)));
        SignCommands typedOnly = SignCommands.typedOnly(typedCommands);

        assertFalse(typedOnly.refuses(dispatch(Thread.currentThread(),
                frame("org.bukkit.craftbukkit.CraftServer", "dispatchCommand", 1), frame(PACKETS, "handleCommand", 71)), PLAYER));
        assertTrue(typedOnly.refuses(dispatch(Thread.currentThread(),
                frame("org.bukkit.craftbukkit.CraftServer", "dispatchCommand", 1), frame("net.minecraft.server.TileEntitySignX", "b", 9)),
                PLAYER));
        assertTrue(typedOnly.refuses(dispatch(Thread.currentThread(),
                frame("org.bukkit.craftbukkit.CraftServer", "dispatchCommand", 1)), CommandOrigin.executedAs(PLAYER, null)));
        assertFalse(typedOnly.refuses(dispatch(Thread.currentThread(),
                frame("org.bukkit.craftbukkit.CraftServer", "dispatchCommand", 1)), CommandOrigin.remoteConsole()));
    }

    @Test
    void anEventOutsideAnyCallerLeavesNoMark() {
        EventMarks events = new EventMarks();
        events.mark(Thread.currentThread(), new StackTraceElement[] {frame("org.bukkit.plugin.SimplePluginManager", "callEvent", 1)});

        assertFalse(SignCommands.marking(events).refuses(dispatch(Thread.currentThread(),
                frame(COMMANDS, "performPrefixedCommand", 1)), PLAYER));
    }

    private static StackTraceElement[] eventStack(StackTraceElement... callers) {
        StackTraceElement[] above = {
                frame("java.lang.Thread", "getStackTrace", 1), frame("gg.modl.minecraft.spigot.command.EventMarks", "lambda$register$0", 2),
                frame("org.bukkit.plugin.RegisteredListener", "callEvent", 3),
                frame("io.papermc.paper.plugin.manager.PaperEventManager", "callEvent", 4),
                frame("org.bukkit.plugin.SimplePluginManager", "callEvent", 5), frame("org.bukkit.event.Event", "callEvent", 6)};
        return concat(concat(above, callers), TICK);
    }

    private static DispatchFrames.Dispatch dispatch(Thread thread, StackTraceElement... frames) {
        StackTraceElement[] stack = concat(frames, TICK);
        return new DispatchFrames(() -> thread, () -> stack).current();
    }

    private static StackTraceElement[] concat(StackTraceElement[] first, StackTraceElement[] second) {
        StackTraceElement[] joined = new StackTraceElement[first.length + second.length];
        System.arraycopy(first, 0, joined, 0, first.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    private static StackTraceElement frame(String className, String method, int line) {
        return new StackTraceElement(className, method, null, line);
    }
}
