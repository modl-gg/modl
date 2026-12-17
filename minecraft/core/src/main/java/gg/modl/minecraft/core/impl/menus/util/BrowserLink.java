package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class BrowserLink {
    private BrowserLink() {}

    public static ChatText of(ChatText label, String url) {
        LocaleManager locale = PluginServices.locale();
        return label.colored(NamedColor.GOLD)
                .append(ChatText.literal(url)
                        .colored(NamedColor.AQUA)
                        .decorated(Decoration.UNDERLINED)
                        .onClick(TextClick.openUrl(url))
                        .withHover(locale.text("menus.common.open_in_browser")));
    }

    public static ChatText ticket(String ticketId, String ticketUrl) {
        return of(PluginServices.locale().text("menus.common.ticket_link_label", mapOf("id", ticketId)), ticketUrl);
    }
}
