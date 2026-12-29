package gg.modl.backend.player.sync;

public record SyncResult(
    String timestamp,
    SyncDataView data
) {
}
