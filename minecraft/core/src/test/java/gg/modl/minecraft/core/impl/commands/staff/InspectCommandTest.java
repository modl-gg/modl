package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.core.locale.LocaleManager;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class InspectCommandTest {
    private static final Instant ISSUED = Instant.ofEpochMilli(1_776_735_408_919L);

    @Test
    void anExpiredBanIsShownAsInactive() {
        PunishmentDetailResponse.PunishmentDetail expired = PunishmentDetailResponse.PunishmentDetail.builder()
                .issued(ISSUED)
                .active(false)
                .data(Collections.singletonMap("duration", (Object) 60_000L))
                .build();

        assertEquals("status_inactive", InspectCommand.detailStatusKey(expired));
    }

    @Test
    void aRunningBanIsShownAsActive() {
        PunishmentDetailResponse.PunishmentDetail running = PunishmentDetailResponse.PunishmentDetail.builder()
                .issued(ISSUED)
                .active(true)
                .build();

        assertEquals("status_active", InspectCommand.detailStatusKey(running));
    }

    @Test
    void aDetailWithoutTheStateFieldReadsTheStoredState() {
        PunishmentDetailResponse.PunishmentDetail stored = PunishmentDetailResponse.PunishmentDetail.builder()
                .data(Collections.singletonMap("active", (Object) false))
                .build();

        assertEquals("status_inactive", InspectCommand.detailStatusKey(stored));
    }

    @Test
    void aPardonAndARollbackWinOverTheActiveState() {
        PunishmentDetailResponse.PunishmentDetail pardoned = PunishmentDetailResponse.PunishmentDetail.builder()
                .active(false)
                .modifications(Collections.singletonList(new Modification(Modification.Type.MANUAL_PARDON, "Admin", ISSUED, null)))
                .build();
        PunishmentDetailResponse.PunishmentDetail rolledBack = PunishmentDetailResponse.PunishmentDetail.builder()
                .active(false)
                .modifications(Collections.singletonList(new Modification(Modification.Type.ROLLBACK, "Admin", ISSUED, null)))
                .build();

        assertEquals("status_pardoned", InspectCommand.detailStatusKey(pardoned));
        assertEquals("status_rolled_back", InspectCommand.detailStatusKey(rolledBack));
    }

    @Test
    void theIssuedDateIsFormattedForTheLocaleInsteadOfPrintedRaw() {
        LocaleManager locale = new LocaleManager();

        String printed = locale.formatDate(ISSUED);

        assertNotEquals(ISSUED.toString(), printed);
        assertNotEquals(locale.getUnknownWord(), printed);
        assertEquals(locale.getUnknownWord(), locale.formatDate(null));
    }
}
