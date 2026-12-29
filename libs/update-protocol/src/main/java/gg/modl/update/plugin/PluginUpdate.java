package gg.modl.update.plugin;

import gg.modl.update.json.FailureText;
import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class PluginUpdate {
    public static final int MAX_PLACEMENTS = 3;
    public static final int MAX_STARTS = 3;

    private static final Set<String> FIELDS = LaterFields.known("from", "to", "attempt", "stage", "placements", "starts", "problem",
        "failure", "createdAt");

    private final ReleaseVersion from;
    private final ReleaseVersion to;
    private final long attempt;
    private final PluginUpdateStage stage;
    private final int placements;
    private final int starts;
    private final @Nullable PluginUpdateProblem problem;
    private final @Nullable String failure;
    private final Instant createdAt;
    private final LaterFields laterFields;

    private PluginUpdate(ReleaseVersion from, ReleaseVersion to, long attempt, PluginUpdateStage stage, int placements, int starts,
                         @Nullable PluginUpdateProblem problem, @Nullable String failure, Instant createdAt, LaterFields laterFields) {
        this.from = from;
        this.to = to;
        this.attempt = attempt;
        this.stage = stage;
        this.placements = placements;
        this.starts = starts;
        this.problem = problem;
        this.failure = FailureText.bound(failure);
        this.createdAt = createdAt;
        this.laterFields = laterFields;
    }

    public static PluginUpdate staged(ReleaseVersion from, PluginUpdateTarget target, Instant at) {
        return new PluginUpdate(from, target.version(), target.attempt(), PluginUpdateStage.STAGED, 0, 0, null, null, at, LaterFields.NONE);
    }

    static PluginUpdate fromJson(JsonFields fields) throws InvalidJsonFieldException {
        return new PluginUpdate(fields.version("from"), fields.version("to"), fields.number("attempt"),
            fields.constantOr("stage", PluginUpdateStage.class, PluginUpdateStage.UNKNOWN), fields.integer("placements"),
            fields.integer("starts"),
            fields.has("problem") ? fields.constantOr("problem", PluginUpdateProblem.class, PluginUpdateProblem.OTHER) : null,
            fields.optionalText("failure"), fields.instant("createdAt"), LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("from", from.toString());
        json.put("to", to.toString());
        json.put("attempt", attempt);
        json.put("stage", stage.name());
        json.put("placements", placements);
        json.put("starts", starts);
        if (problem != null) {
            json.put("problem", problem.name());
        }
        if (failure != null) {
            json.put("failure", failure);
        }
        json.put("createdAt", createdAt.toString());
        return laterFields.appendTo(json);
    }

    public PluginUpdate forAttempt(long next) {
        return new PluginUpdate(from, to, next, stage, 0, starts, null, null, createdAt, laterFields);
    }

    public PluginUpdate placed() {
        return at(PluginUpdateStage.PLACED, placements + 1, starts, null, null);
    }

    public PluginUpdate notPlaced() {
        return at(PluginUpdateStage.STAGED, Math.max(0, placements - 1), starts, null, null);
    }

    public PluginUpdate placementFailed(PluginUpdateProblem why, String reason) {
        return at(PluginUpdateStage.STAGED, placements, starts, why, reason);
    }

    public boolean cannotBePlaced() {
        return stage == PluginUpdateStage.STAGED && problem != null && placements >= MAX_PLACEMENTS;
    }

    PluginUpdate waitingAgain() {
        return at(PluginUpdateStage.STAGED, placements, starts, null, null);
    }

    PluginUpdate starting() {
        return at(PluginUpdateStage.STARTING, placements, stage == PluginUpdateStage.STARTED ? 1 : starts + 1, problem, failure);
    }

    public PluginUpdate started() {
        return at(PluginUpdateStage.STARTED, placements, starts, null, null);
    }

    public PluginUpdate returning(PluginUpdateProblem why, String reason) {
        return at(PluginUpdateStage.RETURNING, placements, starts, why, reason);
    }

    private PluginUpdate at(PluginUpdateStage next, int nextPlacements, int nextStarts, @Nullable PluginUpdateProblem why,
                            @Nullable String reason) {
        return new PluginUpdate(from, to, attempt, next, nextPlacements, nextStarts, why, reason, createdAt, laterFields);
    }

    public ReleaseVersion from() {
        return from;
    }

    public ReleaseVersion to() {
        return to;
    }

    public long attempt() {
        return attempt;
    }

    public PluginUpdateStage stage() {
        return stage;
    }

    public int placements() {
        return placements;
    }

    public int starts() {
        return starts;
    }

    public @Nullable PluginUpdateProblem problem() {
        return problem;
    }

    public @Nullable String failure() {
        return failure;
    }

    public Instant createdAt() {
        return createdAt;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof PluginUpdate)) {
            return false;
        }
        PluginUpdate that = (PluginUpdate) other;
        return from.equals(that.from) && to.equals(that.to) && attempt == that.attempt && stage == that.stage
            && placements == that.placements && starts == that.starts && problem == that.problem && Objects.equals(failure, that.failure)
            && createdAt.equals(that.createdAt) && laterFields.equals(that.laterFields);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to, attempt, stage, placements, starts, problem, failure, createdAt, laterFields);
    }

    @Override
    public String toString() {
        return from + " to " + to + " (" + stage + ", attempt " + attempt + ", placed " + placements + ", started " + starts + ")";
    }
}
