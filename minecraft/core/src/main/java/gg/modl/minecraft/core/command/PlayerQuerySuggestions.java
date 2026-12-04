package gg.modl.minecraft.core.command;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.network.ModerationSessionService;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.autocomplete.SuggestionProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public final class PlayerQuerySuggestions {
    private PlayerQuerySuggestions() {
    }

    public static <A extends CommandActor> SuggestionProvider<A> onlinePlayerNames(final Platform platform,
                                                                                   final ModerationSessionService moderation) {
        return context -> onlinePlayerNames(platform.getOnlinePlayers(), hiddenFrom(platform, moderation, context.actor()));
    }

    private static Predicate<UUID> hiddenFrom(Platform platform, ModerationSessionService moderation, CommandActor viewer) {
        if (platform.isLocalConsole(viewer)) {
            return player -> false;
        }
        return hiddenFrom(moderation, viewer.uniqueId());
    }

    static Predicate<UUID> hiddenFrom(ModerationSessionService moderation, UUID viewer) {
        if (moderation.isInStaffMode(viewer)) {
            return player -> false;
        }
        return player -> !player.equals(viewer) && moderation.isVanished(player);
    }

    static List<String> onlinePlayerNames(Collection<? extends AbstractPlayer> onlinePlayers, Predicate<UUID> hidden) {
        if (onlinePlayers == null || onlinePlayers.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> names = new ArrayList<String>();
        for (AbstractPlayer player : onlinePlayers) {
            if (player == null || !player.isOnline() || hidden.test(player.getUuid())) {
                continue;
            }

            String username = player.getUsername();
            if (username != null && !username.isEmpty()) {
                names.add(username);
            }
        }

        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return Collections.unmodifiableList(names);
    }
}
