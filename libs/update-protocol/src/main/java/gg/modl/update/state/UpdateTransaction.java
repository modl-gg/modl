package gg.modl.update.state;

import gg.modl.update.json.FailureText;
import gg.modl.update.json.InvalidJsonFieldException;
import gg.modl.update.json.JsonFields;
import gg.modl.update.json.LaterFields;
import gg.modl.update.json.StateFormat;
import gg.modl.update.release.Hex;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class UpdateTransaction {
    public static final int FORMAT = 2;
    public static final int MAX_ATTEMPTS = 3;
    private static final Set<String> FIELDS = LaterFields.known("format", "id", "kind", "from", "fromArtifact", "to", "toArtifact",
        "direction", "phase", "attempts", "schemaChanges", "databaseId", "backup", "backupSha256", "createdAt", "timedOutAt", "failure",
        "heartbeat");

    private final String id;
    private final TransactionKind kind;
    private final ReleaseVersion from;
    private final @Nullable String fromArtifact;
    private final ReleaseVersion to;
    private final @Nullable String toArtifact;
    private final UpdateDirection direction;
    private final UpdatePhase phase;
    private final int attempts;
    private final @Nullable Boolean schemaChanges;
    private final @Nullable String databaseId;
    private final @Nullable String backup;
    private final @Nullable String backupSha256;
    private final Instant createdAt;
    private final @Nullable Instant timedOutAt;
    private final @Nullable String failure;
    private final @Nullable Heartbeat heartbeat;
    private final String kindName;
    private final String phaseName;
    private final LaterFields laterFields;

    private UpdateTransaction(Builder builder) {
        this.id = builder.id;
        this.kind = builder.kind;
        this.from = builder.from;
        this.fromArtifact = builder.fromArtifact;
        this.to = builder.to;
        this.toArtifact = builder.toArtifact;
        this.direction = builder.direction;
        this.phase = builder.phase;
        this.attempts = builder.attempts;
        this.schemaChanges = builder.schemaChanges;
        this.databaseId = builder.databaseId;
        this.backup = builder.backup;
        this.backupSha256 = builder.backupSha256;
        this.createdAt = builder.createdAt;
        this.timedOutAt = builder.timedOutAt;
        this.failure = FailureText.bound(builder.failure);
        this.heartbeat = builder.heartbeat;
        this.kindName = builder.kind == TransactionKind.OTHER ? builder.kindName : builder.kind.name();
        this.phaseName = builder.phase == UpdatePhase.UNKNOWN ? builder.phaseName : builder.phase.name();
        this.laterFields = builder.laterFields;
    }

    public static Builder builder(String id, TransactionKind kind, ReleaseVersion from, ReleaseVersion to, Instant createdAt) {
        if (kind == TransactionKind.OTHER) {
            throw new IllegalArgumentException("A transaction is never written with an unknown kind");
        }
        return new Builder(id, kind, from, to, createdAt);
    }

    public static UpdateTransaction replacing(UpdateTransaction unfinished, String id, ReleaseVersion current, Instant now,
                                              String databaseId) {
        Builder builder = new Builder(id, TransactionKind.MANUAL, unfinished.from, current, now);
        builder.databaseId = databaseId;
        builder.backup = unfinished.backup;
        builder.backupSha256 = unfinished.backupSha256;
        builder.schemaChanges = unfinished.schemaChanges;
        builder.phase = unfinished.databaseMayHaveChanged() ? UpdatePhase.MIGRATING : UpdatePhase.STAGED;
        return builder.build();
    }

    private Builder copy() {
        Builder builder = new Builder(id, kind, from, to, createdAt);
        builder.fromArtifact = fromArtifact;
        builder.toArtifact = toArtifact;
        builder.direction = direction;
        builder.phase = phase;
        builder.attempts = attempts;
        builder.schemaChanges = schemaChanges;
        builder.databaseId = databaseId;
        builder.backup = backup;
        builder.backupSha256 = backupSha256;
        builder.timedOutAt = timedOutAt;
        builder.kindName = kindName;
        builder.phaseName = phaseName;
        builder.laterFields = laterFields;
        builder.failure = failure;
        builder.heartbeat = heartbeat;
        return builder;
    }

    public UpdateTransaction nextAttempt() {
        requireForward("start another attempt");
        Builder next = copy();
        next.attempts = attempts + 1;
        next.heartbeat = null;
        return next.build();
    }

    public UpdateTransaction backingUp() {
        requireForward("back up");
        requirePhase("back up", UpdatePhase.STAGED, UpdatePhase.BACKING_UP);
        Builder next = copy();
        next.phase = UpdatePhase.BACKING_UP;
        return next.build();
    }

    public UpdateTransaction migrating(boolean pendingSchemaChanges) {
        requireForward("migrate");
        requirePhase("migrate", UpdatePhase.STAGED, UpdatePhase.BACKING_UP, UpdatePhase.MIGRATING);
        Builder next = copy();
        next.phase = UpdatePhase.MIGRATING;
        next.schemaChanges = schemaChanges == null ? pendingSchemaChanges : schemaChanges || pendingSchemaChanges;
        return next.build();
    }

    public UpdateTransaction migrating(boolean pendingSchemaChanges, String backupFile, String backupSha256) {
        if (!Hex.isSha256(backupSha256)) {
            throw new IllegalArgumentException("A backup needs its SHA-256");
        }
        Builder next = migrating(pendingSchemaChanges).copy();
        next.backup = backupFile;
        next.backupSha256 = backupSha256;
        return next.build();
    }

    public UpdateTransaction starting() {
        requireForward("start");
        if (phase == UpdatePhase.UNKNOWN) {
            throw new IllegalStateException("The update " + id + " is in a phase this modl does not know");
        }
        Builder next = copy();
        next.phase = UpdatePhase.STARTING;
        return next.build();
    }

    public boolean awaitsCommitOf(String transactionId) {
        return id.equals(transactionId) && direction == UpdateDirection.FORWARD && phase == UpdatePhase.STARTING;
    }

    public UpdateTransaction rollingBack() {
        if (direction == UpdateDirection.ROLLBACK) {
            return this;
        }
        Builder next = copy();
        next.direction = UpdateDirection.ROLLBACK;
        next.heartbeat = null;
        if (phase.beforeMigration()) {
            next.schemaChanges = Boolean.FALSE;
        }
        return next.build();
    }

    public UpdateTransaction timedOut(Instant at, String reason) {
        Builder next = copy();
        next.timedOutAt = timedOutAt == null ? at : timedOutAt;
        next.failure = reason;
        return next.build();
    }

    public UpdateTransaction failed(String reason) {
        Builder next = copy();
        next.failure = reason;
        return next.build();
    }

    public UpdateTransaction withHeartbeat(Heartbeat value) {
        Builder next = copy();
        next.heartbeat = value;
        return next.build();
    }

    public UpdateTransaction adopted(String databaseIdValue, boolean runsTheStagedArtifact) {
        Builder next = copy();
        next.databaseId = databaseIdValue;
        if (!runsTheStagedArtifact) {
            next.kind = TransactionKind.MANUAL;
        }
        return next.build();
    }

    public boolean newVersionReachedDatabase() {
        return phase.mayHaveChangedDatabase();
    }

    public boolean databaseMayHaveChanged() {
        return newVersionReachedDatabase() && !Boolean.FALSE.equals(schemaChanges);
    }

    public boolean rollbackAllowed() {
        return !databaseMayHaveChanged() || backup != null;
    }

    public boolean returnRestoresBackup() {
        return backup != null && newVersionReachedDatabase();
    }

    public boolean exhausted() {
        return attempts >= MAX_ATTEMPTS || timedOutAt != null;
    }

    private void requirePhase(String action, UpdatePhase... allowed) {
        for (UpdatePhase from : allowed) {
            if (phase == from) {
                return;
            }
        }
        throw new IllegalStateException("The update " + id + " cannot " + action + " from the phase " + phaseName);
    }

    private void requireForward(String action) {
        if (direction != UpdateDirection.FORWARD) {
            throw new IllegalStateException("The update " + id + " is rolling back and cannot " + action);
        }
    }

    static UpdateTransaction fromJson(JsonFields fields) throws InvalidJsonFieldException {
        StateFormat.require(fields, FORMAT);
        Builder builder = new Builder(fields.text("id"), fields.constantOr("kind", TransactionKind.class, TransactionKind.OTHER),
            fields.version("from"), fields.version("to"), fields.instant("createdAt"));
        builder.fromArtifact = fields.optionalText("fromArtifact");
        builder.toArtifact = fields.optionalText("toArtifact");
        builder.direction = fields.constant("direction", UpdateDirection.class);
        builder.phase = fields.constantOr("phase", UpdatePhase.class, UpdatePhase.UNKNOWN);
        builder.attempts = fields.integer("attempts");
        builder.schemaChanges = fields.has("schemaChanges") ? fields.flag("schemaChanges") : null;
        builder.databaseId = fields.optionalText("databaseId");
        builder.backup = fields.optionalText("backup");
        builder.backupSha256 = fields.optionalText("backupSha256");
        builder.timedOutAt = fields.optionalInstant("timedOutAt");
        builder.failure = fields.optionalText("failure");
        JsonFields heartbeat = fields.optionalObject("heartbeat");
        builder.heartbeat = heartbeat == null ? null : Heartbeat.fromJson(heartbeat);
        builder.kindName = fields.text("kind");
        builder.phaseName = fields.text("phase");
        builder.laterFields = LaterFields.of(fields, FIELDS);
        if (builder.attempts < 0 || (builder.backup != null && !Hex.isSha256(builder.backupSha256))) {
            throw new InvalidJsonFieldException("is inconsistent");
        }
        return builder.build();
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("format", FORMAT);
        json.put("id", id);
        json.put("kind", kindName);
        json.put("from", from.toString());
        putIfPresent(json, "fromArtifact", fromArtifact);
        json.put("to", to.toString());
        putIfPresent(json, "toArtifact", toArtifact);
        json.put("direction", direction.name());
        json.put("phase", phaseName);
        json.put("attempts", attempts);
        putIfPresent(json, "schemaChanges", schemaChanges);
        putIfPresent(json, "databaseId", databaseId);
        putIfPresent(json, "backup", backup);
        putIfPresent(json, "backupSha256", backupSha256);
        json.put("createdAt", createdAt.toString());
        putIfPresent(json, "timedOutAt", timedOutAt == null ? null : timedOutAt.toString());
        putIfPresent(json, "failure", failure);
        putIfPresent(json, "heartbeat", heartbeat == null ? null : heartbeat.toJson());
        return laterFields.appendTo(json);
    }

    private static void putIfPresent(Map<String, Object> json, String name, @Nullable Object value) {
        if (value != null) {
            json.put(name, value);
        }
    }

    public String id() {
        return id;
    }

    public TransactionKind kind() {
        return kind;
    }

    public ReleaseVersion from() {
        return from;
    }

    public @Nullable String fromArtifact() {
        return fromArtifact;
    }

    public ReleaseVersion to() {
        return to;
    }

    public @Nullable String toArtifact() {
        return toArtifact;
    }

    public UpdateDirection direction() {
        return direction;
    }

    public UpdatePhase phase() {
        return phase;
    }

    public int attempts() {
        return attempts;
    }

    public @Nullable Boolean schemaChanges() {
        return schemaChanges;
    }

    public @Nullable String databaseId() {
        return databaseId;
    }

    public @Nullable String backup() {
        return backup;
    }

    public @Nullable String backupSha256() {
        return backupSha256;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public @Nullable Instant timedOutAt() {
        return timedOutAt;
    }

    public @Nullable String failure() {
        return failure;
    }

    public @Nullable Heartbeat heartbeat() {
        return heartbeat;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UpdateTransaction && ((UpdateTransaction) other).toComparable().equals(toComparable());
    }

    @Override
    public int hashCode() {
        return toComparable().hashCode();
    }

    private Map<String, Object> toComparable() {
        Map<String, Object> json = new LinkedHashMap<String, Object>();
        json.put("id", id);
        json.put("kind", kindName);
        json.put("from", from);
        json.put("fromArtifact", fromArtifact);
        json.put("to", to);
        json.put("toArtifact", toArtifact);
        json.put("direction", direction);
        json.put("phase", phaseName);
        json.put("attempts", attempts);
        json.put("schemaChanges", schemaChanges);
        json.put("databaseId", databaseId);
        json.put("backup", backup);
        json.put("backupSha256", backupSha256);
        json.put("createdAt", createdAt);
        json.put("timedOutAt", timedOutAt);
        json.put("failure", failure);
        json.put("heartbeat", heartbeat);
        json.put("laterFields", laterFields);
        return json;
    }

    public static final class Builder {
        private final String id;
        private final Instant createdAt;
        private TransactionKind kind;
        private final ReleaseVersion from;
        private final ReleaseVersion to;
        private @Nullable String fromArtifact;
        private @Nullable String toArtifact;
        private UpdateDirection direction = UpdateDirection.FORWARD;
        private UpdatePhase phase = UpdatePhase.STAGED;
        private int attempts;
        private @Nullable Boolean schemaChanges;
        private @Nullable String databaseId;
        private @Nullable String backup;
        private @Nullable String backupSha256;
        private @Nullable Instant timedOutAt;
        private @Nullable String failure;
        private @Nullable Heartbeat heartbeat;
        private String kindName = "";
        private String phaseName = "";
        private LaterFields laterFields = LaterFields.NONE;

        private Builder(String id, TransactionKind kind, ReleaseVersion from, ReleaseVersion to, Instant createdAt) {
            this.id = id;
            this.kind = kind;
            this.from = from;
            this.to = to;
            this.createdAt = createdAt;
        }

        public Builder fromArtifact(@Nullable String value) {
            this.fromArtifact = value;
            return this;
        }

        public Builder toArtifact(@Nullable String value) {
            this.toArtifact = value;
            return this;
        }

        public Builder databaseId(@Nullable String value) {
            this.databaseId = value;
            return this;
        }

        public UpdateTransaction build() {
            return new UpdateTransaction(this);
        }
    }
}
