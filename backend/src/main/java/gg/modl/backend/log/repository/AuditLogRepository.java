package gg.modl.backend.log.repository;

import gg.modl.backend.audit.data.AuditLog;
import gg.modl.backend.retention.repository.AgeRetainedRecords;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface AuditLogRepository extends AgeRetainedRecords {
    void insert(AuditLog auditLog);

    List<AuditLog> findNewest(@Nullable Long before, int limit);
}
