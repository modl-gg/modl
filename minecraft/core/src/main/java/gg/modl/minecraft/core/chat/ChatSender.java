package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.core.command.ConnectedPlayers;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;

import java.util.Optional;
import java.util.UUID;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ChatSender {
    UUID uuid;
    String name;

    public static <P> Optional<ChatSender> connected(ConnectedPlayers<P> players, P player, UUID uuid, String name) {
        return players.isConnected(player, uuid) ? Optional.of(new ChatSender(uuid, name)) : Optional.empty();
    }
}
