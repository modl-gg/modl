package gg.modl.backend.player.address;

import org.jspecify.annotations.Nullable;
import java.util.List;
import gg.modl.backend.player.dto.response.PlayerAccountView;

public sealed interface LinkedAccountsResult permits LinkedAccountsResult.Found, LinkedAccountsResult.NotFound {

    record Found(
        List<PlayerAccountView> linkedAccounts,
        @Nullable Integer totalCount,
        @Nullable Integer page,
        @Nullable Boolean hasMore,
        boolean truncated
    ) implements LinkedAccountsResult {
    }

    record NotFound(String message) implements LinkedAccountsResult {
    }
}
