package gg.modl.backend.voice.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.infrastructure.util.UuidUtils;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqVoiceExemptionRepository implements VoiceExemptionRepository {
    private final DSLContext dsl;

    @Override
    public boolean isExempt(String minecraftUuid) {
        String uuid = UuidUtils.normalize(minecraftUuid);
        if (!TextLimits.canMatch(PLAYERS.MINECRAFT_UUID, uuid)) {
            return false;
        }
        return dsl.fetchExists(dsl.selectOne().from(PLAYERS)
            .where(PLAYERS.MINECRAFT_UUID.eq(uuid))
            .and(PLAYERS.VOICE_EXEMPT_AT.isNotNull()));
    }

    @Override
    public boolean setExempt(String minecraftUuid, boolean exempt, String actor, Instant at) {
        String uuid = UuidUtils.normalize(minecraftUuid);
        if (!TextLimits.canMatch(PLAYERS.MINECRAFT_UUID, uuid)) {
            return false;
        }
        return dsl.update(PLAYERS)
            .set(PLAYERS.VOICE_EXEMPT_AT, exempt ? at : null)
            .set(PLAYERS.VOICE_EXEMPT_BY, exempt ? TextLimits.require(PLAYERS.VOICE_EXEMPT_BY, actor) : null)
            .where(PLAYERS.MINECRAFT_UUID.eq(uuid))
            .execute() > 0;
    }
}
