package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.Pagination;
import revxrsal.commands.command.CommandActor;

import java.util.List;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class PaginatedChatPrinter {
    private PaginatedChatPrinter() {}

    interface EntryRenderer {
        void render(int index, int ordinal);
    }

    static Pagination.Page printPage(List<?> entries, int perPage, int page, EntryRenderer renderer) {
        Pagination.Page pg = Pagination.paginate(entries, perPage, page);
        for (int i = pg.getStart(); i < pg.getEnd(); i++) {
            renderer.render(i, i + 1);
        }
        return pg;
    }

    static void printPageWithTotal(CommandActor actor, LocaleManager localeManager, List<?> entries,
                                   int perPage, int page, String totalKey, EntryRenderer renderer) {
        printTotal(actor, localeManager, entries.size(), printPage(entries, perPage, page, renderer), totalKey);
    }

    static void printServerPage(CommandActor actor, LocaleManager localeManager, List<?> entries, int total,
                                int perPage, int page, String totalKey, EntryRenderer renderer) {
        int firstOrdinal = (page - 1) * perPage + 1;
        for (int i = 0; i < entries.size(); i++) renderer.render(i, firstOrdinal + i);
        printTotal(actor, localeManager, total, Pagination.paginate(total, perPage, page), totalKey);
    }

    private static void printTotal(CommandActor actor, LocaleManager localeManager, int total, Pagination.Page page,
                                   String totalKey) {
        ChatTextActor.reply(actor, localeManager.text(totalKey, mapOf(
                "count", String.valueOf(total),
                "page", String.valueOf(page.getPage()),
                "total_pages", String.valueOf(page.getTotalPages())
        )));
    }
}
