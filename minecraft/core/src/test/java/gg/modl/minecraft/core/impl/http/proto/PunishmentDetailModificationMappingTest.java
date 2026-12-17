package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.Modification;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PunishmentDetailModificationMappingTest {
    private static final long ONE_HOUR = 3_600_000L;

    @Test
    void aDetailModificationIsReadIntoATypedValue() {
        Map<String, Object> fields = new HashMap<>();
        fields.put("type", "APPEAL_DURATION_CHANGE");
        fields.put("issuerName", "Admin");
        fields.put("date", "2026-04-21T01:36:48.919Z");
        fields.put("effectiveDuration", (double) ONE_HOUR);
        fields.put("reason", "Shortened after appeal");
        fields.put("issuerId", "staff-1");
        fields.put("appealTicketId", "ticket-9");

        Modification modification = PunishmentProtoMapper.toDetailModification(fields);

        assertEquals(Modification.Type.APPEAL_DURATION_CHANGE, modification.getType());
        assertEquals("Admin", modification.getIssuer());
        assertEquals(Instant.parse("2026-04-21T01:36:48.919Z"), modification.getIssued());
        assertEquals(ONE_HOUR, modification.getEffectiveDuration());
        assertEquals("Shortened after appeal", modification.getReason());
        assertEquals("staff-1", modification.getIssuerId());
        assertEquals("ticket-9", modification.getAppealTicketId());
    }

    @Test
    void aDateInEpochMillisIsRead() {
        Modification modification = PunishmentProtoMapper.toDetailModification(
                Collections.singletonMap("date", (Object) 1776735408919d));

        assertEquals(Instant.ofEpochMilli(1776735408919L), modification.getIssued());
    }

    @Test
    void unknownOrMissingFieldsStayEmpty() {
        Modification modification = PunishmentProtoMapper.toDetailModification(
                Collections.singletonMap("type", (Object) "REMOVED_TYPE"));

        assertNull(modification.getType());
        assertNull(modification.getIssuer());
        assertNull(modification.getIssued());
        assertNull(modification.getEffectiveDuration());
        assertNull(modification.getReason());
        assertNull(modification.getIssuerId());
        assertNull(modification.getAppealTicketId());
    }

    @Test
    void anEmptyLegacyReasonIsNoReason() {
        Modification modification = PunishmentProtoMapper.toDetailModification(
                Collections.singletonMap("reason", (Object) ""));

        assertNull(modification.getReason());
    }
}
