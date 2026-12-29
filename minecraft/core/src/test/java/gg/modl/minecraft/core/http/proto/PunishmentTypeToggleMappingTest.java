package gg.modl.minecraft.core.http.proto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.proto.modl.v1.PunishmentTypesResponse.PunishmentTypeData;
import java.util.List;
import org.junit.jupiter.api.Test;

class PunishmentTypeToggleMappingTest {

    @Test
    void theVoiceToggleDefaultIsPresentOnlyWhenTheBackendSendsIt() {
        List<PunishmentTypesResponse.PunishmentTypeData> types = StaffRoleProtoMapper.toPunishmentTypesResponse(
            gg.modl.proto.modl.v1.PunishmentTypesResponse.newBuilder()
                .addData(type(1))
                .addData(type(2).setVoiceToggleDefault(true))
                .addData(type(3).setVoiceToggleDefault(false))
                .build()).getData();

        assertNull(types.get(0).getVoiceToggleDefault());
        assertEquals(true, types.get(1).getVoiceToggleDefault());
        assertEquals(false, types.get(2).getVoiceToggleDefault());
    }

    @Test
    void theSilentToggleStartsOffForABackendThatDoesNotSendIt() {
        List<PunishmentTypesResponse.PunishmentTypeData> types = StaffRoleProtoMapper.toPunishmentTypesResponse(
            gg.modl.proto.modl.v1.PunishmentTypesResponse.newBuilder()
                .addData(type(1))
                .addData(type(2).setSilentToggleDefault(true))
                .build()).getData();

        assertFalse(types.get(0).isSilentToggleDefault());
        assertTrue(types.get(1).isSilentToggleDefault());
    }

    private static PunishmentTypeData.Builder type(int ordinal) {
        return PunishmentTypeData.newBuilder().setName("Type " + ordinal).setOrdinal(ordinal);
    }
}
