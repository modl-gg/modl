package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.api.http.response.StaffListResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffListMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.SkinTextureCache;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.SuperAdminRole;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class StaffListMenu extends BaseStaffListMenu<StaffListMenu.StaffMember> {
    @Getter
    public static class StaffMember {
        private final String id;
        private final @Nullable UUID uuid;
        private final String username, currentRole;
        private final @Nullable Boolean superAdmin;

        public StaffMember(String id, @Nullable UUID uuid, String username, String currentRole, @Nullable Boolean superAdmin) {
            this.id = id;
            this.uuid = uuid;
            this.username = username;
            this.currentRole = currentRole;
            this.superAdmin = superAdmin;
        }

    }

    private static final String KEY = "menus.staff_list.";

    private List<StaffMember> staffMembers = new ArrayList<>();
    private List<String> availableRoles = new ArrayList<>();
    private volatile RoleEditor editor;
    private final Map<String, String> selectedRoles = new HashMap<>();
    private final StaffViewer viewer;
    private final boolean hasPermission;
    @Getter private CompletableFuture<Void> dataFuture;

    public StaffListMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                         boolean isAdmin, PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(PluginServices.locale().text("menus.titles.manage_staff"), platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);

        this.viewer = new StaffViewer(platform, viewerUuid);
        this.hasPermission = viewer.allows(StaffRequirements.MANAGE_STAFF_MEMBERS);
        this.editor = RoleEditor.unranked(viewerUuid);

        if (hasPermission)
            this.dataFuture = fetchStaffAndRoles();
        else
            this.dataFuture = CompletableFuture.completedFuture(null);
    }

    private StaffListMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                          boolean isAdmin, PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                          List<StaffMember> existingStaff, List<String> existingRoles, RoleEditor editor,
                          Map<String, String> existingSelections) {
        super(PluginServices.locale().text("menus.titles.manage_staff"), platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);

        this.viewer = new StaffViewer(platform, viewerUuid);
        this.hasPermission = viewer.allows(StaffRequirements.MANAGE_STAFF_MEMBERS);

        if (existingStaff != null) this.staffMembers = new ArrayList<>(existingStaff);
        if (existingRoles != null) this.availableRoles = new ArrayList<>(existingRoles);
        this.editor = editor;
        if (existingSelections != null) this.selectedRoles.putAll(existingSelections);
        this.dataFuture = CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<Void> fetchStaffAndRoles() {
        List<RoleListMenu.Role> roles = new ArrayList<>();
        AtomicReference<String> viewerRole = new AtomicReference<>();
        CompletableFuture<Void> rolesFuture = httpClient.getRoles().thenAccept(response -> {
            if (response == null || !response.isSuccess() || response.getRoles() == null) {
                throw new IllegalStateException("Failed to load staff roles");
            }

            availableRoles.clear();
            for (RolesListResponse.RoleEntry role : response.getRoles()) {
                RoleListMenu.Role listed = RoleListMenu.Role.of(role);
                roles.add(listed);
                if (!listed.isSuperAdmin())
                    availableRoles.add(listed.getName());
            }
        });

        CompletableFuture<Void> staffFuture = httpClient.getStaffList().thenAccept(response -> {
            if (response == null || !response.isSuccess() || response.getStaff() == null) {
                throw new IllegalStateException("Failed to load staff members");
            }

            staffMembers.clear();
            for (StaffListResponse.StaffEntry entry : response.getStaff()) {
                UUID uuid = null;
                if (entry.getMinecraftUuid() != null) {
                    try {
                        uuid = UUID.fromString(entry.getMinecraftUuid());
                    } catch (Exception ignored) {}
                }
                String displayName = entry.getMinecraftUsername() != null ? entry.getMinecraftUsername() : entry.getUsername();
                staffMembers.add(new StaffMember(entry.getId(), uuid, displayName, entry.getRole(), entry.getSuperAdmin()));

                if (uuid != null && uuid.equals(viewerUuid)) {
                    viewerRole.set(entry.getRole());
                }
            }

            for (StaffMember staff : staffMembers) {
                SkinTextureCache.ensureCached(staff.getUuid());
            }
        });

        return CompletableFuture.allOf(rolesFuture, staffFuture)
                .thenRun(() -> editor = RoleEditor.of(viewerUuid, viewerRole.get(), roles));
    }

    private boolean isSuperAdmin(StaffMember staff) {
        return SuperAdminRole.is(staff.getSuperAdmin(), staff.getCurrentRole());
    }

    private boolean isViewerSelf(StaffMember staff) {
        return viewerUuid.equals(staff.getUuid());
    }

    private boolean canModify(StaffMember staff) {
        if (isSuperAdmin(staff)) return false;
        if (isViewerSelf(staff)) return false;
        return editor.outranks(staff.getCurrentRole());
    }

    List<String> grantableRoles() {
        return editor.assignable(availableRoles);
    }

    @Override
    protected Collection<StaffMember> items() {
        return hasPermission ? staffMembers : Collections.<StaffMember>emptyList();
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        if (!hasPermission)
            return MenuItems.localized(CirrusItemType.BARRIER, "menus.common.no_permission", KEY + "no_permission_lore");
        return createEmptyPlaceholder(localeManager().text("menus.empty.staff_members"));
    }

    @Override
    protected CirrusItem mapItem(StaffMember staff) {
        boolean canMod = canModify(staff);
        List<ChatText> lore = canMod ? buildSelectableStaffLore(staff) : buildLockedStaffLore(staff);

        CirrusItem headItem = CirrusItem.of(
                CirrusItemType.PLAYER_HEAD,
                CirrusText.element(ChatText.value(staff.getUsername()).colored(canMod ? NamedColor.GOLD : NamedColor.GRAY)),
                MenuItems.lore(lore)
        );

        headItem = SkinTextureCache.applyCachedOrFetch(headItem, staff.getUuid());

        return headItem;
    }

    private List<ChatText> buildLockedStaffLore(StaffMember staff) {
        LocaleManager locale = localeManager();
        List<ChatText> lore = new ArrayList<>();
        lore.add(locale.text(KEY + "role", mapOf("role", String.valueOf(staff.getCurrentRole()))));
        lore.add(ChatText.empty());
        if (isSuperAdmin(staff)) {
            lore.add(locale.text(KEY + "super_admin_locked"));
        } else if (isViewerSelf(staff)) {
            lore.add(locale.text(KEY + "self_locked"));
        } else {
            lore.addAll(locale.textLines(KEY + "rank_locked"));
        }
        return lore;
    }

    private List<ChatText> buildSelectableStaffLore(StaffMember staff) {
        LocaleManager locale = localeManager();
        List<ChatText> lore = new ArrayList<>();
        String selectedRole = selectedRoles.getOrDefault(staff.getId(), staff.getCurrentRole());

        lore.add(locale.text(KEY + "roles_header"));
        for (String role : grantableRoles()) {
            String lineKey;
            if (role.equals(staff.getCurrentRole())) lineKey = "role_current";
            else if (role.equals(selectedRole)) lineKey = "role_selected";
            else lineKey = "role_option";
            lore.add(locale.text(KEY + lineKey, mapOf("role", role)));
        }
        lore.add(ChatText.empty());
        lore.add(locale.text(KEY + "cycle_roles"));
        lore.add(locale.text(KEY + "apply_role"));
        return lore;
    }

    @Override
    protected void handleItemClick(Click click, StaffMember staff) {
        if (!viewer.authorize(StaffRequirements.MANAGE_STAFF_MEMBERS)) return;

        if (!canModify(staff)) {
            return;
        }

        if (click.clickType().equals(CirrusClickType.RIGHT_CLICK))
            cycleRole(click, staff);
        else
            applyRole(click, staff);
    }

    private void cycleRole(Click click, StaffMember staff) {
        List<String> grantable = grantableRoles();
        if (grantable.isEmpty()) {
            sendMessage(localeManager().text(KEY + "no_roles"));
            return;
        }

        String currentSelected = selectedRoles.getOrDefault(staff.getId(), staff.getCurrentRole());
        int currentIndex = grantable.indexOf(currentSelected);
        int nextIndex = (currentIndex + 1) % grantable.size();
        String nextRole = grantable.get(nextIndex);

        selectedRoles.put(staff.getId(), nextRole);
        sendMessage(localeManager().text(KEY + "role_chosen", mapOf("role", nextRole)));

        StaffListMenu newMenu = new StaffListMenu(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl,
                backAction, staffMembers, availableRoles, editor, selectedRoles);
        ActionHandlers.openMenu(newMenu).handle(click);
    }

    private void applyRole(Click click, StaffMember staff) {
        String selectedRole = selectedRoles.getOrDefault(staff.getId(), staff.getCurrentRole());

        if (selectedRole.equals(staff.getCurrentRole())) {
            sendMessage(localeManager().text(KEY + "already_current", mapOf("player", String.valueOf(staff.getUsername()))));
            return;
        }

        sendMessage(localeManager().text(KEY + "applying", mapOf("role", selectedRole, "player", String.valueOf(staff.getUsername()))));
        updateRole(staff, selectedRole, click.player());
    }

    void updateRole(StaffMember staff, String role, CirrusPlayerWrapper player) {
        String issuerId = PluginServices.cache().getStaffId(viewerUuid);
        MenuAsync.consume(platform, viewerUuid, httpClient.updateStaffRole(staff.getId(), role, issuerId), updated -> {
            sendMessage(localeManager().text(KEY + "updated"));
            selectedRoles.remove(staff.getId());

            StaffListMenu newMenu = new StaffListMenu(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);
            MenuAsync.displayWhenLoaded(platform, newMenu.getDataFuture(), player, newMenu::display);
        });
    }
}
