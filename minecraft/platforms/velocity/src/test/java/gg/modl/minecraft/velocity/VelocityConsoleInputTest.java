package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class VelocityConsoleInputTest {
    private static final String CONSOLE = "com.velocitypowered.proxy.console.VelocityConsole";
    private static final String COMMANDS = "com.velocitypowered.proxy.command.VelocityCommandManager";
    private static final String EVENTS = "com.velocitypowered.proxy.event.VelocityEventManager";
    private static final String PROXY_MAIN = "com.velocitypowered.proxy.Velocity";
    private static final StackTraceElement[] FIRING_THE_TYPED_LINE = {
            frame("gg.modl.minecraft.velocity.VelocityConsoleInput", "observe"), frame(EVENTS, "fire"),
            frame(COMMANDS, "callCommandEvent"), frame(COMMANDS, "executeAsync"), frame(CONSOLE, "runCommand"),
            frame(CONSOLE, "processInput"), frame(PROXY_MAIN, "main")};
    private static final StackTraceElement[] RUNNING_THE_TYPED_LINE = {
            frame("java.util.concurrent.CompletableFuture", "join"), frame(CONSOLE, "runCommand"),
            frame(CONSOLE, "processInput"), frame(PROXY_MAIN, "main")};
    private static final StackTraceElement[] HANDED_TO_THE_PLUGIN_EXECUTOR = {
            frame("gg.modl.minecraft.velocity.VelocityConsoleInput", "observe"), frame(EVENTS, "fire"),
            frame("java.util.concurrent.ThreadPoolExecutor$Worker", "run"), frame("java.lang.Thread", "run")};
    private static final StackTraceElement[] IDLE = {
            frame("org.jline.reader.impl.LineReaderImpl", "readLine"), frame(PROXY_MAIN, "main")};

    private final CommandSource console = mock(ConsoleCommandSource.class);

    @Test
    void theLineTypedInTheConsoleIsTheConsoleInputOnce() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.CONSOLE_INPUT, input.dispatch("modl import"));
        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void theTypedLineIsMatchedAsVelocityNormalizesIt() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        VelocityConsoleInput input = thread.input();

        input.observe(console, "  MODL status ");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.CONSOLE_INPUT, input.dispatch("modl status"));
    }

    @Test
    void anotherPluginsCommandWhileTheConsoleCommandRunsIsNotTheConsoleInput() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        VelocityConsoleInput input = thread.input();

        input.observe(console, "glist");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void theTypedLineHandedToThePluginExecutorIsTheConsoleInputOnce() {
        ConsoleThread thread = new ConsoleThread(RUNNING_THE_TYPED_LINE);
        thread.current = false;
        thread.observing = HANDED_TO_THE_PLUGIN_EXECUTOR;
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");

        assertEquals(ConsoleDispatch.CONSOLE_INPUT, input.dispatch("modl import"));
        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void theTypedLineHandedOverWhileTheConsoleStillFiresItIsTheConsoleInput() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        thread.current = false;
        thread.observing = HANDED_TO_THE_PLUGIN_EXECUTOR;
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.CONSOLE_INPUT, input.dispatch("modl import"));
    }

    @Test
    void aConsoleCommandAPluginDispatchesFromAnotherThreadGrantsNothing() {
        ConsoleThread thread = new ConsoleThread(RUNNING_THE_TYPED_LINE);
        thread.current = false;
        thread.observing = new StackTraceElement[] {
                frame("gg.modl.minecraft.velocity.VelocityConsoleInput", "observe"), frame(EVENTS, "fire"),
                frame(COMMANDS, "callCommandEvent"), frame(COMMANDS, "executeAsync"), frame("com.example.Relay", "run")};
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void aCommandFiredOffTheConsoleThreadWhileTheConsoleIsIdleGrantsNothing() {
        ConsoleThread thread = new ConsoleThread(IDLE);
        thread.current = false;
        thread.observing = HANDED_TO_THE_PLUGIN_EXECUTOR;
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void aCommandAPluginDispatchesFromTheConsoleThreadGrantsNothing() {
        ConsoleThread thread = new ConsoleThread(new StackTraceElement[] {
                frame(EVENTS, "fire"), frame(COMMANDS, "callCommandEvent"), frame(COMMANDS, "executeAsync"),
                frame("com.example.Relay", "onCommand"), frame(EVENTS, "fire"), frame(COMMANDS, "callCommandEvent"),
                frame(COMMANDS, "executeAsync"), frame(CONSOLE, "runCommand"), frame(PROXY_MAIN, "main")});
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void onlyTheConsoleSourceIsGranted() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        VelocityConsoleInput input = thread.input();

        input.observe(mock(Player.class), "modl import");
        thread.frames = RUNNING_THE_TYPED_LINE;

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void aGrantEndsWhenTheTypedCommandHasFinished() {
        ConsoleThread thread = new ConsoleThread(FIRING_THE_TYPED_LINE);
        VelocityConsoleInput input = thread.input();

        input.observe(console, "modl import");
        thread.frames = IDLE;

        assertEquals(ConsoleDispatch.OTHER, input.dispatch("modl import"));
    }

    @Test
    void theProxysConsoleThreadIsRecognized() {
        PluginLogger logger = mock(PluginLogger.class);

        new ConsoleThread(IDLE).input().probe(VelocityConsoleInputTest.class.getClassLoader(), logger);

        verify(logger, never()).warning(anyString());
    }

    @Test
    void aConsoleThreadThatTheProxyDidNotStartIsAnnounced() {
        PluginLogger logger = mock(PluginLogger.class);

        new ConsoleThread(new StackTraceElement[] {frame("java.lang.Thread", "run")}).input()
                .probe(VelocityConsoleInputTest.class.getClassLoader(), logger);

        verify(logger).warning(ConsoleInputNotice.PROXY.message());
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }

    private static final class ConsoleThread {
        private StackTraceElement[] frames;
        private boolean current = true;
        private StackTraceElement[] observing = new StackTraceElement[0];

        private ConsoleThread(StackTraceElement[] frames) {
            this.frames = frames;
        }

        private VelocityConsoleInput input() {
            return new VelocityConsoleInput(() -> current, () -> frames, () -> observing);
        }
    }
}
