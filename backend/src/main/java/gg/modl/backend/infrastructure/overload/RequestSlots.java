package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class RequestSlots {
    static final int SLOTS_PER_ACCOUNT = 12;
    private static final Duration PATIENCE = Duration.ofSeconds(5);

    private final Duration patience;
    private final KeyedSlots<RequestLane> lanes = new KeyedSlots<>();
    private final KeyedSlots<NetworkLane> networks = new KeyedSlots<>();
    private final KeyedSlots<String> accounts = new KeyedSlots<>();

    @Autowired
    public RequestSlots() {
        this(PATIENCE);
    }

    RequestSlots(Duration patience) {
        this.patience = patience;
    }

    Optional<Slot> enter(RequestLane lane, ClientNetwork network) throws InterruptedException {
        if (!network.identified()) {
            return enter(lane);
        }
        NetworkLane networkLane = new NetworkLane(lane, ClientNetworks.siteOf(network.key()));
        if (!networks.acquire(networkLane, lane.getSlotsPerNetwork(), patience)) {
            return Optional.empty();
        }
        Optional<Slot> entered = Optional.empty();
        try {
            entered = enter(lane);
        } finally {
            if (entered.isEmpty()) {
                networks.release(networkLane);
            }
        }
        return entered.map(slot -> () -> {
            slot.close();
            networks.release(networkLane);
        });
    }

    Optional<Slot> enterAccount(String account) throws InterruptedException {
        return accounts.acquire(account, SLOTS_PER_ACCOUNT, patience)
            ? Optional.of(() -> accounts.release(account))
            : Optional.empty();
    }

    private Optional<Slot> enter(RequestLane lane) throws InterruptedException {
        return lanes.acquire(lane, lane.getSlots(), patience) ? Optional.of(() -> lanes.release(lane)) : Optional.empty();
    }

    @FunctionalInterface
    interface Slot extends AutoCloseable {
        @Override
        void close();
    }

    private record NetworkLane(RequestLane lane, String network) {
    }
}
