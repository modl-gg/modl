package gg.modl.backend.log.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import gg.modl.backend.audit.data.AuditLog;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ObservedAuditLogRepositoryTest {
    private final JooqAuditLogRepository delegate = mock(JooqAuditLogRepository.class);
    private final UnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final List<AuditLog> observed = new ArrayList<>();
    private final ObservedAuditLogRepository repository =
        new ObservedAuditLogRepository(delegate, unitOfWork, List.of(observed::add));

    @Test
    void observersHearOfAnEntryOnlyAfterItsUnitCommits() {
        AuditLog entry = AuditLog.builder().source("Mod").description("Ban issued").build();

        unitOfWork.write(() -> {
            repository.insert(entry);
            verify(delegate).insert(entry);
            assertThat(observed).isEmpty();
        });

        assertThat(observed).containsExactly(entry);
    }

    @Test
    void aRolledBackUnitIsNeverReported() {
        IllegalStateException failure = new IllegalStateException("the unit fails");

        assertThatThrownBy(() -> unitOfWork.write(() -> {
            repository.insert(AuditLog.builder().source("Mod").description("Ban issued").build());
            throw failure;
        })).isSameAs(failure);

        assertThat(observed).isEmpty();
    }
}
