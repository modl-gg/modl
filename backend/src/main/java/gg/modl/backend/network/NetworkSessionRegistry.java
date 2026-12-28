package gg.modl.backend.network;

import gg.modl.backend.instance.ServerLimits;
import gg.modl.proto.modl.v1.Topic;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class NetworkSessionRegistry implements LiveNetworkView {
    private final ConcurrentMap<String, NetworkSession> sessions = new ConcurrentHashMap<>();

    synchronized Registration register(NetworkSession session) {
        if (session.isEnded()) {
            return Registration.refused(Outcome.CLOSED);
        }
        List<NetworkSession> replaced = session.isMember() ? liveMembersNamed(session.name()) : List.of();
        if (session.isMember() && liveMemberCount() - replaced.size() >= ServerLimits.MAX_MEMBERS) {
            return Registration.refused(Outcome.FULL);
        }
        sessions.put(session.connectionId(), session);
        return new Registration(Outcome.ADMITTED, replaced);
    }

    synchronized Optional<NetworkSession> remove(String connectionId) {
        return Optional.ofNullable(sessions.remove(connectionId));
    }

    synchronized <T> Optional<T> whileRegistered(String connectionId, Supplier<T> action) {
        return sessions.containsKey(connectionId) ? Optional.of(action.get()) : Optional.empty();
    }

    Optional<NetworkSession> get(String connectionId) {
        return Optional.ofNullable(sessions.get(connectionId));
    }

    List<NetworkSession> members() {
        return sessions.values().stream().filter(NetworkSession::isOpen).filter(NetworkSession::isMember).toList();
    }

    List<NetworkSession> cores() {
        return sessions.values().stream().filter(NetworkSession::isOpen).filter(NetworkSession::isCore).toList();
    }

    Optional<NetworkSession> memberNamed(String serverName) {
        return members().stream().filter(member -> member.isNamed(serverName)).findFirst();
    }

    Optional<NetworkSession> memberNamed(String serverName, Topic topic) {
        return memberNamed(serverName).filter(member -> member.subscribedTo(topic));
    }

    List<NetworkSession> usingKey(String keyId) {
        return sessions.values().stream().filter(session -> keyId.equals(session.keyId())).toList();
    }

    List<NetworkSession> usingInstanceKey() {
        return sessions.values().stream().filter(NetworkSession::usesInstanceKey).toList();
    }

    @Override
    public List<LiveNetworkSession> sessions() {
        return sessions.values().stream().filter(NetworkSession::isOpen).map(NetworkSession::toLiveView).toList();
    }

    @Override
    public Set<String> connectedKeyIds() {
        return sessions.values().stream()
            .filter(NetworkSession::isOpen)
            .map(NetworkSession::keyId)
            .filter(keyId -> keyId != null)
            .collect(Collectors.toUnmodifiableSet());
    }

    private List<NetworkSession> liveMembersNamed(String serverName) {
        return sessions.values().stream()
            .filter(NetworkSession::isMember)
            .filter(member -> !member.isEnded())
            .filter(member -> member.isNamed(serverName))
            .toList();
    }

    private long liveMemberCount() {
        return sessions.values().stream().filter(NetworkSession::isMember).filter(member -> !member.isEnded()).count();
    }

    enum Outcome { ADMITTED, FULL, CLOSED }

    record Registration(Outcome outcome, List<NetworkSession> replaced) {
        private static Registration refused(Outcome outcome) {
            return new Registration(outcome, List.of());
        }
    }
}
