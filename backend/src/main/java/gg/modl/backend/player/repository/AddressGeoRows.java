package gg.modl.backend.player.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYER_IPS;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.player.address.IpGeo;
import java.util.List;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;

final class AddressGeoRows {
    static final int ADDRESS_ROWS_PER_UNIT = 500;
    private static final String BEFORE_EVERY_PLAYER = "";

    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;

    AddressGeoRows(DSLContext dsl, UnitOfWork unitOfWork) {
        this.dsl = dsl;
        this.unitOfWork = unitOfWork;
    }

    int update(String address, IpGeo geo) {
        StoredGeo stored = StoredGeo.of(geo);
        int updated = 0;
        String after = BEFORE_EVERY_PLAYER;
        while (true) {
            String cursor = after;
            List<String> playerIds = unitOfWork.write(() -> updateNext(address, stored, cursor));
            updated += playerIds.size();
            if (playerIds.size() < ADDRESS_ROWS_PER_UNIT) {
                return updated;
            }
            after = playerIds.getLast();
        }
    }

    private List<String> updateNext(String address, StoredGeo geo, String afterPlayerId) {
        List<String> playerIds = dsl.select(PLAYER_IPS.PLAYER_ID)
            .from(PLAYER_IPS)
            .where(PLAYER_IPS.IP.eq(address))
            .and(PLAYER_IPS.PLAYER_ID.gt(afterPlayerId))
            .and(geo.differsFromStored())
            .orderBy(PLAYER_IPS.PLAYER_ID)
            .limit(ADDRESS_ROWS_PER_UNIT)
            .fetch(PLAYER_IPS.PLAYER_ID);
        if (!playerIds.isEmpty()) {
            dsl.update(PLAYER_IPS)
                .set(PLAYER_IPS.COUNTRY, geo.country())
                .set(PLAYER_IPS.REGION, geo.region())
                .set(PLAYER_IPS.ASN, geo.asn())
                .set(PLAYER_IPS.IS_PROXY, geo.proxy())
                .set(PLAYER_IPS.IS_HOSTING, geo.hosting())
                .where(PLAYER_IPS.IP.eq(address))
                .and(PLAYER_IPS.PLAYER_ID.in(playerIds))
                .execute();
        }
        return playerIds;
    }

    private record StoredGeo(Field<String> country, Field<String> region, Field<String> asn, Field<Boolean> proxy,
                             Field<Boolean> hosting) {
        static StoredGeo of(IpGeo geo) {
            return new StoredGeo(
                text(PLAYER_IPS.COUNTRY, geo.country()),
                text(PLAYER_IPS.REGION, geo.region()),
                text(PLAYER_IPS.ASN, geo.asn()),
                DSL.val(geo.proxy(), PLAYER_IPS.IS_PROXY),
                DSL.val(geo.hosting(), PLAYER_IPS.IS_HOSTING));
        }

        private static Field<String> text(TableField<?, String> field, @Nullable String value) {
            return DSL.val(PlayerColumns.fitOrNull(field, value), field);
        }

        Condition differsFromStored() {
            return PLAYER_IPS.COUNTRY.isDistinctFrom(country)
                .or(PLAYER_IPS.REGION.isDistinctFrom(region))
                .or(PLAYER_IPS.ASN.isDistinctFrom(asn))
                .or(PLAYER_IPS.IS_PROXY.isDistinctFrom(proxy))
                .or(PLAYER_IPS.IS_HOSTING.isDistinctFrom(hosting));
        }
    }
}
