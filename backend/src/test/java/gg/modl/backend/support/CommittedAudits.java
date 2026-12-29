package gg.modl.backend.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.PanelActionAuditor;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;

public final class CommittedAudits {
    private final PanelActionAuditor auditor = mock(PanelActionAuditor.class);
    private final List<Entry> entries = new CopyOnWriteArrayList<>();

    private CommittedAudits(UnitOfWork unitOfWork) {
        doAnswer(call -> {
            Entry entry = new Entry(call.getArgument(1), call.getArgument(2));
            unitOfWork.write(() -> unitOfWork.afterCommit(() -> entries.add(entry)));
            return null;
        }).when(auditor).recordStaffAction(any(), any(), any());
    }

    public static CommittedAudits in(UnitOfWork unitOfWork) {
        return new CommittedAudits(unitOfWork);
    }

    public PanelActionAuditor auditor() {
        return auditor;
    }

    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    public List<String> descriptions() {
        return entries.stream().map(Entry::description).toList();
    }

    public record Entry(@Nullable String actorEmail, String description) {
    }
}
