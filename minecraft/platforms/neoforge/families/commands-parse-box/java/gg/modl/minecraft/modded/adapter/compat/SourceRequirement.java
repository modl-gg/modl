package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

public record SourceRequirement<T>(Predicate<CommandSourceStack> requirement) implements Predicate<T> {
    @Override
    public boolean test(T subject) {
        CommandSourceStack source = sourceOf(subject);
        return source != null && requirement.test(source);
    }

    @SuppressWarnings("unchecked")
    public <S> SourceRequirement<S> cast() {
        return (SourceRequirement<S>) this;
    }

    private static @Nullable CommandSourceStack sourceOf(Object subject) {
        if (subject instanceof CommandSourceStack source) return source;
        if (subject instanceof SourcedParseContext context) return context.source().get();
        if (subject instanceof SuggestionContext context && context.entity() instanceof ServerPlayer player) {
            return player.createCommandSourceStack();
        }
        return null;
    }
}
