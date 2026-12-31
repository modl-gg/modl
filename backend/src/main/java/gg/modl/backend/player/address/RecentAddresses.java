package gg.modl.backend.player.address;

public record RecentAddresses(int players, int onCrowdedAddresses) {
    static final int FEWEST_PLAYERS = 20;
    private static final double NEARLY_ALL = 0.9;

    public boolean hidePlayers() {
        return players >= FEWEST_PLAYERS && onCrowdedAddresses >= players * NEARLY_ALL;
    }
}
