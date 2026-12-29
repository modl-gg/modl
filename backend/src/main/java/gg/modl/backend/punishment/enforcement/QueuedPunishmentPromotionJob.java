package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class QueuedPunishmentPromotionJob {
    static final Duration COMMIT_OVERLAP = Duration.ofSeconds(10);
    static final int PAGE_SIZE = 200;
    static final int FAILURES_IN_A_ROW = 3;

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

    @EventListener(PromotionMissed.class)
    public void promotionMissed() {
        everyQueueDue.set(true);
    }

    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "PT15S")
    public void promoteDue() {
        databaseJobs.run("Starting queued punishments", () -> promoteDue(instanceContext.instance()));
    }

    public long promoteDue(Server server) {
        Instant now = clock.instant();
        Pass pass = new Pass(server);
        if (everyQueueDue.getAndSet(false)) {
            promoteEveryQueue(pass);
        } else {
            pass.promote(punishmentRepository.findOnlinePlayersQueuedBehindExpired(scannedUntil.get().minus(COMMIT_OVERLAP), now));
            pass.finish();
        }
        scannedUntil.set(now);
        return pass.promoted;
    }

    private void promoteEveryQueue(Pass pass) {
        try {
            KeysetDrainer.drain(Integer.MAX_VALUE, PAGE_SIZE, punishmentRepository::findOnlinePlayersWithQueued, List::getLast,
                pass::promote);
            pass.finish();
        } catch (RuntimeException e) {
            everyQueueDue.set(true);
            throw e;
        }
    }

    private final class Pass {
        private final Server server;
        private long promoted;
        private int failuresInARow;
        @Nullable
        private RuntimeException failure;

        private Pass(Server server) {
            this.server = server;
        }

        private long promote(List<String> playerIds) {
            long before = promoted;
            for (String playerId : playerIds) {
                promote(playerId);
            }
            return promoted - before;
        }

        private void promote(String playerId) {
            try {
                promoted += promotion.promote(server, playerId).size();
                failuresInARow = 0;
            } catch (RuntimeException e) {
                failure = e;
                if (++failuresInARow == FAILURES_IN_A_ROW) {
                    throw e;
                }
            }
        }

        private void finish() {
            if (failure != null) {
                throw failure;
            }
        }
    }
}
