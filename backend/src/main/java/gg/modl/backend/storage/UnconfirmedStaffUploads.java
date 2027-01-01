package gg.modl.backend.storage;

import gg.modl.backend.storage.repository.PrefixUsage;
import gg.modl.backend.storage.repository.StorageReservation;
import gg.modl.backend.storage.repository.StorageReservationRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class UnconfirmedStaffUploads {
    private final StorageReservationRepository reservations;
    private final Map<String, Set<String>> keysByAccount = new HashMap<>();

    PrefixUsage of(String account) {
        List<StorageReservation> unconfirmed = reservations.findAll(keysByAccount.getOrDefault(account, Set.of()));
        keysByAccount.put(account, unconfirmed.stream().map(StorageReservation::key).collect(Collectors.toCollection(HashSet::new)));
        return new PrefixUsage(unconfirmed.size(), unconfirmed.stream().mapToLong(StorageReservation::bytes).sum());
    }

    void add(String account, String key) {
        keysByAccount.computeIfAbsent(account, unused -> new HashSet<>()).add(key);
    }
}
