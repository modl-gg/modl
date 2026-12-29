package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.RealtimeInbound;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.support.RecordingSelfUpdate;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerUpdateProblem;
import gg.modl.proto.modl.v1.ServerUpdateReport;
import gg.modl.proto.modl.v1.ServerUpdateStatus;
import gg.modl.proto.modl.v1.ServerUpdateTarget;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SelfUpdateChannelTest {
    private static final ReleaseVersion NEXT = ReleaseVersion.parse("3.1.0");

    private final RecordingSelfUpdate updates = new RecordingSelfUpdate();
    private final RealtimeConnection connection = mock(RealtimeConnection.class);
    private RealtimeInbound inbound;
    private ConnectionListener listener;
    private Runnable detach;

    @BeforeEach
    void attach() {
        ArgumentCaptor<RealtimeInbound> handlers = ArgumentCaptor.forClass(RealtimeInbound.class);
        ArgumentCaptor<ConnectionListener> listeners = ArgumentCaptor.forClass(ConnectionListener.class);
        detach = SelfUpdateChannel.attach(updates, connection);
        verify(connection).register(eq(PayloadCase.SERVER_UPDATE_TARGET), handlers.capture());
        verify(connection).addListener(listeners.capture());
        inbound = handlers.getValue();
        listener = listeners.getValue();
    }

    @Test
    void aTargetFromThePanelReachesTheUpdaterAndAnUnreadableOneDoesNot() {
        inbound.receive(target("3.1.0", 2));
        inbound.receive(target("next", 0));
        inbound.receive(target("3.1.0", -1));

        assertEquals(List.of(new PluginUpdateTarget(NEXT, true, 2)), updates.targets());
    }

    @Test
    void everyEndOfTheLinkLetsAnswersDecideAgain() {
        listener.onDisconnected();
        listener.onReplaced();
        listener.onTerminated(TerminationReason.PROTOCOL_VIOLATION);

        assertEquals(List.of(RecordingSelfUpdate.LINK_LOST, RecordingSelfUpdate.LINK_LOST, RecordingSelfUpdate.LINK_LOST), updates.steps());
    }

    @Test
    void theReportIsSentOnEveryConnectAndOnEveryChangeWhileConnected() {
        updates.reports(PluginUpdateReport.of(PluginUpdateStatus.DOWNLOADING, NEXT), null);
        verify(connection, never()).send(any());

        when(connection.isConnected()).thenReturn(true);
        listener.onConnected(true);
        updates.reports(PluginUpdateReport.blocked(NEXT, new UnmetRequirement("java", "25", "21")), null);
        detach.run();
        updates.reports(PluginUpdateReport.of(PluginUpdateStatus.RESTART, NEXT), null);

        ArgumentCaptor<RealtimeEnvelope> sent = ArgumentCaptor.forClass(RealtimeEnvelope.class);
        verify(connection, times(2)).send(sent.capture());
        ServerUpdateReport first = sent.getAllValues().get(0).getServerUpdateReport();
        ServerUpdateReport second = sent.getAllValues().get(1).getServerUpdateReport();
        assertEquals(ServerUpdateStatus.SERVER_UPDATE_STATUS_DOWNLOADING, first.getStatus());
        assertEquals("3.1.0", first.getVersion());
        assertFalse(first.hasProblem());
        assertEquals(ServerUpdateProblem.SERVER_UPDATE_PROBLEM_REQUIREMENT_UNMET, second.getProblem());
        assertEquals("java", second.getRequirement().getName());
        assertEquals("25", second.getRequirement().getNeeded());
        assertEquals("21", second.getRequirement().getInstalled());
    }

    @Test
    void everyStatusAndProblemKeepsItsNameOnTheWire() {
        for (PluginUpdateStatus status : PluginUpdateStatus.values()) {
            String expected = status == PluginUpdateStatus.OTHER ? "UNSPECIFIED" : status.name();
            assertEquals("SERVER_UPDATE_STATUS_" + expected, ServerUpdateReports.statusOf(status).name());
        }
        for (PluginUpdateProblem problem : PluginUpdateProblem.values()) {
            String expected = problem == PluginUpdateProblem.OTHER ? "UNSPECIFIED" : problem.name();
            assertEquals("SERVER_UPDATE_PROBLEM_" + expected, ServerUpdateReports.problemOf(problem).name());
        }
    }

    private static RealtimeEnvelope target(String version, long attempt) {
        return RealtimeEnvelope.newBuilder()
                .setServerUpdateTarget(ServerUpdateTarget.newBuilder().setVersion(version).setInstall(true).setAttempt(attempt))
                .build();
    }
}
