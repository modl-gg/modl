package gg.modl.backend.ticket.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.settings.QuickResponseSettings;
import gg.modl.backend.ticket.settings.QuickResponseSettingsService;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReplyActionsTest {
    private final Server server = TestServers.server("Demo", "owner@example.com");
    private final QuickResponseSettingsService settings = mock(QuickResponseSettingsService.class);
    private final ReplyActions actions = new ReplyActions(settings);

    @BeforeEach
    void configured() {
        QuickResponseSettings stored = new QuickResponseSettings();
        stored.setCategories(List.of(
            category(List.of("support"), action("Solved", true, null), action("More details", false, null)),
            category(List.of("appeal"), action("Pardon it", true, "pardon"))));
        when(settings.getQuickResponseSettingsState(any())).thenReturn(new VersionedSettings<>(stored, 1, null));
    }

    @Test
    void aCommentAndAnAnswerThatKeepsTheTicketOpenLeaveTheStatusAlone() {
        for (String action : new String[] {null, "Comment", "More details"}) {
            assertThat(after(TicketCategory.SUPPORT, action, null)).isNull();
            assertThat(after(TicketCategory.SUPPORT, action, TicketStatus.OPEN)).isEqualTo(TicketStatus.OPEN);
        }
    }

    @Test
    void aClosingAnswerClosesAndCannotOpenTheTicket() {
        for (String action : List.of("Close", "Solved")) {
            assertThat(after(TicketCategory.SUPPORT, action, null)).isEqualTo(TicketStatus.CLOSED);
            assertThatThrownBy(() -> after(TicketCategory.SUPPORT, action, TicketStatus.OPEN)).isInstanceOf(ValidationException.class);
        }
    }

    @Test
    void aReopenReplyOnlyGoesWithReopening() {
        assertThat(after(TicketCategory.SUPPORT, "Reopen", TicketStatus.OPEN)).isEqualTo(TicketStatus.OPEN);
        assertThatThrownBy(() -> after(TicketCategory.SUPPORT, "Reopen", null)).isInstanceOf(ValidationException.class);
    }

    @Test
    void anythingElseIsRefused() {
        assertThatThrownBy(() -> after(TicketCategory.SUPPORT, "Banned forever", null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> after(TicketCategory.BUG, "Solved", null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> after(TicketCategory.APPEAL, "Pardon it", null)).isInstanceOf(ValidationException.class);
        actions.requireOffered(server, TicketCategory.APPEAL, "Pardon it");
    }

    private @Nullable TicketStatus after(TicketCategory type, @Nullable String action, @Nullable TicketStatus requested) {
        return actions.statusAfter(server, type, new AddReplyRequest(new TicketAuthor("Mod", null), "hi", null, action, null), requested);
    }

    private static QuickResponseSettings.Category category(List<String> types, QuickResponseSettings.Action... responses) {
        QuickResponseSettings.Category category = new QuickResponseSettings.Category();
        category.setTicketTypes(types);
        category.setActions(List.of(responses));
        return category;
    }

    private static QuickResponseSettings.Action action(String name, boolean closes, @Nullable String appealAction) {
        QuickResponseSettings.Action action = new QuickResponseSettings.Action();
        action.setName(name);
        action.setCloseTicket(closes);
        action.setAppealAction(appealAction);
        return action;
    }
}
