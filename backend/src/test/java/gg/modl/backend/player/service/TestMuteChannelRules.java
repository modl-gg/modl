package gg.modl.backend.player.service;

public final class TestMuteChannelRules {
    private TestMuteChannelRules() {
    }

    public static MuteChannelRules enforcing(PlayerStatusCalculator statusCalculator) {
        return new MuteChannelRules(statusCalculator, () -> true);
    }
}
