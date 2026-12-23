package gg.modl.backend.serverkey.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.MediaAttachRule;
import gg.modl.backend.replay.util.ReplayReferenceUtil;
import gg.modl.backend.serverkey.ServerKeyErrors;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MemberRequestPolicy {
    static final String TICKET_REFUSED =
        "A server behind a proxy may only file automated anticheat player reports";
    static final String REPLAY_REFUSED =
        "A server behind a proxy may only attach a replay of the player it reports";

    private final MediaAttachRule attachRule;

    public MinecraftCreateTicketRequest admitTicket(HttpServletRequest httpRequest, MinecraftCreateTicketRequest request) {
        Optional<MinecraftCredential> member = memberCredential(httpRequest);
        if (member.isEmpty()) {
            return request;
        }
        if (!isAnticheatReport(request)) {
            throw new ForbiddenException(TICKET_REFUSED, ServerKeyErrors.SCOPE);
        }
        if (request.replayUrl() != null && !isReplayOfReportedPlayer(request.replayUrl(), request.reportedPlayerUuid(), member.get())) {
            throw new ForbiddenException(REPLAY_REFUSED, ServerKeyErrors.SCOPE);
        }
        return new MinecraftCreateTicketRequest(
            request.creatorUuid(),
            request.creatorName(),
            request.type(),
            request.subject(),
            request.description(),
            request.reportedPlayerUuid(),
            request.reportedPlayerName(),
            null,
            List.of(),
            TicketPriority.NORMAL.getId(),
            member.get().keyName(),
            request.replayUrl(),
            request.automatedSource()
        );
    }

    private boolean isReplayOfReportedPlayer(String replayUrl, @Nullable String reportedPlayerUuid, MinecraftCredential member) {
        String replayId = ReplayReferenceUtil.extractReplayId(replayUrl);
        return replayId != null && attachRule.admits(MediaKind.REPLAY, replayId, reportedPlayerUuid, Optional.of(member));
    }

    public Optional<MinecraftCredential> member(HttpServletRequest httpRequest) {
        return memberCredential(httpRequest);
    }

    private static boolean isAnticheatReport(MinecraftCreateTicketRequest request) {
        return isPlayerReport(request.type())
            && request.automatedSource() != null
            && request.reportedPlayerUuid() != null
            && request.creatorUuid() == null;
    }

    private static boolean isPlayerReport(String type) {
        return TicketCategory.find(type).filter(category -> category == TicketCategory.PLAYER).isPresent();
    }

    private static Optional<MinecraftCredential> memberCredential(HttpServletRequest httpRequest) {
        return httpRequest.getAttribute(RequestAttribute.MINECRAFT_CREDENTIAL) instanceof MinecraftCredential credential
            && credential.isMemberOnly()
            ? Optional.of(credential)
            : Optional.empty();
    }
}
