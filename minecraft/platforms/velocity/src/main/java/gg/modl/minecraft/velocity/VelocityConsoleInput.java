package gg.modl.minecraft.velocity;

import gg.modl.minecraft.core.command.ConsoleDispatch;
import gg.modl.minecraft.core.command.ConsoleInputNotice;
import gg.modl.minecraft.core.util.MethodFrame;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.function.Supplier;

final class VelocityConsoleInput {
    private static final MethodFrame CONSOLE_COMMAND = MethodFrame.of("com.velocitypowered.proxy.console.VelocityConsole", "runCommand");
    private static final MethodFrame PROXY_MAIN = MethodFrame.of("com.velocitypowered.proxy.Velocity", "main");

    private final Supplier<StackTraceElement[]> consoleThread;

    VelocityConsoleInput(Supplier<StackTraceElement[]> consoleThread) {
        this.consoleThread = consoleThread;
    }

    static VelocityConsoleInput ofThisThread() {
        Thread console = Thread.currentThread();
        return new VelocityConsoleInput(console::getStackTrace);
    }

    void probe(ClassLoader proxyClasses, PluginLogger logger) {
        if (!CONSOLE_COMMAND.declaredIn(proxyClasses) || !PROXY_MAIN.isOn(consoleThread.get())) ConsoleInputNotice.announce(logger);
    }

    ConsoleDispatch dispatch() {
        return CONSOLE_COMMAND.isOn(consoleThread.get()) ? ConsoleDispatch.CONSOLE_INPUT : ConsoleDispatch.OTHER;
    }
}
