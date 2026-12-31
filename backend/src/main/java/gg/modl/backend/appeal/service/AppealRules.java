package gg.modl.backend.appeal.service;

import gg.modl.backend.appeal.settings.AppealSettingsService;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import gg.modl.backend.ticket.service.AppealWorkflowTransitionService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AppealRules {
    static final String NOT_APPEALABLE = "PUNISHMENT_NOT_APPEALABLE";
    static final String LIMIT_REACHED = "APPEAL_LIMIT_REACHED";

    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeService punishmentTypeService;
    private final TicketRepository ticketRepository;
    private final AppealSettingsService appealSettings;

    public void requireAppealable(Server server, Punishment punishment) {
        if (punishment.getStarted() == null) {
            throw new PunishmentNotStartedException();
        }
        if (!statusCalculator.isPunishmentActive(punishment)) {
            throw new PunishmentNotActiveException();
        }
        if (!punishmentTypeService.isAppealable(server, punishment.getTypeOrdinal())) {
            throw new ValidationException("This punishment cannot be appealed", NOT_APPEALABLE);
        }
    }

    public void requireAnotherAppeal(Server server, String punishmentId) {
        List<TicketSummary> appeals = ticketRepository.findAppealSummariesByPunishmentId(punishmentId);
        AppealWorkflowTransitionService.requireNoneInProgress(appeals);
        if (!allowsAnotherAfter(server, appeals.size())) {
            throw new ConflictException("This punishment cannot be appealed again", LIMIT_REACHED);
        }
    }

    public boolean allowsAnotherAppeal(Server server, List<TicketSummary> appeals) {
        return appeals.stream().noneMatch(AppealWorkflowTransitionService::inProgress)
            && allowsAnotherAfter(server, appeals.size());
    }

    public boolean codeRequired(Server server) {
        return appealSettings.getAppealSettings(server).isCodeRequired();
    }

    private boolean allowsAnotherAfter(Server server, int appeals) {
        return appealSettings.getAppealSettings(server).allowsAnotherAfter(appeals);
    }
}
