package gg.modl.backend.network;

import java.time.Clock;

final class SessionRates {
    private final RateBucket memberActions;
    private final RateBucket proxyCommands;
    private final RateBucket forwardedActions;
    private final RateBucket captureRequests;
    private final RateBucket replayStatusQueries;
    private final RateBucket voiceCaptureRequests;
    private final RateBucket voiceQueries;
    private final RateBucket hostedPlayers;
    private final RateBucket moderationPages;
    private final RateBucket proxyServers;
    private final RateBucket statWipePushes;
    private final RateBucket voiceRosterPages;

    SessionRates(Clock clock) {
        this.memberActions = new RateBucket(NetworkLimits.MEMBER_ACTIONS_PER_SECOND, clock);
        this.proxyCommands = new RateBucket(NetworkLimits.PROXY_COMMANDS_PER_SECOND, clock);
        this.forwardedActions = new RateBucket(NetworkLimits.FORWARDED_ACTIONS_PER_CORE_PER_SECOND, clock);
        this.captureRequests = new RateBucket(NetworkLimits.CAPTURE_REQUESTS_PER_SECOND, clock);
        this.replayStatusQueries = new RateBucket(NetworkLimits.REPLAY_STATUS_QUERIES_PER_SECOND, clock);
        this.voiceCaptureRequests = new RateBucket(NetworkLimits.VOICE_CAPTURE_REQUESTS_PER_SECOND,
            NetworkLimits.VOICE_CAPTURE_REQUEST_BURST, clock);
        this.voiceQueries = new RateBucket(NetworkLimits.VOICE_OFFER_QUERIES_PER_SECOND, clock);
        this.hostedPlayers = new RateBucket(NetworkLimits.HOSTED_PLAYER_EVENTS_PER_SECOND, NetworkLimits.HOSTED_PLAYER_EVENT_BURST, clock);
        this.moderationPages = new RateBucket(NetworkLimits.MODERATION_PAGES_PER_SECOND, NetworkLimits.MODERATION_PAGE_BURST, clock);
        this.proxyServers = new RateBucket(NetworkLimits.PROXY_SERVER_REPORTS_PER_SECOND, clock);
        this.statWipePushes = new RateBucket(NetworkLimits.STAT_WIPE_PUSHES_PER_SECOND, NetworkLimits.STAT_WIPE_PUSH_BURST, clock);
        this.voiceRosterPages = new RateBucket(NetworkLimits.VOICE_ROSTER_PAGES_PER_SECOND, clock);
    }

    RateBucket memberActions() {
        return memberActions;
    }

    RateBucket proxyCommands() {
        return proxyCommands;
    }

    RateBucket forwardedActions() {
        return forwardedActions;
    }

    RateBucket captureRequests() {
        return captureRequests;
    }

    RateBucket replayStatusQueries() {
        return replayStatusQueries;
    }

    RateBucket voiceCaptureRequests() {
        return voiceCaptureRequests;
    }

    RateBucket voiceQueries() {
        return voiceQueries;
    }

    RateBucket hostedPlayers() {
        return hostedPlayers;
    }

    RateBucket moderationPages() {
        return moderationPages;
    }

    RateBucket proxyServers() {
        return proxyServers;
    }

    RateBucket statWipePushes() {
        return statWipePushes;
    }

    RateBucket voiceRosterPages() {
        return voiceRosterPages;
    }
}
