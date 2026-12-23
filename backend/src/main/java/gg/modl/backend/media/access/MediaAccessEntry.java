package gg.modl.backend.media.access;

import gg.modl.backend.media.MediaKind;
import java.time.Instant;

public record MediaAccessEntry(String id, String staffId, String staffName, MediaKind kind, String mediaId,
                               MediaAccessKind access, Instant accessedAt) {
}
