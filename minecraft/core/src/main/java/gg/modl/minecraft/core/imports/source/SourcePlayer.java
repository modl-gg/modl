package gg.modl.minecraft.core.imports.source;

import lombok.Value;

import java.util.List;

@Value
public class SourcePlayer {
    String uuid;
    List<Username> usernames;
    List<Address> addresses;
    List<SourcePunishment> punishments;

    public boolean hasHistory() {
        return !usernames.isEmpty() || !addresses.isEmpty();
    }

    @Value
    public static class Username {
        String name;
        long firstSeenAt;
        long lastSeenAt;
    }

    @Value
    public static class Address {
        String ip;
        long firstSeenAt;
        long lastSeenAt;
        long sightings;
    }
}
