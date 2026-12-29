package gg.modl.backend.punishment.enforcement;

public final class TestMuteChannelRules {
    private TestMuteChannelRules() {
    }

    public static MuteChannelRules enforcing(PlayerStatusCalculator statusCalculator) {
        return new MuteChannelRules(statusCalculator, () -> true);
    }
}
