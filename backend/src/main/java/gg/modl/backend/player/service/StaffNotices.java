package gg.modl.backend.player.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.dto.response.SyncPunishmentEntry;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketReply;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaffNotices {
    private static final String UNKNOWN = "Unknown";
    private static final String CREATED_SERVER = "createdServer";
    private static final String ISSUER = "issuer", ACTION = "action", PLAYER = "player", TYPE_NAME = "typeName";
    private static final String ALERT = "alert", SERVER_NAME = "server", PLAYERS = "players", TICKET_ID = "ticketId";

    private final Clock clock;
    private final PublicUrls publicUrls;
    private final PlayerStatusCalculator statusCalculator;

    public Optional<StaffNoticeView> ticketCreated(Ticket ticket, @Nullable TicketReply opening) {
        TicketCategory category = ticket.getType();
        if (category == TicketCategory.APPLICATION) {
            return Optional.empty();
        }
        String creatorName = Objects.requireNonNullElse(ticket.getCreatorName(), UNKNOWN);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put(TICKET_ID, ticket.getId());
        data.put("creatorName", creatorName);
        data.put("subject", Objects.requireNonNullElse(ticket.getSubject(), ""));
        data.put("firstReplyContent", openingText(opening));
        data.put("ticketUrl", publicUrls.staffTicket(ticket.getId()));
        data.put("ticketType", category.getId());
        createdServer(ticket).ifPresent(server -> data.put(CREATED_SERVER, server));
        if (category.isReport()) {
            data.put("reportedPlayer", Objects.requireNonNullElse(ticket.getReportedPlayer(), ""));
            data.put("category", category.getId());
        }

        return Optional.of(new StaffNoticeView("ticket_" + ticket.getId(), StaffNoticeType.TICKET_CREATED,
            ticketMessage(ticket, creatorName), ticket.getCreated().toEpochMilli(), data));
    }

    public StaffNoticeView punishmentIssued(PunishmentRecord issued, PunishmentTypeLookup types,
                                            Map<String, String> resolvedIssuers) {
        Punishment punishment = issued.punishment();
        String issuerName = PunishmentMapper.issuerLabel(punishment, resolvedIssuers);
        IssuedAction action = issuedAction(punishment, types.live(punishment.getTypeOrdinal()));
        String typeName = types.name(punishment.getTypeOrdinal());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(ISSUER, issuerName);
        data.put(ACTION, action.wireName());
        data.put(PLAYER, issued.playerUsername());
        data.put(TYPE_NAME, typeName);
        return new StaffNoticeView(
            "punishment_" + punishment.getId(),
            StaffNoticeType.PUNISHMENT_ISSUED,
            issuerName + ": " + action.pastTense() + " " + issued.playerUsername() + " (" + typeName + ")",
            punishment.getIssued().toEpochMilli(),
            data);
    }

    public StaffNoticeView livePriorityAlert(String alert, String player, String serverName, @Nullable String ticketId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(ALERT, alert);
        data.put(PLAYER, player);
        data.put(SERVER_NAME, serverName);
        String message = "Live moderation alert (" + alert + "): " + player + " on " + serverName;
        if (ticketId != null) {
            data.put(TICKET_ID, ticketId);
            message += " " + publicUrls.staffTicket(ticketId);
        }
        long now = clock.millis();
        return new StaffNoticeView("live_alert_" + alert + "_" + player + "_" + now, StaffNoticeType.LIVE_PRIORITY_ALERT, message, now,
            data);
    }

    public StaffNoticeView liveRaid(String serverName, int players) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(SERVER_NAME, serverName);
        data.put(PLAYERS, Integer.toString(players));
        long now = clock.millis();
        return new StaffNoticeView("live_raid_" + serverName + "_" + now, StaffNoticeType.LIVE_RAID,
            "Possible chat raid on " + serverName + ": " + players + " players", now, data);
    }

    public Optional<StaffNoticeView> latestPardon(SyncPunishmentEntry modified) {
        List<SimplePunishmentView.Modification> modifications = modified.punishment().modifications();
        if (modifications.isEmpty()) {
            return Optional.empty();
        }
        SimplePunishmentView.Modification latest = modifications.getLast();
        return PunishmentModificationType.isPardon(latest.type())
            ? Optional.of(punishmentPardoned(modified, latest))
            : Optional.empty();
    }

    public StaffNoticeView punishmentPardoned(SyncPunishmentEntry pardoned, SimplePunishmentView.Modification pardon) {
        SimplePunishmentView punishment = pardoned.punishment();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(ISSUER, pardon.issuerName());
        data.put(PLAYER, pardoned.username());
        data.put(TYPE_NAME, punishment.type());
        return new StaffNoticeView(
            "pardon_" + punishment.id(),
            StaffNoticeType.PUNISHMENT_PARDONED,
            pardon.issuerName() + ": pardoned " + pardoned.username() + "'s " + punishment.type(),
            Objects.requireNonNullElseGet(pardon.timestamp(), clock::millis),
            data);
    }

    private IssuedAction issuedAction(Punishment punishment, @Nullable PunishmentType type) {
        if (type != null && type.isKick()) {
            return IssuedAction.KICK;
        }
        ResolvedCategory category = statusCalculator.getEffectiveCategory(punishment);
        if (category == ResolvedCategory.BAN) {
            return IssuedAction.BAN;
        }
        return category == ResolvedCategory.MUTE ? IssuedAction.MUTE : IssuedAction.OTHER;
    }

    enum IssuedAction {
        KICK("kicked"),
        BAN("banned"),
        MUTE("muted"),
        OTHER("punished");

        private final String pastTense;

        IssuedAction(String pastTense) {
            this.pastTense = pastTense;
        }

        String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }

        String pastTense() {
            return pastTense;
        }
    }

    private static String ticketMessage(Ticket ticket, String creatorName) {
        TicketCategory category = ticket.getType();
        StringBuilder message = new StringBuilder(creatorName);
        createdServer(ticket).ifPresent(server -> message.append(" on ").append(server));
        if (category.isReport()) {
            message.append(": reported ").append(Objects.requireNonNullElse(ticket.getReportedPlayer(), UNKNOWN))
                .append(" (").append(category == TicketCategory.CHAT ? "Chat" : "Gameplay").append(')');
        } else {
            message.append(": created ").append(ticket.getId());
        }
        return message.toString();
    }

    private static Optional<String> createdServer(Ticket ticket) {
        Map<String, Object> data = ticket.getData();
        if (data != null && data.get(CREATED_SERVER) instanceof String server && !server.isBlank()) {
            return Optional.of(server);
        }
        return Optional.empty();
    }

    private static String openingText(@Nullable TicketReply opening) {
        String content = opening != null ? opening.getContent() : null;
        return content == null ? "" : content.replace("**", "").replace("```", "");
    }
}
