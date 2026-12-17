package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.connection.PanelUrl;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.PunishmentIds;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.AddPunishmentEvidenceRequest;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse.PunishmentDetail;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.impl.menus.inspect.ModifyPunishmentMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentDetailLookup;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.CommandUtil;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class PunishmentActionCommand {
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PanelUrl panelUrl;

    @Command("punishment_action")
    @StaffOnly
    public void punishmentAction(CommandActor actor, String action, String punishmentId) {
        if (CommandUtil.isConsole(actor)) {
            ChatTextActor.reply(actor, localeManager.text("general.gui_requires_player"));
            return;
        }

        if (!PunishmentIds.isWellFormed(punishmentId)) {
            ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.not_found", mapOf("id", punishmentId)));
            return;
        }

        if ("modify".equals(action)) {
            if (!platform.areMenusAvailable()) {
                ChatTextActor.reply(actor, localeManager.text("general.gui_unavailable"));
                return;
            }
            openModifyMenu(actor, punishmentId);
        } else if ("link-evidence".equals(action)) {
            promptLinkEvidence(actor, punishmentId);
        } else if ("upload-evidence".equals(action)) {
            openUploadPage(actor, punishmentId);
        } else {
            ChatTextActor.reply(actor, localeManager.text("punishment_action.unknown_action", mapOf("action", action)));
        }
    }

    private void openModifyMenu(CommandActor actor, String punishmentId) {
        ModlHttpClient httpClient = httpClientHolder.getClient();

        PunishmentDetailLookup.find(httpClient, punishmentId).<Void>thenCompose(found -> {
            if (!found.isPresent()) {
                ChatTextActor.reply(actor, localeManager.text("print.punishment_detail.not_found", mapOf("id", punishmentId)));
                return CompletableFuture.<Void>completedFuture(null);
            }

            PunishmentDetail detail = found.get();
            UUID playerUuid = UUID.fromString(detail.getPlayerUuid());
            return httpClient.getPlayerProfile(playerUuid).thenAccept(profileResponse -> {
                if (profileResponse.getStatus() != 200) {
                    ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
                    return;
                }
                displayModifyMenu(actor, InspectContext.of(profileResponse), detail.toPunishment());
            });
        }).exceptionally(throwable ->
                CommandUtil.handleException(actor, throwable, localeManager, PunishmentDetailLookup.LOAD_FAILED_KEY));
    }

    private void displayModifyMenu(CommandActor actor, InspectContext target, Punishment punishment) {
        UUID senderUuid = actor.uniqueId();
        String senderName = CommandUtil.resolveSenderName(senderUuid, cache, platform);
        ModifyPunishmentMenu menu = new ModifyPunishmentMenu(
            platform, httpClientHolder.getClient(), senderUuid, senderName, target, punishment, null, null
        );
        platform.runOnMainThread(() -> {
            CirrusPlayerWrapper player = platform.getPlayerWrapper(senderUuid);
            if (player != null) menu.display(player);
        });
    }

    private void promptLinkEvidence(CommandActor actor, String punishmentId) {
        UUID senderUuid = actor.uniqueId();
        String senderName = CommandUtil.resolveSenderName(senderUuid, cache, platform);
        new StaffViewer(platform, senderUuid).prompt(StaffRequirements.MANAGE_PUNISHMENT_EVIDENCE,
                localeManager.getMessage("punishment_action.enter_evidence_url", mapOf("id", punishmentId)),
                (issuer, url) -> {
                    if (url == null || url.trim().isEmpty()) {
                        platform.sendMessage(senderUuid, localeManager.text("punishment_action.no_url"));
                        return;
                    }

                    AddPunishmentEvidenceRequest request = new AddPunishmentEvidenceRequest(
                            punishmentId, senderName, issuer.actionIssuer(), url
                    );

                    httpClientHolder.getClient().addPunishmentEvidence(request).thenAccept(v -> platform.sendMessage(senderUuid, localeManager.text("punishment_action.evidence_linked", mapOf("id", punishmentId)))).exceptionally(throwable -> {
                        platform.sendMessage(senderUuid,
                                ApiFailures.describe(localeManager, "punishment_action.evidence_link_failed", throwable));
                        return null;
                    });
                },
                () -> platform.sendMessage(senderUuid, localeManager.text("punishment_action.evidence_cancelled"))
        );
    }

    private void openUploadPage(CommandActor actor, String punishmentId) {
        UUID senderUuid = actor.uniqueId();
        new StaffViewer(platform, senderUuid).authorizeAs(StaffRequirements.MANAGE_PUNISHMENT_EVIDENCE)
                .ifPresent(issuer -> requestUploadPage(actor, punishmentId, issuer));
    }

    private void requestUploadPage(CommandActor actor, String punishmentId, AuthorizedStaff issuer) {
        UUID senderUuid = actor.uniqueId();
        String senderName = CommandUtil.resolveSenderName(senderUuid, cache, platform);

        ChatTextActor.reply(actor, localeManager.text("punishment_action.generating_upload"));

        httpClientHolder.getClient().createEvidenceUploadToken(punishmentId, senderName, issuer.actionIssuer()).thenAccept(response -> {
            if (!response.isSuccess() || response.getToken() == null) {
                ChatTextActor.reply(actor, localeManager.text("punishment_action.upload_failed"));
                return;
            }

            String uploadUrl = panelUrl.evidenceUpload(response.getToken());
            ChatText link = localeManager.text("punishment_action.upload_link")
                    .colored(NamedColor.GREEN)
                    .decorated(Decoration.UNDERLINED)
                    .decorated(Decoration.BOLD)
                    .onClick(TextClick.openUrl(uploadUrl))
                    .withHover(localeManager.text("punishment_action.upload_link_hover"));

            platform.runOnMainThread(() -> platform.sendMessage(senderUuid, link));
        }).exceptionally(throwable -> {
            ChatTextActor.reply(actor, localeManager.text("punishment_action.upload_failed"));
            return null;
        });
    }
}

