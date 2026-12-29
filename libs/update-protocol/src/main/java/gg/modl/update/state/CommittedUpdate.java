package gg.modl.update.state;

import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.json.StateFormat;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class CommittedUpdate {
    public static final int FORMAT = 2;
    private static final Set<String> FIELDS = LaterFields.known("format", "transactionId", "kind", "version", "artifact",
        "committedAt");

    private final String transactionId;
    private final TransactionKind kind;
    private final String kindName;
    private final ReleaseVersion version;
    private final @Nullable String artifact;
    private final Instant committedAt;
    private final LaterFields laterFields;

    public CommittedUpdate(String transactionId, TransactionKind kind, ReleaseVersion version, @Nullable String artifact, Instant committedAt) {
        this(transactionId, kind, writtenKind(kind), version, artifact, committedAt, LaterFields.NONE);
    }

    private CommittedUpdate(String transactionId, TransactionKind kind, String kindName, ReleaseVersion version, @Nullable String artifact,
                            Instant committedAt, LaterFields laterFields) {
        this.transactionId = transactionId;
        this.kind = kind;
        this.kindName = kindName;
        this.version = version;
        this.artifact = artifact;
        this.committedAt = committedAt;
        this.laterFields = laterFields;
    }

    private static String writtenKind(TransactionKind kind) {
        if (kind == TransactionKind.OTHER) {
            throw new IllegalArgumentException("A committed update is never written with an unknown kind");
        }
        return kind.name();
    }

    public static CommittedUpdate of(UpdateTransaction transaction, Instant committedAt) {
        return new CommittedUpdate(transaction.id(), transaction.kind(), transaction.to(), transaction.toArtifact(), committedAt);
    }

    public boolean commits(@Nullable UpdateTransaction transaction) {
        return transaction != null && transactionId.equals(transaction.id());
    }

    static CommittedUpdate fromJson(JsonFields fields) throws InvalidJsonFieldException {
        StateFormat.require(fields, FORMAT);
        return new CommittedUpdate(fields.text("transactionId"), fields.constantOr("kind", TransactionKind.class, TransactionKind.OTHER),
            fields.text("kind"), fields.version("version"), fields.optionalText("artifact"), fields.instant("committedAt"),
            LaterFields.of(fields, FIELDS));
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", FORMAT);
        json.put("transactionId", transactionId);
        json.put("kind", kindName);
        json.put("version", version.toString());
        if (artifact != null) {
            json.put("artifact", artifact);
        }
        json.put("committedAt", committedAt.toString());
        return laterFields.appendTo(json);
    }

    public String transactionId() {
        return transactionId;
    }

    public TransactionKind kind() {
        return kind;
    }

    public ReleaseVersion version() {
        return version;
    }

    public @Nullable String artifact() {
        return artifact;
    }

    public Instant committedAt() {
        return committedAt;
    }
}
