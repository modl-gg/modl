package gg.modl.minecraft.core.command;

import gg.modl.minecraft.core.CommandAccessPolicy;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.list.AnnotationList;
import revxrsal.commands.autocomplete.SuggestionProvider;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.node.ExecutionContext;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@RequiredArgsConstructor
public final class CommandSuggestions implements SuggestionProvider.Factory<CommandActor> {
    private final CommandAccessPolicy accessPolicy;

    public <A extends CommandActor> void install(Lamp.Builder<A> builder) {
        builder.suggestionProviders(providers -> providers.addProviderFactory(this));
    }

    @Override
    public SuggestionProvider<CommandActor> create(Type type, AnnotationList annotations, Lamp<CommandActor> lamp) {
        SuggestionProvider<CommandActor> candidates = lamp.findNextSuggestionProvider(type, annotations, this, lamp);
        if (SuggestionProvider.empty().equals(candidates)) return candidates;
        return context -> suggestionsFor(context, candidates);
    }

    private Collection<String> suggestionsFor(ExecutionContext<CommandActor> context,
                                              SuggestionProvider<CommandActor> candidates) {
        if (!accessPolicy.permits(context.command().annotations(), context.actor())) return Collections.emptyList();
        return matching(candidates.getSuggestions(context), typedArgument(context.input().source()));
    }

    static String typedArgument(String input) {
        return input.substring(input.lastIndexOf(' ') + 1);
    }

    static List<String> matching(Collection<String> candidates, String typed) {
        List<String> matches = new ArrayList<String>();
        for (String candidate : candidates) {
            if (candidate != null && candidate.regionMatches(true, 0, typed, 0, typed.length())) matches.add(candidate);
        }
        return matches;
    }
}
