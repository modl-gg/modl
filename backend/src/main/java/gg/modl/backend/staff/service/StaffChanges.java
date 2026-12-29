package gg.modl.backend.staff.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.server.service.ServerTimestampService;
import gg.modl.proto.modl.v1.PanelResource;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaffChanges {
    private final UnitOfWork unitOfWork;
    private final StaffLookupCache staffLookupCache;
    private final ServerTimestampService serverTimestampService;
    private final RealtimeEventPublisher realtimeEventPublisher;

    void profileChanged(Server server, String... emails) {
        List<String> changedEmails = List.of(emails);
        unitOfWork.afterCommit(() -> {
            changedEmails.forEach(email -> staffLookupCache.evict(server, email));
            refreshPanels(server);
        });
    }

    void accessChanged(Server server, String email) {
        profileChanged(server, email);
        serverTimestampService.updateStaffPermissionsTimestamp(server);
    }

    void invitationsChanged(Server server) {
        unitOfWork.afterCommit(() -> refreshPanels(server));
    }

    private void refreshPanels(Server server) {
        realtimeEventPublisher.invalidatePanel(server, PanelResource.PANEL_RESOURCE_STAFF);
    }
}
