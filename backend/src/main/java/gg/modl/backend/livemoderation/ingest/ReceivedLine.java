package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.log.service.StoredChatLine;
import java.time.Instant;

record ReceivedLine(StoredChatLine line, Instant receivedAt) {
}
