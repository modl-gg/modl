package gg.modl.minecraft.core.connection;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;

public final class PrivacyPage {
    private static final String PATH = "/privacy/moderation";

    private PrivacyPage() {
    }

    public static ChatText link(String panelUrl) {
        String base = panelUrl.endsWith("/") ? panelUrl.substring(0, panelUrl.length() - 1) : panelUrl;
        String page = base + PATH;
        return ChatText.value(page).onClick(TextClick.openUrl(page));
    }
}
