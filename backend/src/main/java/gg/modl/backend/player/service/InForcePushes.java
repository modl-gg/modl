package gg.modl.backend.player.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;

@Component
class InForcePushes {
    private static final int STRIPES = 64;

    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final ReentrantLock[] stripes = new ReentrantLock[STRIPES];

    InForcePushes(UnitOfWork unitOfWork, Clock clock, PunishmentRepository punishmentRepository,
                  PunishmentRealtimePublisher realtimePublisher) {
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.punishmentRepository = punishmentRepository;
        this.realtimePublisher = realtimePublisher;
        for (int index = 0; index < STRIPES; index++) {
            stripes[index] = new ReentrantLock();
        }
    }

    void publishAfterCommit(Server server, PunishmentRecord changed) {
        unitOfWork.afterCommit(() -> publish(server, changed));
    }

    private void publish(Server server, PunishmentRecord changed) {
        ReentrantLock stripe = stripes[Math.floorMod(changed.playerId().hashCode(), STRIPES)];
        stripe.lock();
        try {
            List<Punishment> current = unitOfWork.read(() ->
                punishmentRepository.findEnforcementRelevant(changed.playerId(), clock.instant()));
            realtimePublisher.muteChannelsChanged(server, changed, current);
        } finally {
            stripe.unlock();
        }
    }
}
