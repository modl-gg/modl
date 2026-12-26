package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleEditorTest {
    private static final RoleListMenu.Role HEAD_ADMIN = role("head-admin", "Head Admin", 1);
    private static final RoleListMenu.Role ADMIN = role("admin", "Admin", 2);
    private static final RoleListMenu.Role MODERATOR = role("moderator", "Moderator", 3);
    private static final List<RoleListMenu.Role> ROLES = Arrays.asList(HEAD_ADMIN, ADMIN, MODERATOR);

    private final UUID viewer = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final PluginServices services = TestPluginServices.install(cache, new LocaleManager());

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void aRankedViewerEditsOnlyRolesBelowItsOwnRank() {
        staff("Admin", Permissions.STAFF_MANAGE_ROLES);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        assertEquals(RoleEditor.Lock.HIGHER_RANK, editor.lockOf(HEAD_ADMIN));
        assertEquals(RoleEditor.Lock.OWN_ROLE, editor.lockOf(ADMIN));
        assertEquals(RoleEditor.Lock.NONE, editor.lockOf(MODERATOR));
        assertTrue(editor.mayEdit(MODERATOR));
        assertFalse(editor.mayEdit(ADMIN));
    }

    @Test
    void theSuperAdminEditsEveryListedRole() {
        staff("Super Admin");
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        for (RoleListMenu.Role role : ROLES) assertEquals(RoleEditor.Lock.NONE, editor.lockOf(role));
        assertTrue(editor.canGrant(Permissions.SETTINGS_MODIFY));
    }

    @Test
    void aViewerWhoseRoleIsNotListedEditsNothing() {
        staff("Retired", Permissions.STAFF_MANAGE_ROLES);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        for (RoleListMenu.Role role : ROLES) assertFalse(editor.mayEdit(role));
        for (RoleListMenu.Role role : ROLES) assertFalse(RoleEditor.unranked(viewer).mayEdit(role));
    }

    @Test
    void aRankedViewerAssignsAndManagesOnlyRolesBelowItsOwnRank() {
        staff("Admin", Permissions.STAFF_MANAGE_MEMBERS);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        assertEquals(Collections.singletonList("Moderator"), editor.assignable(Arrays.asList("Head Admin", "Admin", "Moderator")));
        assertFalse(editor.outranks("Admin"));
        assertTrue(editor.outranks("Unlisted"));
    }

    @Test
    void aLowerRoleWithAPermissionTheViewerLacksIsNotAssignable() {
        RoleListMenu.Role caretaker = new RoleListMenu.Role("caretaker", "Caretaker", "",
                Arrays.asList(Permissions.PUNISHMENT_VIEW, Permissions.SETTINGS_MODIFY), 4, false);
        List<RoleListMenu.Role> roles = Arrays.asList(ADMIN, MODERATOR, caretaker);
        List<String> names = Arrays.asList("Moderator", "Caretaker");

        staff("Admin", Permissions.STAFF_MANAGE_MEMBERS, Permissions.PUNISHMENT_VIEW);
        assertEquals(Collections.singletonList("Moderator"), RoleEditor.of(viewer, roles).assignable(names));

        staff("Admin", Permissions.STAFF_MANAGE_MEMBERS, Permissions.PUNISHMENT_VIEW, Permissions.SETTINGS_MODIFY);
        assertEquals(names, RoleEditor.of(viewer, roles).assignable(names));

        staff("Super Admin", Permissions.ADMIN);
        assertEquals(names, RoleEditor.of(viewer, roles).assignable(names));
    }

    @Test
    void theRoleNamedByTheCallerDecidesTheRank() {
        staff("Admin", Permissions.STAFF_MANAGE_MEMBERS);
        RoleEditor editor = RoleEditor.of(viewer, "Moderator", ROLES);

        assertTrue(editor.assignable(Arrays.asList("Head Admin", "Admin", "Moderator")).isEmpty());
        assertEquals(RoleEditor.Lock.OWN_ROLE, editor.lockOf(MODERATOR));
    }

    @Test
    void aViewerWhoseRoleIsNotListedOutranksNobody() {
        staff("Retired", Permissions.STAFF_MANAGE_MEMBERS);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        assertFalse(editor.outranks("Unlisted"));
        assertTrue(editor.assignable(Arrays.asList("Head Admin", "Admin", "Moderator")).isEmpty());
        assertFalse(RoleEditor.unranked(viewer).outranks("Moderator"));
    }

    @Test
    void theSuperAdminAssignsEveryRole() {
        staff("Super Admin", Permissions.ADMIN);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        assertEquals(Arrays.asList("Head Admin", "Admin", "Moderator"),
            editor.assignable(Arrays.asList("Head Admin", "Admin", "Moderator")));
    }

    @Test
    void theViewerGrantsOnlyPermissionsItHolds() {
        staff("Admin", Permissions.STAFF_MANAGE_ROLES, Permissions.PUNISHMENT_VIEW);
        RoleEditor editor = RoleEditor.of(viewer, ROLES);

        assertTrue(editor.canGrant(Permissions.PUNISHMENT_VIEW));
        assertFalse(editor.canGrant(Permissions.SETTINGS_MODIFY));
    }

    private void staff(String role, String... permissions) {
        cache.cacheStaffPermissions(viewer, "Viewer", "staff-1", role, null, Arrays.asList(permissions));
    }

    private static RoleListMenu.Role role(String id, String name, int order) {
        return new RoleListMenu.Role(id, name, "", Collections.<String>emptyList(), order, false);
    }
}
