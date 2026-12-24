package gg.modl.backend.realtime.dispatch;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.proto.modl.v1.PanelInvalidatedEvent;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PermissionInvalidatedEvent;
import gg.modl.proto.modl.v1.PunishmentPushEvent;
import gg.modl.proto.modl.v1.PunishmentTypeInvalidatedEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.SyncRequestedEvent;
import gg.modl.proto.modl.v1.Topic;
import org.junit.jupiter.api.Test;

class RealtimeTopicPayloadValidatorTest {
    private final RealtimeTopicPayloadValidator validator = new RealtimeTopicPayloadValidator();

    @Test
    void acceptsPanelTopicPayloadPairs() {
        assertTrue(validator.isValid(event(
            Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setPanelInvalidated(
                PanelInvalidatedEvent.newBuilder().setResource(PanelResource.PANEL_RESOURCE_TICKETS).setResourceId("ticket-1").build()).build()
        )));
        assertTrue(validator.isValid(event(
            Topic.TOPIC_PANEL_PUNISHMENTS,
            RealtimeEnvelope.newBuilder().setPanelInvalidated(
                PanelInvalidatedEvent.newBuilder().setResource(PanelResource.PANEL_RESOURCE_PUNISHMENTS).build()).build()
        )));
    }

    @Test
    void acceptsEnabledMinecraftTopicPayloadPairs() {
        assertTrue(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_PERMISSIONS,
            RealtimeEnvelope.newBuilder().setPermissionInvalidated(PermissionInvalidatedEvent.newBuilder().build()).build()
        )));
        assertTrue(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS,
            RealtimeEnvelope.newBuilder().setSyncRequested(SyncRequestedEvent.newBuilder().build()).build()
        )));
        assertTrue(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_PUNISHMENT_TYPES,
            RealtimeEnvelope.newBuilder().setPunishmentTypeInvalidated(PunishmentTypeInvalidatedEvent.newBuilder()).build()
        )));
        assertTrue(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_PUNISHMENTS,
            RealtimeEnvelope.newBuilder().setPunishmentPush(PunishmentPushEvent.newBuilder().build()).build()
        )));
    }

    @Test
    void rejectsMismatchedOrNotYetEnabledTopicPayloadPairs() {
        assertFalse(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_STAT_WIPES,
            RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.newBuilder().build()).build()
        )));
        assertFalse(validator.isValid(event(
            Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setPermissionInvalidated(PermissionInvalidatedEvent.newBuilder().build()).build()
        )));
        assertFalse(validator.isValid(event(
            Topic.TOPIC_MINECRAFT_STAFF_NOTIFICATIONS,
            RealtimeEnvelope.newBuilder().setPermissionInvalidated(PermissionInvalidatedEvent.newBuilder().build()).build()
        )));
    }

    @Test
    void thePanelTicketTopicAcceptsOnlyPanelInvalidations() {
        assertTrue(validator.isValid(event(Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setPanelInvalidated(PanelInvalidatedEvent.getDefaultInstance()).build())));
        assertFalse(validator.isValid(event(Topic.TOPIC_PANEL_TICKETS, RealtimeEnvelope.getDefaultInstance())));
        assertFalse(validator.isValid(event(Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setSyncRequested(SyncRequestedEvent.getDefaultInstance()).build())));
        assertFalse(validator.isValid(event(Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setPunishmentPush(PunishmentPushEvent.getDefaultInstance()).build())));
        assertFalse(validator.isValid(event(Topic.TOPIC_PANEL_TICKETS,
            RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.getDefaultInstance()).build())));
    }

    private RealtimeOutboundEvent event(Topic topic, RealtimeEnvelope envelope) {
        return new RealtimeOutboundEvent("server-a", topic, envelope);
    }
}
