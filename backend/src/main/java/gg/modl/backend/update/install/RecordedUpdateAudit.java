package gg.modl.backend.update.install;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.LogService;
import gg.modl.backend.server.data.Server;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RecordedUpdateAudit implements UpdateAudit {
    private final LogService log;
    private final AuditActors actors;
    private final InstanceContext instance;

    @Override
    public void record(String description, @Nullable String requestedBy) {
        Server server = instance.instance();
        log.recordStaffAction(server, requestedBy == null ? AuditActor.system() : actors.account(server, requestedBy), description);
    }
}
