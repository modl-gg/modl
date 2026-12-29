package gg.modl.update.state;

import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Heartbeat {
    public static final long MAX_BUDGET_SECONDS = 3600;
    private static final Set<String> FIELDS = LaterFields.known("at", "budgetSeconds");

    private final Instant at;
    private final long budgetSeconds;
    private final LaterFields laterFields;

    private Heartbeat(Instant at, long budgetSeconds, LaterFields laterFields) {
        this.at = at;
        this.budgetSeconds = budgetSeconds;
        this.laterFields = laterFields;
    }

    public static Heartbeat at(Instant at, long budgetSeconds) {
        return new Heartbeat(at, boundedBudget(budgetSeconds), LaterFields.NONE);
    }

    static long boundedBudget(long budgetSeconds) {
        return Math.max(1, Math.min(MAX_BUDGET_SECONDS, budgetSeconds));
    }

    public Instant at() {
        return at;
    }

    public long budgetSeconds() {
        return budgetSeconds;
    }

    static Heartbeat fromJson(JsonFields fields) throws InvalidJsonFieldException {
        return new Heartbeat(fields.instant("at"), boundedBudget(fields.number("budgetSeconds")), LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("at", at.toString());
        json.put("budgetSeconds", budgetSeconds);
        return laterFields.appendTo(json);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Heartbeat)) {
            return false;
        }
        Heartbeat heartbeat = (Heartbeat) other;
        return heartbeat.at.equals(at) && heartbeat.budgetSeconds == budgetSeconds && heartbeat.laterFields.equals(laterFields);
    }

    @Override
    public int hashCode() {
        return (at.hashCode() * 31 + Long.valueOf(budgetSeconds).hashCode()) * 31 + laterFields.hashCode();
    }
}
