package gg.modl.backend.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.webhook.settings.WebhookSettings;
import gg.modl.backend.webhook.settings.WebhookSettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WebhookDispatcherTest {
    private final WebhookSettingsService settingsService = mock(WebhookSettingsService.class);
    private final DiscordWebhookDelivery delivery = mock(DiscordWebhookDelivery.class);
    private final InstanceContext instanceContext = mock(InstanceContext.class);
    private final List<Runnable> scheduled = new ArrayList<>();
    private final WebhookSettings settings = WebhookSettings.builder().build();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-06-15T14:00:00Z"));
    private final WebhookDispatcher dispatcher =
        new WebhookDispatcher(settingsService, delivery, instanceContext, scheduled::add, clock);

    WebhookDispatcherTest() {
        Server server = mock(Server.class);
        when(instanceContext.instance()).thenReturn(server);
        when(settingsService.getWebhookSettings(server)).thenReturn(settings);
        when(delivery.delivers(eq(settings), any())).thenReturn(true);
        when(delivery.send(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void publishingNeverTouchesTheNetworkOrTheDatabase() {
        IntStream.range(0, 50).forEach(index -> dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-" + index)));

        verify(delivery, never()).send(any(), any());
        verify(settingsService, never()).getWebhookSettings(any());
    }

    @Test
    void ticketsPunishmentsAndAuditEntriesShareOneRateLimitedMessagePerWindow() {
        IntStream.range(0, 5).forEach(index -> {
            dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-" + index));
            dispatcher.publish(WebhookEvent.NEW_PUNISHMENTS, Map.of("id", "P-" + index));
            dispatcher.publish(WebhookEvent.AUDIT_LOGS, Map.of("action", "Entry " + index));
        });

        dispatcher.flush();
        dispatcher.flush();
        runScheduled();
        List<WebhookMessage> first = sentMessages(1);
        dispatcher.flush();
        runScheduled();
        List<WebhookMessage> both = sentMessages(2);

        assertThat(first.getFirst().items()).hasSize(DiscordWebhookDelivery.MAX_ITEMS_PER_MESSAGE);
        assertThat(both.getLast().items()).hasSize(15 - DiscordWebhookDelivery.MAX_ITEMS_PER_MESSAGE);
        assertThat(both.getFirst().items()).extracting(PendingWebhook::event)
            .contains(WebhookEvent.NEW_TICKETS, WebhookEvent.NEW_PUNISHMENTS, WebhookEvent.AUDIT_LOGS);
    }

    @Test
    void eventsBeyondTheQueueAreCountedPerEventAndReportedInTheNextMessage() {
        IntStream.range(0, WebhookDispatcher.MAX_PENDING + 3)
            .forEach(index -> dispatcher.publish(WebhookEvent.NEW_PUNISHMENTS, Map.of("id", "P-" + index)));

        dispatcher.flush();
        runScheduled();

        assertThat(sentMessages(1).getFirst().notSent()).containsExactlyEntriesOf(Map.of(WebhookEvent.NEW_PUNISHMENTS, 3));
    }

    @Test
    void eventsThatAreSwitchedOffAreDiscardedWithoutAMessage() {
        when(delivery.delivers(settings, WebhookEvent.AUDIT_LOGS)).thenReturn(false);
        dispatcher.publish(WebhookEvent.AUDIT_LOGS, Map.of("action", "Entry"));

        dispatcher.flush();
        runScheduled();
        dispatcher.flush();

        verify(delivery, never()).send(any(), any());
        assertThat(scheduled).isEmpty();
    }

    @Test
    void aSlowDeliveryIsNeverOverlappedByTheNextWindow() {
        dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-1"));
        dispatcher.flush();
        dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-2"));
        dispatcher.flush();

        assertThat(scheduled).hasSize(1);
        runScheduled();
        assertThat(sentMessages(1).getFirst().items()).hasSize(2);
        dispatcher.flush();
        assertThat(scheduled).isEmpty();
    }

    @Test
    void aFailedDeliveryDoesNotStopLaterWindows() {
        when(delivery.send(any(), any())).thenThrow(new IllegalStateException("down"));
        dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-1"));
        dispatcher.flush();
        runScheduled();

        dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-2"));
        dispatcher.flush();

        assertThat(scheduled).hasSize(1);
    }

    @Test
    void eventsOfATemporaryFailureAreSentAgainInTheirOrderAfterThePause() {
        when(delivery.send(any(), any())).thenReturn(Optional.of(WebhookFailureReason.UNREACHABLE)).thenReturn(Optional.empty());
        publishTickets(0, 2);
        flushAndRun();
        publishTickets(2, 1);

        clock.advance(WebhookDispatcher.RETRY_PAUSE.minusMillis(1));
        flushAndRun();
        sentMessages(1);

        clock.advance(Duration.ofMillis(1));
        flushAndRun();

        assertThat(sentMessages(2).getLast().items()).extracting(item -> item.variables().get("id")).containsExactly("T-0", "T-1", "T-2");
        flushAndRun();
        sentMessages(2);
    }

    @Test
    void eventsBeyondTheQueueAfterAFailureAreCountedNewestFirst() {
        when(delivery.send(any(), any())).thenReturn(Optional.of(WebhookFailureReason.RATE_LIMITED)).thenReturn(Optional.empty());
        publishTickets(0, WebhookDispatcher.MAX_PENDING);
        dispatcher.flush();
        when(delivery.delivers(settings, WebhookEvent.NEW_TICKETS)).thenAnswer(call -> {
            dispatcher.publish(WebhookEvent.AUDIT_LOGS, Map.of("action", "Entry"));
            return true;
        });
        runScheduled();
        doReturn(true).when(delivery).delivers(settings, WebhookEvent.NEW_TICKETS);
        clock.advance(WebhookDispatcher.RETRY_PAUSE);
        flushAndRun();

        WebhookMessage retried = sentMessages(2).getLast();
        assertThat(retried.items()).extracting(item -> item.variables().get("id")).startsWith("T-0", "T-1");
        assertThat(retried.notSent()).containsOnlyKeys(WebhookEvent.AUDIT_LOGS)
            .containsEntry(WebhookEvent.AUDIT_LOGS, DiscordWebhookDelivery.MAX_ITEMS_PER_MESSAGE);
    }

    @Test
    void eventsThatDiscordRejectsAreCountedInTheNextMessageAndNotSentAgain() {
        when(delivery.send(any(), any())).thenReturn(Optional.of(WebhookFailureReason.REJECTED)).thenReturn(Optional.empty());
        publishTickets(0, 2);
        flushAndRun();
        flushAndRun();
        sentMessages(1);

        publishTickets(2, 1);
        flushAndRun();

        WebhookMessage next = sentMessages(2).getLast();
        assertThat(next.items()).hasSize(1);
        assertThat(next.notSent()).containsExactlyEntriesOf(Map.of(WebhookEvent.NEW_TICKETS, 2));
    }

    @Test
    void switchingTheWebhookOffDuringThePauseEmptiesTheQueue() {
        when(delivery.send(any(), any())).thenReturn(Optional.of(WebhookFailureReason.DISCORD_ERROR));
        publishTickets(0, 3);
        flushAndRun();

        when(delivery.delivers(settings, WebhookEvent.NEW_TICKETS)).thenReturn(false);
        clock.advance(WebhookDispatcher.RETRY_PAUSE);
        flushAndRun();
        dispatcher.flush();

        sentMessages(1);
        assertThat(scheduled).isEmpty();
    }

    private void publishTickets(int first, int count) {
        IntStream.range(first, first + count).forEach(index -> dispatcher.publish(WebhookEvent.NEW_TICKETS, Map.of("id", "T-" + index)));
    }

    private void flushAndRun() {
        dispatcher.flush();
        runScheduled();
    }

    private List<WebhookMessage> sentMessages(int expected) {
        ArgumentCaptor<WebhookMessage> messages = ArgumentCaptor.forClass(WebhookMessage.class);
        verify(delivery, times(expected)).send(eq(settings), messages.capture());
        return messages.getAllValues();
    }

    private void runScheduled() {
        List<Runnable> tasks = List.copyOf(scheduled);
        scheduled.clear();
        tasks.forEach(Runnable::run);
    }
}
