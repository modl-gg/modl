package gg.modl.minecraft.core.imports.support;

import gg.modl.minecraft.core.imports.source.SourcePunishment;
import gg.modl.minecraft.core.imports.sql.BatchedPlayers;
import org.jspecify.annotations.Nullable;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SoleOwners {
    private final Map<String, String> ownerByAddress = new HashMap<>();
    private final Set<String> shared = new HashSet<>();

    public static SoleOwners of(List<AddressPunishment> addressed, Lookup lookup) throws SQLException {
        Set<String> addresses = new LinkedHashSet<>();
        for (AddressPunishment entry : addressed) {
            if (entry.getAddress() != null) addresses.add(entry.getAddress());
        }
        List<byte[]> raw = new ArrayList<>();
        for (String address : addresses) {
            byte[] bytes = PlayerKeys.bytesOfAddress(address);
            if (bytes != null) raw.add(bytes);
        }
        SoleOwners owners = new SoleOwners();
        for (List<byte[]> chunk : BatchedPlayers.chunks(raw)) lookup.find(chunk, owners);
        return owners;
    }

    public void used(@Nullable String address, @Nullable String account) {
        if (address == null || account == null || shared.contains(address)) return;
        String owner = ownerByAddress.putIfAbsent(address, account);
        if (owner != null && !owner.equals(account)) {
            ownerByAddress.remove(address);
            shared.add(address);
        }
    }

    public @Nullable String soleOwner(@Nullable String address) {
        return address == null ? null : ownerByAddress.get(address);
    }

    public void attribute(List<AddressPunishment> addressed, InventoryCounter counts, Map<String, List<SourcePunishment>> byOwner) {
        for (AddressPunishment entry : addressed) {
            String owner = soleOwner(entry.getAddress());
            if (owner == null) {
                counts.withoutAccount();
                continue;
            }
            byOwner.computeIfAbsent(owner, unseen -> new ArrayList<>())
                    .add(entry.getPunishment().attributedToTheOnlyAccountOfItsAddress());
        }
    }

    @FunctionalInterface
    public interface Lookup {
        void find(List<byte[]> addresses, SoleOwners owners) throws SQLException;
    }
}
