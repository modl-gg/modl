package gg.modl.update;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Heartbeat {
    public static final long MAX_BUDGET_SECONDS = 3600;

    private final Instant at;
    private final long budgetSeconds;

    private Heartbeat(Instant at, long budgetSeconds) {
        this.at = at;
        this.budgetSeconds = budgetSeconds;
    }

    public static Heartbeat at(Instant at, long budgetSeconds) {
        return new Heartbeat(at, Math.max(1, Math.min(MAX_BUDGET_SECONDS, budgetSeconds)));
    }

    public Instant at() {
        return at;
    }

    public long budgetSeconds() {
        return budgetSeconds;
    }

    public Instant deadline() {
        return at.plusSeconds(budgetSeconds);
    }

    static Heartbeat fromJson(JsonFields fields) throws InvalidJsonFieldException {
        return at(fields.instant("at"), fields.number("budgetSeconds"));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("at", at.toString());
        json.put("budgetSeconds", budgetSeconds);
        return json;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Heartbeat && ((Heartbeat) other).at.equals(at) && ((Heartbeat) other).budgetSeconds == budgetSeconds;
    }

    @Override
    public int hashCode() {
        return at.hashCode() * 31 + Long.valueOf(budgetSeconds).hashCode();
    }
}
