package gg.modl.backend.ai.capability;

import java.util.EnumMap;
import java.util.Map;

public sealed interface UsageUnit {
    Map<UsageMetric, Long> amounts();

    default UsageUnit less(UsageUnit spent) {
        Amounts remaining = new Amounts();
        amounts().forEach((metric, amount) -> remaining.with(metric, amount - spent.amounts().getOrDefault(metric, 0L)));
        return new Remainder(remaining.build());
    }

    default boolean none() {
        return amounts().values().stream().allMatch(amount -> amount == 0L);
    }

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

    record Remainder(Map<UsageMetric, Long> amounts) implements UsageUnit {
        public Remainder {
            amounts = Map.copyOf(amounts);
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
