package gg.modl.backend.ticket.data;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import gg.modl.backend.infrastructure.util.CanonicalAliasIndex;
import java.util.Arrays;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.Optional;

public enum TicketCategory {
    BUG("bug", "Bug Report", "BUG"),
    PLAYER("player", "Player Report", "PLAYER"),
    CHAT("chat", "Chat Report", "CHAT"),
    APPEAL("appeal", "Ban Appeal", "APPEAL"),
    APPLICATION("application", "Staff Application", "STAFF"),
    SUPPORT("support", "General Support", "SUPPORT");

    private final String id;
    private final String displayName;
    private final String ticketPrefix;
    private static final CanonicalAliasIndex<TicketCategory> INDEX = CanonicalAliasIndex
        .of("ticket category", values(), TicketCategory::getId)
        .alias(BUG, "bug_report")
        .alias(PLAYER, "player_report")
        .alias(CHAT, "chat_report")
        .alias(APPEAL, "ban_appeal")
        .alias(APPLICATION, "staff")
        .alias(APPLICATION, "staff_application")
        .alias(APPLICATION, "apply")
        .alias(SUPPORT, "general_support")
        .alias(PLAYER, "report");
    private static final List<String> REPORT_CATEGORY_IDS = idsWhere(TicketCategory::isReport);
    private static final List<String> NON_REPORT_CATEGORY_IDS = idsWhere(category -> !category.isReport());

    TicketCategory(String id, String displayName, String ticketPrefix) {
        this.id = id;
        this.displayName = displayName;
        this.ticketPrefix = ticketPrefix;
    }

    public static List<String> reportCategoryIds() {
        return REPORT_CATEGORY_IDS;
    }

    public static List<String> nonReportCategoryIds() {
        return NON_REPORT_CATEGORY_IDS;
    }

    private static List<String> idsWhere(Predicate<TicketCategory> condition) {
        return Arrays.stream(values()).filter(condition).map(TicketCategory::getId).toList();
    }

    public static List<String> categoryIdsForBucket(String bucket) {
        return switch (CanonicalAliasIndex.normalize(bucket)) {
            case "bug" -> List.of(BUG.id);
            case "report" -> reportCategoryIds();
            case "appeal" -> List.of(APPEAL.id);
            case "staff" -> List.of(APPLICATION.id);
            case "support" -> List.of(SUPPORT.id);
            default -> List.of();
        };
    }

    public static boolean isCanonicalBucket(String value) {
        return value != null && switch (value) {
            case "bug", "report", "appeal", "support", "staff" -> true;
            default -> false;
        };
    }

    @JsonCreator
    public static TicketCategory fromValue(String value) {
        return fromRequest(value);
    }

    public static Optional<TicketCategory> find(@Nullable String value) {
        return INDEX.find(value);
    }

    public static TicketCategory fromRequest(@Nullable String value) {
        return INDEX.requireRequested(value);
    }

    public static TicketCategory fromStored(String value) {
        return INDEX.require(value);
    }

    @JsonValue
    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getTicketPrefix() {
        return ticketPrefix;
    }

    public boolean isReport() {
        return this == PLAYER || this == CHAT;
    }

    public boolean isAppeal() {
        return this == APPEAL;
    }
}
