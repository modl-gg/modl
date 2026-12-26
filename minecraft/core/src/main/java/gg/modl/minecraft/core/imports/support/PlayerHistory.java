package gg.modl.minecraft.core.imports.support;

import gg.modl.minecraft.core.imports.source.SourcePlayer;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PlayerHistory {
    private final Map<String, Sightings> names = new LinkedHashMap<>();
    private final Map<String, Sightings> addresses = new LinkedHashMap<>();
    private final List<SourcePunishment> punishments = new ArrayList<>();

    public static Map<String, SourcePlayer> toPlayers(Map<String, PlayerHistory> histories,
                                                      Map<String, List<SourcePunishment>> byOwner) {
        Map<String, SourcePlayer> players = new HashMap<>();
        histories.forEach((uuid, history) -> {
            List<SourcePunishment> owned = byOwner.remove(uuid);
            if (owned != null) owned.forEach(history::punished);
            players.put(uuid, history.toPlayer(uuid));
        });
        return players;
    }

    public void seen(@Nullable String name, @Nullable String address, long at) {
        count(names, name, at);
        count(addresses, address, at);
    }

    private static void count(Map<String, Sightings> sightings, @Nullable String value, long at) {
        if (value == null || value.trim().isEmpty()) return;
        sightings.computeIfAbsent(value.trim(), unseen -> new Sightings(at)).add(at);
    }

    public void punished(SourcePunishment punishment) {
        punishments.add(punishment);
    }

    public SourcePlayer toPlayer(String uuid) {
        List<SourcePlayer.Username> usernames = new ArrayList<>();
        names.forEach((name, seen) -> usernames.add(new SourcePlayer.Username(name, seen.first, seen.last)));
        usernames.sort(Comparator.comparingLong(SourcePlayer.Username::getLastSeenAt));
        List<SourcePlayer.Address> used = new ArrayList<>();
        addresses.forEach((ip, seen) -> used.add(new SourcePlayer.Address(ip, seen.first, seen.last, seen.count)));
        List<SourcePunishment> sorted = new ArrayList<>(punishments);
        sorted.sort(Comparator.comparingLong(SourcePunishment::getIssuedAt));
        return new SourcePlayer(uuid, usernames, used, sorted);
    }

    private static final class Sightings {
        private long first;
        private long last;
        private long count = 1;

        private Sightings(long at) {
            this.first = at;
            this.last = at;
        }

        private void add(long at) {
            if (at == first || at == last) return;
            first = Math.min(first, at);
            last = Math.max(last, at);
            count++;
        }
    }
}
