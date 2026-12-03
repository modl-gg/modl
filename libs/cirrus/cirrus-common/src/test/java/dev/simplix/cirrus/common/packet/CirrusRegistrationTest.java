package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.EventManager;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.exception.PacketProcessException;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import dev.simplix.cirrus.common.CirrusRegistration;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.RunSyncService;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CirrusRegistrationTest {

    private static final UUID PLAYER = UUID.fromString("55555555-5555-5555-5555-555555555555");

    @BeforeEach
    void setUpPacketEventsApi() {
        PacketEvents.setAPI(new TestPacketEventsApi());
    }

    @AfterEach
    void clearPacketEventsApi() {
        PacketEvents.setAPI(null);
    }

    @Test
    void closingUnregistersThePacketListenerAndRunsEveryStepOnce() throws Exception {
        CountingListener listener = new CountingListener();
        AtomicInteger cancelledTasks = new AtomicInteger();
        CirrusRegistration registration = new CirrusRegistration();
        registration.onClose(cancelledTasks::incrementAndGet);
        registration.registerPacketListener(listener);
        EventManager eventManager = PacketEvents.getAPI().getEventManager();

        eventManager.callEvent(new TestPacketReceiveEvent());
        registration.close();
        registration.close();
        eventManager.callEvent(new TestPacketReceiveEvent());

        assertEquals(1, listener.received.get());
        assertEquals(1, cancelledTasks.get());
    }

    @Test
    void closingRemovesOnlyTheServicesItRegistered() {
        CirrusRegistration registration = new CirrusRegistration();
        RunSyncService registered = Runnable::run;
        RunSyncService replacement = runnable -> runnable.run();
        registration.registerService(RunSyncService.class, registered);
        CirrusServiceRegistry.register(RunSyncService.class, replacement);

        registration.close();

        assertSame(replacement, CirrusServiceRegistry.get(RunSyncService.class));
        CirrusServiceRegistry.unregister(RunSyncService.class, replacement);
    }

    @Test
    void aClosedRegistrationRefusesNewSteps() {
        CirrusRegistration registration = new CirrusRegistration();
        registration.close();

        assertThrows(IllegalStateException.class, () -> registration.onClose(() -> { }));
    }

    private static final class CountingListener extends PacketListenerAbstract {

        private final AtomicInteger received = new AtomicInteger();

        @Override
        public void onPacketReceive(PacketReceiveEvent event) {
            received.incrementAndGet();
        }
    }

    private static final class TestPacketReceiveEvent extends PacketReceiveEvent {

        private TestPacketReceiveEvent() throws PacketProcessException {
            super(0, (PacketTypeCommon) null, ServerVersion.V_1_21_4, null, TestUsers.withUuid(PLAYER), null, new Object());
        }
    }
}
