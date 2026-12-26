package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.chat.live.LiveRuleSets;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.proto.modl.v1.LiveRuleAction;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandInterceptServiceTest {
    private final UUID player = UUID.randomUUID();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final ModerationSessionService moderation = new ModerationSessionService();
    private final Cache cache = new Cache(registry);
    private final LiveChatRules liveRules = new LiveChatRules();
    private final CommandInterceptService intercept = new CommandInterceptService(cache, moderation,
            new LocaleManager(), null, CommandMatcher.of(Arrays.asList("msg", "teammsg"),
                    label -> "m".equals(label) ? Arrays.asList("m", "msg") : Collections.singleton(label)), liveRules);

    CommandInterceptServiceTest() {
        liveRules.use("r1", LiveRuleSets.terms("slurs", LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "badword"));
        Map<String, Integer> textWords = new LinkedHashMap<>();
        textWords.put("msg", 2);
        textWords.put("r", 1);
        textWords.put("reply", 1);
        intercept.setPrivateMessages(PrivateMessageMatcher.of(PrivateMessageCommands.of(textWords), Collections::singleton));
    }

    @Test
    void anUnmutedPlayerMayUseEveryCommand() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch hi"));
    }

    @Test
    void aMutedPlayerCannotWhisperThroughANamespaceOrAnAlias() {
        mute();

        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/msg Notch hi"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/minecraft:msg Notch hi"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/Essentials:MSG Notch hi"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/m Notch hi"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/teammsg hi"));
    }

    @Test
    void aMutedPlayerKeepsOtherCommands() {
        mute();

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/spawn"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msgtoggle"));
    }

    @Test
    void reloadedMutedCommandsApplyAtOnce() {
        mute();
        intercept.setMutedCommands(CommandMatcher.of(Collections.singletonList("spawn"), Collections::singleton));

        assertEquals(CommandInterceptService.CommandResult.BLOCKED_MUTED, intercept.check(player, "/spawn"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch hi"));
    }

    @Test
    void aVoiceOnlyMuteLeavesMutedCommandsOpen() {
        admitted().apply(new SimplePunishment("MUTE", "MUTE", null, "Spam", "VOICE001", null, null, null, true, 1, false, false, true));

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch hi"));
    }

    @Test
    void aPrivateMessageTheRulesBlockIsRefused() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/msg Notch you badword"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/essentials:msg Notch badword"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch hello"));
    }

    @Test
    void aPrivateMessageTheRulesWarnAboutIsSentWithANotice() {
        admitted();
        liveRules.use("r2", LiveRuleSets.terms("mild", LiveRuleAction.LIVE_RULE_ACTION_WARN, "heck"));

        CommandInterceptService.CommandResult result = intercept.check(player, "/msg Notch heck no");

        assertEquals(CommandInterceptService.CommandResult.WARNED_BY_RULES, result);
        assertFalse(result.blocks());
        assertTrue(result.hasNotice());
    }

    @Test
    void aWordThatLooksLikeACredentialDoesNotSwitchTheRulesOff() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/msg Notch badword pass=1"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/r token=x badword"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/msg Notch --password badword"));
    }

    @Test
    void mutedCommandsAreHeldUntilTheMutesOfAPlayerAreKnown() {
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_WHILE_CONNECTING, intercept.check(player, "/msg Notch hi"));
        MuteLedger mutes = registry.createProfile(player, PlayerConnection.of(new Object())).mutes();
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_WHILE_CONNECTING, intercept.check(player, "/msg Notch hi"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/spawn"));

        mutes.admit(Collections.emptyList());

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch hi"));
    }

    @Test
    void theNoticesOfABlockedCommandAreBundledTexts() {
        assertEquals("§cYou cannot use commands while frozen.",
                intercept.getNotice(CommandInterceptService.CommandResult.BLOCKED_FROZEN, player).legacyText());
        assertEquals("§cConnection to panel failed. Please try again in a moment.",
                intercept.getNotice(CommandInterceptService.CommandResult.BLOCKED_WHILE_CONNECTING, player).legacyText());
    }

    @Test
    void aReplyIsCheckedFromItsFirstWord() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/r badword"));
        assertEquals(CommandInterceptService.CommandResult.BLOCKED_BY_RULES, intercept.check(player, "/reply you badword"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/r hello"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/r"));
    }

    @Test
    void theRecipientNameIsNeverCheckedAsText() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg badword hello"));
        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg badword"));
    }

    @Test
    void commandsOutsideThePrivateMessageListAreNeverChecked() {
        admitted();

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/broadcast all badword"));
    }

    @Test
    void staffPrivateMessagesAreNeverChecked() {
        admitted();
        cache.cacheStaffPermissions(player, "Staff", "staff-1", "Helper", null, Collections.singletonList("staff.modactions"));

        assertEquals(CommandInterceptService.CommandResult.ALLOWED, intercept.check(player, "/msg Notch badword"));
    }

    private void mute() {
        admitted().apply(new SimplePunishment("MUTE", "MUTE", null, "Spam", "MUTE0001", null, null, null, true, 1, false, true, false));
    }

    private MuteLedger admitted() {
        MuteLedger mutes = registry.createProfile(player, PlayerConnection.of(new Object())).mutes();
        mutes.admit(Collections.emptyList());
        return mutes;
    }
}
