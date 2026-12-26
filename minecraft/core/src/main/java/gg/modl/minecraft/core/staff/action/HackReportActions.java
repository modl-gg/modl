package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CooldownReservation;
import gg.modl.minecraft.core.evidence.EvidenceCaptureCoordinator;
import gg.modl.minecraft.core.evidence.EvidenceCaptureCoordinator.Gathering;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.service.ReportTicket;
import gg.modl.minecraft.core.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public final class HackReportActions {
    public static final StaffRequirement REQUIREMENT = StaffRequirement.builder()
            .playerOnly(true)
            .build();

    private static final String CHEATING_TAG = "cheating";

    private final StaffActionContext context;
    private final TicketService tickets;
    private final Supplier<@Nullable ReplayService> replays;
    private final EvidenceCaptureCoordinator evidenceCaptures;

    public void report(StaffActor actor, AbstractPlayer target, @Nullable String details) {
        Platform platform = context.getPlatform();
        AbstractPlayer reporter = platform.getAbstractPlayer(actor.uuid());
        if (reporter == null) {
            context.reply(actor, "general.player_not_found");
            return;
        }
        if (tickets.denySelfReport(actor.commandActor(), reporter, target)) return;

        ReportTicket ticket = ReportTicket.builder()
                .reporter(reporter)
                .target(target)
                .subject(context.getLocaleManager().text("menus.report_actions.hack_report_subject",
                        mapOf("player", target.getUsername())).plainText())
                .tag(CHEATING_TAG)
                .details(details == null || details.isEmpty() ? null : details)
                .createdServer(platform.getPlayerServer(actor.uuid()))
                .build();
        CooldownReservation reservation = tickets.startReport(actor.uuid(), actor::reply, ticket);
        if (reservation == null) return;

        Gathering evidence = evidenceCaptures.gather(captureReplay(target), Collections.emptyList());
        tickets.submitReport(actor.uuid(), actor::reply, ticket, reservation, evidence.ready(), evidence::ticketCreated);
    }

    private CompletableFuture<@Nullable String> captureReplay(AbstractPlayer target) {
        ReplayService replayService = replays.get();
        if (replayService == null || !replayService.shouldAttemptCapture(target.getUuid())) {
            return CompletableFuture.completedFuture(null);
        }
        return replayService.captureReplay(target.getUuid(), target.getUsername());
    }
}
