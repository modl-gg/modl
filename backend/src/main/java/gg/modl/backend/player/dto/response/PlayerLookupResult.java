package gg.modl.backend.player.dto.response;

public sealed interface PlayerLookupResult permits PlayerLookupResult.Found, PlayerLookupResult.NotFound {

    record Found(String message, PlayerLookupView data) implements PlayerLookupResult {
    }

    record NotFound(String message) implements PlayerLookupResult {
    }
}
