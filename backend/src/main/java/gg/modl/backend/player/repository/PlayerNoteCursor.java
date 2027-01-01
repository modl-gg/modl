package gg.modl.backend.player.repository;

import java.time.Instant;

public record PlayerNoteCursor(Instant date, int sequence) {
}
