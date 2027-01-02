package gg.modl.backend.iplookup.http;

import gg.modl.backend.infrastructure.net.BoundedBody;
import gg.modl.backend.infrastructure.net.CheckedAddressResolver;
import gg.modl.backend.infrastructure.net.GuardedHttpClients;
import gg.modl.backend.infrastructure.net.PublicAddressResolver;
import gg.modl.backend.infrastructure.net.RequestDeadline;
import gg.modl.backend.iplookup.provider.IpLookupCall;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class IpLookupTransport implements DisposableBean {
    static final Set<String> ALLOWED_HOSTS = Set.of("proxycheck.io", "vpnapi.io", "v2.api.iphub.info", "api.ipapi.is",
        "api.vpndetection.io");
    private static final int RESPONSE_LIMIT = 32 * 1024;
    private static final String HTTPS = "https";
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(10);
    private static final Timeout STEP_TIMEOUT = Timeout.ofSeconds(5);
    private static final TimeValue CONNECTION_LIFETIME = TimeValue.ofMinutes(5);
    private static final int MAX_CONNECTIONS = 4;
    private static final GuardedHttpClients.Limits LIMITS = new GuardedHttpClients.Limits(STEP_TIMEOUT, STEP_TIMEOUT, STEP_TIMEOUT,
        CONNECTION_LIFETIME, MAX_CONNECTIONS, MAX_CONNECTIONS, true);

    private final CloseableHttpClient client;

    @Autowired
    public IpLookupTransport() {
        this(CheckedAddressResolver.HostLookup.SYSTEM);
    }

    IpLookupTransport(CheckedAddressResolver.HostLookup lookup) {
        this.client = GuardedHttpClients.create(new PublicAddressResolver(lookup), LIMITS);
    }

    public IpLookupResponse exchange(IpLookupCall call) throws IOException {
        requireAllowedTarget(call);
        HttpUriRequestBase request = call.jsonBody() == null ? new HttpGet(call.uri()) : new HttpPost(call.uri());
        request.setHeader("Accept", "application/json");
        call.headers().forEach(request::setHeader);
        if (call.jsonBody() != null) {
            request.setEntity(new StringEntity(call.jsonBody(), ContentType.APPLICATION_JSON));
        }
        try (RequestDeadline deadline = RequestDeadline.start(request, TOTAL_TIMEOUT)) {
            return exchange(call, request, deadline);
        }
    }

    private IpLookupResponse exchange(IpLookupCall call, HttpUriRequestBase request, RequestDeadline deadline) throws IOException {
        try {
            return client.execute(request, response -> read(request, response));
        } catch (IOException failure) {
            if (deadline.passed()) {
                throw new IOException(call.uri().getHost() + " did not answer within " + TOTAL_TIMEOUT.toSeconds() + " seconds", failure);
            }
            throw failure;
        }
    }

    @Override
    public void destroy() throws IOException {
        client.close();
    }

    static void requireAllowedTarget(IpLookupCall call) {
        boolean https = HTTPS.equalsIgnoreCase(call.uri().getScheme());
        boolean defaultPort = call.uri().getPort() == -1;
        if (!https || !defaultPort || call.uri().getRawUserInfo() != null || !ALLOWED_HOSTS.contains(call.uri().getHost())) {
            throw new IllegalArgumentException("IP lookups go only to the built-in providers over https");
        }
    }

    private static IpLookupResponse read(HttpUriRequestBase request, ClassicHttpResponse response) throws IOException {
        byte[] body = BoundedBody.read(request, response.getEntity(), RESPONSE_LIMIT);
        return new IpLookupResponse(response.getCode(), new String(body, StandardCharsets.UTF_8));
    }
}
