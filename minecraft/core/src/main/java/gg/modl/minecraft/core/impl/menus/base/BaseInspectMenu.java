package gg.modl.minecraft.core.impl.menus.base;

import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public abstract class BaseInspectMenu extends ChromeMenu {

    protected final InspectContext target;
    protected final Account targetAccount;
    protected final String targetName;
    protected final UUID targetUuid;


    public BaseInspectMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                           InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        this(platform, httpClient, viewerUuid, viewerName, target, backAction, backAction,
                CirrusInventoryType.GENERIC_9X6, null);
    }

    protected BaseInspectMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                              InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                              InspectTab activeTab) {
        this(platform, httpClient, viewerUuid, viewerName, target, backAction, backAction,
                CirrusInventoryType.GENERIC_9X6, activeTab);
    }

    public BaseInspectMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                           InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                           @Nullable Consumer<CirrusPlayerWrapper> navBackAction) {
        this(platform, httpClient, viewerUuid, viewerName, target, backAction, navBackAction,
                CirrusInventoryType.GENERIC_9X6, null);
    }

    public BaseInspectMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                           InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction, CirrusInventoryType inventoryType) {
        this(platform, httpClient, viewerUuid, viewerName, target, backAction, backAction, inventoryType, null);
    }

    private BaseInspectMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                            InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                            @Nullable Consumer<CirrusPlayerWrapper> navBackAction, CirrusInventoryType inventoryType,
                            @Nullable InspectTab activeTab) {
        super(platform, httpClient, viewerUuid, viewerName, backAction,
                new InspectChrome(platform, httpClient, viewerUuid, viewerName, target, navBackAction, activeTab),
                inventoryType);
        this.target = target;
        this.targetAccount = target.account();
        this.targetName = getPlayerName(targetAccount);
        this.targetUuid = targetAccount.getMinecraftUuid();
    }

    protected String getPlayerName(Account account) {
        return ReportRenderUtil.getPlayerName(account);
    }

}
