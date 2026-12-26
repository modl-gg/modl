package gg.modl.minecraft.core.imports.support;

import gg.modl.minecraft.core.imports.source.PunishmentKind;
import gg.modl.minecraft.core.imports.source.SourcePunishment;
import gg.modl.minecraft.core.imports.sql.BatchedPlayers;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SoleOwnersTest {
    @Test
    void anAddressBelongsOnlyToTheOneAccountThatEverUsedIt() {
        SoleOwners owners = new SoleOwners();
        owners.used("198.51.100.7", "alice");
        owners.used("198.51.100.7", "alice");
        owners.used("198.51.100.8", "alice");
        owners.used("198.51.100.8", "bob");
        owners.used("198.51.100.8", "alice");

        assertEquals("alice", owners.soleOwner("198.51.100.7"));
        assertNull(owners.soleOwner("198.51.100.8"));
        assertNull(owners.soleOwner("203.0.113.9"));
    }

    @Test
    void theOwnersOfManyAddressesAreLookedUpInChunksAndOnlyOncePerStoredForm() throws Exception {
        List<AddressPunishment> addressed = new ArrayList<>();
        for (int index = 0; index <= BatchedPlayers.BATCH_SIZE; index++) {
            String address = "10.0." + index / 256 + "." + index % 256;
            addressed.add(new AddressPunishment(address, ban("first-" + index)));
            addressed.add(new AddressPunishment(address, ban("second-" + index)));
        }
        addressed.add(new AddressPunishment(null, ban("no-address")));
        List<Integer> chunks = new ArrayList<>();

        SoleOwners owners = SoleOwners.of(addressed, (addresses, found) -> {
            chunks.add(addresses.size());
            for (byte[] address : addresses) found.used(PlayerKeys.addressOrNull(address), "alice");
        });

        assertEquals(List.of(BatchedPlayers.BATCH_SIZE, BatchedPlayers.BATCH_SIZE, 2), chunks);
        assertEquals("alice", owners.soleOwner("10.0.0.0"));
    }

    @Test
    void anAddressPunishmentGoesToItsOwnerOrCountsAsWithoutAccount() {
        SoleOwners owners = new SoleOwners();
        owners.used("198.51.100.7", "alice");
        InventoryCounter counts = new InventoryCounter();
        Map<String, List<SourcePunishment>> byOwner = new HashMap<>();

        owners.attribute(List.of(new AddressPunishment("198.51.100.7", ban("owned")),
                new AddressPunishment("203.0.113.9", ban("unknown")), new AddressPunishment(null, ban("broken"))), counts, byOwner);

        assertEquals(Map.of("alice", List.of(ban("owned").attributedToTheOnlyAccountOfItsAddress())), byOwner);
        assertEquals(2, counts.toInventory(0).getWithoutAccount());
    }

    private static SourcePunishment ban(String id) {
        return SourcePunishment.builder().id(id).kind(PunishmentKind.BAN).issuedAt(1).build();
    }
}
