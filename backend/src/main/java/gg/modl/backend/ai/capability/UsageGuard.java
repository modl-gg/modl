package gg.modl.backend.ai.capability;

import gg.modl.backend.ai.model.AiFailureKind;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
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
        Instant now = clock.instant();
        CapabilityLane.Admission laneAdmission = lane(lane).admit(budget.concurrency(), now);
        Optional<CapabilityLane.Pass> pass = laneAdmission.admitted();
        if (pass.isEmpty()) {
            return Admission.refused(laneAdmission.refusal(), laneAdmission.paused(), null);
        }
        Optional<UsageRefusal> refusal;
        try {
            refusal = ledger.tryCharge(lane.name(), charge, budget.ceilings(), now);
        } catch (RuntimeException failure) {
            pass.get().close();
            throw failure;
        }
        if (refusal.isPresent()) {
            pass.get().close();
            return Admission.refused(budgetFailure(refusal.get()), false, refusal.get());
        }
        return new Admission(new Admitted(ledger, clock, lane.name(), pass.get(), charge, now), null, false, null);
    }

    public CapabilityLane.LaneView view(L lane, int configuredConcurrency) {
        return lane(lane).view(configuredConcurrency, clock.instant());
    }

    public long used(L lane, UsageMetric metric, UsageWindow window) {
        return ledger.used(lane.name(), metric, window, clock.instant());
    }

    public void reset() {
        lanes.values().forEach(CapabilityLane::reset);
    }

    private CapabilityLane lane(L lane) {
        CapabilityLane found = lanes.get(lane);
        if (found == null) {
            throw new IllegalArgumentException("Unknown lane " + lane);
        }
        return found;
    }

    private static AiFailureKind budgetFailure(UsageRefusal refusal) {
        return refusal.ceiling().window() == UsageWindow.DAY ? AiFailureKind.DAILY_BUDGET : AiFailureKind.HOURLY_BUDGET;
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
        private final UsageUnit charge;
        private final Instant chargedAt;
        private boolean settled;

        private Admitted(UsageLedger ledger, Clock clock, String pool, CapabilityLane.Pass pass, UsageUnit charge, Instant chargedAt) {
            this.ledger = ledger;
            this.clock = clock;
            this.pool = pool;
            this.pass = pass;
            this.charge = charge;
            this.chargedAt = chargedAt;
        }

        public void succeeded() {
            if (settle()) {
                pass.succeeded(clock.instant());
            }
        }

        public boolean failed(AiFailureKind kind) {
            if (!settle()) {
                return false;
            }
            ledger.refund(pool, charge, chargedAt);
            return pass.failed(kind, clock.instant());
        }

        @Override
        public void close() {
            try {
                if (settle()) {
                    ledger.refund(pool, charge, chargedAt);
                }
            } finally {
                pass.close();
            }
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
