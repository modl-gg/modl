package gg.modl.backend.ai.capability;

import java.util.EnumMap;
import java.util.Map;

public sealed interface UsageUnit {
    Map<UsageMetric, Long> amounts();

    record CallsAndTokens(long calls, long tokens) implements UsageUnit {
        @Override
        public Map<UsageMetric, Long> amounts() {
            return new Amounts().with(UsageMetric.CALLS, calls).with(UsageMetric.TOKENS, tokens).build();
        }
    }

    record AudioSeconds(long seconds) implements UsageUnit {
        @Override
        public Map<UsageMetric, Long> amounts() {
            return new Amounts().with(UsageMetric.AUDIO_SECONDS, seconds).build();
        }
    }

    record ScreenedLines(long lines, long tokens, long requests) implements UsageUnit {
        @Override
        public Map<UsageMetric, Long> amounts() {
            return new Amounts().with(UsageMetric.LINES, lines).with(UsageMetric.TOKENS, tokens)
                .with(UsageMetric.REQUESTS, requests).build();
        }
    }

    final class Amounts {
        private final Map<UsageMetric, Long> amounts = new EnumMap<>(UsageMetric.class);

        Amounts with(UsageMetric metric, long amount) {
            amounts.put(metric, Math.max(0L, amount));
            return this;
        }

        Map<UsageMetric, Long> build() {
            return Map.copyOf(amounts);
        }
    }
}
