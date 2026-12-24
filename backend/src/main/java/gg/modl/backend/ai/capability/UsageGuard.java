package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class UsageGuard<L extends Enum<L>> {
    private final Map<L, CapabilityLane> lanes;
    private final UsageLedger ledger;
    private final Clock clock;

    public UsageGuard(Class<L> laneType, UsageLedger ledger, Clock clock) {
        Map<L, CapabilityLane> created = new EnumMap<>(laneType);
        for (L lane : laneType.getEnumConstants()) {
            created.put(lane, new CapabilityLane());
        }
        this.lanes = Map.copyOf(created);
        this.ledger = ledger;
        this.clock = clock;
    }

    public Admission admit(L lane, UsageBudget budget, UsageUnit charge) {
        return admit(lane, budget, Optional.of(charge));
    }

    public Admission admitMetered(L lane, UsageBudget budget) {
        return admit(lane, budget, Optional.empty());
    }

    public Optional<UsageRefusal> meter(L lane, List<UsageCeiling> ceilings, UsageUnit charge) {
        return ledger.tryCharge(lane.name(), charge, ceilings, clock.instant());
    }

    public void succeeded(L lane) {
        lane(lane).succeeded(clock.instant());
    }

    public boolean failed(L lane, AiFailureKind kind) {
        return lane(lane).failed(kind, clock.instant());
    }

    public CapabilityLane.LaneView view(L lane, int configuredConcurrency) {
        return lane(lane).view(configuredConcurrency, clock.instant());
    }

    public long used(L lane, UsageMetric metric, UsageWindow window) {
        return usage().used(lane, metric, window);
    }

    public Usage usage() {
        return new Usage(ledger.read(), clock.instant());
    }

    public void reset() {
        lanes.values().forEach(CapabilityLane::reset);
    }

    public static AiFailureKind budgetFailure(UsageRefusal refusal) {
        return refusal.ceiling().window() == UsageWindow.DAY ? AiFailureKind.DAILY_BUDGET : AiFailureKind.HOURLY_BUDGET;
    }

    private Admission admit(L lane, UsageBudget budget, Optional<UsageUnit> charge) {
        CapabilityLane.Admission laneAdmission = lane(lane).admit(budget.concurrency(), budget.queueWait(), clock);
        Optional<CapabilityLane.Pass> pass = laneAdmission.admitted();
        if (pass.isEmpty()) {
            return Admission.refused(laneAdmission.refusal(), laneAdmission.paused(), null);
        }
        Instant now = clock.instant();
        if (charge.isEmpty()) {
            return new Admission(new Admitted(ledger, clock, lane.name(), pass.get(), null, now), null, false, null);
        }
        Optional<UsageRefusal> refusal;
        try {
            refusal = ledger.tryCharge(lane.name(), charge.get(), budget.ceilings(), now);
        } catch (RuntimeException failure) {
            pass.get().close();
            throw failure;
        }
        if (refusal.isPresent()) {
            pass.get().close();
            return Admission.refused(budgetFailure(refusal.get()), false, refusal.get());
        }
        return new Admission(new Admitted(ledger, clock, lane.name(), pass.get(), charge.get(), now), null, false, null);
    }

    private CapabilityLane lane(L lane) {
        CapabilityLane found = lanes.get(lane);
        if (found == null) {
            throw new IllegalArgumentException("Unknown lane " + lane);
        }
        return found;
    }

    public record Usage(UsageLedgerDocument document, Instant at) {
        public <L extends Enum<L>> long used(L lane, UsageMetric metric, UsageWindow window) {
            return document.used(lane.name(), metric, window, at);
        }
    }

    public record Admission(@Nullable Admitted admitted, @Nullable AiFailureKind refusal, boolean paused,
                            @Nullable UsageRefusal budget) {
        static Admission refused(@Nullable AiFailureKind kind, boolean paused, @Nullable UsageRefusal budget) {
            return new Admission(null, kind, paused, budget);
        }

        public Optional<Admitted> granted() {
            return Optional.ofNullable(admitted);
        }
    }

    public static final class Admitted implements AutoCloseable {
        private final UsageLedger ledger;
        private final Clock clock;
        private final String pool;
        private final CapabilityLane.Pass pass;
        @Nullable
        private UsageUnit refundable;
        private final Instant chargedAt;
        private boolean settled;

        private Admitted(UsageLedger ledger, Clock clock, String pool, CapabilityLane.Pass pass, @Nullable UsageUnit charge,
                         Instant chargedAt) {
            this.ledger = ledger;
            this.clock = clock;
            this.pool = pool;
            this.pass = pass;
            this.refundable = charge;
            this.chargedAt = chargedAt;
        }

        public synchronized void spent(UsageUnit part) {
            if (refundable != null) {
                refundable = refundable.less(part);
            }
        }

        public void succeeded() {
            if (settle()) {
                pass.succeeded(clock.instant());
            }
        }

        public void released() {
            if (settle()) {
                refund();
            }
        }

        public boolean failed(AiFailureKind kind) {
            if (!settle()) {
                return false;
            }
            refund();
            return pass.failed(kind, clock.instant());
        }

        @Override
        public void close() {
            try {
                if (settle()) {
                    refund();
                }
            } finally {
                pass.close();
            }
        }

        private void refund() {
            UsageUnit remaining = remaining();
            if (remaining != null && !remaining.none()) {
                ledger.refund(pool, remaining, chargedAt);
            }
        }

        @Nullable
        private synchronized UsageUnit remaining() {
            return refundable;
        }

        private synchronized boolean settle() {
            if (settled) {
                return false;
            }
            settled = true;
            return true;
        }
    }
}
