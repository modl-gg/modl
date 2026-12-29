package gg.modl.minecraft.core.command.punishment;

import org.jspecify.annotations.Nullable;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.punishment.PunishmentFlagParser;
import gg.modl.minecraft.core.punishment.PunishmentIssuer;
import gg.modl.minecraft.core.punishment.PunishmentKindText;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.command.CommandUtil;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class AbstractManualPunishmentCommand {
    protected final HttpClientHolder httpClientHolder;
    protected final Platform platform;
    protected final Cache cache;
    protected final LocaleManager localeManager;
    protected final PlayerTargets targets;

    protected abstract int getOrdinal();
    protected abstract Set<Flag> getSupportedFlags();

    protected ModlHttpClient getHttpClient() {
        return httpClientHolder.getClient();
    }

    protected boolean requiresOnlinePlayer() {
        return false;
    }

    protected void executePunishment(CommandActor actor, AuthorizedStaff issuer, PlayerName target, @Nullable String args) {
        if (requiresOnlinePlayer()) {
            targets.withOnlinePlayer(actor, target,
                player -> issuePunishment(actor, issuer, player.getUuid(), player.getUsername(), args));
        } else {
            targets.withAccount(actor, target, account -> issuePunishment(actor, issuer, account.getMinecraftUuid(),
                account.currentUsernameOr(account.getMinecraftUuid().toString()), args));
        }
    }

    private void issuePunishment(CommandActor actor, AuthorizedStaff issuer, UUID targetUuid, String targetName,
                                 @Nullable String args) {
        Set<Flag> supportedFlags = getSupportedFlags();
        PunishmentFlagParser.Flags parsed = PunishmentFlagParser.builder()
            .silent(true)
            .publicly(true)
            .altBlocking(supportedFlags.contains(Flag.ALT_BLOCKING))
            .statWipe(supportedFlags.contains(Flag.STAT_WIPE))
            .duration(supportedFlags.contains(Flag.DURATION))
            .build()
            .parse(args);

        String issuerName = CommandUtil.resolveActorName(actor, cache, platform);
        String reason = parsed.getReason().isEmpty() ? null : parsed.getReason();

        Map<String, Object> dataMap = new HashMap<>();
        parsed.getSilentChoice().ifPresent(silent -> dataMap.put("silent", silent));
        if (supportedFlags.contains(Flag.ALT_BLOCKING)) dataMap.put("altBlocking", parsed.isAltBlocking());
        if (supportedFlags.contains(Flag.STAT_WIPE)) dataMap.put(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, parsed.isStatWipe());
        dataMap.put("issuedServer", CommandUtil.resolveIssuingServer(actor, platform));

        PunishmentCreateRequest request = new PunishmentCreateRequest(
            targetUuid.toString(),
            issuerName,
            issuer.actionIssuer(),
            reason,
            null, null,
            getOrdinal(),
            parsed.getDuration(),
            dataMap,
            new ArrayList<>(),
            new ArrayList<>()
        );

        Long confirmedDuration = supportedFlags.contains(Flag.DURATION) ? parsed.getDuration() : null;
        new PunishmentIssuer(platform, localeManager)
            .issue(actor, getHttpClient().createPunishmentWithResponse(request),
                PunishmentKindText.ofOrdinal(localeManager, getOrdinal()), targetName, confirmedDuration);
    }

    public enum Flag {
        DURATION,
        ALT_BLOCKING,
        STAT_WIPE
    }
}
