package gg.modl.minecraft.core.impl.commands;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PanelAccountLinkRequest;
import gg.modl.minecraft.api.http.request.PanelLoginLinkRequest;
import gg.modl.minecraft.api.http.response.PanelLoginLinkResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.OwnAccountOnly;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.Staff2faGated;
import gg.modl.minecraft.core.config.ConfigManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.StaffPermissionService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.Throwables;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;
import java.util.regex.Pattern;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor @Command("modl")
public class ModlPanelCommand {
    private static final Pattern LINK_CODE = Pattern.compile("[A-Za-z0-9-]{4,64}");
    private static final int BAD_REQUEST = 400, NOT_FOUND = 404, CONFLICT = 409, TOO_MANY_REQUESTS = 429;
    private static final long SECONDS_PER_MINUTE = 60;
    private static final String RATE_LIMITED = "RATE_LIMITED";
    private static final String LINK_CODE_INVALID = "PANEL_LINK_CODE_INVALID";
    private static final String LINK_ALREADY_LINKED = "PANEL_LINK_ALREADY_LINKED";
    private static final String LINK_NOT_LINKED = "PANEL_LINK_NOT_LINKED";
    private static final String LINK_NOT_ONLINE = "PANEL_LINK_NOT_ONLINE";

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final LocaleManager localeManager;
    private final ConfigManager configManager;
    private final StaffPermissionService staffPermissionService;

    @Subcommand("link")
    @Description("Link your Minecraft account to your panel account")
    @PlayerOnly @OwnAccountOnly
    public void link(CommandActor actor, String code) {
        String trimmedCode = code.trim();
        if (!LINK_CODE.matcher(trimmedCode).matches()) {
            ChatTextActor.reply(actor, localeManager.text("panel_account.link_invalid_code"));
            return;
        }

        UUID playerUuid = actor.uniqueId();
        httpClientHolder.getClient()
                .linkPanelAccount(new PanelAccountLinkRequest(playerUuid.toString(), playerName(actor), trimmedCode))
                .thenAccept(response -> {
                    if (!response.isLinked()) {
                        reply(actor, "panel_account.link_error");
                        return;
                    }
                    staffPermissionService.reload().exceptionally(failure -> false);
                    reply(actor, "panel_account.link_success");
                })
                .exceptionally(failure -> {
                    replyMessage(actor, linkFailureMessage(localeManager, failure));
                    return null;
                });
    }

    @Subcommand("panel")
    @Description("Get a one-time login link for the panel")
    @PlayerOnly @OwnAccountOnly @Staff2faGated
    public void panel(CommandActor actor) {
        UUID playerUuid = actor.uniqueId();
        if (!platform.isOnlineModeAuthenticated(playerUuid) && !configManager.getPanelLoginConfig().isAllowOfflineMode()) {
            ChatTextActor.reply(actor, localeManager.text("panel_account.login_offline_mode"));
            return;
        }

        httpClientHolder.getClient()
                .createPanelLoginLink(new PanelLoginLinkRequest(playerUuid.toString()))
                .thenAccept(response -> platform.runOnMainThread(() -> sendLoginLink(playerUuid, response)))
                .exceptionally(failure -> {
                    replyMessage(actor, loginFailureMessage(localeManager, failure));
                    return null;
                });
    }

    private void sendLoginLink(UUID playerUuid, PanelLoginLinkResponse response) {
        ChatText link = localeManager.text("panel_account.login_link")
                .colored(NamedColor.GREEN)
                .decorated(Decoration.BOLD)
                .decorated(Decoration.UNDERLINED)
                .onClick(TextClick.openUrl(response.getUrl()))
                .withHover(localeManager.text("panel_account.login_link_hover",
                        mapOf("minutes", String.valueOf(expiryMinutes(response.getExpiresInSeconds())))));
        platform.sendMessage(playerUuid, link);
    }

    static long expiryMinutes(long expiresInSeconds) {
        return Math.max(1, (expiresInSeconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE);
    }

    static @Nullable String linkFailureKey(int status, @Nullable String code) {
        if (status == TOO_MANY_REQUESTS || RATE_LIMITED.equals(code)) return "panel_account.rate_limited";
        if (LINK_CODE_INVALID.equals(code)) return "panel_account.link_invalid_code";
        if (LINK_ALREADY_LINKED.equals(code)) return "panel_account.link_already_linked";
        if (code == null && (status == BAD_REQUEST || status == NOT_FOUND)) return "panel_account.link_invalid_code";
        if (code == null && status == CONFLICT) return "panel_account.link_already_linked";
        return null;
    }

    static @Nullable String loginFailureKey(int status, @Nullable String code) {
        if (status == TOO_MANY_REQUESTS || RATE_LIMITED.equals(code)) return "panel_account.rate_limited";
        if (LINK_NOT_LINKED.equals(code)) return "panel_account.login_not_linked";
        if (LINK_NOT_ONLINE.equals(code)) return "panel_account.login_not_online";
        if (code == null && status == NOT_FOUND) return "panel_account.login_not_linked";
        if (code == null && status == CONFLICT) return "panel_account.login_not_online";
        return null;
    }

    static ChatText linkFailureMessage(LocaleManager localeManager, Throwable failure) {
        return failureMessage(localeManager, failure, ModlPanelCommand::linkFailureKey, "panel_account.link_error");
    }

    static ChatText loginFailureMessage(LocaleManager localeManager, Throwable failure) {
        return failureMessage(localeManager, failure, ModlPanelCommand::loginFailureKey, "panel_account.login_error");
    }

    private static ChatText failureMessage(LocaleManager localeManager, Throwable failure, FailureKeys failureKeys, String fallbackKey) {
        Throwable cause = Throwables.rootCause(failure);
        if (cause instanceof ApiClientException) {
            ApiClientException apiFailure = (ApiClientException) cause;
            String key = failureKeys.keyFor(apiFailure.getStatusCode(), apiFailure.getCode());
            if (key != null) return localeManager.text(key);
        }
        return ApiFailures.describe(localeManager, fallbackKey, failure);
    }

    private interface FailureKeys {
        @Nullable String keyFor(int status, @Nullable String code);
    }

    private String playerName(CommandActor actor) {
        AbstractPlayer player = platform.getAbstractPlayer(actor.uniqueId());
        return player != null ? player.getUsername() : actor.name();
    }

    private void reply(CommandActor actor, String localeKey) {
        replyMessage(actor, localeManager.text(localeKey));
    }

    private void replyMessage(CommandActor actor, ChatText message) {
        platform.runOnMainThread(() -> ChatTextActor.reply(actor, message));
    }
}
