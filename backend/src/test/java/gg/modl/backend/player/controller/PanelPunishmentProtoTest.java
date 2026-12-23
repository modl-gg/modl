package gg.modl.backend.player.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.MuteStanding;
import gg.modl.backend.player.dto.response.AutomatedReview;
import gg.modl.backend.player.dto.response.PunishmentResponse;
import gg.modl.proto.modl.v1.MuteChannel;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PanelPunishmentProtoTest {
    @Test
    void everyOptionChosenAtIssueTravelsToThePanel() {
        gg.modl.proto.modl.v1.PunishmentResponse wire = PanelPlayerProtoMapper.toPunishment(punishment(true, true, true));

        assertThat(wire.getAltBlocking()).isTrue();
        assertThat(wire.getStatWiping()).isTrue();
        assertThat(wire.getSilent()).isTrue();
    }

    @Test
    void theStaffVoiceChoiceTravelsApartFromTheEnforcedChannels() {
        PunishmentResponse muted = new PunishmentResponse("AB12CD34", "Manual Mute", 1, "Console",
            Instant.parse("2026-06-15T13:58:00Z"), null, true, "x", null, null, true, null, null, null, null, null, false,
            "Mute", List.of(), List.of(), List.of(), List.of(), null, false, AutomatedReview.NONE,
            new MuteStanding(new MuteChannels(true, false), true));

        gg.modl.proto.modl.v1.PunishmentResponse wire = PanelPlayerProtoMapper.toPunishment(muted);

        assertThat(wire.getChannelsList()).containsExactly(MuteChannel.MUTE_CHANNEL_CHAT);
        assertThat(wire.hasVoiceMute()).isTrue();
        assertThat(wire.getVoiceMute()).isTrue();
        assertThat(PanelPlayerProtoMapper.toPunishment(punishment(false, false, false)).hasVoiceMute()).isFalse();
    }

    @Test
    void anAnnouncedPunishmentIsNotSilent() {
        gg.modl.proto.modl.v1.PunishmentResponse wire = PanelPlayerProtoMapper.toPunishment(punishment(false, false, false));

        assertThat(wire.getAltBlocking()).isFalse();
        assertThat(wire.getStatWiping()).isFalse();
        assertThat(wire.getSilent()).isFalse();
    }

    private static PunishmentResponse punishment(boolean altBlocking, boolean statWiping, boolean silent) {
        return new PunishmentResponse("AB12CD34", "Manual Ban", 2, "Console", Instant.parse("2026-06-15T13:58:00Z"),
            null, true, "x", null, null, true, null, null, null, altBlocking, statWiping, silent, "Ban",
            List.of(), List.of(), List.of(), List.of(), null, false, AutomatedReview.NONE, MuteStanding.NONE);
    }
}
