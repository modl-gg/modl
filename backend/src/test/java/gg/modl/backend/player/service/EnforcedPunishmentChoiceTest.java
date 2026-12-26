package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.player.PunishmentStore;
import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentData;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.settings.data.VoiceScope;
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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class EnforcedPunishmentChoiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final MuteChannels BOTH = new MuteChannels(true, true);

    private final PlayerStatusCalculator calculator = new PlayerStatusCalculator(mock(PunishmentTypeService.class),
        mock(OffenderThresholdSettingsService.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aChatMuteAndAVoiceMuteEachHoldTheirOwnSlot() {
        Punishment chat = mute("CHAT0001", 600, VoiceScope.CHAT, false);
        Punishment voice = mute("VOICE001", 300, VoiceScope.VOICE, true);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(chat, voice), true);

        assertThat(chosen).extracting(EnforcedPunishmentChoice.Enforced::punishment).containsExactly(chat, voice);
        assertThat(chosen.get(0).slots()).containsExactly(EnforcementSlot.CHAT_MUTE);
        assertThat(chosen.get(1).slots()).containsExactly(EnforcementSlot.VOICE_MUTE);
    }

    @Test
    void theEarliestMuteHoldsEachSlotAndTheLaterOneIsStillDelivered() {
        Punishment older = mute("OLDER001", 900, VoiceScope.CHAT_AND_VOICE, true);
        Punishment newer = mute("NEWER001", 60, VoiceScope.CHAT_AND_VOICE, true);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(newer, older), true);

        assertThat(chosen).extracting(EnforcedPunishmentChoice.Enforced::punishment).containsExactly(older, newer);
        assertThat(chosen.get(0).slots()).isEqualTo(Set.of(EnforcementSlot.CHAT_MUTE, EnforcementSlot.VOICE_MUTE));
        assertThat(chosen.get(1).slots()).isEmpty();
        assertThat(chosen.get(1).channels()).isEqualTo(BOTH);
    }

    @Test
    void aChatAndVoiceMuteBesideAnOlderChatMuteCarriesEveryChannelItCovers() {
        Punishment chatOnly = mute("CHAT0001", 900, VoiceScope.CHAT, false);
        Punishment both = mute("BOTH0001", 60, VoiceScope.CHAT_AND_VOICE, true);

        List<EnforcedPunishmentChoice.Enforced> chosen = select(List.of(both, chatOnly), true);

        assertThat(chosen).extracting(EnforcedPunishmentChoice.Enforced::punishment).containsExactly(chatOnly, both);
        assertThat(chosen.get(1).slots()).containsExactly(EnforcementSlot.VOICE_MUTE);
        assertThat(chosen.get(1).channels()).isEqualTo(BOTH);
    }

    @Test
    void aMuteWithoutEnforcedChannelsIsNotDelivered() {
        Punishment muted = mute("NONE0001", 60, VoiceScope.VOICE, true);

        assertThat(select(List.of(muted), false)).isEmpty();
    }

    @Test
    void aKickIsDeliveredOnlyInTheSessionItWasIssuedIn() {
        Punishment kick = PunishmentStore.draft("KICK0001", PunishmentStore.KICK, null, null, null);
        Instant issued = kick.getIssued();

        assertThat(selectInSession(kick, issued.minusMillis(1))).hasSize(1);
        assertThat(selectInSession(kick, issued)).hasSize(1);
        assertThat(selectInSession(kick, issued.plusMillis(1))).isEmpty();
        assertThat(selectInSession(kick, null)).isEmpty();
    }

    @Test
    void aKickThatWasCarriedOutOrRolledBackIsNotDelivered() {
        Punishment carriedOut = PunishmentStore.draft("KICK0001", PunishmentStore.KICK, null, PunishmentStore.NOW, null);
        Punishment rolledBack = PunishmentStore.draft("KICK0002", PunishmentStore.KICK, null, null, null);
        rolledBack.getModifications().add(PunishmentStore.change("M1", "ROLLBACK", PunishmentStore.NOW, null));

        assertThat(selectInSession(carriedOut, carriedOut.getIssued())).isEmpty();
        assertThat(selectInSession(rolledBack, rolledBack.getIssued())).isEmpty();
    }

    private List<EnforcedPunishmentChoice.Enforced> select(List<Punishment> punishments, boolean voiceMutesEnforced) {
        return EnforcedPunishmentChoice.select(punishments, calculator, channels(voiceMutesEnforced), null);
    }

    private List<EnforcedPunishmentChoice.Enforced> selectInSession(Punishment kick, @Nullable Instant sessionStart) {
        return EnforcedPunishmentChoice.select(List.of(kick), calculator, channels(true), sessionStart);
    }

    private MuteChannelResolver channels(boolean voiceMutesEnforced) {
        return new MuteChannelResolver(calculator, TestPunishmentTypes.lookupOf(List.of()), voiceMutesEnforced);
    }

    private static Punishment mute(String id, long issuedSecondsAgo, VoiceScope scope, boolean voiceMute) {
        Instant issued = NOW.minusSeconds(issuedSecondsAgo);
        Map<String, Object> data = new HashMap<>(Map.of("enforcementCategory", "MUTE",
            PunishmentData.VOICE_SCOPE, scope.name(), PunishmentData.VOICE_MUTE, voiceMute));
        return new Punishment(id, 1, "Mod", null, PunishmentIssuerKind.STAFF, issued, issued, new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), data);
    }
}
