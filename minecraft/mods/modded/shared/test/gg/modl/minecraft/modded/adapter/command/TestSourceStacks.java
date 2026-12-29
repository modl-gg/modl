package gg.modl.minecraft.modded.adapter.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class TestSourceStacks {
    private static final int FUNCTION_PERMISSION_LEVEL = 2;
    private static final String ALL_PERMISSIONS = "ALL_PERMISSIONS";

    private TestSourceStacks() {
    }

    public static CommandSourceStack withoutServer() throws ReflectiveOperationException {
        return create(null);
    }

    public static CommandSourceStack withoutEntity(MinecraftServer server) throws ReflectiveOperationException {
        return create(server);
    }

    public static List<CommandNode<CommandSourceStack>> nodesUnder(CommandDispatcher<CommandSourceStack> dispatcher, String root) {
        CommandNode<CommandSourceStack> top = dispatcher.getRoot().getChild(root);
        if (top == null) throw new IllegalStateException("/" + root + " is not registered");
        Set<CommandNode<CommandSourceStack>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<CommandNode<CommandSourceStack>> nodes = new ArrayList<>();
        collect(top, seen, nodes);
        return nodes;
    }

    public static int run(CommandDispatcher<CommandSourceStack> dispatcher, CommandNode<CommandSourceStack> node,
                          CommandSourceStack source) throws CommandSyntaxException {
        CommandContext<CommandSourceStack> context = new CommandContextBuilder<>(dispatcher, source, dispatcher.getRoot(), 0)
                .build(node.getName());
        return node.getCommand().run(context);
    }

    private static void collect(CommandNode<CommandSourceStack> node, Set<CommandNode<CommandSourceStack>> seen,
                                List<CommandNode<CommandSourceStack>> nodes) {
        if (!seen.add(node)) return;
        nodes.add(node);
        for (CommandNode<CommandSourceStack> child : node.getChildren()) collect(child, seen, nodes);
    }

    private static CommandSourceStack create(MinecraftServer server) throws ReflectiveOperationException {
        Constructor<?> constructor = entityConstructor();
        Class<?>[] types = constructor.getParameterTypes();
        Object[] arguments = new Object[types.length];
        for (int index = 0; index < types.length; index++) arguments[index] = argumentFor(types[index], server);
        return (CommandSourceStack) constructor.newInstance(arguments);
    }

    private static Object argumentFor(Class<?> type, MinecraftServer server) throws ReflectiveOperationException {
        if (type == CommandSource.class) return CommandSource.NULL;
        if (type == Vec3.class) return Vec3.ZERO;
        if (type == Vec2.class) return Vec2.ZERO;
        if (type == int.class) return FUNCTION_PERMISSION_LEVEL;
        if (type == String.class) return "";
        if (type == Component.class) return Component.empty();
        if (type == MinecraftServer.class) return server;
        if (type == ServerLevel.class || type == Entity.class) return null;
        return type.getField(ALL_PERMISSIONS).get(null);
    }

    private static Constructor<?> entityConstructor() throws NoSuchMethodException {
        for (Constructor<?> constructor : CommandSourceStack.class.getConstructors()) {
            Class<?>[] types = constructor.getParameterTypes();
            if (types.length > 0 && types[types.length - 1] == Entity.class) return constructor;
        }
        throw new NoSuchMethodException("CommandSourceStack has no public constructor that takes an entity");
    }
}
