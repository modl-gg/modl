package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.api.PlayerNoteKind;
import gg.modl.minecraft.core.command.ChatTextActor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.request.CreatePlayerNoteRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.punishment.PunishmentFlagParser;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import lombok.RequiredArgsConstructor;

import java.util.Map;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
@Command("warn")
public class WarnCommand {
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final StaffAudiences staffAudiences;
    private final PlayerTargets targets;

    @StaffOnly
    @RequiresPermission(Permissions.PLAYER_WARN)
    public void warn(CommandActor actor, AuthorizedStaff issuer, @Named("target") PlayerName target,
                     @Optional @ConsumeRemaining @Nullable String args) {
        final PunishmentFlagParser.Flags warnArgs = PunishmentFlagParser.builder().silent(true).build().parse(args);
        if (warnArgs.getReason().isEmpty()) {
            actor.reply(localeManager.getPunishmentMessage("general.invalid_syntax", mapOf()));
            return;
        }

        targets.withAccount(actor, target, account -> issueWarning(actor, issuer, account, warnArgs));
    }

    private void issueWarning(CommandActor actor, AuthorizedStaff issuer, Account target, PunishmentFlagParser.Flags warnArgs) {
        final String issuerName = CommandUtil.resolveActorName(actor, cache, platform);

        CreatePlayerNoteRequest noteRequest = new CreatePlayerNoteRequest(
            target.getMinecraftUuid().toString(), issuerName, issuer.actionIssuer(),
            PlayerNoteKind.WARNING, warnArgs.getReason()
        );

        httpClientHolder.getClient().createPlayerNote(noteRequest).thenAccept(response -> {
            final String targetName = target.currentUsernameOr(target.getMinecraftUuid().toString());
            platform.runOnMainThread(() -> {
                Map<String, String> reason = mapOf("reason", warnArgs.getReason());
                ChatTextActor.reply(actor, localeManager.textWithPlayerText("warn.success",
                    mapOf("target", targetName), reason));

                if (!warnArgs.isSilent()) {
                    platform.staffBroadcast(localeManager.textWithPlayerText("warn.staff_notification",
                        mapOf("issuer", issuerName, "target", targetName), reason), staffAudiences.playerViewers());
                }
            });
        }).exceptionally(throwable -> {
            platform.runOnMainThread(() -> actor.reply(ApiFailures.describe(localeManager, "warn.error", throwable)));
            return null;
        });
    }
}
