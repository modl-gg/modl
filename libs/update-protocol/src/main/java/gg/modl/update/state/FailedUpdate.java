package gg.modl.update.state;

import gg.modl.update.json.FailureText;
import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.json.StateFormat;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class FailedUpdate {
    public static final int FORMAT = 2;
    private static final Set<String> FIELDS = LaterFields.known("format", "from", "to", "failedAt", "reason", "restored",
        "transaction");

    private final ReleaseVersion from;
    private final ReleaseVersion to;
    private final Instant failedAt;
    private final @Nullable String reason;
    private final boolean restored;
    private final @Nullable String transaction;
    private final LaterFields laterFields;

    private FailedUpdate(ReleaseVersion from, ReleaseVersion to, Instant failedAt, @Nullable String reason, boolean restored,
                         @Nullable String transaction, LaterFields laterFields) {
        this.from = from;
        this.to = to;
        this.failedAt = failedAt;
        this.reason = FailureText.bound(reason);
        this.restored = restored;
        this.transaction = transaction;
        this.laterFields = laterFields;
    }

    public static FailedUpdate of(UpdateTransaction failed, Instant failedAt, boolean restored) {
        return new FailedUpdate(failed.from(), failed.to(), failedAt, failed.failure(), restored, failed.id(), LaterFields.NONE);
    }

    public boolean sameOutcomeAs(FailedUpdate other) {
        return from.equals(other.from) && to.equals(other.to) && restored == other.restored && Objects.equals(reason, other.reason);
    }

    static FailedUpdate fromJson(JsonFields fields) throws InvalidJsonFieldException {
        StateFormat.require(fields, FORMAT);
        return new FailedUpdate(fields.version("from"), fields.version("to"), fields.instant("failedAt"),
            fields.optionalText("reason"), fields.flag("restored"), fields.optionalText("transaction"),
            LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", FORMAT);
        json.put("from", from.toString());
        json.put("to", to.toString());
        json.put("failedAt", failedAt.toString());
        if (reason != null) {
            json.put("reason", reason);
        }
        json.put("restored", restored);
        if (transaction != null) {
            json.put("transaction", transaction);
        }
        return laterFields.appendTo(json);
    }

    public ReleaseVersion from() {
        return from;
    }

    public ReleaseVersion to() {
        return to;
    }

    public Instant failedAt() {
        return failedAt;
    }

    public @Nullable String reason() {
        return reason;
    }

    public boolean restored() {
        return restored;
    }

    public @Nullable String transaction() {
        return transaction;
    }
}
