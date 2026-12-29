package gg.modl.update.plugin;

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

public final class AcceptedPluginUpdate {
    private static final Set<String> FIELDS = LaterFields.known("from", "to", "attempt", "at");

    private final ReleaseVersion from;
    private final ReleaseVersion to;
    private final long attempt;
    private final Instant at;
    private final LaterFields laterFields;

    private AcceptedPluginUpdate(ReleaseVersion from, ReleaseVersion to, long attempt, Instant at, LaterFields laterFields) {
        this.from = from;
        this.to = to;
        this.attempt = attempt;
        this.at = at;
        this.laterFields = laterFields;
    }

    static AcceptedPluginUpdate of(PluginUpdate update, Instant at) {
        return new AcceptedPluginUpdate(update.from(), update.to(), update.attempt(), at, LaterFields.NONE);
    }

    static AcceptedPluginUpdate fromJson(JsonFields fields) throws InvalidJsonFieldException {
        return new AcceptedPluginUpdate(fields.version("from"), fields.version("to"), fields.number("attempt"), fields.instant("at"),
            LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("from", from.toString());
        json.put("to", to.toString());
        json.put("attempt", attempt);
        json.put("at", at.toString());
        return laterFields.appendTo(json);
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

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof AcceptedPluginUpdate)) {
            return false;
        }
        AcceptedPluginUpdate that = (AcceptedPluginUpdate) other;
        return from.equals(that.from) && to.equals(that.to) && attempt == that.attempt && at.equals(that.at)
            && laterFields.equals(that.laterFields);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to, attempt, at, laterFields);
    }
}
