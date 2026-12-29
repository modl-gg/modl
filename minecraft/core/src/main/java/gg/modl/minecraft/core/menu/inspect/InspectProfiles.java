package gg.modl.minecraft.core.menu.inspect;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.menu.base.MenuAsync;

import gg.modl.minecraft.core.text.ChatText;
import java.util.UUID;
import java.util.function.Consumer;

public final class InspectProfiles {
    private static final int OK = 200;

    private InspectProfiles() {}

    public static void load(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, UUID playerUuid,
                            Consumer<InspectContext> onLoaded) {
        MenuAsync.consume(platform, viewerUuid, httpClient.getPlayerProfile(playerUuid), response -> {
            if (response.getStatus() != OK) {
                ChatText message = PluginServices.locale().text("menus.common.load_profile_failed");
                platform.runOnMainThread(() -> platform.sendMessage(viewerUuid, message));
                return;
            }
            InspectContext target = InspectContext.of(response);
            platform.runOnMainThread(() -> onLoaded.accept(target));
        });
    }
}
