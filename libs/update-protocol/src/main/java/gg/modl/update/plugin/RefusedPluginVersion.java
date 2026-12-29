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

public final class RefusedPluginVersion {
    private static final Set<String> FIELDS = LaterFields.known("version", "attempt", "problem", "reason", "at");

    private final ReleaseVersion version;
    private final long attempt;
    private final PluginUpdateProblem problem;
    private final @Nullable String reason;
    private final Instant at;
    private final LaterFields laterFields;

    private RefusedPluginVersion(ReleaseVersion version, long attempt, PluginUpdateProblem problem, @Nullable String reason, Instant at,
                                 LaterFields laterFields) {
        this.version = version;
        this.attempt = attempt;
        this.problem = problem;
        this.reason = FailureText.bound(reason);
        this.at = at;
        this.laterFields = laterFields;
    }

    static RefusedPluginVersion of(PluginUpdate update, PluginUpdateProblem problem, @Nullable String reason, Instant at) {
        return new RefusedPluginVersion(update.to(), update.attempt(), problem, reason, at, LaterFields.NONE);
    }

    static RefusedPluginVersion putBackAfter(AcceptedPluginUpdate accepted, Instant at) {
        return new RefusedPluginVersion(accepted.to(), accepted.attempt(), PluginUpdateProblem.JAR_PUT_BACK, null, at, LaterFields.NONE);
    }

    static RefusedPluginVersion fromJson(JsonFields fields) throws InvalidJsonFieldException {
        return new RefusedPluginVersion(fields.version("version"), fields.number("attempt"),
            fields.constantOr("problem", PluginUpdateProblem.class, PluginUpdateProblem.OTHER), fields.optionalText("reason"),
            fields.instant("at"), LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("version", version.toString());
        json.put("attempt", attempt);
        json.put("problem", problem.name());
        if (reason != null) {
            json.put("reason", reason);
        }
        json.put("at", at.toString());
        return laterFields.appendTo(json);
    }

    public boolean refuses(PluginUpdateTarget target) {
        return version.equals(target.version()) && attempt == target.attempt();
    }

    public ReleaseVersion version() {
        return version;
    }

    public long attempt() {
        return attempt;
    }

    public PluginUpdateProblem problem() {
        return problem;
    }

    public @Nullable String reason() {
        return reason;
    }

    public Instant at() {
        return at;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof RefusedPluginVersion)) {
            return false;
        }
        RefusedPluginVersion that = (RefusedPluginVersion) other;
        return version.equals(that.version) && attempt == that.attempt && problem == that.problem && Objects.equals(reason, that.reason)
            && at.equals(that.at) && laterFields.equals(that.laterFields);
    }

    @Override
    public int hashCode() {
        return Objects.hash(version, attempt, problem, reason, at, laterFields);
    }
}
