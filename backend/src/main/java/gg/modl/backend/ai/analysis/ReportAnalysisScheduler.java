package gg.modl.backend.ai.analysis;

import gg.modl.backend.ai.service.AITicketAnalysisService;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.ticket.service.ReportTicketCreated;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportAnalysisScheduler {
    private final AITicketAnalysisService analysis;
    private final InstanceContext instanceContext;

    @EventListener
    public void reportCreated(ReportTicketCreated created) {
        analysis.analyzeTicketAsync(instanceContext.instance(), created.ticketId());
    }
}
