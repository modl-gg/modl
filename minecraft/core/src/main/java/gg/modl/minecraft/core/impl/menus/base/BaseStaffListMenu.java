package gg.modl.minecraft.core.impl.menus.base;

import gg.modl.minecraft.core.connection.PanelUrl;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems.StaffTab;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public abstract class BaseStaffListMenu<T> extends ChromeListMenu<T> {

    protected final boolean isAdmin;
    protected final PanelUrl panelUrl;

    public BaseStaffListMenu(String title, Platform platform, ModlHttpClient httpClient,
                             UUID viewerUuid, String viewerName, boolean isAdmin, PanelUrl panelUrl,
                             @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(title, platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction,
                new StaffChrome(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, null));
    }

    protected BaseStaffListMenu(String title, Platform platform, ModlHttpClient httpClient,
                                UUID viewerUuid, String viewerName, boolean isAdmin, PanelUrl panelUrl,
                                @Nullable Consumer<CirrusPlayerWrapper> backAction, StaffTab activeTab) {
        this(title, platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction,
                new StaffChrome(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, activeTab));
    }

    private BaseStaffListMenu(String title, Platform platform, ModlHttpClient httpClient,
                              UUID viewerUuid, String viewerName, boolean isAdmin, PanelUrl panelUrl,
                              @Nullable Consumer<CirrusPlayerWrapper> backAction, StaffChrome chrome) {
        super(title, platform, httpClient, viewerUuid, viewerName, backAction, chrome);
        this.isAdmin = isAdmin;
        this.panelUrl = panelUrl;
    }

}
