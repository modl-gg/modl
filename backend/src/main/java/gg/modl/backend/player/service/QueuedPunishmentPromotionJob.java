package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class QueuedPunishmentPromotionJob {
    static final Duration COMMIT_OVERLAP = Duration.ofSeconds(10);
    static final int PAGE_SIZE = 200;

    private final PunishmentRepository punishmentRepository;
    private final PunishmentPromotion promotion;
    private final InstanceContext instanceContext;
    private final ScheduledDatabaseJobs databaseJobs;
    private final Clock clock;
    private final AtomicBoolean everyQueueDue = new AtomicBoolean(true);
    private final AtomicReference<Instant> scannedUntil = new AtomicReference<>(Instant.EPOCH);

    public QueuedPunishmentPromotionJob(PunishmentRepository punishmentRepository, PunishmentPromotion promotion,
                                        InstanceContext instanceContext, ScheduledDatabaseJobs databaseJobs, Clock clock) {
        this.punishmentRepository = punishmentRepository;
        this.promotion = promotion;
        this.instanceContext = instanceContext;
        this.databaseJobs = databaseJobs;
        this.clock = clock;
    }

    @EventListener(MuteRulesChanged.class)
    public void muteRulesChanged() {
        everyQueueDue.set(true);
    }

    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "PT15S")
    public void promoteDue() {
        databaseJobs.run("Starting queued punishments", () -> promoteDue(instanceContext.instance()));
    }

    long promoteDue(Server server) {
        Instant now = clock.instant();
        long promoted = everyQueueDue.getAndSet(false)
            ? promoteEveryQueue(server)
            : promote(server, punishmentRepository.findOnlinePlayersQueuedBehindExpired(scannedUntil.get().minus(COMMIT_OVERLAP), now));
        scannedUntil.set(now);
        return promoted;
    }

    private long promoteEveryQueue(Server server) {
        try {
            return KeysetDrainer.drain(Integer.MAX_VALUE, PAGE_SIZE, punishmentRepository::findOnlinePlayersWithQueued, List::getLast,
                page -> promote(server, page));
        } catch (RuntimeException e) {
            everyQueueDue.set(true);
            throw e;
        }
    }

    private long promote(Server server, List<String> playerIds) {
        long promoted = 0;
        for (String playerId : playerIds) {
            promoted += promotion.promote(server, playerId).size();
        }
        return promoted;
    }
}
