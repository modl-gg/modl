package gg.modl.backend.log.service;

import gg.modl.backend.audit.data.AuditLog;
import gg.modl.backend.database.StorableText;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.log.dto.response.SystemLogResponse;
import gg.modl.backend.log.repository.AuditLogRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LogService {
    private static final int MAX_LIMIT = 500;
    private static final String LEVEL_MODERATION = "moderation";
    private static final String LEVEL_INFO = "info";

    private final AuditLogRepository auditLogRepository;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public List<SystemLogResponse> getLogs(Server server, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_LIMIT));
        return auditLogRepository.findRecent(safeLimit).stream()
            .map(entry -> new SystemLogResponse(
                entry.getId(),
                entry.getDescription(),
                entry.getLevel(),
                entry.getSource(),
                entry.getCreated()
            ))
            .toList();
    }

    public void recordModerationAction(Server server, AuditActor actor, String description) {
        record(actor, description, LEVEL_MODERATION);
    }

    public void recordStaffAction(Server server, AuditActor actor, String description) {
        record(actor, description, LEVEL_INFO);
    }

    private void record(AuditActor actor, String description, String level) {
        AuditLog entry = AuditLog.builder()
            .description(StorableText.strip(description))
            .level(level)
            .source(StorableText.strip(actor.displayName()))
            .created(clock.instant())
            .build();
        unitOfWork.write(() -> auditLogRepository.insert(entry));
    }
}
