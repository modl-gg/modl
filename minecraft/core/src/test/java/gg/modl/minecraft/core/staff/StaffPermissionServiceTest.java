package gg.modl.minecraft.core.staff;

import gg.modl.minecraft.api.http.response.StaffPermissionsResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffPermissionServiceTest {
    private static final UUID KEPT = UUID.fromString("123e4567-e89b-12d3-a456-426614174901");
    private static final UUID REMOVED = UUID.fromString("123e4567-e89b-12d3-a456-426614174902");
    private static final UUID ADDED = UUID.fromString("123e4567-e89b-12d3-a456-426614174903");

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final HeldAnswers client = new HeldAnswers();
    private final AtomicInteger changes = new AtomicInteger();
    private final StaffPermissionService service = new StaffPermissionService(TestHttpClients.connected(client), cache,
            new FakePlatform().getLogger(), false, changes::incrementAndGet);

    @Test
    void anOlderAnswerThatArrivesLateChangesNothing() {
        CompletableFuture<Boolean> older = service.reload();
        CompletableFuture<Boolean> newer = service.reload();

        client.answers.get(1).complete(staff(member(KEPT, "Moderator"), member(ADDED, "Helper")));
        client.answers.get(0).complete(staff(member(KEPT, "Helper"), member(REMOVED, "Admin")));

        assertTrue(newer.join());
        assertTrue(older.join());
        assertEquals("Moderator", cache.getStaffRole(KEPT));
        assertTrue(cache.isStaffMemberByPermissions(ADDED));
        assertFalse(cache.isStaffMemberByPermissions(REMOVED));
        assertEquals(1, changes.get());
    }

    @Test
    void answersInTheirOrderAreEachApplied() {
        CompletableFuture<Boolean> first = service.reload();
        CompletableFuture<Boolean> second = service.reload();

        client.answers.get(0).complete(staff(member(KEPT, "Helper"), member(REMOVED, "Admin")));
        assertTrue(first.join());
        assertTrue(cache.isStaffMemberByPermissions(REMOVED));
        client.answers.get(1).complete(staff(member(KEPT, "Moderator")));

        assertTrue(second.join());
        assertEquals("Moderator", cache.getStaffRole(KEPT));
        assertFalse(cache.isStaffMemberByPermissions(REMOVED));
        assertEquals(2, changes.get());
    }

    @Test
    void aFailedReloadKeepsTheKnownStaff() {
        CompletableFuture<Boolean> loaded = service.reload();
        client.answers.get(0).complete(staff(member(KEPT, "Helper")));
        assertTrue(loaded.join());

        CompletableFuture<Boolean> failed = service.reload();
        client.answers.get(1).completeExceptionally(new IllegalStateException("not reachable"));

        assertFalse(failed.join());
        assertEquals("Helper", cache.getStaffRole(KEPT));
    }

    private static StaffPermissionsResponse staff(StaffPermissionsResponse.StaffMember... members) {
        return new StaffPermissionsResponse(new StaffPermissionsResponse.StaffData(Arrays.asList(members)), 200);
    }

    private static StaffPermissionsResponse.StaffMember member(UUID uuid, String role) {
        return new StaffPermissionsResponse.StaffMember(uuid.toString(), "Player", "Staff", "staff-1", role,
                new ArrayList<>(), false);
    }

    private static final class HeldAnswers extends FakeModlHttpClient {
        private final List<CompletableFuture<StaffPermissionsResponse>> answers = new ArrayList<>();

        @Override
        public CompletableFuture<StaffPermissionsResponse> getStaffPermissions() {
            CompletableFuture<StaffPermissionsResponse> answer = new CompletableFuture<>();
            answers.add(answer);
            return answer;
        }
    }
}
