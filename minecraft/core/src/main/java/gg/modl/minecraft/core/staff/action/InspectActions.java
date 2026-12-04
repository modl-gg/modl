package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.commands.staff.ProfileMenuOpener;
import gg.modl.minecraft.core.impl.menus.inspect.InspectMenu;
import gg.modl.minecraft.core.util.Throwables;
import lombok.RequiredArgsConstructor;

import java.util.UUID;

@RequiredArgsConstructor
public final class InspectActions {
    public static final StaffRequirement REQUIREMENT = StaffRequirements.VIEW_PLAYERS;

    private final StaffActionContext context;
    private final HttpClientHolder httpClientHolder;

    public void openMenu(StaffActor actor, String playerQuery) {
        Platform platform = context.getPlatform();
        UUID viewer = actor.uuid();
        ProfileMenuOpener.openProfileMenu(actor.commandActor(), httpClientHolder.getClient(), platform,
                context.getCache(), context.getLocaleManager(), playerQuery,
                (target, viewerName, wrapper) ->
                        new InspectMenu(platform, httpClientHolder.getClient(), viewer, viewerName, target, null)
                                .display(wrapper),
                this::logFailure);
    }

    public void logFailure(String playerQuery, Throwable throwable) {
        Throwable root = Throwables.rootCause(throwable);
        if (isExpected(root)) return;
        context.getPlatform().getLogger().warning("Inspect lookup failed for " + playerQuery, root);
    }

    private static boolean isExpected(Throwable root) {
        return root instanceof ApiClientException || root instanceof PanelUnavailableException;
    }
}
