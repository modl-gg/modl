package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EnforcedPunishmentChoiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final MuteChannels CHAT = new MuteChannels(true, false);
    private static final MuteChannels VOICE = new MuteChannels(false, true);
    private static final MuteChannels BOTH = new MuteChannels(true, true);

    private final PlayerStatusCalculator calculator = new PlayerStatusCalculator(mock(PunishmentTypeService.class),
        mock(OffenderThresholdSettingsService.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aChatMuteAndAVoiceMuteEachHoldTheirOwnSlot() {
        Punishment chat = mute("CHAT0001", 600);
        Punishment voice = mute("VOICE001", 300);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(chat, voice), Map.of(chat, CHAT, voice, VOICE));

        assertThat(chosen).extracting(EnforcedPunishmentChoice.Enforced::punishment).containsExactly(chat, voice);
        assertThat(chosen.get(0).slots()).containsExactly(EnforcementSlot.CHAT_MUTE);
        assertThat(chosen.get(1).slots()).containsExactly(EnforcementSlot.VOICE_MUTE);
    }

    @Test
    void theEarliestMuteWinsEachSlotItHolds() {
        Punishment older = mute("OLDER001", 900);
        Punishment newer = mute("NEWER001", 60);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(newer, older), Map.of(older, BOTH, newer, BOTH));

        assertThat(chosen).singleElement().satisfies(enforced -> {
            assertThat(enforced.punishment()).isSameAs(older);
            assertThat(enforced.slots()).isEqualTo(Set.of(EnforcementSlot.CHAT_MUTE, EnforcementSlot.VOICE_MUTE));
        });
    }

    @Test
    void aVoiceOnlyMuteStillFillsTheVoiceSlotBesideAnOlderChatMute() {
        Punishment chatOnly = mute("CHAT0001", 900);
        Punishment both = mute("BOTH0001", 60);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(both, chatOnly), Map.of(chatOnly, CHAT, both, BOTH));

        assertThat(chosen).extracting(EnforcedPunishmentChoice.Enforced::punishment).containsExactly(chatOnly, both);
        assertThat(chosen.get(1).deliveredChannels()).isEqualTo(VOICE);
    }

    @Test
    void aMuteWithoutChannelsIsNotDelivered() {
        Punishment muted = mute("NONE0001", 60);

        assertThat(select(List.of(muted), Map.of(muted, MuteChannels.NONE))).isEmpty();
    }

    private List<EnforcedPunishmentChoice.Enforced> select(List<Punishment> punishments, Map<Punishment, MuteChannels> channels) {
        return EnforcedPunishmentChoice.select(punishments, calculator, channels::get);
    }

    private static Punishment mute(String id, long issuedSecondsAgo) {
        Instant issued = NOW.minusSeconds(issuedSecondsAgo);
        return new Punishment(id, 1, "Mod", null, PunishmentIssuerKind.STAFF, issued, issued, new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>(Map.of("enforcementCategory", "MUTE")));
    }
}
