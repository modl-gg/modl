package gg.modl.backend.player.address;

import gg.modl.backend.player.data.Player;
import java.util.List;

public record AddressSharers(List<Player> players, boolean truncated) {
    public AddressSharers {
        players = List.copyOf(players);
    }
}
