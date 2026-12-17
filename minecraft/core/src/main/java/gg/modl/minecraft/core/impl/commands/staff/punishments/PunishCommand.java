package gg.modl.minecraft.core.impl.commands.staff.punishments;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PunishmentCreateResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.impl.menus.inspect.PunishMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectProfiles;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.integration.mojang.MojangProfiles;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.punishment.PunishmentFlagParser;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.punishment.PunishmentIssuer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.Constants;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static gg.modl.minecraft.core.util.Java8Collections.setOf;
import java.util.Optional;
import java.util.logging.Logger;

@RequiredArgsConstructor
@Command("punish")
public class PunishCommand {
    private static final Set<String> VALID_SEVERITIES = setOf("low", "regular", "severe");
    private static final String DEFAULT_SEVERITY = "regular";
    private static final int MANUAL_PUNISHMENT_MAX_ORDINAL = PunishmentTypeClassifier.ORDINAL_BLACKLIST, MAX_TYPE_WORD_LENGTH = 4;

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PlayerTargets targets;

    private volatile List<PunishmentTypesResponse.PunishmentTypeData> cachedPunishmentTypes = new ArrayList<>();
    private volatile boolean cacheInitialized = false;

    @Description("Issue a punishment to a player. With no type specified and as a player, opens the punishment GUI.")
    @StaffOnly
    public void punish(CommandActor actor, AuthorizedStaff issuer, @Named("target") PlayerName target,
                       @Named("args") @revxrsal.commands.annotation.Optional String[] args) {
        targets.withAccount(actor, target, account -> punishAccount(actor, issuer, account, args));
    }

    private void punishAccount(CommandActor actor, AuthorizedStaff issuer, Account target, String[] args) {
        if ((args == null || args.length == 0) && !CommandUtil.isConsole(actor)) {
            if (platform.areMenusAvailable()) {
                openPunishmentGui(actor, target);
            } else ChatTextActor.reply(actor, localeManager.text("general.gui_unavailable"));
            return;
        }

        if (args == null || args.length == 0) {
            ChatTextActor.reply(actor, localeManager.getPunishmentMessage("general.invalid_syntax", mapOf()));
            return;
        }

        if (!cacheInitialized || cachedPunishmentTypes.isEmpty()) {
            ChatTextActor.reply(actor, localeManager.getPunishmentMessage("general.punishment_types_not_loaded", mapOf()));
            return;
        }

        List<PunishmentTypesResponse.PunishmentTypeData> punishmentTypes = cachedPunishmentTypes;
        ParsedCommand parsed = parsePunishmentTypeAndArgs(args, punishmentTypes);
        if (parsed == null) {
            String availableTypes = punishmentTypes.stream()
                    .map(PunishmentTypesResponse.PunishmentTypeData::getName)
                    .collect(Collectors.joining(", "));
            ChatTextActor.reply(actor, localeManager.getPunishmentMessage("general.invalid_punishment_type",
                mapOf("types", availableTypes)));
            return;
        }

        final PunishmentTypesResponse.PunishmentTypeData punishmentType = parsed.punishmentType;
        String punishmentPermission = PermissionUtil.punishmentApplyPermission(punishmentType.getOrdinal());
        if (!PermissionUtil.hasPermission(actor, cache, punishmentPermission)) {
            ChatTextActor.reply(actor, localeManager.getPunishmentMessage("general.no_permission_punishment",
                mapOf("type", punishmentType.getName())));
            return;
        }

        PunishmentFlagParser.Flags punishmentArgs = PunishmentFlagParser.builder()
            .severity(true).silent(true).altBlocking(true).statWipe(true).build()
            .parse(parsed.remainingArgs);
        if (punishmentArgs.getSeverity() != null && !VALID_SEVERITIES.contains(punishmentArgs.getSeverity())) {
            ChatTextActor.reply(actor, localeManager.text("punishment_commands.invalid_severity"));
            return;
        }

        ChatText validationError = validatePunishmentCompatibility(punishmentArgs, punishmentType);
        if (validationError != null) {
            ChatTextActor.reply(actor, validationError);
            return;
        }

        String requestedSeverity = punishmentArgs.getSeverity();
        String severity = requestedSeverity != null ? requestedSeverity : DEFAULT_SEVERITY;
        final String issuerName = CommandUtil.resolveActorName(actor, cache, platform);
        Map<String, Object> data = buildPunishmentData(punishmentArgs, punishmentType, target);

        data.put("issuedServer", CommandUtil.resolveIssuingServer(actor, platform));

        PunishmentCreateRequest request = new PunishmentCreateRequest(
            target.getMinecraftUuid().toString(),
            issuerName,
            issuer.actionIssuer(),
            punishmentArgs.getReason().isEmpty() ? null : punishmentArgs.getReason(),
            severity,
            null,
            punishmentType.getOrdinal(),
            punishmentArgs.getDuration() > 0 ? punishmentArgs.getDuration() : null,
            data,
            new ArrayList<>(),
            new ArrayList<>()
        );

        final String punishmentTypeName = punishmentType.getName();
        final String targetName = target.currentUsernameOr(target.getMinecraftUuid().toString());

        CompletableFuture<PunishmentCreateResponse> future = httpClientHolder.getClient().createPunishmentWithResponse(request);
        new PunishmentIssuer(platform, localeManager).issue(actor, future, punishmentTypeName, targetName, null);
    }

