package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.service.Staff2faService.AuthState;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Staff2faSyncProcessorTest {
    private static final String CONNECTION_IP = "203.0.113.5";

    private final UUID staff = UUID.randomUUID();
    private final FakePlatform platform = new FakePlatform()
            .register(new AbstractPlayer(staff, "Mod", CONNECTION_IP, true));
    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
    private final Staff2faService twoFactor = new EnabledTwoFactor(registry);
    private final CachedProfile profile = registry.createProfile(staff, PlayerConnection.of(new Object()));

    Staff2faSyncProcessorTest() {
        profile.setAuthState(AuthState.PENDING);
    }

    @Test
    void anApprovalForTheConnectionsAddressAuthenticatesIt() {
        verify(CONNECTION_IP);

        assertEquals(AuthState.AUTHENTICATED, profile.getAuthState());
    }

    @Test
    void anApprovalForAnotherAddressLeavesTheConnectionUnverified() {
        verify("198.51.100.9");

        assertEquals(AuthState.PENDING, profile.getAuthState());
    }

    @Test
    void anApprovalWithoutAnAddressIsRefused() {
        verify(null);

        assertEquals(AuthState.PENDING, profile.getAuthState());
    }

    @Test
    void aTrustedSessionIsAcceptedOnlyForTheAddressTheBackendChecked() {
        StaffSyncProcessor processor = new StaffSyncProcessor(platform, cache, new RecordingPluginLogger(), locale,
                twoFactor);
        SyncResponse.ActiveStaffMember member = new SyncResponse.ActiveStaffMember(staff.toString(), "Mod", "Mod",
                "Moderator", "staff-1", Collections.<String>emptyList(), true, null);

        processor.processActiveStaff(Collections.singletonList(member), Collections.singletonMap(staff, "198.51.100.9"));
        assertEquals(AuthState.PENDING, profile.getAuthState());

        processor.processActiveStaff(Collections.singletonList(member), Collections.singletonMap(staff, CONNECTION_IP));
        assertEquals(AuthState.AUTHENTICATED, profile.getAuthState());
    }

    @Test
    void aStaffMemberWhoseJoinStateWasNeverSetIsStillAutoVerifiedFromATrustedSession() {
        profile.setAuthState(null);

        trustedSessionSync(true);

        assertEquals(AuthState.AUTHENTICATED, profile.getAuthState());
        assertEquals("staff_2fa.auto_verified", platform.lastMessage());
    }

    @Test
    void aStaffMemberWhoseJoinStateWasNeverSetCanStillConfirmAVerifyLink() {
        profile.setAuthState(null);

        verify(CONNECTION_IP);

        assertEquals(AuthState.AUTHENTICATED, profile.getAuthState());
    }

    @Test
    void anUntrustedSessionIsToldToVerifyOnce() {
        trustedSessionSync(false);
        trustedSessionSync(false);

        assertEquals(AuthState.PENDING, profile.getAuthState());
        assertEquals(1, platform.sentMessages().size());
        assertEquals("staff_2fa.not_verified", platform.lastMessage());
    }

    @Test
    void anAuthenticatedStaffMemberIsNotVerifiedAgain() {
        profile.setAuthState(AuthState.AUTHENTICATED);

        trustedSessionSync(true);
        verify(CONNECTION_IP);

        assertEquals(0, platform.sentMessages().size());
    }

    @Test
    void anActiveStaffEntryOrItsAbsenceChangesNoPermission() {
        cache.cacheStaffPermissions(staff, "Mod", "staff-1", "Moderator", null, Collections.singletonList("ticket.view.all"));
        StaffSyncProcessor processor = new StaffSyncProcessor(platform, cache, new RecordingPluginLogger(), locale, twoFactor);

        processor.processActiveStaff(Collections.singletonList(new SyncResponse.ActiveStaffMember(staff.toString(), "Mod",
                "Renamed", "Admin", "staff-1", Collections.singletonList("punishment.modify"), false, null)),
                Collections.singletonMap(staff, CONNECTION_IP));
        processor.processActiveStaff(Collections.<SyncResponse.ActiveStaffMember>emptyList(),
                Collections.<UUID, String>emptyMap());

        assertTrue(cache.hasPermission(staff, "ticket.view.all"));
        assertFalse(cache.hasPermission(staff, "punishment.modify"));
        assertEquals("Mod", cache.getStaffDisplayName(staff));
    }

    private void trustedSessionSync(boolean sessionValid) {
        new StaffSyncProcessor(platform, cache, new RecordingPluginLogger(), locale, twoFactor)
                .processActiveStaff(Collections.singletonList(new SyncResponse.ActiveStaffMember(staff.toString(), "Mod", "Mod",
                        "Moderator", "staff-1", Collections.<String>emptyList(), sessionValid, null)),
                        Collections.singletonMap(staff, CONNECTION_IP));
    }

    private void verify(String approvedIp) {
        new Staff2faSyncProcessor(platform, cache, new RecordingPluginLogger(), locale, twoFactor)
                .processVerifications(Collections.singletonList(
                        new SyncResponse.Staff2faVerification(staff.toString(), approvedIp)));
    }

    private static final class EnabledTwoFactor extends Staff2faService {
        private EnabledTwoFactor(CachedProfileRegistry registry) {
            super(registry, null);
        }

        @Override
        public boolean isEnabled() {
            return true;
        }
    }
}
