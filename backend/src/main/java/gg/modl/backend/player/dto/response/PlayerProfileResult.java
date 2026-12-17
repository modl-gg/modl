package gg.modl.backend.player.dto.response;

public sealed interface PlayerProfileResult permits PlayerProfileResult.Found, PlayerProfileResult.NotFound {

    record Found(PlayerAccountView profile) implements PlayerProfileResult {
    }

    record NotFound(String message) implements PlayerProfileResult {
    }
}
