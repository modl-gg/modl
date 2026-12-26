package gg.modl.backend.ai.usage;

import gg.modl.backend.ai.capability.UsageLedgerDocument;
import gg.modl.backend.ai.capability.UsageLedgerDocument.Counter;
import gg.modl.backend.ai.capability.UsageLedgerDocument.Pool;
import gg.modl.backend.ai.capability.UsageMetric;
import gg.modl.backend.settings.service.SettingsCodec;
import java.util.Map;

final class ChatUsageHistory {
    private static final SettingsCodec<Counts> CODEC = SettingsCodec.withoutDefaults(Counts.class, () -> Counts.NONE);

    private ChatUsageHistory() {
    }

    static UsageLedgerDocument read(Map<?, ?> document) {
        Counts counts = CODEC.decode(document);
        Counter calls = new Counter(counts.hour(), counts.hourCalls(), counts.day(), counts.dayCalls());
        return new UsageLedgerDocument(Map.of(AiLane.CHAT.name(), new Pool(Map.of(UsageMetric.CALLS, calls))));
    }

    record Counts(long hour, int hourCalls, long day, int dayCalls) {
        static final Counts NONE = new Counts(0, 0, 0, 0);
    }
}
