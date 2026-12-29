package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

public final class CommandNodeTypes {
    private CommandNodeTypes() {
    }

    public static ArgumentType<String> greedyString() {
        return StringArgument.greedyString();
    }

    public static ArgumentType<?> argument(ArgumentType<?> type) {
        if (type instanceof StringArgumentType string) return string(string);
        if (type instanceof IntegerArgumentType integer) return IntegerArgument.integer(integer.getMinimum(), integer.getMaximum());
        if (type instanceof LongArgumentType number) return LongArgument.longArg(number.getMinimum(), number.getMaximum());
        if (type instanceof DoubleArgumentType number) return DoubleArgument.doubleArg(number.getMinimum(), number.getMaximum());
        if (type instanceof FloatArgumentType number) return FloatArgument.floatArg(number.getMinimum(), number.getMaximum());
        if (type instanceof BoolArgumentType) return BooleanArgument.bool();
        throw new IllegalArgumentException("Commands of this Minecraft version cannot carry the argument type " + type.getClass().getName());
    }

    public static @Nullable SuggestionProvider<CommandSourceStack> suggestions(@Nullable SuggestionProvider<CommandSourceStack> provider) {
        if (provider == null) return null;
        return SuggestionProviders.serverOnly((server, context, builder) -> {
            if (!(context.getSource().entity() instanceof ServerPlayer player)) return builder.buildFuture();
            return provider.getSuggestions(sourcedBy(context, player.createCommandSourceStack()), builder);
        });
    }

    @SuppressWarnings("unchecked")
    private static CommandContext<CommandSourceStack> sourcedBy(CommandContext<? extends SuggestionContext> context,
                                                                CommandSourceStack source) {
        return ((CommandContext<CommandSourceStack>) (CommandContext<?>) context).copyFor(source);
    }

    private static ArgumentType<String> string(StringArgumentType type) {
        return switch (type.getType()) {
            case SINGLE_WORD -> StringArgument.word();
            case QUOTABLE_PHRASE -> StringArgument.string();
            case GREEDY_PHRASE -> StringArgument.greedyString();
        };
    }
}
