package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.ai.service.AiAnalysisWriter;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRepository;
import gg.modl.backend.livemoderation.repository.EpisodeSource;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.service.AutomodTicketIndex;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class AutomodTickets implements AutomodTicketIndex {
    private static final Set<TicketCategory> CATEGORIES = EnumSet.of(TicketCategory.CHAT, TicketCategory.PLAYER);
    static final String CREATOR = AiAnalysisWriter.AI_MODERATOR;

    private final AutomodEpisodeRepository episodes;

    public AutomodTickets(AutomodEpisodeRepository episodes) {
        this.episodes = episodes;
    }

    static TicketCategory categoryOf(EpisodeSource source) {
        return switch (source) {
            case CHAT -> TicketCategory.CHAT;
            case VOICE -> TicketCategory.PLAYER;
        };
    }

    public static boolean mayBe(@Nullable TicketCategory type, @Nullable String creatorName) {
        return type != null && CATEGORIES.contains(type) && CREATOR.equals(creatorName);
    }

    @Override
    public Set<String> automodAmong(Collection<Ticket> tickets) {
        List<String> candidates = tickets.stream()
            .filter(ticket -> mayBe(ticket.getType(), ticket.getCreatorName()))
            .map(Ticket::getId)
            .filter(Objects::nonNull)
            .toList();
        return candidates.isEmpty() ? Set.of() : episodes.findAutomodTicketIds(candidates);
    }
}
