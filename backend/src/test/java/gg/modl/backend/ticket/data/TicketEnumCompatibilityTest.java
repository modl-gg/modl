package gg.modl.backend.ticket.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TicketEnumCompatibilityTest {

    @Test
    void ticketCategorySupportsLegacyAliases() {
        assertEquals(TicketCategory.APPLICATION, TicketCategory.fromRequest("staff"));
        assertEquals(TicketCategory.APPEAL, TicketCategory.fromRequest("ban_appeal"));
        assertEquals(TicketCategory.SUPPORT, TicketCategory.fromRequest("general_support"));
        assertEquals(TicketCategory.BUG, TicketCategory.fromRequest("bug-report"));
    }

    @Test
    void ticketStatusSupportsLegacyAliases() {
        assertEquals(TicketStatus.UNFINISHED, TicketStatus.fromRequest("draft"));
        assertEquals(TicketStatus.OPEN, TicketStatus.fromRequest("in_progress"));
        assertEquals(TicketStatus.CLOSED, TicketStatus.fromRequest("resolved"));
        assertEquals(TicketStatus.OPEN, TicketStatus.fromRequest("in progress"));
    }

    @Test
    void ticketPrioritySupportsLegacyAliases() {
        assertEquals(TicketPriority.NORMAL, TicketPriority.fromRequest("medium"));
        assertEquals(TicketPriority.HIGH, TicketPriority.fromRequest("urgent"));
        assertEquals(TicketPriority.LOW, TicketPriority.fromRequest("minor"));
    }

    @Test
    void appealWorkflowSupportsLegacyAliases() {
        assertEquals(AppealWorkflowStatus.UNDER_REVIEW, AppealWorkflowStatus.fromRequest("under review"));
        assertEquals(AppealWorkflowStatus.APPROVED, AppealWorkflowStatus.fromRequest("accepted"));
        assertEquals(AppealWorkflowStatus.REJECTED, AppealWorkflowStatus.fromRequest("denied"));
        assertEquals(AppealWorkflowStatus.REJECTED, AppealWorkflowStatus.fromRequest("dismissed"));
    }
}
