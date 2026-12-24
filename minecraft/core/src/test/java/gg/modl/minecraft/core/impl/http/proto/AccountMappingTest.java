package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.proto.modl.v1.Account;
import gg.modl.proto.modl.v1.PlayerNameResponse;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccountMappingTest {
    @Test
    void anAccountKeepsItsMinecraftId() {
        UUID uuid = UUID.randomUUID();

        assertEquals(uuid, PlayerProtoMapper.toPlayerNameResponse(withAccountOf(uuid.toString())).getPlayer().getMinecraftUuid());
    }

    @Test
    void anAccountWithoutAValidMinecraftIdIsRefusedNamingTheValue() {
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> PlayerProtoMapper.toPlayerNameResponse(withAccountOf("broken")));

        assertEquals("Backend sent an account with an invalid minecraftUuid: broken", refused.getMessage());
    }

    private static PlayerNameResponse withAccountOf(String minecraftUuid) {
        return PlayerNameResponse.newBuilder().setPlayer(Account.newBuilder().setMinecraftUuid(minecraftUuid)).build();
    }
}
