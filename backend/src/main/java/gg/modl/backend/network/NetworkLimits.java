package gg.modl.backend.network;

import gg.modl.voice.format.VoiceCaptureDeadlines;
import gg.modl.voice.format.VoiceCaptureLimits;
import gg.modl.voice.settings.VoiceNumberSetting;
import java.time.Duration;

public final class NetworkLimits {
    public static final int MAX_MEMBERS = 256;
    public static final int MAX_REMEMBERED_SERVERS = 2 * MAX_MEMBERS;
    public static final int MEMBER_ACTIONS_PER_SECOND = 20;
    public static final int PROXY_COMMANDS_PER_SECOND = 1;
    public static final int FORWARDED_ACTIONS_PER_CORE_PER_SECOND = 200;
    public static final int CAPTURE_REQUESTS_PER_SECOND = 5;
    public static final int VOICE_CAPTURE_REQUESTS_PER_SECOND = 2 * VoiceCaptureLimits.CLIPS_PER_TICKET;
    public static final int VOICE_CAPTURE_REQUEST_BURST = 5 * VoiceCaptureLimits.CLIPS_PER_TICKET;
    public static final int HOSTED_PLAYER_EVENTS_PER_SECOND = 10;
    public static final int HOSTED_UUIDS_PER_EVENT = 1000;
    public static final int PLACEMENTS_PER_EVENT = 256;
    public static final int MODERATION_PAGE_ENTRIES = 256;
    public static final int MODERATION_MAX_PAGES = 16;
    public static final int MODERATION_PAGES_PER_SECOND = 4 * MODERATION_MAX_PAGES;
    public static final int MODERATION_PAGE_BURST = 8 * MODERATION_MAX_PAGES;
    public static final Duration RESEND_REQUEST_INTERVAL = Duration.ofSeconds(5);
    public static final int PROXY_SERVER_REPORTS_PER_SECOND = 2;
    public static final int STAT_WIPE_PUSHES_PER_SECOND = 5;
    public static final int STAT_WIPE_PUSH_BURST = 100;
    public static final int TRACKED_STAT_WIPE_DELIVERIES = 4096;
    public static final Duration STAT_WIPE_DELIVERY_RETAINED = Duration.ofMinutes(15);
    public static final int PENDING_ACTIONS_PER_MEMBER = 64;
    public static final Duration ACTION_RESULT_TIMEOUT = Duration.ofSeconds(30);
    public static final int PENDING_CAPTURES_PER_CORE = 64;
    public static final Duration CAPTURE_DEADLINE = Duration.ofMinutes(10);
    public static final int REPLAY_STATUS_QUERIES_PER_SECOND = 20;
    public static final int PENDING_REPLAY_STATUS_QUERIES_PER_CORE = 64;
    public static final Duration REPLAY_STATUS_DEADLINE = Duration.ofSeconds(5);
    public static final Duration VOICE_CAPTURE_CLAIM_WINDOW = Duration.ofMillis(VoiceCaptureDeadlines.CLAIM_MILLIS);
    public static final Duration VOICE_CAPTURE_DEADLINE = Duration.ofMillis(VoiceCaptureDeadlines.HUB_MILLIS);
    public static final Duration VOICE_CLIP_REUSE_WINDOW = VOICE_CAPTURE_DEADLINE.plusSeconds(VoiceNumberSetting.CLIP_SECONDS.max());
    public static final int TRACKED_VOICE_CLIPS = 4096;
    public static final Duration VOICE_OFFER_DEADLINE = Duration.ofMillis(VoiceCaptureDeadlines.HUB_OFFER_MILLIS);
    public static final int PENDING_VOICE_OFFERS_PER_CORE = 64;
    public static final int VOICE_OFFER_QUERIES_PER_SECOND = 20;
    public static final Duration RETIRE_AFTER = Duration.ofMinutes(2);
    public static final int HOSTED_PLAYERS_PER_CONNECTION = 5000;
    public static final int HOSTED_PLAYER_EVENT_BURST = eventsFor(HOSTED_PLAYERS_PER_CONNECTION, HOSTED_UUIDS_PER_EVENT)
        + eventsFor(HOSTED_PLAYERS_PER_CONNECTION, PLACEMENTS_PER_EVENT);
    public static final Duration FIRST_PLACEMENT_SNAPSHOT_WAIT = Duration.ofSeconds(15);
    public static final Duration PLACEMENT_MEMORY = Duration.ofMinutes(2);
    public static final int REMEMBERED_PLACEMENTS = 10_000;
    public static final int VOICE_ROSTER_PAGES_PER_SECOND = 32;
    public static final int VOICE_ROSTER_PAGE_SIZE = 512;
    public static final int VOICE_ROSTER_MAX_PAGES = 16;

    private NetworkLimits() {
    }

    private static int eventsFor(int players, int perEvent) {
        return Math.ceilDiv(players, perEvent);
    }
}
