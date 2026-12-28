package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.ChatLogEntry;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.chat.live.LiveRuleSets;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.util.ChatInputManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.service.ChatCommandLogPolicy;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.service.ChatManagementService;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.NetworkChatInterceptService;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.service.StaffChatService;
import gg.modl.minecraft.core.service.StaffChatService.ChatMode;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.proto.modl.v1.LiveRuleAction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatServiceTest {
    private static final String SERVER = "survival";
    private static final String PASSWORD = "/login hunter2";

    private final UUID player = UUID.randomUUID();
    private final ChatSender sender = connected(player);
    private final FakePlatform platform = new FakePlatform();
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
    private final ChatMessageCache chatMessages = new ChatMessageCache();
    private final ChatCommandLogService chatLogs = new ChatCommandLogService();
    private final StaffChatService staffChat = new StaffChatService(registry);
    private final NetworkChatInterceptService interceptors = new NetworkChatInterceptService(registry);
    private final ChatInputManager chatInput = new ChatInputManager(platform, locale);
    private final TwoFactor twoFactor = new TwoFactor();
    private final ModerationSessionService moderation = new ModerationSessionService();
    private final LiveChatRules liveRules = new LiveChatRules();
    private final List<String> replies = new ArrayList<>();
    private final PluginServices services = TestPluginServices.install(cache, locale, null, chatInput);
    private final ChatManagementService chatManagement = new ChatManagementService(cache.getCooldowns());
    private final ChatService chat = chatService(StaffChatConfig.packagedDefaults());

    ChatServiceTest() {
        admitted(player);
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void chatCancelledByAnotherPluginIsNotTakenAsMenuInput() {
        AtomicReference<String> typed = new AtomicReference<>();
        chatInput.requestInput(player, ChatText.literal("prompt"), typed::set, () -> { });

        assertEquals(ChatService.Result.CANCELLED, handle(PASSWORD, true));

        assertNull(typed.get());
        chatInput.handleChat(player, "answer");
        assertEquals("answer", typed.get());
    }

    @Test
    void aVoiceOnlyMuteLeavesChatOpenAndAChatMuteClosesIt() {
        CachedProfile profile = registry.getProfile(player);
        profile.mutes().apply(new SimplePunishment("MUTE", "MUTE", null, "Spam", "VOICE001", null, null, null, true, 1,
                false, false, true));

        assertEquals(ChatService.Result.ALLOWED, handle("hello", false));

        profile.mutes().apply(chatMute());

        assertEquals(ChatService.Result.CANCELLED, handle("hello", false));
    }

    @Test
    void cancelledChatIsNeverLoggedOrShownToInterceptors() {
        UUID interceptor = staff(Permissions.INTERCEPT);
        interceptors.toggle(interceptor);

        handle(PASSWORD, true);
        chat.recordChat(sender, PASSWORD, SERVER, true);

        assertTrue(chatLogs.drainChatBuffer().isEmpty());
        assertTrue(chatMessages.getChatLogForReport(player.toString()).isEmpty());
        assertTrue(platform.sentMessages().isEmpty());
    }

    @Test
    void chatReportsKeepTheirBufferWhenChatLoggingIsOff() {
        chatLogs.setPolicy(new ChatCommandLogPolicy(false, true, CommandMatcher.none()));

        chat.recordChat(sender, "hello", SERVER, false);

        assertTrue(chatLogs.drainChatBuffer().isEmpty());
        assertTrue(chatMessages.getChatLogForReport(player.toString()).lines().get(0).endsWith("Player: hello"));
    }

    @Test
    void aMessageTheRulesBlockIsCancelledAndLoggedAsBlockedWithItsHits() {
        liveRules.use("r1", LiveRuleSets.terms("slurs", LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "badword"));

        assertEquals(ChatService.Result.CANCELLED, handle("you badword", false));

        List<ChatLogEntry> logged = chatLogs.drainChatBuffer();
        assertEquals(1, logged.size());
        assertTrue(logged.get(0).isBlocked());
        assertEquals(Collections.singletonList("term:slurs"), logged.get(0).getRuleHits());
        assertEquals(Collections.singletonList("live.blocked"), replies);
    }

    @Test
    void aNewAccountIsBlockedWhereAnOlderOneIsOnlyFlagged() {
        liveRules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));
        liveRules.joined(sender.getUuid(), System.currentTimeMillis() - 5 * 60_000L);

        assertEquals(ChatService.Result.CANCELLED, handle("free scam", false));
        assertEquals(Collections.singletonList("live.blocked"), replies);
    }

    @Test
    void aWarnedMessageIsDeliveredWithAWarningAndItsHitsAreLoggedOnDelivery() {
        liveRules.use("r1", LiveRuleSets.terms("rude", LiveRuleAction.LIVE_RULE_ACTION_WARN, "rude"));

        assertEquals(ChatService.Result.ALLOWED, handle("so rude", false));
        chat.recordChat(sender, "so rude", SERVER, false);

        List<ChatLogEntry> logged = chatLogs.drainChatBuffer();
        assertEquals(1, logged.size());
        assertFalse(logged.get(0).isBlocked());
        assertEquals(Collections.singletonList("term:rude"), logged.get(0).getRuleHits());
        assertEquals(Collections.singletonList("live.warned"), replies);
    }

    @Test
    void aFlaggedMessageIsDeliveredSilentlyAndHitsDoNotLeakIntoTheNextMessage() {
        liveRules.use("r1", LiveRuleSets.terms("watch", LiveRuleAction.LIVE_RULE_ACTION_FLAG, "scam"));

        assertEquals(ChatService.Result.ALLOWED, handle("free scam", false));
        assertEquals(ChatService.Result.ALLOWED, handle("hello", false));
        chat.recordChat(sender, "hello", SERVER, false);

        assertTrue(chatLogs.drainChatBuffer().get(0).getRuleHits().isEmpty());
        assertTrue(replies.isEmpty());
    }

    @Test
    void hitsFollowTheSpeakerWhenAnotherPluginRewritesTheMessage() {
        liveRules.use("r1", LiveRuleSets.terms("rude", LiveRuleAction.LIVE_RULE_ACTION_WARN, "rude"));

        assertEquals(ChatService.Result.ALLOWED, handle("so rude", false));
        chat.recordChat(sender, "[VIP] so rude", SERVER, false);

        assertEquals(Collections.singletonList("term:rude"), chatLogs.drainChatBuffer().get(0).getRuleHits());
    }

    @Test
    void hitsAreDroppedWhenAnotherPluginReplacesTheWordsThatMatched() {
        liveRules.use("r1", LiveRuleSets.terms("rude", LiveRuleAction.LIVE_RULE_ACTION_WARN, "rude"));

        assertEquals(ChatService.Result.ALLOWED, handle("so rude", false));
        chat.recordChat(sender, "so ****", SERVER, false);
        assertEquals(ChatService.Result.ALLOWED, handle("rude", false));
        chat.recordChat(sender, "have a nice day", SERVER, false);

        assertTrue(chatLogs.drainChatBuffer().stream().allMatch(line -> line.getRuleHits().isEmpty()));
    }

    @Test
    void hitsStayWhenTheRewrittenWordsStillMatch() {
        liveRules.use("r1", LiveRuleSets.terms("rude", LiveRuleAction.LIVE_RULE_ACTION_WARN, "rude"));

        assertEquals(ChatService.Result.ALLOWED, handle("SO RUDE", false));
        chat.recordChat(sender, "So rude.", SERVER, false);

        assertEquals(Collections.singletonList("term:rude"), chatLogs.drainChatBuffer().get(0).getRuleHits());
    }

    @Test
    void aCancelledDeliveryDropsTheHeldHits() {
        liveRules.use("r1", LiveRuleSets.terms("rude", LiveRuleAction.LIVE_RULE_ACTION_WARN, "rude"));

        assertEquals(ChatService.Result.ALLOWED, handle("so rude", false));
        chat.recordChat(sender, "so rude", SERVER, true);

        assertTrue(liveRules.takeHeld(sender.getUuid(), "so rude").isEmpty());
    }

    @Test
    void staffChatIsNeverCheckedByTheRules() {
        liveRules.use("r1", LiveRuleSets.terms("slurs", LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "badword"));
        UUID member = staff(Permissions.INTERCEPT);

        assertEquals(ChatService.Result.ALLOWED, chat.handleChat(connected(member), "badword", false, reply -> replies.add(reply.legacyText())));
    }

    @Test
    void deliveredChatIsLoggedAndShownOnlyToInterceptorsWhoStillHoldThePermission() {
        UUID allowed = staff(Permissions.INTERCEPT);
        UUID demoted = staff(Permissions.TICKET_VIEW_ALL);
        interceptors.toggle(allowed);
        interceptors.toggle(demoted);

        assertEquals(ChatService.Result.ALLOWED, handle("hello", false));
        chat.recordChat(sender, "hello", SERVER, false);

        assertEquals(1, chatLogs.drainChatBuffer().size());
        assertEquals(1, platform.sentMessages().size());
        assertEquals(allowed, platform.sentMessages().get(0).uuid());
    }

    @Test
    void aDemotedStaffMemberInStaffChatModeIsSwitchedBackAndTheMessageGoesNowhere() {
        staffChat.setMode(player, ChatMode.STAFF);

        assertEquals(ChatService.Result.CANCELLED, handle("secret plan", false));

        assertEquals(ChatMode.NORMAL, staffChat.getMode(player));
        assertTrue(platform.staffBroadcasts().isEmpty());
        assertEquals(Collections.singletonList("staff_chat.mode_lost"), replies);
    }

    @Test
    void staffWhoHaveNotPassedTwoFactorCannotPostToStaffChat() {
        twoFactor.enabled = true;
        grant(player, Permissions.MOD_ACTIONS);
        staffChat.setMode(player, ChatMode.STAFF);

        assertEquals(ChatService.Result.CANCELLED, handle("from mode", false));
        assertEquals(ChatService.Result.CANCELLED, handle("!with prefix", false));

        assertTrue(platform.staffBroadcasts().isEmpty());
        assertEquals(ChatMode.NORMAL, staffChat.getMode(player));
    }

    @Test
    void verifiedStaffStillPostToStaffChat() {
        twoFactor.enabled = true;
        twoFactor.verified = true;
        grant(player, Permissions.MOD_ACTIONS);

        assertEquals(ChatService.Result.CANCELLED, handle("!hello team", false));

        assertEquals(1, platform.staffBroadcasts().size());
    }

    @Test
    void anEmptyPrefixLeavesStaffChatInNormalChat() {
        grant(player, Permissions.MOD_ACTIONS);
        ChatService withoutPrefix = chatService(new StaffChatConfig(true, "", "&b[Staff] &f{player}: &7{message}"));

        assertEquals(ChatService.Result.ALLOWED,
                withoutPrefix.handleChat(sender, "hello", false, reply -> replies.add(reply.legacyText())));

        assertTrue(platform.staffBroadcasts().isEmpty());
    }

    @Test
    void thePrefixStillSendsToStaffChat() {
        grant(player, Permissions.MOD_ACTIONS);

        assertEquals(ChatService.Result.CANCELLED, handle("!hello", false));

        assertEquals(1, platform.staffBroadcasts().size());
        assertTrue(platform.staffBroadcasts().get(0).contains("hello"));
        assertFalse(platform.staffBroadcasts().get(0).contains("!hello"));
    }

    @Test
    void aFrozenPlayersMessageReachesStaffAsPlainText() {
        locale.put("freeze.frozen_chat", "&b[FROZEN] &e{player}&f: {message}");
        moderation.freeze(player, UUID.randomUUID());

        assertEquals(ChatService.Result.CANCELLED, handle("&r<newline>&c[Staff] §kAdmin\\n", false));

        assertEquals(1, platform.staffBroadcasts().size());
        String broadcast = platform.staffBroadcasts().get(0);
        assertEquals("§b[FROZEN] §ePlayer§f: &r<newline>&c[Staff] Admin\\n", broadcast);
        assertFalse(broadcast.contains("\n"));
        assertFalse(broadcast.contains("§k"));
        assertEquals(Collections.singletonList(broadcast), replies);
    }

    @Test
    void aMutedPlayerWhoIsFrozenStillReachesStaff() {
        registry.getProfile(player).mutes().apply(chatMute());
        moderation.freeze(player, UUID.randomUUID());

        assertEquals(ChatService.Result.CANCELLED, handle("I did not cheat", false));

        assertEquals(1, platform.staffBroadcasts().size());
        assertEquals(Collections.singletonList("freeze.frozen_chat"), replies);
    }

    @Test
    void aFrozenPlayerReachesStaffWhileChatIsOff() {
        chatManagement.toggleChat();
        moderation.freeze(player, UUID.randomUUID());

        assertEquals(ChatService.Result.CANCELLED, handle("I did not cheat", false));

        assertEquals(1, platform.staffBroadcasts().size());
        assertEquals(Collections.singletonList("freeze.frozen_chat"), replies);
    }

    @Test
    void chatIsHeldUntilTheMutesOfAPlayerAreKnown() {
        registry.createProfile(player, PlayerConnection.of(new Object()));
        grant(player, Permissions.MOD_ACTIONS);
        staffChat.setMode(player, ChatMode.STAFF);

        assertEquals(ChatService.Result.CANCELLED, handle("hello", false));
        assertEquals(ChatService.Result.CANCELLED, handle("!hello", false));
        chat.sendLocalChat(player, "Player", "hello", reply -> replies.add(reply.legacyText()));

        assertTrue(platform.staffBroadcasts().isEmpty());
        assertTrue(platform.sentMessages().isEmpty());
        assertTrue(chatLogs.drainChatBuffer().isEmpty());
        assertEquals(Collections.nCopies(3, "api_errors.connection_failed"), replies);
    }

    @Test
    void aConnectedPlayerWithoutAProfileIsHeld() {
        UUID unknown = UUID.randomUUID();

        assertEquals(ChatService.Result.CANCELLED,
                chat.handleChat(connected(unknown), "hello", false, reply -> replies.add(reply.legacyText())));

        assertEquals(Collections.singletonList("api_errors.connection_failed"), replies);
    }

    @Test
    void anInterceptedMessageReachesStaffAsPlainTextWithItsServer() {
        locale.put("intercept_chat.format", "&8[Intercept] [{server}] &f{player}: &7{message}");
        UUID interceptor = staff(Permissions.INTERCEPT);
        interceptors.toggle(interceptor);

        chat.recordChat(sender, "hi\\n&4[Staff] x <br>y", SERVER, false);

        assertEquals(1, platform.sentMessages().size());
        String shown = platform.sentMessages().get(0).message();
        assertEquals("§8[Intercept] [survival] §fPlayer: §7hi\\n&4[Staff] x <br>y", shown);
        assertFalse(shown.contains("\n"));
    }

    @Test
    void interceptorsOnTheSendersServerAreNotSentTheChatTheyAlreadySee() {
        UUID sameServer = staff(Permissions.INTERCEPT);
        UUID otherServer = staff(Permissions.INTERCEPT);
        platform.onServer(sameServer, SERVER).onServer(otherServer, "lobby");
        interceptors.toggle(sameServer);
        interceptors.toggle(otherServer);

        chat.recordChat(sender, "hello", SERVER, false);

        assertEquals(1, platform.sentMessages().size());
        assertEquals(otherServer, platform.sentMessages().get(0).uuid());
    }

    @Test
    void localChatReachesOnlyTheSendersServerUnderTheInGameNameAndIsLoggedAsChat() {
        locale.put("staff_chat.local_message", "&f<{player}&f> {message}");
        grant(player, Permissions.MOD_ACTIONS);
        staffChat.setMode(player, ChatMode.STAFF);
        UUID neighbour = online("Neighbour", "lobby");
        UUID elsewhere = online("Elsewhere", "survival");
        platform.register(new AbstractPlayer(player, "ModlOwner", true)).onServer(player, "lobby");

        chat.sendLocalChat(player, "ModlOwner", "local &4message", reply -> replies.add(reply.legacyText()));

        List<UUID> recipients = new ArrayList<>();
        for (FakePlatform.Message sent : platform.sentMessages()) {
            assertEquals("§f<ModlOwner> local &4message", sent.message());
            recipients.add(sent.uuid());
        }
        assertEquals(2, recipients.size());
        assertTrue(recipients.containsAll(Arrays.asList(player, neighbour)));
        assertFalse(recipients.contains(elsewhere));
        assertTrue(platform.broadcasts().isEmpty());
        assertTrue(platform.staffBroadcasts().isEmpty());
        assertEquals(1, chatLogs.drainChatBuffer().size());
        assertEquals(ChatMode.STAFF, staffChat.getMode(player));
        assertTrue(replies.isEmpty());
    }

    @Test
    void localChatPassesTheSameChecksAsNormalChat() {
        grant(player, Permissions.MOD_ACTIONS);
        platform.register(new AbstractPlayer(player, "ModlOwner", true));
        online("Neighbour", platform.getServerName());
        moderation.freeze(player, UUID.randomUUID());

        chat.sendLocalChat(player, "ModlOwner", "let me go", reply -> replies.add(reply.legacyText()));

        assertTrue(platform.sentMessages().isEmpty());
        assertTrue(chatLogs.drainChatBuffer().isEmpty());
        assertEquals(1, platform.staffBroadcasts().size());
        assertEquals(1, replies.size());
    }

    private UUID online(String name, String server) {
        UUID uuid = UUID.randomUUID();
        platform.register(new AbstractPlayer(uuid, name, true)).onServer(uuid, server);
        return uuid;
    }

    private ChatService chatService(StaffChatConfig staffChatConfig) {
        return new ChatService(platform, cache, locale, chatMessages, staffChat,
                staffChatConfig, chatManagement, moderation, chatLogs,
                interceptors, new PunishmentMessageService(locale,
                        PanelUrl.of("https://panel.example.com")),
                new StaffActionGate(() -> CoreState.RUNNING, cache, locale, twoFactor, new CommandOriginPolicy(CommandSourceSettings.NONE)),
                chatInput, liveRules);
    }

    private ChatService.Result handle(String message, boolean cancelled) {
        return chat.handleChat(sender, message, cancelled, reply -> replies.add(reply.legacyText()));
    }

    private UUID staff(String permission) {
        UUID uuid = UUID.randomUUID();
        admitted(uuid);
        grant(uuid, permission);
        return uuid;
    }

    private void admitted(UUID uuid) {
        registry.createProfile(uuid, PlayerConnection.of(new Object())).mutes().admit(Collections.emptyList());
    }

    private static SimplePunishment chatMute() {
        return new SimplePunishment("MUTE", "MUTE", null, "Spam", "CHAT0001", null, null, null, true, 1,
                false, true, false);
    }

    private void grant(UUID uuid, String permission) {
        cache.cacheStaffPermissions(uuid, "Staff", "staff-" + uuid, "Helper", null, Collections.singletonList(permission));
    }

    private static final class TwoFactor extends Staff2faService {
        private boolean enabled;
        private boolean verified;

        private TwoFactor() {
            super(null, null);
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public boolean isAuthenticated(UUID uuid) {
            return !enabled || verified;
        }
    }

    @Test
    void onlyTheConnectedPlayerForItsIdIsAChatSender() {
        Object online = new Object();

        assertTrue(ChatSender.connected(id -> online, online, player, "Player").isPresent());
        assertFalse(ChatSender.connected(id -> online, new Object(), player, "Player").isPresent());
        assertFalse(ChatSender.connected(id -> null, online, player, "Player").isPresent());
    }

    private static ChatSender connected(UUID id) {
        Object online = new Object();
        return ChatSender.connected(any -> online, online, id, "Player").get();
    }
}
