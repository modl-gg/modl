package gg.modl.backend.voice.service;

public interface PlayerPlacements {
    boolean placedOn(String playerUuid, String serverName);

    boolean recentlyPlacedOn(String playerUuid, String serverName);
}
