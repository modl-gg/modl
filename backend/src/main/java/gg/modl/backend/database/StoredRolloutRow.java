package gg.modl.backend.database;

import static gg.modl.backend.database.jooq.Tables.INSTANCE_STATE;

import org.jooq.Condition;
import org.jooq.DSLContext;

public final class StoredRolloutRow {
    private StoredRolloutRow() {
    }

    public static boolean clear(DSLContext dsl, Condition rollout) {
        return dsl.update(INSTANCE_STATE)
            .setNull(INSTANCE_STATE.ROLLOUT_VERSION)
            .setNull(INSTANCE_STATE.ROLLOUT_RELEASE_JSON)
            .setNull(INSTANCE_STATE.ROLLOUT_STARTED_AT)
            .set(INSTANCE_STATE.ROLLOUT_RESTARTING, false)
            .set(INSTANCE_STATE.ROLLOUT_CONTINUED, false)
            .where(rollout)
            .execute() == 1;
    }
}
