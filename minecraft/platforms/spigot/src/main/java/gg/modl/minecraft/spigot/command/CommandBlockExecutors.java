package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.Server;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

public final class CommandBlockExecutors {
    static final List<SourceApi> PAPER_SOURCE_APIS = Arrays.asList(
            new SourceApi("io.papermc.paper.command.brigadier.CommandSourceStack", "getExecutor"),
            new SourceApi("com.destroystokyo.paper.brigadier.BukkitBrigadierCommandSource", "getBukkitEntity"));
    private static final String CRAFT_BLOCK_SENDER = ".command.CraftBlockCommandSender";
    private static final CommandBlockExecutors WITHOUT_EXECUTE_AS = new CommandBlockExecutors(Mode.WITHOUT_EXECUTE_AS, null, null, null);
    private static final CommandBlockExecutors UNREADABLE = new CommandBlockExecutors(Mode.UNREADABLE, null, null, null);

    private enum Mode {
        WITHOUT_EXECUTE_AS,
        READABLE,
        UNREADABLE
    }

    private final Mode mode;
    private final @Nullable Class<?> senderType;
    private final @Nullable Method commandSource;
    private final @Nullable Method executor;

    private CommandBlockExecutors(Mode mode, @Nullable Class<?> senderType, @Nullable Method commandSource,
                                  @Nullable Method executor) {
        this.mode = mode;
        this.senderType = senderType;
        this.commandSource = commandSource;
        this.executor = executor;
    }

    public static CommandBlockExecutors withoutExecuteAs() {
        return WITHOUT_EXECUTE_AS;
    }

    public static CommandBlockExecutors detect(Server server, PluginLogger logger) {
        ClassLoader serverClasses = server.getClass().getClassLoader();
        Class<?> senderType = load(server.getClass().getPackage().getName() + CRAFT_BLOCK_SENDER, serverClasses);
        if (senderType == null || !BlockCommandSender.class.isAssignableFrom(senderType)) return WITHOUT_EXECUTE_AS;
        boolean paper = false;
        for (SourceApi api : PAPER_SOURCE_APIS) {
            Class<?> sourceType = load(api.typeName, serverClasses);
            if (sourceType == null) continue;
            paper = true;
            CommandBlockExecutors readable = of(senderType, sourceType, api.executorMethod);
            if (readable.mode == Mode.READABLE) return readable;
        }
        if (!paper) {
            logger.debug("This server does not reveal the target of /execute as in a command block; command blocks run as command blocks.");
            return WITHOUT_EXECUTE_AS;
        }
        logger.debug("This Paper build does not reveal the target of /execute as in a command block; command blocks are refused.");
        return UNREADABLE;
    }

    public boolean targetsUnreadable() {
        return mode == Mode.UNREADABLE;
    }

    static CommandBlockExecutors of(Class<?> senderType, Class<?> sourceType, String executorMethod) {
        Method executor;
        try {
            executor = sourceType.getMethod(executorMethod);
        } catch (NoSuchMethodException missing) {
            return UNREADABLE;
        }
        for (Method method : senderType.getMethods()) {
            if (method.getParameterCount() == 0 && sourceType.isAssignableFrom(method.getReturnType())) {
                return new CommandBlockExecutors(Mode.READABLE, senderType, method, executor);
            }
        }
        return UNREADABLE;
    }

    public CommandBlockExecutor executorOf(BlockCommandSender sender) {
        switch (mode) {
            case WITHOUT_EXECUTE_AS:
                return CommandBlockExecutor.NONE;
            case UNREADABLE:
                return CommandBlockExecutor.UNREADABLE;
            case READABLE:
                return read(sender);
        }
        throw new IllegalStateException("Unknown executor mode " + mode);
    }

    private CommandBlockExecutor read(BlockCommandSender sender) {
        Class<?> type = senderType;
        Method source = commandSource;
        Method entity = executor;
        if (type == null || source == null || entity == null || !type.isInstance(sender)) return CommandBlockExecutor.UNREADABLE;
        try {
            Object stack = source.invoke(sender);
            if (stack == null) return CommandBlockExecutor.UNREADABLE;
            Object executing = entity.invoke(stack);
            if (executing == null) return CommandBlockExecutor.NONE;
            return executing instanceof Entity ? CommandBlockExecutor.of((Entity) executing) : CommandBlockExecutor.UNREADABLE;
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException unreadable) {
            return CommandBlockExecutor.UNREADABLE;
        }
    }

    private static @Nullable Class<?> load(String name, ClassLoader classes) {
        try {
            return Class.forName(name, false, classes);
        } catch (ClassNotFoundException | LinkageError missing) {
            return null;
        }
    }

    static final class SourceApi {
        final String typeName;
        final String executorMethod;

        SourceApi(String typeName, String executorMethod) {
            this.typeName = typeName;
            this.executorMethod = executorMethod;
        }
    }
}
