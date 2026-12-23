package gg.modl.backend.livemoderation.outcome;

public record Readiness(String outcomeTarget, int decided, int agreed, double lowerBound) {
    public static final int MIN_DECIDED = 50;
    public static final double MIN_LOWER_BOUND = 0.9;
    private static final double Z = 1.959963984540054;

    public static Readiness of(String outcomeTarget, int decided, int agreed) {
        return new Readiness(outcomeTarget, decided, agreed, wilsonLowerBound(decided, agreed));
    }

    public boolean ready() {
        return shortfall() == Shortfall.NONE;
    }

    public Shortfall shortfall() {
        if (decided < MIN_DECIDED) {
            return Shortfall.TOO_FEW_DECIDED;
        }
        return lowerBound >= MIN_LOWER_BOUND ? Shortfall.NONE : Shortfall.LOW_AGREEMENT;
    }

    static double wilsonLowerBound(int decided, int agreed) {
        if (decided <= 0) {
            return 0;
        }
        double n = decided;
        double p = agreed / n;
        double z2 = Z * Z;
        double centre = p + z2 / (2 * n);
        double margin = Z * Math.sqrt(p * (1 - p) / n + z2 / (4 * n * n));
        return Math.max(0, (centre - margin) / (1 + z2 / n));
    }

    public enum Shortfall {
        NONE,
        TOO_FEW_DECIDED,
        LOW_AGREEMENT
    }
}
