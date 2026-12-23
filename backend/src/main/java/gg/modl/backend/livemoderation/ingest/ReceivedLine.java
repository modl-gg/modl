package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.player.service.StoredChatLine;
import java.time.Instant;

record ReceivedLine(StoredChatLine line, Instant receivedAt) {
}
