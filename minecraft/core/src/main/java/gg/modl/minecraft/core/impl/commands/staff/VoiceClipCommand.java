package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.MediaKind;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.service.TicketKind;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.voice.format.VoiceCaptureLimits;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.command.CommandActor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
@Command(VoiceClipCommand.ALIAS_KEY)
@StaffOnly
@RequiresPlayerView
public class VoiceClipCommand {
    public static final String ALIAS_KEY = "voiceclip";

    private static final VoiceClipOutcome FAILED =
            VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final LocaleManager localeManager;
    private final PlayerTargets targets;
    private final String commandAlias;

    public void help(CommandActor actor) {
        for (ChatText line : localeManager.textLines("voiceclip.usage", mapOf("command", commandAlias))) ChatTextActor.reply(actor, line);
    }

    @Subcommand("status")
    @Description("Show whether a player's voice is buffered")
    @RequiresPermission(Permissions.VOICE_CAPTURE)
    public void status(CommandActor actor, @Named("player") PlayerName target) {
        targets.withAccount(actor, target, account -> {
            VoiceCaptureService voice = PluginServices.voice();
            CompletableFuture<VoiceBufferState> state = voice == null
                    ? CompletableFuture.completedFuture(VoiceBufferState.OFF)
                    : voice.bufferState(account.getMinecraftUuid());
            Futures.whenComplete(state, (known, failure) -> reply(actor,
                    "voiceclip.state." + stateKey(known == null ? VoiceBufferState.UNKNOWN : known),
                    mapOf("player", nameOf(account))), platform.getLogger());
        });
    }

    @Subcommand("capture")
    @Description("Capture a player's recent voice into a new ticket")
    @RequiresPermission(Permissions.VOICE_CAPTURE)
    public void capture(CommandActor actor, AuthorizedStaff issuer, @Named("player") PlayerName target,
                        @Named("reason") @ConsumeRemaining String reason) {
        if (issuer.isConsole()) {
            reply(actor, "voiceclip.console_needs_ticket", mapOf("command", commandAlias));
            return;
        }
        start(actor, issuer, target, reason, null);
    }

    @Subcommand("attach")
    @Description("Capture a player's recent voice into an existing ticket")
    @RequiresPermission(Permissions.VOICE_CAPTURE)
    public void attach(CommandActor actor, AuthorizedStaff issuer, @Named("ticket") String ticketId,
                       @Named("player") PlayerName target, @Named("reason") @ConsumeRemaining String reason) {
        String ticket = ticketId.trim();
        if (ticket.isEmpty() || ticket.length() > VoiceCaptureLimits.TICKET_ID_LENGTH) {
            help(actor);
            return;
        }
        start(actor, issuer, target, reason, ticket);
    }

