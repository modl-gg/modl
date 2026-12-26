package gg.modl.backend.livemoderation.ingest;

sealed interface EpisodeRoute {
    record Escalate(PendingEscalation pending) implements EpisodeRoute {
    }

    record Ended(EpisodeEnd end) implements EpisodeRoute {
    }

    record Deferred() implements EpisodeRoute {
    }
}
