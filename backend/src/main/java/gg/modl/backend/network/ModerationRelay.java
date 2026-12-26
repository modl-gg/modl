package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ModerationRelay {
    private static final String SLOT = "moderation:";

    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final ModerationStateCache states;
    private final Object delivery = new Object();

    void accept(NetworkSession core, ModerationStateEvent submitted) {
        ModerationStateEvent stamped = submitted.toBuilder()
            .setSourceInstanceId(core.instanceId())
            .setRetired(false)
            .build();
        synchronized (delivery) {
            registry.whileRegistered(core.connectionId(), () -> states.put(core.connectionId(), core.coreIdentity(), stamped))
                .flatMap(Function.identity())
                .ifPresent(this::broadcast);
        }
    }

    void coreJoined(NetworkSession core) {
        synchronized (delivery) {
            registry.whileRegistered(core.connectionId(),
                    () -> states.coreJoined(core.instanceId(), core.coreIdentity(), core.connectionId()))
                .ifPresent(retired -> retired.forEach(this::broadcast));
        }
    }

    void coreClosed(String coreConnectionId) {
        states.coreClosed(coreConnectionId);
    }

    void memberWelcomed(NetworkSession member) {
        synchronized (delivery) {
            states.current().forEach(state -> deliver(List.of(member), state));
        }
    }

    void retireDue() {
        synchronized (delivery) {
            states.retireDue().forEach(this::broadcast);
        }
    }

    private void broadcast(CoreModeration state) {
        deliver(registry.members(), state);
    }

    private void deliver(List<NetworkSession> members, CoreModeration state) {
        Map<Boolean, List<NetworkSession>> readsPages = members.stream()
            .filter(member -> member.subscribedTo(Topic.TOPIC_NETWORK_MODERATION))
            .collect(Collectors.partitioningBy(member -> member.subscribedTo(Topic.TOPIC_NETWORK_MODERATION_PAGES)));
        readsPages.forEach((paged, readers) -> {
            if (!readers.isEmpty()) {
                send(readers, paged ? state.pages() : state.asSeparateSources());
            }
        });
    }

    private void send(List<NetworkSession> members, List<ModerationStateEvent> events) {
        for (ModerationStateEvent event : events) {
            byte[] payload = outbound.prepare(RealtimeEnvelope.newBuilder().setModerationState(event).build());
            members.forEach(member -> outbound.sendLatest(member, slotOf(event), payload));
        }
    }

    private static String slotOf(ModerationStateEvent event) {
        String source = SLOT + event.getSourceInstanceId();
        return event.getPage() == 0 ? source : source + ":" + event.getPage();
    }
}
