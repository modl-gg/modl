package gg.modl.backend.player.service;

import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record IssuerAttribution(PunishmentIssuerKind kind, String name) {
    public static final String CONSOLE_LABEL = "Console";
    public static final String UNKNOWN_LABEL = "Unknown";
    private static final IssuerAttribution CONSOLE = new IssuerAttribution(PunishmentIssuerKind.CONSOLE, "");
    private static final IssuerAttribution UNKNOWN = new IssuerAttribution(PunishmentIssuerKind.UNKNOWN, "");

    public static IssuerAttribution of(PunishmentIssuerKind kind, @Nullable String issuerId, @Nullable String issuerName,
                                       Map<String, String> staffNamesById) {
        return switch (kind) {
            case STAFF -> staff(staffName(issuerId, issuerName, staffNamesById));
            case CONSOLE -> CONSOLE;
            case AUTOMATED -> new IssuerAttribution(PunishmentIssuerKind.AUTOMATED, stripped(issuerName));
            case UNKNOWN -> UNKNOWN;
        };
    }

    public static String label(PunishmentIssuerKind kind, @Nullable String issuerId, @Nullable String issuerName,
                               Map<String, String> staffNamesById) {
        return switch (kind) {
            case STAFF -> orElse(staffName(issuerId, issuerName, staffNamesById), AuditActor.UNKNOWN_STAFF);
            case CONSOLE -> CONSOLE_LABEL;
            case AUTOMATED -> orElse(stripped(issuerName), UNKNOWN_LABEL);
            case UNKNOWN -> UNKNOWN_LABEL;
        };
    }

    public String key() {
        return kind + ":" + name.toLowerCase(Locale.ROOT);
    }

    public boolean isStaffNamed(String username) {
        return kind == PunishmentIssuerKind.STAFF && name.equalsIgnoreCase(username);
    }

    private static IssuerAttribution staff(String name) {
        return name.isEmpty() ? UNKNOWN : new IssuerAttribution(PunishmentIssuerKind.STAFF, name);
    }

    private static String staffName(@Nullable String issuerId, @Nullable String storedName, Map<String, String> staffNamesById) {
        String resolvedName = issuerId == null ? null : staffNamesById.get(issuerId);
        return resolvedName != null ? resolvedName : stripped(storedName);
    }

    private static String orElse(String name, String fallback) {
        return name.isEmpty() ? fallback : name;
    }

    private static String stripped(@Nullable String name) {
        return name == null ? "" : name.strip();
    }
}
