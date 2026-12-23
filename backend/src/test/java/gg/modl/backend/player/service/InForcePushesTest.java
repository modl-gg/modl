package gg.modl.backend.player.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class InForcePushesTest {
    private static final String PLAYER_ID = "player0000000001";

    private final DirectUnitOfWork unitOfWork = new DirectUnitOfWork();
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final PunishmentRealtimePublisher realtime = mock(PunishmentRealtimePublisher.class);
    private final Server server = mock(Server.class);
    private final AtomicReference<List<Punishment>> stored = new AtomicReference<>(List.of());
    private final InForcePushes pushes = new InForcePushes(unitOfWork,
        Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC), punishments, realtime);

    InForcePushesTest() {
        when(punishments.findEnforcementRelevant(eq(PLAYER_ID), any())).thenAnswer(call -> stored.get());
    }

    @Test
    void eachPushCarriesThePlayerStateCommittedWhenItIsSentNotWhenItsUnitRan() {
        PunishmentRecord changed = record("MUTE0001");
        List<Punishment> voiceOff = List.of(punishment("MUTE0001"));
        List<Punishment> voiceOn = List.of(punishment("MUTE0001"));

        unitOfWork.write(() -> {
            pushes.publishAfterCommit(server, changed);
            stored.set(voiceOff);
        });
        unitOfWork.write(() -> {
            stored.set(voiceOn);
            pushes.publishAfterCommit(server, changed);
        });

        InOrder order = inOrder(realtime);
        order.verify(realtime).muteChannelsChanged(eq(server), eq(changed), same(voiceOff));
        order.verify(realtime).muteChannelsChanged(eq(server), eq(changed), same(voiceOn));
    }

    private static PunishmentRecord record(String punishmentId) {
        return new PunishmentRecord(PLAYER_ID, "11111111-2222-3333-4444-555555555555", "Player", punishment(punishmentId), 0);
    }

    private static Punishment punishment(String id) {
        Punishment punishment = new Punishment();
        punishment.setId(id);
        return punishment;
    }
}
