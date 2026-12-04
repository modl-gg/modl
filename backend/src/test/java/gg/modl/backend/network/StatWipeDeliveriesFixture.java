package gg.modl.backend.network;

import java.time.Clock;
import java.util.List;

public final class StatWipeDeliveriesFixture {
    private StatWipeDeliveriesFixture() {
    }

    public static StatWipeDeliveries deliveredTo(Clock clock, String punishmentId, String... serverNames) {
        StatWipeDeliveries deliveries = new StatWipeDeliveries(clock);
        deliveries.delivered(punishmentId, List.of(serverNames));
        return deliveries;
    }
}
