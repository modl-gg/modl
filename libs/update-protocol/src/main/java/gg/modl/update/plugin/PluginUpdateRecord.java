package gg.modl.update.plugin;

import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.json.StateFormat;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

public final class PluginUpdateRecord {
    public static final int FORMAT = 1;
    public static final PluginUpdateRecord EMPTY = new PluginUpdateRecord(null, null, null, LaterFields.NONE);

    private static final Set<String> FIELDS = LaterFields.known("format", "current", "refused", "accepted");

    private final @Nullable PluginUpdate current;
    private final @Nullable RefusedPluginVersion refused;
    private final @Nullable AcceptedPluginUpdate accepted;
    private final LaterFields laterFields;

    private PluginUpdateRecord(@Nullable PluginUpdate current, @Nullable RefusedPluginVersion refused,
                               @Nullable AcceptedPluginUpdate accepted, LaterFields laterFields) {
        this.current = current;
        this.refused = refused;
        this.accepted = accepted;
        this.laterFields = laterFields;
    }

    public static PluginUpdateRecord fromJson(JsonFields fields) throws InvalidJsonFieldException {
        StateFormat.require(fields, FORMAT);
        JsonFields current = fields.optionalObject("current");
        JsonFields refused = fields.optionalObject("refused");
        JsonFields accepted = fields.optionalObject("accepted");
        return new PluginUpdateRecord(current == null ? null : PluginUpdate.fromJson(current),
            refused == null ? null : RefusedPluginVersion.fromJson(refused),
            accepted == null ? null : AcceptedPluginUpdate.fromJson(accepted), LaterFields.of(fields, FIELDS));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", FORMAT);
        if (current != null) {
            json.put("current", current.toJson());
        }
        if (refused != null) {
            json.put("refused", refused.toJson());
        }
        if (accepted != null) {
            json.put("accepted", accepted.toJson());
        }
        return laterFields.appendTo(json);
    }

    public PluginStart startedBy(ReleaseVersion running, Instant now) {
        PluginUpdateRecord known = withoutOutdatedRefusal(running);
        PluginUpdate update = current;
        if (update != null && running.equals(update.to())) {
            PluginUpdate starting = update.starting();
            return new PluginStart(starting.starts() > PluginUpdate.MAX_STARTS ? PluginStart.Event.KEEPS_STOPPING : PluginStart.Event.UPDATED,
                known.with(starting));
        }
        if (update != null && running.equals(update.from())) {
            return previousVersionStarted(known, update, now);
        }
        AcceptedPluginUpdate last = accepted;
        if (last != null && running.equals(last.from())) {
            return new PluginStart(PluginStart.Event.PUT_BACK,
                new PluginUpdateRecord(null, RefusedPluginVersion.putBackAfter(last, now), null, laterFields));
        }
        PluginUpdateRecord settled = last == null || running.equals(last.to()) ? known
            : new PluginUpdateRecord(known.current, known.refused, null, laterFields);
        return update == null ? new PluginStart(PluginStart.Event.NOTHING_PENDING, settled)
            : new PluginStart(PluginStart.Event.REPLACED_BY_HAND, settled.withoutUpdate());
    }

    private static PluginStart previousVersionStarted(PluginUpdateRecord known, PluginUpdate update, Instant now) {
        switch (update.stage()) {
            case STAGED:
                return new PluginStart(PluginStart.Event.WAITING, known);
            case PLACED:
                return update.placements() < PluginUpdate.MAX_PLACEMENTS
                    ? new PluginStart(PluginStart.Event.WAITING, known.with(update.waitingAgain()))
                    : new PluginStart(PluginStart.Event.PUT_BACK, known.refusing(update, PluginUpdateProblem.JAR_PUT_BACK, null, now));
            case STARTING:
            case STARTED:
                return new PluginStart(PluginStart.Event.PUT_BACK, known.refusing(update, PluginUpdateProblem.JAR_PUT_BACK, null, now));
            case RETURNING:
                PluginUpdateProblem problem = update.problem();
                return new PluginStart(PluginStart.Event.RETURNED,
                    known.refusing(update, problem == null ? PluginUpdateProblem.START_FAILED : problem, update.failure(), now));
            case UNKNOWN:
                return new PluginStart(PluginStart.Event.REPLACED_BY_HAND, known.withoutUpdate());
        }
        throw new IllegalStateException("Unhandled stage " + update.stage());
    }

    private PluginUpdateRecord withoutOutdatedRefusal(ReleaseVersion running) {
        return refused == null || refused.version().isNewerThan(running) ? this
            : new PluginUpdateRecord(current, null, accepted, laterFields);
    }

    private PluginUpdateRecord refusing(PluginUpdate update, PluginUpdateProblem problem, @Nullable String reason, Instant at) {
        return new PluginUpdateRecord(null, RefusedPluginVersion.of(update, problem, reason, at), accepted, laterFields);
    }

    public PluginUpdateRecord with(PluginUpdate update) {
        return new PluginUpdateRecord(update, refused, accepted, laterFields);
    }

    public PluginUpdateRecord changingCurrent(UnaryOperator<PluginUpdate> change) {
        return current == null ? this : with(change.apply(current));
    }

    public PluginUpdateRecord withoutUpdate() {
        return new PluginUpdateRecord(null, refused, accepted, laterFields);
    }

    public PluginUpdateRecord accepting(PluginUpdate update, Instant at) {
        return new PluginUpdateRecord(null, refused, AcceptedPluginUpdate.of(update, at), laterFields);
    }

    public Set<ReleaseVersion> versionsInUse() {
        Set<ReleaseVersion> versions = new LinkedHashSet<ReleaseVersion>();
        if (current != null) {
            versions.add(current.from());
            versions.add(current.to());
        }
        return versions;
    }

    public @Nullable PluginUpdate current() {
        return current;
    }

    public @Nullable RefusedPluginVersion refused() {
        return refused;
    }

    public @Nullable AcceptedPluginUpdate accepted() {
        return accepted;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof PluginUpdateRecord)) {
            return false;
        }
        PluginUpdateRecord that = (PluginUpdateRecord) other;
        return Objects.equals(current, that.current) && Objects.equals(refused, that.refused)
            && Objects.equals(accepted, that.accepted) && laterFields.equals(that.laterFields);
    }

    @Override
    public int hashCode() {
        return Objects.hash(current, refused, accepted, laterFields);
    }
}
