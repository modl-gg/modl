package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PlayerStandingResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.config.ConfigManager;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfile.CooldownReservation;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.impl.menus.StandingMenu;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.ApiFailures;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class StandingCommand {
    private static final long COOLDOWN_MS = 60_000;
    private static final String COOLDOWN_KEY = "standing";
    private static final String ERROR_KEY = "standing.error";

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final LocaleManager localeManager;
    private final ConfigManager configManager;
    private final Cache cache;

    @Command("standing")
    @Description("View your current standing and punishment history")
    @PlayerOnly
    public void standing(CommandActor actor) {
        if (!platform.areMenusAvailable()) {
            ChatTextActor.reply(actor, localeManager.text("general.gui_unavailable"));
            return;
        }

        UUID uuid = actor.uniqueId();

        CooldownReservation reservation = reserve(actor, uuid);
        if (reservation == null) return;

        ModlHttpClient httpClient = httpClientHolder.getClient();
        httpClient.getPlayerStanding(uuid).thenAccept(standing -> {
            if (standing == null || standing.getPunishments() == null) {
                fail(actor, reservation, localeManager.text(ERROR_KEY));
                return;
            }
            platform.runOnMainThread(() -> {
                if (!displayStandingMenu(httpClient, uuid, standing)) {
                    reservation.release();
                    ChatTextActor.reply(actor, localeManager.text(ERROR_KEY));
                }
            });
        }).exceptionally(throwable -> {
            fail(actor, reservation, ApiFailures.describe(localeManager, ERROR_KEY, throwable));
            return null;
        });
    }

    private @Nullable CooldownReservation reserve(CommandActor actor, UUID uuid) {
        CachedProfile profile = cache.getPlayerProfile(uuid);
        if (profile == null) return CooldownReservation.untracked();
        CooldownReservation reservation = profile.getCooldowns().tryAcquire(COOLDOWN_KEY, COOLDOWN_MS);
        if (reservation != null) return reservation;

        long remaining = profile.getCooldowns().getRemainingMs(COOLDOWN_KEY, COOLDOWN_MS);
        long seconds = Math.max(1, (remaining + 999) / 1000);
        platform.runOnMainThread(() -> ChatTextActor.reply(actor, localeManager.text("standing.cooldown",
                mapOf("seconds", String.valueOf(seconds)))));
        return null;
    }

    private void fail(CommandActor actor, CooldownReservation reservation, ChatText message) {
        reservation.release();
        platform.runOnMainThread(() -> ChatTextActor.reply(actor, message));
    }

    private boolean displayStandingMenu(ModlHttpClient httpClient, UUID uuid, PlayerStandingResponse standing) {
        AbstractPlayer abstractPlayer = platform.getAbstractPlayer(uuid, false);
        CirrusPlayerWrapper player = platform.getPlayerWrapper(uuid);
        if (abstractPlayer == null || player == null) {
            return false;
        }

        StandingMenu menu = createMenu(httpClient, uuid, abstractPlayer.getUsername(), standing);
        displayMenu(menu, player);
        return true;
    }

    protected StandingMenu createMenu(ModlHttpClient httpClient, UUID uuid, String username,
                                      PlayerStandingResponse standing) {
        return new StandingMenu(
                platform, httpClient, uuid, username,
                standing, configManager.getStandingGuiConfig(), localeManager);
    }

    protected void displayMenu(StandingMenu menu, CirrusPlayerWrapper player) {
        menu.display(player);
    }
}
