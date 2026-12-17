package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import org.jspecify.annotations.Nullable;

public final class CommandNodeTypes {
    private CommandNodeTypes() {
    }

    public static ArgumentType<String> greedyString() {
        return StringArgumentType.greedyString();
    }

    public static ArgumentType<?> argument(ArgumentType<?> type) {
        return type;
    }

    public static @Nullable SuggestionProvider<CommandSourceStack> suggestions(@Nullable SuggestionProvider<CommandSourceStack> provider) {
        return provider;
    }
}
