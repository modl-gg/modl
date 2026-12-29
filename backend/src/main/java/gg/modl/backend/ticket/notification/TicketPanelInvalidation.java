package gg.modl.backend.ticket.notification;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PanelResource;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketPanelInvalidation {
    private final UnitOfWork unitOfWork;
    private final RealtimeEventPublisher realtimeEventPublisher;

    public void afterCommit(Server server) {
        unitOfWork.afterCommit(() -> realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS));
    }

    public void afterCommit(Server server, String ticketId) {
        unitOfWork.afterCommit(() ->
            realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_TICKETS, ticketId));
    }
}
