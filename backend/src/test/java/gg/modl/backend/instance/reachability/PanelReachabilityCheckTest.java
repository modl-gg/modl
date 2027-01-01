package gg.modl.backend.instance.reachability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.instance.PublicUrlChangedEvent;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.instance.setup.PublicUrlCheck;
import gg.modl.backend.instance.setup.PublicUrlProbe;
import gg.modl.backend.instance.setup.PublicUrlVerdict;
import gg.modl.backend.tunnel.TunnelConnectedEvent;
import gg.modl.backend.tunnel.TunnelProperties;
import gg.modl.backend.tunnel.TunnelUnsupportedEvent;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;

class PanelReachabilityCheckTest {
    private static final String PANEL = "http://203.0.113.7:8080";

    private static final String HINT = "Add an allocation for port 8080";

    private PublicUrlProbe probe;
    private PublicUrls urls;
    private OperatorNotice notice;
    private PanelReachabilityCheck check;

    @BeforeEach
    void setUp() {
        probe = mock(PublicUrlProbe.class);
        urls = mock(PublicUrls.class);
        notice = mock(OperatorNotice.class);
        check = new PanelReachabilityCheck(probe, urls, notice, Clock.systemUTC(), Runnable::run, TunnelProperties.off(),
            new GameHostPort(HINT));
        when(urls.knownOrigin()).thenReturn(HttpOrigin.parseExact(PANEL));
    }

    @Test
    void withTheBuiltInTunnelTheCheckWaitsForTheTunnelInsteadOfTheCommit() {
        PanelReachabilityCheck tunnelled = new PanelReachabilityCheck(probe, urls, notice, Clock.systemUTC(), Runnable::run,
            new TunnelProperties("cloudflare", "token"), new GameHostPort(HINT));
        when(probe.check(PANEL)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.UNREACHABLE, PANEL));

        tunnelled.checkAfterCommit();
        verify(probe, never()).check(any());

        tunnelled.checkAfterTunnelSettled();
        verify(probe).check(PANEL);
        verify(notice, never()).publish(any(), eq(HINT));
    }

    @Test
    void withTheBuiltInTunnelTheCheckRunsWhenTheTunnelConnectsOrCannotRunOnThisHost() throws NoSuchMethodException {
        EventListener listener = PanelReachabilityCheck.class.getMethod("checkAfterTunnelSettled")
            .getAnnotation(EventListener.class);

        assertThat(listener.value()).containsExactlyInAnyOrder(TunnelConnectedEvent.class, TunnelUnsupportedEvent.class);
        assertThat(PanelReachabilityCheck.class.getMethod("checkAfterCommit").getAnnotation(EventListener.class).value())
            .containsExactly(InstanceCommittedEvent.class);
    }

    @Test
    void anUnreachablePanelUrlIsAnnouncedOnceWithTheTunnelGuide() {
        when(probe.check(PANEL)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.UNREACHABLE, PANEL));

        check.checkAfterCommit();
        check.checkAfterCommit();

        verify(notice, times(1)).publish(eq(PanelReachabilityCheck.UNREACHABLE_NOTICE), eq(PANEL));
        verify(notice, times(1)).publish(any(), eq(HINT));
        assertThat(PanelReachabilityCheck.UNREACHABLE_NOTICE).contains("wiki/Panel-Port-and-Tunnels");
        assertThat(check.latest().outcome()).isEqualTo(PanelReachability.Outcome.UNREACHABLE);
    }

    @Test
    void anUnreachableLoopbackPanelUrlNamesThisMachineInsteadOfPortForwarding() {
        String local = "http://localhost:3000";
        when(urls.knownOrigin()).thenReturn(HttpOrigin.parseExact(local));
        when(probe.check(local)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.UNREACHABLE, local));

        check.checkAfterCommit();

        verify(notice).publish(eq(PanelReachabilityCheck.LOOPBACK_UNREACHABLE_NOTICE), eq(local));
        verify(notice, never()).publish(eq(PanelReachabilityCheck.UNREACHABLE_NOTICE), any(Object[].class));
        verify(notice, never()).publish(any(), eq(HINT));
    }

    @Test
    void anotherServiceOnThePanelUrlIsAProblem() {
        when(probe.check(PANEL)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.OTHER_SERVICE, PANEL));

        check.checkAfterCommit();

        verify(notice).publish(eq(PanelReachabilityCheck.OTHER_SERVICE_NOTICE), eq(PANEL));
        verify(notice).publish(any(), eq(HINT));
    }

    @Test
    void anotherServiceOnALoopbackPanelUrlGetsNoPortHint() {
        String local = "http://localhost:3000";
        when(urls.knownOrigin()).thenReturn(HttpOrigin.parseExact(local));
        when(probe.check(local)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.OTHER_SERVICE, local));

        check.checkAfterCommit();

        verify(notice).publish(eq(PanelReachabilityCheck.OTHER_SERVICE_NOTICE), eq(local));
        verify(notice, never()).publish(any(), eq(HINT));
    }

    @Test
    void aReachablePanelStaysQuietInTheConsole() {
        when(probe.check(PANEL)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.REACHABLE, PANEL));

        check.checkAfterCommit();

        verify(notice, never()).publish(any(), any(Object[].class));
        assertThat(check.latest().outcome()).isEqualTo(PanelReachability.Outcome.REACHABLE);
    }

    @Test
    void aCheckOfAReplacedUrlThatFinishesLastDoesNotOverwriteTheNewerResult() {
        String replacement = "https://panel.example.com";
        AtomicReference<Optional<HttpOrigin>> stored = new AtomicReference<>(HttpOrigin.parseExact(PANEL));
        when(urls.knownOrigin()).thenAnswer(invocation -> stored.get());
        when(probe.check(replacement)).thenReturn(new PublicUrlCheck(PublicUrlVerdict.UNREACHABLE, replacement));
        when(probe.check(PANEL)).thenAnswer(invocation -> {
            stored.set(HttpOrigin.parseExact(replacement));
            check.checkAfterUrlChange(new PublicUrlChangedEvent(replacement));
            return new PublicUrlCheck(PublicUrlVerdict.REACHABLE, PANEL);
        });

        check.checkAfterCommit();

        assertThat(check.latest().url()).isEqualTo(replacement);
        assertThat(check.latest().outcome()).isEqualTo(PanelReachability.Outcome.UNREACHABLE);
        verify(notice).publish(eq(PanelReachabilityCheck.UNREACHABLE_NOTICE), eq(replacement));
        verify(notice, never()).publish(any(), eq(PANEL));
    }

    @Test
    void withoutAPanelUrlNothingIsProbedAndAGameHostStillGetsThePortHint() {
        when(urls.knownOrigin()).thenReturn(Optional.empty());

        check.checkAfterCommit();

        verify(probe, never()).check(any());
        verify(notice).publish(any(), eq(HINT));
        assertThat(check.latest().outcome()).isEqualTo(PanelReachability.Outcome.URL_UNKNOWN);
    }
}
