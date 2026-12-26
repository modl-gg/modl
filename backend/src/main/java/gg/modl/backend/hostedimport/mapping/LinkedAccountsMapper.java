package gg.modl.backend.hostedimport.mapping;

import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueLog;
import gg.modl.backend.player.data.PlayerDataKeys;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
public final class LinkedAccountsMapper {
    private final IssueLog issues;

    public Optional<LinkedAccounts> map(ArchiveDocument source) {
        UUID player = source.uuid("minecraftUuid");
        if (player == null) {
            return Optional.empty();
        }
        Set<String> linked = source.document("data").map(data -> linkedUuids(data, player)).orElseGet(Set::of);
        return linked.isEmpty() ? Optional.empty() : Optional.of(new LinkedAccounts(player.toString(), List.copyOf(linked)));
    }

    private Set<String> linkedUuids(ArchiveDocument data, UUID player) {
        Set<String> linked = new LinkedHashSet<>();
        for (@Nullable Object value : data.list(PlayerDataKeys.LINKED_ACCOUNTS)) {
            UUID uuid = ArchiveDocument.uuidOf(value);
            if (uuid == null) {
                issues.report(IssueCode.REFERENCE_DANGLING, player.toString());
            } else if (!uuid.equals(player)) {
                linked.add(uuid.toString());
            }
        }
        return linked;
    }

    public record LinkedAccounts(String playerUuid, List<String> linkedUuids) {
    }
}
