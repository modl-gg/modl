package gg.modl.backend.punishment.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.punishment.enforcement.PunishmentRealtimePublisher;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;

@Component
class MuteChannelPushes {
    private static final int STRIPES = 64;

    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentRealtimePublisher realtimePublisher;
    private final ReentrantLock[] stripes = new ReentrantLock[STRIPES];

    MuteChannelPushes(UnitOfWork unitOfWork, PunishmentRepository punishmentRepository,
                      PunishmentRealtimePublisher realtimePublisher) {
        this.unitOfWork = unitOfWork;
        this.punishmentRepository = punishmentRepository;
        this.realtimePublisher = realtimePublisher;
        for (int index = 0; index < STRIPES; index++) {
            stripes[index] = new ReentrantLock();
        }
    }

    void publishAfterCommit(Server server, String punishmentId) {
        unitOfWork.afterCommit(() -> publish(server, punishmentId));
    }

    private void publish(Server server, String punishmentId) {
        ReentrantLock stripe = stripes[Math.floorMod(punishmentId.hashCode(), STRIPES)];
        stripe.lock();
        try {
            unitOfWork.read(() -> punishmentRepository.findById(punishmentId))
                .ifPresent(current -> realtimePublisher.muteChannelsChanged(server, current));
        } finally {
            stripe.unlock();
        }
    }
}
