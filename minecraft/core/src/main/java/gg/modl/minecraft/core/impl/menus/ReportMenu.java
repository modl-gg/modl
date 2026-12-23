package gg.modl.minecraft.core.impl.menus;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.model.CallResult;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.evidence.ReportVoice;
import gg.modl.minecraft.core.impl.menus.base.TitledMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.text.NamedColor;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class ReportMenu extends TitledMenu {
    private static final int[] GUI_SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};

    private final AbstractPlayer reporter, target;
    private final ModlHttpClient httpClient;
    private final LocaleManager locale;
    private final Platform platform;
    private final ReportGuiConfig guiConfig;
    private final ChatMessageCache chatMessageCache;
    private final ReportMenuText text;

    public ReportMenu(AbstractPlayer reporter, AbstractPlayer target, ModlHttpClient httpClient,
                      LocaleManager locale, Platform platform,
                      ReportGuiConfig guiConfig, ChatMessageCache chatMessageCache) {
        super();
        this.reporter = reporter;
        this.target = target;
        this.httpClient = httpClient;
        this.locale = locale;
        this.platform = platform;
        this.guiConfig = guiConfig;
        this.chatMessageCache = chatMessageCache;
        this.text = new ReportMenuText(locale);

        title(locale.text("messages.report_gui_title", mapOf("player", target.getUsername())));
        type(CirrusInventoryType.GENERIC_9X6);
        buildMenu();
    }

    private void buildMenu() {
        CirrusItem headItem = MenuItems.playerHead(
                locale.text("messages.report_gui_title", mapOf("player", target.getUsername())),
                listOf()
        );
        String texture = PluginServices.cache().getSkinTexture(target.getUuid());
        if (texture != null) headItem = headItem.texture(texture);
        set(headItem.slot(4));

        for (int configSlot = 1; configSlot <= 14; configSlot++) {
            ReportGuiConfig.ReportSlotConfig slotConfig = guiConfig.getSlot(configSlot);
            if (slotConfig == null || !slotConfig.isEnabled()) continue;

            int guiSlot = GUI_SLOTS[configSlot - 1];
            set(createCategoryItem(slotConfig).slot(guiSlot));
        }

        ReportGuiConfig.InfoConfig infoConfig = guiConfig.getInfoConfig();
        if (infoConfig != null) {
            set(CirrusItem.of(
                    CirrusItemType.of(infoConfig.getItem()),
                    CirrusText.element(text.infoTitle(infoConfig)),
                    MenuItems.lore(text.infoLore(infoConfig))
            ).slot(48));
        }

        set(MenuItems.localized(CirrusItemType.BARRIER, "messages.report_close", "messages.report_close_lore")
                .slot(49).actionHandler("close"));
    }

    private CirrusItem createCategoryItem(ReportGuiConfig.ReportSlotConfig slotConfig) {
        return CirrusItem.of(
                CirrusItemType.of(slotConfig.getItem()),
                CirrusText.element(text.title(slotConfig).colored(NamedColor.RED)),
                MenuItems.lore(text.lore(slotConfig))
        ).actionHandler("category_" + slotConfig.getSlotNumber());
    }

    @Override
    protected void registerActionHandlers() {
        registerActionHandler("close", click -> {
            click.clickedMenu().close();
        });

        for (int configSlot = 1; configSlot <= 14; configSlot++) {
            ReportGuiConfig.ReportSlotConfig slotConfig = guiConfig.getSlot(configSlot);
            if (slotConfig == null || !slotConfig.isEnabled()) continue;

            final ReportGuiConfig.ReportSlotConfig finalSlot = slotConfig;
            registerActionHandler("category_" + configSlot, click -> {
                ReportData reportData = new ReportData(text.title(finalSlot).plainText(), finalSlot.isChatReport());
                reportData.setReplayCapture(finalSlot.isReplayCapture() && replayOffered());
                reportData.setVoiceCapture(ReportVoice.offered(PluginServices.get(), reporter.getUuid(), target.getUuid()));

                if (reportData.hasEvidenceStep()) {
                    ActionHandlers.openMenu(new ReportChatLogMenu(
                            reporter, target, httpClient, locale, platform,
                            guiConfig, chatMessageCache, reportData
                    )).handle(click);
                } else {
                    ActionHandlers.openMenu(new ReportDetailsMenu(
                            reporter, target, httpClient, locale, platform,
                            guiConfig, chatMessageCache, reportData
                    )).handle(click);
                }

                return CallResult.DENY_GRABBING;
            });
        }
    }

    private boolean replayOffered() {
        ReplayService replays = PluginServices.replay();
        return replays != null && replays.offersCapture(target.getUuid());
    }
}
