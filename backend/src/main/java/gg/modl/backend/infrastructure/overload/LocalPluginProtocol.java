package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.RequestAttribute;
import java.net.InetAddress;
import java.time.Duration;
import org.apache.coyote.Adapter;
import org.apache.coyote.Request;
import org.apache.coyote.Response;
import org.apache.coyote.http11.Http11NioProtocol;

public final class LocalPluginProtocol extends Http11NioProtocol {
    static final int MOST_THREADS = 64;
    private static final int FEWEST_THREADS = 4;
    private static final int MOST_CONNECTIONS = 512;
    private static final Duration REQUEST_WAIT = Duration.ofSeconds(5);
    private static final Duration BODY_WAIT = Duration.ofSeconds(20);
    private static final Duration KEPT_FOR = Duration.ofSeconds(30);

    public LocalPluginProtocol() {
        setAddress(InetAddress.getLoopbackAddress());
        setPort(0);
        setMinSpareThreads(FEWEST_THREADS);
        setMaxThreads(MOST_THREADS);
        setMaxConnections(MOST_CONNECTIONS);
        setConnectionTimeout((int) REQUEST_WAIT.toMillis());
        setDisableUploadTimeout(false);
        setConnectionUploadTimeout((int) BODY_WAIT.toMillis());
        setKeepAliveTimeout((int) KEPT_FOR.toMillis());
        ChunkedBodies.withoutExtras(this);
    }

    @Override
    public void setAdapter(Adapter adapter) {
        super.setAdapter(new UnreadBodies(new LastAnswer(new Marked(adapter))));
    }

    private static final class Marked extends WrappedAdapter {
        private Marked(Adapter server) {
            super(server);
        }

        @Override
        public void service(Request request, Response response) throws Exception {
            request.setAttribute(RequestAttribute.LOCAL_PLUGIN, true);
            super.service(request, response);
        }
    }
}
