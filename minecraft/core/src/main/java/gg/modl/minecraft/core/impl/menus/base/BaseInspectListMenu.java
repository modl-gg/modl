package gg.modl.minecraft.core.impl.menus.base;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public abstract class BaseInspectListMenu<T> extends ChromeListMenu<T> {

    protected final InspectContext target;
    protected final Account targetAccount;
    protected final String targetName;
    protected final UUID targetUuid;


    protected BaseInspectListMenu(ChatText title, Platform platform, ModlHttpClient httpClient,
                                  UUID viewerUuid, String viewerName, InspectContext target,
                                  @Nullable Consumer<CirrusPlayerWrapper> backAction, InspectTab activeTab) {
        super(title, platform, httpClient, viewerUuid, viewerName, backAction,
                new InspectChrome(platform, httpClient, viewerUuid, viewerName, target, backAction, activeTab));
        this.target = target;
        this.targetAccount = target.account();
        this.targetName = getPlayerName(targetAccount);
        this.targetUuid = targetAccount.getMinecraftUuid();
    }

    protected String getPlayerName(Account account) {
        return ReportRenderUtil.getPlayerName(account);
    }

}
