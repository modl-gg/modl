package gg.modl.backend.ticket.settings;

import gg.modl.backend.ticket.settings.QuickResponseSettings.Action;
import gg.modl.backend.ticket.settings.QuickResponseSettings.Category;
import java.util.ArrayList;
import java.util.List;

public final class DefaultQuickResponses {
    private static final String PARDON = "pardon";
    private static final String REDUCE = "reduce";
    private static final String REJECT = "reject";

    private DefaultQuickResponses() {
    }

    public static QuickResponseSettings create() {
        List<Category> categories = List.of(
            chatReports(), playerReports(), appeals(), staffApplications(), bugReports(), support(), general());
        for (int index = 0; index < categories.size(); index++) {
            categories.get(index).setOrder(index + 1);
        }
        return QuickResponseSettings.builder().categories(categories).build();
    }

    private static Category chatReports() {
        return category("chat_report_actions", "Chat reports", List.of("chat_report"), List.of(
            closingWithPunishment("accept_report", "Accept",
                "Thank you for creating this report. After careful review, we have accepted this and the reported player will be receiving a punishment."),
            open("reject_insufficient_chat", "Ask for evidence",
                "Thank you for submitting this chat report. After reviewing the evidence provided, we need additional evidence to proceed with action."),
            closing("reject_no_violation_chat", "No violation",
                "Thank you for submitting this chat report. After reviewing the evidence provided, we have determined that this does not violate our community guidelines.")));
    }

    private static Category playerReports() {
        return category("player_report_actions", "Player reports", List.of("player_report"), List.of(
            closingWithPunishment("accept_report", "Accept",
                "Thank you for creating this report. After careful review, we have accepted this and the reported player will be receiving a punishment."),
            open("reject_insufficient_player", "Ask for evidence",
                "Thank you for submitting this player report. After reviewing the evidence provided, we need additional evidence to proceed with action."),
            closing("reject_no_violation_player", "No violation",
                "Thank you for submitting this player report. After reviewing the evidence provided, we have determined that this does not violate our community guidelines.")));
    }

    private static Category appeals() {
        return category("appeal_actions", "Appeals", List.of("appeal"), List.of(
            decision("pardon_full", "Pardon", PARDON,
                "After reviewing your appeal, we have decided to remove the punishment completely. We apologize for any inconvenience."),
            decision("reduce_punishment", "Reduce", REDUCE,
                "We have reviewed your appeal and decided to reduce the duration of your punishment. Please check your punishment details for the updated duration."),
            decision("reject_upheld", "Uphold", REJECT,
                "After careful consideration of your appeal, we have decided to uphold the original punishment."),
            open("need_more_info_appeal", "Ask for details",
                "We need additional information to process your appeal. Please provide more details about your situation.")));
    }

    private static Category staffApplications() {
        List<Action> actions = new ArrayList<>();
        for (StaffPosition position : StaffPosition.values()) {
            actions.add(closing("accept_" + position.nameInText(), "Accept as " + position.nameInText(),
                "Your " + position.nameInText() + " application has been accepted. Welcome to the team."
                    + " You will receive further instructions and permissions shortly."));
        }
        actions.add(closing("reject_application", "Reject",
            "Thank you for your interest in joining our team. Unfortunately, we have decided not to move forward with your application at this time. You may reapply in the future."));
        actions.add(open("pending_review", "In review",
            "Thank you for your application. We are currently reviewing it and will get back to you soon."));
        actions.add(open("interview_scheduled", "Interview scheduled",
            "Your application has progressed to the interview stage. Please check your email for interview details."));
        actions.add(open("need_more_info_app", "Ask for details",
            "We need additional information about your application. Please provide more details about your experience and qualifications."));
        return category("application_actions", "Staff applications", List.of("application"), actions);
    }

    private static Category bugReports() {
        return category("bug_actions", "Bug reports", List.of("bug"), List.of(
            closing("completed", "Fixed",
                "Thank you for reporting this bug. We have fixed the issue and it will be included in our next update."),
            open("investigating", "Investigating",
                "Thank you for this bug report. We are currently investigating the issue and will provide updates as they become available."),
            open("need_more_info", "Ask for details",
                "Thank you for this bug report. We need additional information to investigate this issue. Please provide more details about how to reproduce this bug."),
            closing("duplicate", "Duplicate",
                "This bug has been identified as a duplicate of an existing issue. We appreciate your report and are working on a fix."),
            closing("cannot_reproduce", "Cannot reproduce",
                "We were unable to reproduce this issue. If you continue to experience this problem, please provide additional details.")));
    }

    private static Category support() {
        return category("support_actions", "Support", List.of("support"), List.of(
            closing("resolved", "Resolved",
                "Your support request has been resolved. If you need further assistance, please feel free to create a new ticket."),
            open("escalated", "Escalated",
                "Your support request has been escalated to our specialized team. They will contact you with additional information."),
            open("need_info_support", "Ask for details",
                "We need additional information to assist you with your request. Please provide more details about your issue.")));
    }

    private static Category general() {
        List<String> everyTicketType = List.of("player_report", "chat_report", "bug", "appeal", "support", "application");
        return category("general_actions", "General", everyTicketType, List.of(
            open("acknowledge", "Acknowledge",
                "Thank you for your message. We have received your ticket and will review it shortly."),
            open("follow_up", "Follow up",
                "We are following up on your ticket. Please let us know if you have any additional information or questions.")));
    }

    private static Category category(String id, String name, List<String> ticketTypes, List<Action> actions) {
        for (int index = 0; index < actions.size(); index++) {
            actions.get(index).setOrder(index + 1);
        }
        return Category.builder().id(id).name(name).ticketTypes(ticketTypes).actions(actions).build();
    }

    private static Action open(String id, String name, String message) {
        return Action.builder().id(id).name(name).message(message).closeTicket(false).build();
    }

    private static Action closing(String id, String name, String message) {
        return Action.builder().id(id).name(name).message(message).closeTicket(true).build();
    }

    private static Action closingWithPunishment(String id, String name, String message) {
        return Action.builder().id(id).name(name).message(message).closeTicket(true).showPunishment(true).build();
    }

    private static Action decision(String id, String name, String appealAction, String message) {
        return Action.builder().id(id).name(name).message(message).closeTicket(true).appealAction(appealAction).build();
    }
}
