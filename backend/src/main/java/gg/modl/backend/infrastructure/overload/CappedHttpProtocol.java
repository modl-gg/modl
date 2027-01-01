package gg.modl.backend.infrastructure.overload;

import gg.modl.address.AddressScope;
import gg.modl.backend.infrastructure.web.ClientNetworks;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.channels.SocketChannel;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.apache.coyote.Adapter;
import org.apache.coyote.http11.Http11NioProtocol;
import org.apache.tomcat.util.net.NioEndpoint;
import org.jspecify.annotations.Nullable;

public final class CappedHttpProtocol extends Http11NioProtocol {
    private static final int LOOPS = 2;

    private final CappedEndpoint endpoint;

    public CappedHttpProtocol() {
        this(new CappedEndpoint());
    }

    private CappedHttpProtocol(CappedEndpoint endpoint) {
        super(endpoint);
        this.endpoint = endpoint;
        ChunkedBodies.withoutExtras(this);
    }

    @Override
    public void setAdapter(Adapter adapter) {
        super.setAdapter(new UnreadBodies(new LastAnswer(adapter)));
    }

    boolean isServing() {
        return endpoint.isServing();
    }

    void letIn(PluginNetworks pluginNetworks) {
        endpoint.pluginNetworks = pluginNetworks;
    }

    private static final class CappedEndpoint extends NioEndpoint {
        private final PublicConnections strangers = PublicConnections.ofStrangers();
        private final PublicConnections plugins = PublicConnections.ofPlugins();
        private volatile PluginNetworks pluginNetworks = new PluginNetworks();
        private volatile @Nullable List<Thread> loops;

        @Override
        public void startInternal() throws Exception {
            Set<String> names = Set.of(getName() + "-Acceptor", getName() + "-Poller");
            List<Thread> earlier = runningThreads(names);
            super.startInternal();
            loops = runningThreads(names).stream().filter(thread -> !earlier.contains(thread)).toList();
        }

        @Override
        public void stopInternal() {
            loops = null;
            super.stopInternal();
        }

        private boolean isServing() {
            List<Thread> started = loops;
            return started == null || (started.size() == LOOPS && started.stream().allMatch(Thread::isAlive));
        }

        private static List<Thread> runningThreads(Set<String> names) {
            Thread[] running = new Thread[Thread.activeCount() * 2];
            int count = Thread.enumerate(running);
            return Arrays.stream(running, 0, count).filter(thread -> names.contains(thread.getName())).toList();
        }

        @Override
        protected boolean setSocketOptions(SocketChannel connection) {
            if (!admits(connection)) {
                destroySocket(connection);
                return false;
            }
            return super.setSocketOptions(connection);
        }

        private boolean admits(SocketChannel connection) {
            try {
                SocketAddress peer = connection.getRemoteAddress();
                if (!(peer instanceof InetSocketAddress address) || address.getAddress() == null) {
                    return true;
                }
                String literal = address.getAddress().getHostAddress();
                String network = ClientNetworks.siteOf(ClientNetworks.keyOf(literal));
                return (pluginNetworks.contains(literal) && plugins.admit(connection, network, getMaxConnections()))
                    || (AddressScope.isPublicLiteral(literal)
                        ? strangers.admit(connection, network, getMaxConnections())
                        : strangers.admitShared(connection, network, getMaxConnections()));
            } catch (IOException alreadyClosed) {
                return false;
            }
        }
    }
}
