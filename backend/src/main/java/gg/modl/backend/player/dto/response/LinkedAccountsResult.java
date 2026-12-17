package gg.modl.backend.player.dto.response;

import org.jspecify.annotations.Nullable;
import java.util.List;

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
