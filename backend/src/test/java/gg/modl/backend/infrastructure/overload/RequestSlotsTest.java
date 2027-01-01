package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class RequestSlotsTest {
    private static final ClientNetwork ATTACKER = ClientNetwork.identifiedBy("203.0.113.9");
    private static final ClientNetwork VISITOR = ClientNetwork.identifiedBy("198.51.100.4");

    private final RequestSlots slots = new RequestSlots(Duration.ZERO);

    @Test
    void oneNetworkCannotTakeEverySlot() throws InterruptedException {
        fill(RequestLane.PUBLIC, ATTACKER, RequestLane.PUBLIC.getSlotsPerNetwork());

        assertThat(slots.enter(RequestLane.PUBLIC, ATTACKER)).isEmpty();
        assertThat(slots.enter(RequestLane.PUBLIC, VISITOR)).isPresent();
    }

    @Test
    void oneIpv6SiteCountsAsOneNetwork() throws InterruptedException {
        for (int network = 0; network < RequestLane.PUBLIC.getSlotsPerNetwork(); network++) {
            fill(RequestLane.PUBLIC, ClientNetwork.identifiedBy(ClientNetworks.keyOf("2001:db8:7:" + network + "::1")), 1);
        }

        assertThat(slots.enter(RequestLane.PUBLIC, ClientNetwork.identifiedBy(ClientNetworks.keyOf("2001:db8:7:ff::1")))).isEmpty();
        assertThat(slots.enter(RequestLane.PUBLIC, ClientNetwork.identifiedBy(ClientNetworks.keyOf("2001:db8:8::1")))).isPresent();
    }

    @Test
    void strangersOnEveryNetworkLeaveTheOtherLanesFree() throws InterruptedException {
        for (int network = 0; network < RequestLane.PUBLIC.getSlots(); network++) {
            fill(RequestLane.PUBLIC, ClientNetwork.identifiedBy("network-" + network), 1);
        }

        assertThat(slots.enter(RequestLane.PUBLIC, VISITOR)).isEmpty();
        assertThat(slots.enter(RequestLane.LOGIN, VISITOR)).isPresent();
        assertThat(slots.enter(RequestLane.PLUGIN, VISITOR)).isPresent();
        assertThat(slots.enter(RequestLane.PANEL, VISITOR)).isPresent();
    }

    @Test
    void clientsBehindAnUnknownProxyShareOnlyTheLane() throws InterruptedException {
        ClientNetwork proxy = ClientNetwork.unidentifiedBehind("172.17.0.1");

        fill(RequestLane.PUBLIC, proxy, RequestLane.PUBLIC.getSlots());

        assertThat(slots.enter(RequestLane.PUBLIC, proxy)).isEmpty();
    }

    @Test
    void aSlotIsFreeAgainAfterTheRequest() throws InterruptedException {
        List<RequestSlots.Slot> taken = fill(RequestLane.PUBLIC, ATTACKER, RequestLane.PUBLIC.getSlotsPerNetwork());

        taken.getFirst().close();

        assertThat(slots.enter(RequestLane.PUBLIC, ATTACKER)).isPresent();
    }

    @Test
    void aRefusedRequestLeavesNothingBehind() throws InterruptedException {
        List<RequestSlots.Slot> taken = new ArrayList<>();
        for (int network = 0; network < RequestLane.PUBLIC.getSlots(); network++) {
            taken.addAll(fill(RequestLane.PUBLIC, ClientNetwork.identifiedBy("network-" + network), 1));
        }
        for (int attempt = 0; attempt < RequestLane.PUBLIC.getSlotsPerNetwork() * 2; attempt++) {
            assertThat(slots.enter(RequestLane.PUBLIC, VISITOR)).isEmpty();
        }

        taken.forEach(RequestSlots.Slot::close);

        fill(RequestLane.PUBLIC, VISITOR, RequestLane.PUBLIC.getSlotsPerNetwork());
    }

    @Test
    void oneAccountCannotTakeEverySlot() throws InterruptedException {
        for (int request = 0; request < RequestSlots.SLOTS_PER_ACCOUNT; request++) {
            assertThat(slots.enterAccount("helper@example.com")).isPresent();
        }

        assertThat(slots.enterAccount("helper@example.com")).isEmpty();
        assertThat(slots.enterAccount("admin@example.com")).isPresent();
    }

    @Test
    void aBurstWaitsForAFreeSlot() throws Exception {
        RequestSlots patient = new RequestSlots(Duration.ofMinutes(1));
        List<RequestSlots.Slot> taken = new ArrayList<>();
        for (int request = 0; request < RequestSlots.SLOTS_PER_ACCOUNT; request++) {
            taken.add(patient.enterAccount("helper@example.com").orElseThrow());
        }
        CompletableFuture<Optional<RequestSlots.Slot>> waiting = new CompletableFuture<>();
        Thread.ofVirtual().start(() -> {
            try {
                waiting.complete(patient.enterAccount("helper@example.com"));
            } catch (InterruptedException interrupted) {
                waiting.completeExceptionally(interrupted);
            }
        });

        taken.getFirst().close();

        assertThat(waiting.get()).isPresent();
    }

    @Test
    void moreWaitingThanRunningIsRefusedAtOnce() throws Exception {
        RequestSlots patient = new RequestSlots(Duration.ofMinutes(1));
        ClientNetwork proxy = ClientNetwork.unidentifiedBehind("172.17.0.1");
        CompletableFuture<Void> refused = new CompletableFuture<>();
        for (int request = 0; request <= RequestLane.PUBLIC.getSlots() * 2; request++) {
            Thread.ofVirtual().start(() -> {
                try {
                    if (patient.enter(RequestLane.PUBLIC, proxy).isEmpty()) {
                        refused.complete(null);
                    }
                } catch (InterruptedException interrupted) {
                    refused.completeExceptionally(interrupted);
                }
            });
        }

        refused.get(20, TimeUnit.SECONDS);
    }

    private List<RequestSlots.Slot> fill(RequestLane lane, ClientNetwork network, int count) throws InterruptedException {
        List<RequestSlots.Slot> taken = new ArrayList<>();
        for (int request = 0; request < count; request++) {
            taken.add(slots.enter(lane, network).orElseThrow());
        }
        return taken;
    }
}
