package gg.modl.backend.ai.capability;

import java.util.Optional;

public interface ScopeRecords<D extends ScopeRecords<D>> {
    Optional<RecordedScope> scope(String providerId);

    D withScope(String providerId, RecordedScope scope);
}
