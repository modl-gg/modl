package gg.modl.backend.ai.capability;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class UsageLedgerDocumentTest {
    private static final Instant NOON = Instant.parse("2026-12-01T12:10:00Z");
    private static final List<UsageCeiling> CEILINGS = List.of(UsageCeiling.perHour(UsageMetric.AUDIO_SECONDS, 60),
        UsageCeiling.perDay(UsageMetric.AUDIO_SECONDS, 100));

    @Test
    void chargesCountInTheirHourAndDay() {
        UsageLedgerDocument ledger = UsageLedgerDocument.EMPTY.charged("REPORT", new UsageUnit.AudioSeconds(40), NOON);

        assertThat(ledger.pool("REPORT").used(UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR, NOON)).isEqualTo(40);
        assertThat(ledger.pool("REPORT").used(UsageMetric.AUDIO_SECONDS, UsageWindow.DAY, NOON)).isEqualTo(40);
        assertThat(ledger.pool("LIVE").used(UsageMetric.AUDIO_SECONDS, UsageWindow.DAY, NOON)).isZero();
    }

    @Test
    void aChargeThatWouldPassTheCeilingIsRefusedUntilTheWindowEnds() {
        UsageLedgerDocument ledger = UsageLedgerDocument.EMPTY.charged("REPORT", new UsageUnit.AudioSeconds(40), NOON);

        assertThat(ledger.refusal("REPORT", new UsageUnit.AudioSeconds(30), CEILINGS, NOON))
            .hasValueSatisfying(refusal -> {
                assertThat(refusal.ceiling().window()).isEqualTo(UsageWindow.HOUR);
                assertThat(refusal.resetsAt()).isEqualTo(Instant.parse("2026-12-01T13:00:00Z"));
            });
        assertThat(ledger.refusal("REPORT", new UsageUnit.AudioSeconds(30), CEILINGS, NOON.plusSeconds(3600))).isEmpty();
    }

    @Test
    void theDayCeilingHoldsAcrossHours() {
        UsageLedgerDocument ledger = UsageLedgerDocument.EMPTY
            .charged("REPORT", new UsageUnit.AudioSeconds(60), NOON)
            .charged("REPORT", new UsageUnit.AudioSeconds(30), NOON.plusSeconds(3600));

        assertThat(ledger.refusal("REPORT", new UsageUnit.AudioSeconds(20), CEILINGS, NOON.plusSeconds(7200)))
            .hasValueSatisfying(refusal -> assertThat(refusal.ceiling().window()).isEqualTo(UsageWindow.DAY));
    }

    @Test
    void aRefundReturnsTheChargeToItsOwnWindowOnly() {
        UsageLedgerDocument charged = UsageLedgerDocument.EMPTY.charged("REPORT", new UsageUnit.AudioSeconds(40), NOON);
        Instant later = NOON.plusSeconds(3600);
        UsageLedgerDocument recharged = charged.charged("REPORT", new UsageUnit.AudioSeconds(10), later);

        UsageLedgerDocument refunded = recharged.refunded("REPORT", new UsageUnit.AudioSeconds(40), NOON);

        assertThat(refunded.pool("REPORT").used(UsageMetric.AUDIO_SECONDS, UsageWindow.HOUR, later)).isEqualTo(10);
        assertThat(refunded.pool("REPORT").used(UsageMetric.AUDIO_SECONDS, UsageWindow.DAY, later)).isEqualTo(10);
    }

    @Test
    void unitsChargeEveryMetricTheyCarry() {
        UsageLedgerDocument ledger = UsageLedgerDocument.EMPTY.charged("SCREENING", new UsageUnit.ScreenedLines(12, 300, 1), NOON);

        assertThat(ledger.pool("SCREENING").used(UsageMetric.LINES, UsageWindow.DAY, NOON)).isEqualTo(12);
        assertThat(ledger.pool("SCREENING").used(UsageMetric.TOKENS, UsageWindow.DAY, NOON)).isEqualTo(300);
        assertThat(ledger.pool("SCREENING").used(UsageMetric.REQUESTS, UsageWindow.DAY, NOON)).isEqualTo(1);
    }
}
