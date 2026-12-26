package gg.modl.backend.status;

import java.util.List;
import java.util.Set;

public interface StatusContributor {
    Set<StatusItem> items();

    List<StatusFact> facts();
}
