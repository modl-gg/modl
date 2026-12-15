package gg.modl.minecraft.core.command.brigadier;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;

import java.util.IdentityHashMap;

public final class LampInputTree<S> {
    public static final String REMAINING_INPUT = "arguments";

    private final Command<S> dispatch;
    private final IdentityHashMap<CommandNode<S>, CommandNode<S>> completed = new IdentityHashMap<>();

    public LampInputTree(Command<S> dispatch) {
        this.dispatch = dispatch;
    }

    public LiteralCommandNode<S> complete(LiteralCommandNode<S> root) {
        LiteralArgumentBuilder<S> builder = root.createBuilder();
        completeInto(builder, root);
        return builder.build();
    }

    private CommandNode<S> completedCopy(CommandNode<S> node) {
        CommandNode<S> copy = completed.get(node);
        if (copy != null) return copy;
        ArgumentBuilder<S, ?> builder = node.createBuilder();
        completeInto(builder, node);
        CommandNode<S> built = builder.build();
        completed.put(node, built);
        return built;
    }

    private void completeInto(ArgumentBuilder<S, ?> builder, CommandNode<S> node) {
        if (node.getCommand() == null) builder.executes(dispatch);
        for (CommandNode<S> child : node.getChildren()) builder.then(completedCopy(child));
        if (!takesRemainingInput(node) && node.getChild(REMAINING_INPUT) == null) builder.then(remainingInput());
    }

    private CommandNode<S> remainingInput() {
        return RequiredArgumentBuilder.<S, String>argument(REMAINING_INPUT, StringArgumentType.greedyString())
                .executes(dispatch)
                .build();
    }

    private static boolean takesRemainingInput(CommandNode<?> node) {
        if (!(node instanceof ArgumentCommandNode)) return false;
        Object type = ((ArgumentCommandNode<?, ?>) node).getType();
        return type instanceof StringArgumentType
                && ((StringArgumentType) type).getType() == StringArgumentType.StringType.GREEDY_PHRASE;
    }
}
