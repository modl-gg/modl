package gg.modl.backend.livemoderation.repository;

import java.time.Instant;

public record EpisodeEvidence(long chatLogId, String text, Instant sentAt, String serverName, boolean bySubject) {
}
