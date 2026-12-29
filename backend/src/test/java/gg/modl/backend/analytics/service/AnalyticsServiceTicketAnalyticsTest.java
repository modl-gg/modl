package gg.modl.backend.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.analytics.repository.AnalyticsRepository;
import gg.modl.backend.analytics.repository.CategoryResolution;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AnalyticsServiceTicketAnalyticsTest {
    private static final Instant NOW = Instant.parse("2026-03-15T12:30:00Z");

    private final Server server = TestServers.server("Server", "owner@example.com");
    private final AnalyticsRepository repository = mock(AnalyticsRepository.class);
    private final AnalyticsService service = new AnalyticsService(repository, mock(PunishmentRepository.class),
        mock(PunishmentTypeService.class), mock(IssuerNameResolver.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void ticketAnalyticsComputesAverageResolutionHoursByCategoryAndOverallByTicket() {
        when(repository.averageResolutionByCategory(any())).thenReturn(List.of(
            new CategoryResolution("bug", 7_200_000.0, 3),
            new CategoryResolution("support", 1_800_000.0, 1)));

        TicketAnalytics response = service.getTicketAnalytics(server, "30d");

        assertThat(response.avgResolutionByCategory()).containsExactly(
            new TicketAnalytics.CategoryResolutionTime("bug", 2.0),
            new TicketAnalytics.CategoryResolutionTime("support", 0.5));
        assertThat(response.avgResolutionHours()).isEqualTo(1.625);
    }

    @Test
    void categoriesAreCanonicalIdsSoThePanelCanTranslateThem() {
        Map<String, Long> byCategory = new LinkedHashMap<>();
        byCategory.put("bug_report", 3L);
        byCategory.put("staff", 2L);
        byCategory.put("legacy", 1L);
        when(repository.countTicketsByCategory(any())).thenReturn(byCategory);

        assertThat(service.getTicketAnalytics(server, "30d").byCategory()).containsExactly(
            new TicketAnalytics.CategoryCount("bug", 3),
            new TicketAnalytics.CategoryCount("application", 2),
            new TicketAnalytics.CategoryCount("other", 1));
    }

    @Test
    void withoutClosedTicketsTheOverallResolutionIsZero() {
        assertThat(service.getTicketAnalytics(server, "30d").avgResolutionHours()).isZero();
    }

    @Test
    void statusesAreCanonicalIds() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        byStatus.put("open", 4L);
        byStatus.put("closed", 2L);
        byStatus.put("legacy", 1L);
        when(repository.countTicketsByStatus(any())).thenReturn(byStatus);

        assertThat(service.getTicketAnalytics(server, "30d").byStatus()).containsExactly(
            new TicketAnalytics.StatusCount("open", 4),
            new TicketAnalytics.StatusCount("closed", 2),
            new TicketAnalytics.StatusCount("other", 1));
    }

    @Test
    void periodsThatMeanTheSameWindowShareOneCachedReport() {
        service.getTicketAnalytics(server, "30d");
        service.getTicketAnalytics(server, "anything-else");

        verify(repository, times(1)).countTicketsByStatus(any());
    }

    @Test
    void aFailedReportKeepsItsExceptionTypeForTheHttpHandler() {
        when(repository.countTicketsByStatus(any())).thenThrow(new IllegalStateException("busy"));

        assertThatThrownBy(() -> service.getTicketAnalytics(server, "7d")).isExactlyInstanceOf(IllegalStateException.class);
    }
}
