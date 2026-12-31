package gg.modl.backend.appeal.repository;

import static gg.modl.backend.database.jooq.Tables.APPEAL_CODES;

import gg.modl.backend.appeal.data.AppealCode;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.jooq.tables.records.AppealCodesRecord;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqAppealCodeRepository implements AppealCodeRepository {
    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;
    private final InsertIfAbsent insertIfAbsent;

    @Override
    public Optional<AppealCode> findValid(String punishmentId, Instant now) {
        return unitOfWork.read(() -> dsl.selectFrom(APPEAL_CODES)
            .where(ColumnLookups.matches(APPEAL_CODES.PUNISHMENT_ID, punishmentId))
            .and(APPEAL_CODES.EXPIRES_AT.gt(now))
            .fetchOptional()
            .map(JooqAppealCodeRepository::toCode));
    }

    @Override
    public List<AppealCode> findValidOfPlayer(String playerUuid, Instant now) {
        return unitOfWork.read(() -> dsl.selectFrom(APPEAL_CODES)
            .where(ColumnLookups.matches(APPEAL_CODES.PLAYER_UUID, playerUuid))
            .and(APPEAL_CODES.EXPIRES_AT.gt(now))
            .orderBy(APPEAL_CODES.EXPIRES_AT, APPEAL_CODES.PUNISHMENT_ID)
            .fetch()
            .map(JooqAppealCodeRepository::toCode));
    }

    @Override
    public void replace(AppealCode code) {
        AppealCodesRecord row = new AppealCodesRecord(
            TextLimits.require(APPEAL_CODES.PUNISHMENT_ID, code.punishmentId()),
            TextLimits.require(APPEAL_CODES.PLAYER_UUID, code.playerUuid()),
            TextLimits.require(APPEAL_CODES.CODE, code.code()),
            code.expiresAt());
        unitOfWork.write(() -> {
            delete(code.punishmentId());
            if (!insertIfAbsent.onPrimaryKey(APPEAL_CODES).insert(row)) {
                throw new ConcurrentUpdateException("Another appeal code was made for this punishment at the same time");
            }
        });
    }

    @Override
    public void useUp(String punishmentId) {
        unitOfWork.write(() -> {
            if (delete(punishmentId) != 1) {
                throw new ConcurrentUpdateException("The appeal code was used at the same time");
            }
        });
    }

    private int delete(String punishmentId) {
        return dsl.deleteFrom(APPEAL_CODES)
            .where(ColumnLookups.matches(APPEAL_CODES.PUNISHMENT_ID, punishmentId))
            .execute();
    }

    private static AppealCode toCode(AppealCodesRecord row) {
        return new AppealCode(row.getPunishmentId(), row.getPlayerUuid(), row.getCode(), row.getExpiresAt());
    }
}
