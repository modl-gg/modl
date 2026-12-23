package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.text.ChatText;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.PunishmentIds;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.PardonPlayerRequest;
import gg.modl.minecraft.api.http.request.PardonPunishmentRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.error.CommandError;
import gg.modl.minecraft.core.command.error.CommandErrorReplies;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.util.ApiFailures;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class AbstractPardonCommand {
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;

    protected abstract PardonScope getPardonScope();

    protected void issuePardon(CommandActor actor, AuthorizedStaff issuer, String target, @Nullable String rawReason) {
        PardonScope scope = getPardonScope();
        String reason = normalizeReason(rawReason);
        String issuerName = CommandUtil.resolveActorName(actor, cache, platform);
        ActionIssuer actionIssuer = issuer.actionIssuer();

        if (PunishmentIds.isShortForm(target)) tryPunishmentIdWithFallback(actor, target, issuerName, actionIssuer, reason, scope);
        else pardonByPlayerName(actor, target, issuerName, actionIssuer, reason, scope);
    }

    private void pardonByPlayerName(CommandActor actor, String playerName, String issuerName, ActionIssuer actionIssuer, String reason, PardonScope scope) {
        if (!PlayerNames.isValid(playerName)) {
            new CommandErrorReplies(localeManager).send(actor, CommandError.invalidPlayer(playerName));
            return;
        }
        ChatText displayType = scope.word(localeManager);

        httpClientHolder.getClient().pardonPlayer(new PardonPlayerRequest(
            playerName, issuerName, actionIssuer, scope.wireType(), reason.isEmpty() ? null : reason
        )).thenAccept(response -> {
            if (response.hasPardoned()) {
                ChatTextActor.reply(actor, localeManager.text("pardon.success_player",
                    mapOf("player", playerName, "type", displayType, "count", String.valueOf(response.getPardonedCount()))));
                invalidatePlayerCache(playerName, scope);
            } else ChatTextActor.reply(actor, localeManager.text("pardon.no_active_punishment",
                    mapOf("player", playerName, "type", displayType)));
        }).exceptionally(throwable -> {
            CommandUtil.handleException(actor, throwable, localeManager, "pardon.error");
            return null;
        });
    }

    private void tryPunishmentIdWithFallback(CommandActor actor, String target, String issuerName, ActionIssuer actionIssuer, String reason, PardonScope scope) {
        PardonPunishmentRequest request = new PardonPunishmentRequest(
            target, issuerName, actionIssuer, reason.isEmpty() ? null : reason, scope.wireType()
        );

        httpClientHolder.getClient().pardonPunishment(request).thenAccept(response -> {
            if (response.hasPardoned()) {
                ChatTextActor.reply(actor, localeManager.text("pardon.success_id",
                    mapOf("id", target)));
                cache.endPunishment(target);
            } else ChatTextActor.reply(actor, localeManager.text("pardon.already_pardoned_id",
                    mapOf("id", target)));
        }).exceptionally(throwable -> {
            Throwable cause = throwable.getCause() != null ? throwable.getCause() : throwable;

            if (cause instanceof PanelUnavailableException) {
                ChatTextActor.reply(actor, ApiFailures.unavailable(localeManager, (PanelUnavailableException) cause));
                return null;
            }

            if (ApiClientException.isPermissionDenied(cause)) {
                ChatTextActor.reply(actor, localeManager.text("general.no_permission"));
                return null;
            }

            if (cause instanceof ApiClientException && ((ApiClientException) cause).getStatusCode() == 404) {
                pardonByPlayerName(actor, target, issuerName, actionIssuer, reason, scope);
                return null;
            }

            String errorMessage = cause.getMessage();
            if (ApiFailures.PUNISHMENT_TYPE_MISMATCH.equals(ApiClientException.codeOf(cause))) replyWrongType(actor, target, scope, errorMessage);
            else ChatTextActor.reply(actor, localeManager.text("pardon.error",
                    mapOf("error", localeManager.sanitizeErrorMessage(errorMessage))));
            return null;
        });
    }

    private void replyWrongType(CommandActor actor, String target, PardonScope scope, @Nullable String errorMessage) {
        if (scope == PardonScope.BAN) ChatTextActor.reply(actor, localeManager.text("pardon.error_wrong_type_ban",
                mapOf("id", target)));
        else if (scope == PardonScope.MUTE) ChatTextActor.reply(actor, localeManager.text("pardon.error_wrong_type_mute",
                mapOf("id", target)));
        else ChatTextActor.reply(actor, localeManager.text("pardon.error",
                mapOf("error", localeManager.sanitizeErrorMessage(errorMessage))));
    }

    private static String normalizeReason(@Nullable String reason) {
        return reason == null ? "" : reason.trim();
    }

    private void invalidatePlayerCache(String playerName, PardonScope scope) {
        try {
            AbstractPlayer player = platform.getAbstractPlayer(playerName);
            if (player == null) return;

            CachedProfile profile = cache.getPlayerProfile(player.getUuid());
            if (profile == null) return;

            if (scope == PardonScope.BAN) profile.clearBan();
            else if (scope == PardonScope.MUTE) profile.mutes().clearAll();
            else {
                profile.clearBan();
                profile.mutes().clearAll();
            }
        } catch (RuntimeException exception) {
            platform.getLogger().warning("Failed to invalidate cached punishment state for " + playerName + ": " + exception.getMessage());
        }
    }
}
