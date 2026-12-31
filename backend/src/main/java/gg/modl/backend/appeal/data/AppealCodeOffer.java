package gg.modl.backend.appeal.data;

import java.time.Duration;

public record AppealCodeOffer(Duration validFor, boolean shownInChat, boolean rejoinNeeded) {
}