    private void start(CommandActor actor, AuthorizedStaff issuer, PlayerName target, String reason, @Nullable String ticketId) {
        String trimmed = reason.trim();
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > VoiceCaptureLimits.REASON_CODE_POINTS) {
            help(actor);
            return;
        }
        targets.withAccount(actor, target, account -> authorize(actor, issuer, account, trimmed, ticketId));
    }

    private void authorize(CommandActor actor, AuthorizedStaff issuer, Account account, String reason, @Nullable String ticketId) {
        UUID uuid = account.getMinecraftUuid();
        String name = nameOf(account);
        VoiceCaptureService voice = PluginServices.voice();
        if (voice == null) {
            reply(actor, "voiceclip.state.evidence_off", mapOf("player", name));
            return;
        }
        httpClientHolder.getClient().authorizeVoiceCapture(uuid.toString(), reason, ticketId, issuer.actionIssuer())
                .thenAccept(ignored -> capture(actor, issuer, voice, uuid, name, reason, ticketId))
                .exceptionally(failure -> {
                    replyFailure(actor, "voiceclip.error", failure);
                    return null;
                });
    }

    private void capture(CommandActor actor, AuthorizedStaff issuer, VoiceCaptureService voice, UUID target, String name,
                         String reason, @Nullable String ticketId) {
        reply(actor, "voiceclip.capturing", mapOf("player", name));
        List<CompletableFuture<VoiceClipOutcome>> captures =
                voice.captureVoice(VoiceCaptureOrder.staff(target, name, System.currentTimeMillis()));
        Futures.whenComplete(CompletableFuture.allOf(captures.toArray(new CompletableFuture<?>[0])), (done, failure) -> {
            List<VoiceClipOutcome> outcomes = settled(captures);
            List<String> clipIds = capturedClips(outcomes);
            if (clipIds.isEmpty()) {
                reply(actor, VoiceClipRefusals.key(VoiceClipRefusals.mostTelling(outcomes)), mapOf("player", name));
            } else if (ticketId != null) {
                attachTo(actor, ticketId, clipIds, name);
            } else {
                openTicket(actor, issuer, target, name, reason, clipIds);
            }
        }, platform.getLogger());
    }

    private void attachTo(CommandActor actor, String ticketId, List<String> clipIds, String name) {
        httpClientHolder.getClient().attachEvidence(ticketId, MediaKind.VOICE, clipIds)
                .thenAccept(ignored -> reply(actor, "voiceclip.attached", mapOf("player", name, "ticket", ticketId)))
                .exceptionally(failure -> {
                    replyFailure(actor, "voiceclip.error", failure);
                    return null;
                });
    }

    private void openTicket(CommandActor actor, AuthorizedStaff issuer, UUID target, String name, String reason,
                            List<String> clipIds) {
        UUID staff = issuer.uuid();
        CreateTicketRequest request = CreateTicketRequest.builder()
                .type(TicketKind.REPORT.ticketType())
                .creatorUuid(staff == null ? null : staff.toString())
                .creatorName(actor.name())
                .subject(localeManager.text("voiceclip.ticket_subject", mapOf("player", name)).plainText())
                .description(reason)
                .reportedPlayerUuid(target.toString())
                .reportedPlayerName(name)
                .priority(TicketKind.PRIORITY)
                .createdServer(staff == null ? null : platform.getPlayerServer(staff))
                .tags(listOf("voice"))
                .voiceClipIds(clipIds)
                .build();
        httpClientHolder.getClient().createTicket(request)
                .thenAccept(response -> {
                    String created = response.getTicketId();
                    if (response.isSuccess() && created != null) {
                        reply(actor, "voiceclip.ticket_created", mapOf("player", name, "ticket", created));
                    } else {
                        reply(actor, "voiceclip.error", mapOf("error", localeManager.sanitizeErrorMessage(response.getMessage())));
                    }
                })
                .exceptionally(failure -> {
                    replyFailure(actor, "voiceclip.error", failure);
                    return null;
                });
    }

    static List<VoiceClipOutcome> settled(List<CompletableFuture<VoiceClipOutcome>> captures) {
        List<VoiceClipOutcome> outcomes = new ArrayList<>();
        for (CompletableFuture<VoiceClipOutcome> capture : captures) {
            outcomes.add(capture.isCompletedExceptionally() ? FAILED : capture.getNow(FAILED));
        }
        return outcomes;
    }

    static List<String> capturedClips(List<VoiceClipOutcome> outcomes) {
        List<String> clipIds = new ArrayList<>();
        for (VoiceClipOutcome outcome : outcomes) {
            String clipId = outcome.getClipId();
            if (clipId != null && !clipIds.contains(clipId)) clipIds.add(clipId);
        }
        return clipIds;
    }

    static String stateKey(VoiceBufferState state) {
        switch (state) {
            case OFF:
                return "evidence_off";
            case EXEMPT:
                return "exempt";
            case NOT_BUFFERED:
                return "not_buffered";
            case BUFFERED:
                return "buffered";
            case UNKNOWN:
                return "unknown";
            default:
                throw new IllegalArgumentException("Unknown buffer state " + state);
        }
    }

    private static String nameOf(Account account) {
        return account.currentUsernameOr(account.getMinecraftUuid().toString());
    }

    private void reply(CommandActor actor, String key, Map<String, ?> placeholders) {
        platform.runOnMainThread(() -> ChatTextActor.reply(actor, localeManager.text(key, placeholders)));
    }

    private void replyFailure(CommandActor actor, String key, Throwable failure) {
        platform.runOnMainThread(() -> ChatTextActor.reply(actor, ApiFailures.describe(localeManager, key, failure)));
    }
}
