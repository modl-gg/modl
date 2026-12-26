package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IAmMutedCommandTest {
    private static final String CHAT_NOTICE = "iammuted.notification_to_target", VOICE_NOTICE = "iammuted.voice_line",
            SENT = "iammuted.success_message", COOLDOWN = "iammuted.cooldown_message";

    private final PlayerCommandFixture fixture = new PlayerCommandFixture();
    private final CachedProfile profile =
            fixture.staff.cache.getRegistry().createProfile(fixture.sender.getUuid(), PlayerConnection.of(new Object()));
    private final IAmMutedCommand command =
            new IAmMutedCommand(fixture.platform, fixture.staff.cache, fixture.staff.locale, fixture.targets);

    @Test
    void aPlayerWithoutAMuteIsToldSo() {
        run(PlayerCommandFixture.TARGET_NAME);

        assertReplies("iammuted.not_muted");
        assertTargetReceived();
    }

    @Test
    void aChatMuteAVoiceMuteAndBothAreEachNamed() {
        mute("CHAT0001", true, false);
        run(PlayerCommandFixture.TARGET_NAME);
        assertTargetReceived(CHAT_NOTICE);

        PlayerCommandFixture voiceOnly = new PlayerCommandFixture();
        informTargetOf(voiceOnly, false, true);
        assertEquals(Collections.singletonList(VOICE_NOTICE), received(voiceOnly));

        PlayerCommandFixture both = new PlayerCommandFixture();
        informTargetOf(both, true, true);
        assertEquals(Arrays.asList(CHAT_NOTICE, VOICE_NOTICE), received(both));
    }

    @Test
    void anOfflineNameAndAVanishedPlayerAnswerAlike() {
        mute("CHAT0001", true, false);
        run(PlayerName.parse("Nobody"));
        fixture.assertAnsweredNotOnline();

        PlayerCommandFixture hidden = new PlayerCommandFixture();
        hidden.vanishTarget();
        informTargetOf(hidden, true, false);
        hidden.assertAnsweredNotOnline();
    }

    @Test
    void aSenderInStaffModeReachesAVanishedPlayer() {
        mute("CHAT0001", true, false);
        fixture.vanishTarget();
        fixture.enterStaffMode();

        run(PlayerCommandFixture.TARGET_NAME);

        assertReplies(SENT);
        assertTargetReceived(CHAT_NOTICE);
    }

    @Test
    void theCooldownStartsOnlyWithAMessageThatWasSent() {
        mute("CHAT0001", true, false);

        run(PlayerName.parse("Nobody"));
        run(PlayerCommandFixture.SENDER_NAME);
        run(PlayerCommandFixture.TARGET_NAME);
        run(PlayerCommandFixture.TARGET_NAME);

        assertReplies("messages.player_not_online", "iammuted.cannot_message_self", SENT, COOLDOWN);
        assertTargetReceived(CHAT_NOTICE);
    }

    private void run(PlayerName target) {
        command.iAmMuted(fixture.actor, target);
    }

    private void mute(String id, boolean chat, boolean voice) {
        profile.mutes().apply(mutePunishment(id, chat, voice));
    }

    private void assertReplies(String... keys) {
        assertEquals(Arrays.asList(keys), fixture.actor.messages());
    }

    private void assertTargetReceived(String... keys) {
        assertEquals(Arrays.asList(keys), received(fixture));
    }

    private static void informTargetOf(PlayerCommandFixture fixture, boolean chat, boolean voice) {
        fixture.staff.cache.getRegistry().createProfile(fixture.sender.getUuid(), PlayerConnection.of(new Object()))
                .mutes().apply(mutePunishment("MUTE0001", chat, voice));
        new IAmMutedCommand(fixture.platform, fixture.staff.cache, fixture.staff.locale, fixture.targets)
                .iAmMuted(fixture.actor, PlayerCommandFixture.TARGET_NAME);
    }

    private static List<String> received(PlayerCommandFixture fixture) {
        List<String> messages = new ArrayList<>();
        for (FakePlatform.Message message : fixture.platform.sentMessages()) {
            assertEquals(fixture.target.getUuid(), message.uuid());
            messages.add(message.message());
        }
        return messages;
    }

    private static SimplePunishment mutePunishment(String id, boolean chat, boolean voice) {
        return new SimplePunishment("MUTE", "MUTE", null, "Spam", id, null, null, null, true, 1, false, chat, voice);
    }
}
