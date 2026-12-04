package gg.modl.backend.hostedimport.service;

import gg.modl.backend.hostedimport.mapping.StaffPlan;
import java.util.List;
import java.util.OptionalInt;

public record StaffPage(List<StaffPlan.Candidate> candidates, int offset, int total) {
    public StaffPage {
        candidates = List.copyOf(candidates);
    }

    static StaffPage of(List<StaffPlan.Candidate> all, int offset, int pageSize) {
        int from = Math.clamp(offset, 0, all.size());
        return new StaffPage(all.subList(from, Math.min(all.size(), from + pageSize)), from, all.size());
    }

    public OptionalInt nextOffset() {
        int next = offset + candidates.size();
        return next < total ? OptionalInt.of(next) : OptionalInt.empty();
    }
}
