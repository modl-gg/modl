package gg.modl.backend.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.RateLimitConfig;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import java.util.List;
import org.junit.jupiter.api.Test;

class RateLimitConfigTest {
    private static final String HOSTED_IMPORT = "/v1/panel/setup/import";

    private final RateLimitConfig config = new RateLimitConfig(new BucketPool());

    @Test
    void publicMediaPostUsesDedicatedTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_MEDIA_UPLOAD,
            tierFor("/v1/public/media/presign", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_MEDIA_UPLOAD,
            tierFor("/v1/public/media/confirm", "POST")
        );
    }

    @Test
    void evidenceUploadWritesShareThePublicUploadTier() {
        for (String action : List.of("/presign", "/confirm", "/submit")) {
            assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_MEDIA_UPLOAD,
                tierFor("/v1/public/evidence-upload/token-1" + action, "POST"));
        }
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_STANDARD, tierFor("/v1/public/evidence-upload/token-1", "GET"));
    }

    @Test
    void mediaShareLinksAndSharedFilesHaveTheirOwnTiers() {
        assertEquals(RateLimitConfig.RateLimitTier.MEDIA_SHARE_CREATE, tierFor("/v1/panel/replays/r1/shares", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.MEDIA_SHARE_CREATE, tierFor("/v1/panel/voice-clips/c1/shares", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_SHARED_FILE, tierFor("/v1/public/replays/shared/token/file", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_SHARED_FILE, tierFor("/v1/public/voice-clips/shared/token/file", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_STANDARD, tierFor("/v1/public/voice-clips/shared/token", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/replays/r1/shares", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/replays/r1/shares/s1", "DELETE"));
    }

    @Test
    void patchAndDeleteWritesCountAsHeavyPanelWrites() {
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel/settings/webhooks", "PATCH"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel/staff-security/staff-1/second-factor", "DELETE"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/settings/webhooks", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/settings/webhooks", "OPTIONS"));
    }

    @Test
    void ticketTriageStaysInTheStandardTier() {
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/tickets/ticket-1", "PATCH"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/tickets/ticket-1/tags/bug", "DELETE"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/tickets/ticket-1/replies", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel/tickets/ticket-1/tags", "POST"));
    }

    @Test
    void publicMediaReadRemainsStandardTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_STANDARD,
            tierFor("/v1/public/media/config", "GET")
        );
    }

    @Test
    void publicTicketCreateTierUnchanged() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_TICKET_CREATE,
            tierFor("/v1/public/tickets", "POST")
        );
    }

    @Test
    void v3MinecraftUsesMinecraftTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v3/minecraft/players/sync", "POST")
        );
    }

    @Test
    void liveVoiceSegmentsHaveTheirOwnTierPerCredential() {
        assertEquals(RateLimitConfig.RateLimitTier.LIVE_SEGMENT, tierFor("/v3/minecraft/voice/segments", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD, tierFor("/v3/minecraft/voice/activity", "POST"));
        assertEquals(120, RateLimitConfig.RateLimitTier.LIVE_SEGMENT.getCapacity());
    }

    @Test
    void v3MinecraftLoginCheckAndJoinUseLoginTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_LOGIN,
            tierFor("/v3/minecraft/players/login-check", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_LOGIN,
            tierFor("/v3/minecraft/players/join", "POST")
        );
    }

    @Test
    void nonLoginMinecraftPlayerRoutesStayStandardTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v1/minecraft/players/lookup", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v3/minecraft/players/disconnect", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v1/minecraft/players/pardon", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v1/minecraft/players/75f4b741-67df-414c-957b-a8a08222fc30/notes", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v1/minecraft/players/75f4b741-67df-414c-957b-a8a08222fc30", "GET")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.MINECRAFT_STANDARD,
            tierFor("/v1/minecraft/punishments/create", "POST")
        );
    }

    @Test
    void theFeedsOfAnOpenPanelHaveTheirOwnBudget() {
        for (String feed : List.of("/dashboard/recent-tickets", "/dashboard/recent-punishments", "/ticket-subscriptions/assigned-updates")) {
            assertEquals(RateLimitConfig.RateLimitTier.PANEL_FEED, tierFor("/v1/panel" + feed, "GET"), feed);
        }
        assertEquals(200, RateLimitConfig.RateLimitTier.PANEL_FEED.getCapacity());
        assertTrue(RateLimitConfig.RateLimitTier.PANEL_FEED.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD,
            tierFor("/v1/panel/ticket-subscriptions/tickets/ticket-1/read", "POST"));
    }

    @Test
    void costlyPanelWritesAreHeavy() {
        for (String path : List.of("/settings/general", "/settings/server-keys", "/updates/settings", "/staff/invite",
            "/staff-security/staff-1/password-reset", "/players/p1/find-linked", "/players/p1/punishments/x1/tickets",
            "/tickets/bulk", "/tickets/ticket-1/notes", "/tickets/ticket-1/tags", "/tickets/ticket-1/ai-suggestion/apply",
            "/tickets/ticket-1/ai-suggestion/dismiss", "/tickets/ticket-1/automod-episodes/e1/apply",
            "/tickets/ticket-1/automod-episodes/e1/dismiss")) {
            assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel" + path, "POST"), path);
        }
    }

    @Test
    void aWordInsideAnotherRouteDoesNotMakeItHeavyOrAudited() {
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/players/p1/notes", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/tickets/ticket-1/assignees/self", "PUT"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/tickets/ticket-1/assignees/self", "DELETE"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/knowledgebase/audit/settings", "PUT"));
    }

    @Test
    void auditAndAnalyticsKeepTheirTier() {
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_AUDIT, tierFor("/v1/panel/audit/punishments/staff", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_AUDIT, tierFor("/v1/panel/audit/punishments/p1/rollback", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_AUDIT, tierFor("/v1/panel/analytics/overview", "GET"));
    }

    @Test
    void publicAppealsStayHeavy() {
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_HEAVY, tierFor("/v1/public/appeals", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_STANDARD, tierFor("/v1/public/appeals/a1", "GET"));
    }

    @Test
    void publicTicketReplyAndSubmitUseInteractTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_TICKET_INTERACT,
            tierFor("/v1/public/tickets/PLAYER-123456/replies", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_TICKET_INTERACT,
            tierFor("/v1/public/tickets/PLAYER-123456/submit", "POST")
        );
    }

    @Test
    void publicTicketVerifyUsesVerifyTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_TICKET_VERIFY,
            tierFor("/v1/public/tickets/PLAYER-123456/verify", "POST")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_TICKET_VERIFY,
            tierFor("/v1/public/tickets/PLAYER-123456/request-verification", "POST")
        );
    }

    @Test
    void publicTicketReadRemainsStandardTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.PUBLIC_STANDARD,
            tierFor("/v1/public/tickets/PLAYER-123456", "GET")
        );
    }

    @Test
    void storageObjectReadsUseGenerousTierAndUploadsUseModerateTier() {
        assertEquals(
            RateLimitConfig.RateLimitTier.STORAGE_OBJECT_READ,
            tierFor("/v1/storage/objects/evidence/75f4b741.png", "GET")
        );
        assertEquals(
            RateLimitConfig.RateLimitTier.STORAGE_OBJECT_UPLOAD,
            tierFor("/v1/storage/objects/evidence/75f4b741.png", "PUT")
        );
    }

    @Test
    void setupAndLinkEndpointsUseDedicatedTiers() {
        assertEquals(RateLimitConfig.RateLimitTier.SETUP_CLAIM, tierFor("/v1/public/setup/claim", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.SETUP_CLAIM, tierFor("/v1/public/setup/sign-in", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PUBLIC_STANDARD, tierFor("/v1/public/setup/probe/nonce", "GET"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel/setup/public-url/check", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_STANDARD, tierFor("/v1/panel/setup/steps/identity", "PUT"));
        assertEquals(RateLimitConfig.RateLimitTier.PANEL_HEAVY, tierFor("/v1/panel/settings/mail", "PUT"));
        assertEquals(RateLimitConfig.RateLimitTier.MAIL_TEST, tierFor("/v1/panel/settings/mail/test", "POST"));
        assertTrue(RateLimitConfig.RateLimitTier.MAIL_TEST.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.CAPABILITY_PROBE, tierFor("/v1/panel/settings/transcription/test", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.CAPABILITY_PROBE, tierFor("/v1/panel/settings/screening/test", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.AI_PROBE, tierFor("/v1/panel/settings/transcription/models", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.AI_PROBE, tierFor("/v1/panel/settings/screening/models", "POST"));
        assertEquals(5, RateLimitConfig.RateLimitTier.CAPABILITY_PROBE.getCapacity());
        assertTrue(RateLimitConfig.RateLimitTier.CAPABILITY_PROBE.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.IP_LOOKUP_TEST, tierFor("/v1/panel/settings/player-addresses/test", "POST"));
        assertTrue(RateLimitConfig.RateLimitTier.IP_LOOKUP_TEST.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.DATABASE_TEST, tierFor("/v1/panel/settings/database/test", "POST"));
        assertTrue(RateLimitConfig.RateLimitTier.DATABASE_TEST.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.DATABASE_MOVE, tierFor("/v1/panel/settings/database/move", "POST"));
        assertTrue(RateLimitConfig.RateLimitTier.DATABASE_MOVE.isAccountScoped());
        assertEquals(RateLimitConfig.RateLimitTier.AUTH_LOGIN_LINK, tierFor("/v1/panel/auth/link", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.ACCOUNT_MINECRAFT_LINK,
            tierFor("/v1/panel/account/minecraft-link", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.MINECRAFT_PANEL_LINK,
            tierFor("/v1/minecraft/panel/link-account", "POST"));
        assertEquals(RateLimitConfig.RateLimitTier.MINECRAFT_PANEL_LINK,
            tierFor("/v1/minecraft/panel/login-link", "POST"));
    }

    @Test
    void hostedImportRoutesUseAccountScopedImportTiers() {
        for (String read : List.of("", "/preview", "/staff", "/report")) {
            assertEquals(RateLimitConfig.RateLimitTier.IMPORT_STATUS, tierFor(HOSTED_IMPORT + read, "GET"));
        }
        assertEquals(RateLimitConfig.RateLimitTier.IMPORT_UPLOAD, tierFor(HOSTED_IMPORT + "/upload", "PUT"));
        for (String workStart : List.of("/upload", "/download", "/start", "/resume")) {
            assertEquals(RateLimitConfig.RateLimitTier.IMPORT_START, tierFor(HOSTED_IMPORT + workStart, "POST"));
        }
        for (String followUp : List.of("/upload/complete", "/discard", "/abandon", "/finish")) {
            assertEquals(RateLimitConfig.RateLimitTier.IMPORT_ACTION, tierFor(HOSTED_IMPORT + followUp, "POST"));
        }
        assertTrue(RateLimitConfig.RateLimitTier.IMPORT_STATUS.isAccountScoped());
        assertTrue(RateLimitConfig.RateLimitTier.IMPORT_UPLOAD.isAccountScoped());
        assertTrue(RateLimitConfig.RateLimitTier.IMPORT_START.isAccountScoped());
        assertTrue(RateLimitConfig.RateLimitTier.IMPORT_ACTION.isAccountScoped());
    }

    @Test
    void retryingAFailedArchiveSpendsOneImportStartPerAttempt() {
        int startsPerAttempt = 0;
        for (String request : List.of("/upload", "/upload/complete", "/discard")) {
            if (tierFor(HOSTED_IMPORT + request, "POST") == RateLimitConfig.RateLimitTier.IMPORT_START) {
                startsPerAttempt++;
            }
        }
        assertEquals(1, startsPerAttempt);
    }

    private RateLimitConfig.RateLimitTier tierFor(String path, String method) {
        return config.getTierFor(RouteGroups.classifyPath(path), method);
    }
}
