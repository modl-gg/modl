package gg.modl.backend.settings.service;

import gg.modl.backend.settings.data.PunishmentType;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

record PunishmentTypeChange(List<PunishmentType> before, List<PunishmentType> after, boolean written) {
    Optional<PunishmentType> previous(int ordinal) {
        return Optional.ofNullable(PunishmentTypeIndex.byOrdinal(before).get(ordinal));
    }

    Optional<PunishmentType> current(int ordinal) {
        return Optional.ofNullable(PunishmentTypeIndex.byOrdinal(after).get(ordinal));
    }

    Set<Integer> removedOrdinals() {
        Set<Integer> removed = new HashSet<>(PunishmentTypeIndex.byOrdinal(before).keySet());
        removed.removeAll(PunishmentTypeIndex.byOrdinal(after).keySet());
        return Set.copyOf(removed);
    }
}
