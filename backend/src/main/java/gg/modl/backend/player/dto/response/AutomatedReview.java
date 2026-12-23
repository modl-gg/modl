package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.data.punishment.Punishment;

public record AutomatedReview(boolean confirmed, boolean awaitingConfirmation) {
    public static final AutomatedReview NONE = new AutomatedReview(false, false);

    public static AutomatedReview of(Punishment punishment) {
        return new AutomatedReview(punishment.isAutomatedConfirmed(), punishment.awaitsConfirmation());
    }
}