    private void openPunishmentGui(CommandActor actor, Account target) {
        UUID senderUuid = actor.uniqueId();
        String senderName = CommandUtil.resolveSenderName(senderUuid, cache, platform);
        ModlHttpClient httpClient = httpClientHolder.getClient();

        InspectProfiles.load(platform, httpClient, senderUuid, target.getMinecraftUuid(), inspectTarget -> {
            CirrusPlayerWrapper player = platform.getPlayerWrapper(senderUuid);
            if (player == null) return;
            PunishMenu menu = new PunishMenu(platform, httpClient, senderUuid, senderName, inspectTarget, null);
            MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), player, menu::display);
        });
    }

    public List<String> getPunishmentTypeNames() {
        return cachedPunishmentTypes.stream()
                .map(PunishmentTypesResponse.PunishmentTypeData::getName)
                .collect(Collectors.toList());
    }

    public void updatePunishmentTypesCache(List<PunishmentTypesResponse.PunishmentTypeData> allTypes) {
        cachedPunishmentTypes = allTypes.stream()
                .filter(pt -> pt.getOrdinal() > MANUAL_PUNISHMENT_MAX_ORDINAL)
                .collect(Collectors.toList());
        cacheInitialized = true;
    }

    private Map<String, Object> buildPunishmentData(PunishmentFlagParser.Flags args, PunishmentTypesResponse.PunishmentTypeData punishmentType, Account target) {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", 0L);
        data.put("blockedName", resolveBlockedName(punishmentType, target));
        data.put("blockedSkin", resolveBlockedSkin(punishmentType, target));
        data.put("linkedBanId", null);
        data.put("linkedBanExpiry", null);
        data.put("chatLog", null);
        data.put("altBlocking", Boolean.TRUE.equals(punishmentType.getCanBeAltBlocking()) && args.isAltBlocking());
        data.put(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, Boolean.TRUE.equals(punishmentType.getCanBeStatWiping()) && args.isStatWipe());
        data.put("silent", args.isSilent());

        if (args.getDuration() > 0) data.put("duration", args.getDuration());

        return data;
    }

    private @Nullable String resolveBlockedName(PunishmentTypesResponse.PunishmentTypeData punishmentType, Account target) {
        if (!Boolean.TRUE.equals(punishmentType.getPermanentUntilUsernameChange())) return null;
        return target.currentUsernameOr(Constants.UNKNOWN);
    }

    private @Nullable String resolveBlockedSkin(PunishmentTypesResponse.PunishmentTypeData punishmentType, Account target) {
        if (!Boolean.TRUE.equals(punishmentType.getPermanentUntilSkinChange())) return null;
        try {
            WebPlayer webPlayer = MojangProfiles.client().getSync(target.getMinecraftUuid());
            return (webPlayer != null && webPlayer.isValid()) ? webPlayer.getSkin() : null;
        } catch (Exception e) {
            Logger.getLogger("modl").warning(
                "Failed to get skin hash for " + target.currentUsernameOr(target.getMinecraftUuid().toString()) + ": " + e.getMessage());
            return null;
        }
    }

    private @Nullable ChatText validatePunishmentCompatibility(PunishmentFlagParser.Flags args, PunishmentTypesResponse.PunishmentTypeData punishmentType) {
        if (Boolean.TRUE.equals(punishmentType.getSingleSeverityPunishment()) && args.getSeverity() != null)
            return localeManager.getPunishmentMessage("validation.single_severity_error",
                mapOf("type", punishmentType.getName()));
        if (Boolean.TRUE.equals(punishmentType.getPermanentUntilSkinChange()) && args.getSeverity() != null)
            return localeManager.getPunishmentMessage("validation.permanent_skin_change_error",
                mapOf("type", punishmentType.getName()));
        if (Boolean.TRUE.equals(punishmentType.getPermanentUntilUsernameChange()) && args.getSeverity() != null)
            return localeManager.getPunishmentMessage("validation.permanent_username_change_error",
                mapOf("type", punishmentType.getName()));
        if (args.isAltBlocking() && !Boolean.TRUE.equals(punishmentType.getCanBeAltBlocking()))
            return localeManager.getPunishmentMessage("validation.alt_blocking_not_supported",
                mapOf("type", punishmentType.getName()));
        if (args.isStatWipe() && !Boolean.TRUE.equals(punishmentType.getCanBeStatWiping()))
            return localeManager.getPunishmentMessage("validation.stat_wiping_not_supported",
                mapOf("type", punishmentType.getName()));
        return null;
    }

    private @Nullable ParsedCommand parsePunishmentTypeAndArgs(String[] args, List<PunishmentTypesResponse.PunishmentTypeData> punishmentTypes) {
        for (int i = Math.min(args.length, MAX_TYPE_WORD_LENGTH); i >= 1; i--) {
            String potentialType = String.join(" ", Arrays.copyOfRange(args, 0, i));

            Optional<PunishmentTypesResponse.PunishmentTypeData> matchedType = punishmentTypes.stream()
                    .filter(pt -> pt.getName().equalsIgnoreCase(potentialType))
                    .findFirst();

            if (matchedType.isPresent()) {
                String remainingArgs = (i < args.length) ? String.join(" ", Arrays.copyOfRange(args, i, args.length)) : "";
                return new ParsedCommand(matchedType.get(), remainingArgs);
            }
        }
        return null;
    }

    private static class ParsedCommand {
        final PunishmentTypesResponse.PunishmentTypeData punishmentType;
        final String remainingArgs;

        ParsedCommand(PunishmentTypesResponse.PunishmentTypeData punishmentType, String remainingArgs) {
            this.punishmentType = punishmentType;
            this.remainingArgs = remainingArgs;
        }
    }
}
