package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.Note;
import gg.modl.minecraft.api.PunishmentIds;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.LinkedAccountsResponse;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.impl.menus.util.PlayerHeadItemBuilder;
import gg.modl.minecraft.core.mute.MuteSnapshot;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.punishment.ModificationLines;
import gg.modl.minecraft.core.punishment.PunishmentDetailLookup;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.action.InspectActions;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.util.NoteDisplay;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class InspectCommand {
    private static final NamedColor COLOR_ACTIVE = NamedColor.GREEN, COLOR_INACTIVE = NamedColor.GRAY;
    private static final String STATUS_ACTIVE = "status_active", STATUS_INACTIVE = "status_inactive",
            STATUS_PARDONED = "status_pardoned", STATUS_ROLLED_BACK = "status_rolled_back";
    private static final int MAX_NOTES_DISPLAYED = 3, MAX_LINKED_ACCOUNTS_DISPLAYED = 5;
    private static final String PUNISHMENT_ID_PREFIX = "#";

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PanelUrl panelUrl;
    private final PunishmentTypeCacheManager punishmentTypeCache;
    private final InspectActions inspectActions;

    @Command("inspect")
    @Description("Open the inspect menu for a player, use -p to print info to chat, or print a punishment by its id")
    @StaffOnly
    @RequiresPlayerView
    public void inspect(CommandActor actor, @Named("player") String query, @Optional @Nullable String flags) {
        boolean printMode = "-p".equalsIgnoreCase(flags) || "print".equalsIgnoreCase(flags);

        if (query.startsWith(PUNISHMENT_ID_PREFIX)) {
            String punishmentId = query.substring(PUNISHMENT_ID_PREFIX.length());
            printPunishmentDetail(actor, punishmentId, () -> replyPunishmentNotFound(actor, punishmentId));
            return;
        }

        if (PunishmentIds.isShortForm(query)) {
            printPunishmentDetail(actor, query, () -> inspectPlayer(actor, query, printMode));
            return;
        }

        inspectPlayer(actor, query, printMode);
    }

    private void inspectPlayer(CommandActor actor, String playerQuery, boolean printMode) {
        if (CommandUtil.rendersAsText(actor, platform, printMode)) {
            printLookup(actor, playerQuery);
            return;
        }

        inspectActions.openMenu(StaffActors.of(actor), playerQuery);
    }

    private void replyPunishmentNotFound(CommandActor actor, String punishmentId) {
        ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.not_found", mapOf("id", punishmentId)));
    }

    private void printPunishmentDetail(CommandActor actor, String punishmentId, Runnable whenAbsent) {
        PunishmentDetailLookup.find(httpClientHolder.getClient(), punishmentId).thenAccept(found -> {
            if (!found.isPresent()) {
                whenAbsent.run();
                return;
            }

            PunishmentDetailResponse.PunishmentDetail p = found.get();
            ChatText typeName = getPunishmentTypeName(p.getTypeOrdinal());
            Object playerName = localeManager.orUnknown(p.getPlayerName());
            Object issuerName = localeManager.orUnknown(p.getIssuerName());
            Object issued = localeManager.formatDate(p.getIssued());

            Map<String, Object> data = p.getData();
            String statusKey = detailStatusKey(p);
            boolean active = STATUS_ACTIVE.equals(statusKey);

            ChatText status = localeManager.text("print.punishment_detail." + statusKey).colored(active ? COLOR_ACTIVE : COLOR_INACTIVE);
            Long effectiveDuration = p.getEffectiveDuration();
            ChatText duration = effectiveDuration != null
                    ? localeManager.formatSpan(effectiveDuration)
                    : localeManager.text("general.permanent");

            Object storedReason = data != null ? data.get("reason") : null;
            ChatText reason = localeManager.renderedReason(storedReason instanceof String ? (String) storedReason : null);

            int evidenceCount = p.getEvidence() != null ? p.getEvidence().size() : 0;
            int notesCount = p.getNotes() != null ? p.getNotes().size() : 0;
            int modsCount = p.getModifications().size();

            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.header", mapOf("id", punishmentId)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.type", mapOf("type", typeName)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.player", mapOf("player", playerName)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.issuer", mapOf("issuer", issuerName)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.date", mapOf("date", issued)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.status", mapOf("status", status)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.duration", mapOf("duration", duration)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.reason", mapOf("reason", reason)));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.evidence", mapOf("count", String.valueOf(evidenceCount))));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.notes", mapOf("count", String.valueOf(notesCount))));
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.modifications", mapOf("count", String.valueOf(modsCount))));
            for (ChatText line : ModificationLines.of(localeManager, p.getModifications())) ChatTextActor.reply(actor, line);
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.footer"));

            if (!CommandUtil.isConsole(actor)) {
                UUID senderUuid = actor.uniqueId();
                platform.runOnMainThread(() ->
                    PluginServices.punishmentActions().sendPunishmentActions(senderUuid, punishmentId));
            }
        }).exceptionally(throwable -> {
            inspectActions.logFailure(PUNISHMENT_ID_PREFIX + punishmentId, throwable);
            return CommandUtil.handleException(actor, throwable, localeManager, PunishmentDetailLookup.LOAD_FAILED_KEY);
        });
    }

    private void printLookup(CommandActor actor, String playerQuery) {

        PlayerLookupRequest request = PlayerLookupRequest.builder().query(playerQuery).build();

        httpClientHolder.getClient().lookupPlayer(request).thenAccept(response -> {
            if (response.isSuccess() && response.getData() != null) {
                UUID playerUuid = UUID.fromString(response.getData().getMinecraftUuid());
                resolveProfileThenDisplay(actor, response.getData(), playerUuid, playerQuery);
            } else ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
        }).exceptionally(throwable -> {
            CommandUtil.handleException(actor, throwable, localeManager);
            return null;
        });
    }

    private void resolveProfileThenDisplay(CommandActor actor, PlayerLookupResponse.PlayerData data, UUID playerUuid, String playerQuery) {
        StaffProfileLookup.lookupPlayerProfile(httpClientHolder.getClient(), platform, playerQuery).thenAccept(profileResponse -> {
            Account profile = (profileResponse != null && profileResponse.getStatus() == 200)
                    ? profileResponse.getProfile() : null;
            fetchLinkedAndDisplay(actor, data, playerUuid, profile);
        }).exceptionally(profileThrowable -> {
            fetchLinkedAndDisplay(actor, data, playerUuid, null);
            return null;
        });
    }

    private void fetchLinkedAndDisplay(CommandActor actor, PlayerLookupResponse.PlayerData data, UUID playerUuid,
                                       @Nullable Account profile) {
        httpClientHolder.getClient().getLinkedAccounts(playerUuid)
                .thenAccept(linkedResponse -> displayPlayerInfo(actor, data, playerUuid, linkedResponse, profile))
                .exceptionally(linkedThrowable -> {
                    if (linkedThrowable.getCause() instanceof PanelUnavailableException) ChatTextActor.reply(actor, localeManager.text("api_errors.panel_unavailable"));
                    else displayPlayerInfo(actor, data, playerUuid, null, profile);
                    return null;
                });
    }

    private void displayPlayerInfo(CommandActor actor, PlayerLookupResponse.PlayerData data, UUID playerUuid,
                                   @Nullable LinkedAccountsResponse linkedResponse, @Nullable Account profile) {
        Object playerName = localeManager.orUnknown(data.getCurrentUsername());
        List<Note> targetNotes = profile != null ? profile.getNotes() : Collections.emptyList();

        replyIdentity(actor, data, playerName);
        replyPunishmentStatus(actor, playerUuid, profile);
        replyNotesSection(actor, targetNotes);
        replyPunishmentTotal(actor, data);
        replyLinkedAccountsSection(actor, linkedResponse);
        replyTicketTotal(actor, data);
        replyProfileFooter(actor, data, playerName);
    }

    private void replyIdentity(CommandActor actor, PlayerLookupResponse.PlayerData data, Object playerName) {
        ChatTextActor.reply(actor, localeManager.text("print.inspect.header", mapOf("player", playerName)));
        ChatTextActor.reply(actor, localeManager.text("print.inspect.uuid", mapOf("player", playerName, "uuid", data.getMinecraftUuid())));
    }

    private void replyPunishmentStatus(CommandActor actor, UUID playerUuid, @Nullable Account profile) {
        CachedProfile cachedProfile = cache.getPlayerProfile(playerUuid);
        boolean cachedBan = cachedProfile != null && cachedProfile.isBanned();
        MuteSnapshot cachedMutes = cachedProfile != null ? cachedProfile.mutes().active() : MuteSnapshot.none();

        ChatText bannedStatus = standingStatus(cachedBan, profile, Account::hasActiveBan);
        ChatText mutedStatus = cachedMutes.isEmpty()
                ? standingStatus(false, profile, Account::hasActiveMute)
                : localeManager.text("print.inspect.muted_channels", mapOf("status", yesNoStatus(true),
                        "channels", localeManager.muteChannels(cachedMutes.getChat() != null, cachedMutes.getVoice() != null)));
        ChatTextActor.reply(actor, localeManager.text("print.inspect.currently_banned", mapOf("status", bannedStatus)));
        ChatTextActor.reply(actor, localeManager.text("print.inspect.currently_muted", mapOf("status", mutedStatus)));
    }

    private ChatText standingStatus(boolean cached, @Nullable Account profile, Predicate<Account> standing) {
        if (cached) return yesNoStatus(true);
        if (profile == null) return localeManager.text("general.unknown");
        return yesNoStatus(standing.test(profile));
    }

    static String detailStatusKey(PunishmentDetailResponse.PunishmentDetail detail) {
        Map<String, Object> data = detail.getData() != null ? detail.getData() : Collections.emptyMap();
        if (Boolean.TRUE.equals(data.get("pardoned")) || detail.hasModification(Modification.Type::isPardon)) return STATUS_PARDONED;
        if (detail.hasModification(Modification.Type.ROLLBACK::equals)) return STATUS_ROLLED_BACK;
        return detail.isActive() ? STATUS_ACTIVE : STATUS_INACTIVE;
    }

    private ChatText yesNoStatus(boolean value) {
        return PlayerHeadItemBuilder.answer(localeManager, value, !value);
    }

    private void replyNotesSection(CommandActor actor, List<Note> targetNotes) {
        ChatTextActor.reply(actor, localeManager.text("print.inspect.notes_label"));
        if (targetNotes != null && !targetNotes.isEmpty()) {
            int noteOrdinal = 1;
            for (Note note : targetNotes) {
                if (noteOrdinal > MAX_NOTES_DISPLAYED) break;
                ChatTextActor.reply(actor, localeManager.text("print.inspect.note_entry", mapOf("ordinal", String.valueOf(noteOrdinal),
                    "issuer", localeManager.orUnknown(note.getIssuerName())
                ,"text", NoteDisplay.renderedText(localeManager, note))));
                noteOrdinal++;
            }
        } else {
            ChatTextActor.reply(actor, localeManager.text("print.inspect.no_notes"));
        }
    }

    private void replyPunishmentTotal(CommandActor actor, PlayerLookupResponse.PlayerData data) {
        int totalPunishments = 0;
        if (data.getPunishmentStats() != null) totalPunishments = data.getPunishmentStats().getTotalPunishments();
        ChatTextActor.reply(actor, localeManager.text("print.inspect.total_punishments", mapOf("count", String.valueOf(totalPunishments))));
    }

    private void replyLinkedAccountsSection(CommandActor actor, @Nullable LinkedAccountsResponse linkedResponse) {
        ChatTextActor.reply(actor, localeManager.text("print.inspect.linked_accounts_label"));
        if (linkedResponse != null && !linkedResponse.getLinkedAccounts().isEmpty()) {
            int accountOrdinal = 1;
            for (Account account : linkedResponse.getLinkedAccounts()) {
                if (accountOrdinal > MAX_LINKED_ACCOUNTS_DISPLAYED) break;
                ChatTextActor.reply(actor, localeManager.text("print.inspect.linked_account_entry", mapOf(
                    "ordinal", String.valueOf(accountOrdinal),
                    "username", linkedAccountName(account),
                    "status", linkedAccountStatus(account)
                )));
                accountOrdinal++;
            }
            if (linkedResponse.getLinkedAccounts().size() > MAX_LINKED_ACCOUNTS_DISPLAYED)
                ChatTextActor.reply(actor, localeManager.text("print.inspect.linked_account_more", mapOf(
                    "count", String.valueOf(linkedResponse.getLinkedAccounts().size() - MAX_LINKED_ACCOUNTS_DISPLAYED)
                )));
        } else ChatTextActor.reply(actor, localeManager.text("print.inspect.no_linked_accounts"));
    }

    private Object linkedAccountName(Account account) {
        return localeManager.orUnknown(account.currentUsername());
    }

    private ChatText linkedAccountStatus(Account account) {
        boolean accountBanned = account.hasActiveBan();
        boolean accountMuted = account.hasActiveMute();

        if (accountBanned && accountMuted) return localeManager.text("player_lookup.status.banned_and_muted");
        if (accountBanned) return localeManager.text("player_lookup.status.banned");
        if (accountMuted) return localeManager.text("player_lookup.status.muted");
        return localeManager.text("player_lookup.status.no_punishments");
    }

    private void replyTicketTotal(CommandActor actor, PlayerLookupResponse.PlayerData data) {
        int totalTickets = 0;
        if (data.getRecentTickets() != null) totalTickets = data.getRecentTickets().size();
        ChatTextActor.reply(actor, localeManager.text("print.inspect.total_tickets", mapOf("count", String.valueOf(totalTickets))));
    }

    private void replyProfileFooter(CommandActor actor, PlayerLookupResponse.PlayerData data, Object playerName) {
        ChatTextActor.reply(actor, localeManager.text("print.inspect.footer"));

        if (data.getMinecraftUuid() != null) {
            String profileUrl = panelUrl.playerProfile(data.getMinecraftUuid());

            if (!CommandUtil.isConsole(actor)) {
                ChatText profileMessage = ChatText.literal("  ")
                        .append(localeManager.text("print.inspect.web_profile_link")
                                .colored(NamedColor.AQUA)
                                .decorated(Decoration.UNDERLINED)
                                .onClick(TextClick.openUrl(profileUrl))
                                .withHover(localeManager.text("print.inspect.web_profile_hover", mapOf("player", playerName))));
                UUID senderUuid = actor.uniqueId();
                platform.runOnMainThread(() -> platform.sendMessage(senderUuid, profileMessage));
            } else {
                ChatTextActor.reply(actor, localeManager.text("print.inspect.profile_fallback", mapOf("url", profileUrl)));
            }
        }
    }

    private ChatText getPunishmentTypeName(int typeOrdinal) {
        return punishmentTypeCache.getNameByOrdinal(typeOrdinal, localeManager);
    }

}

