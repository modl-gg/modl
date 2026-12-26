package gg.modl.backend.ai.http;

import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.model.AiFailureKind;
import gg.modl.backend.infrastructure.net.BoundedBody;
import gg.modl.backend.infrastructure.net.CheckedAddressResolver;
import gg.modl.backend.infrastructure.net.CheckedAddressResolver.HostLookup;
import gg.modl.backend.infrastructure.net.GuardedHttpClients;
import gg.modl.backend.infrastructure.net.GuardedHttpClients.Limits;
import gg.modl.backend.infrastructure.net.RequestDeadline;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.SSLException;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.mime.HttpMultipartMode;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.EndpointDetails;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class AiHttpTransport implements DisposableBean {
    public static final int ERROR_BODY_LIMIT = 64 * 1024;
    static final int MAX_CONNECTIONS = 64;

    private static final Timeout CONNECT_TIMEOUT = Timeout.ofSeconds(5);
    private static final Timeout POOL_WAIT = Timeout.ofSeconds(5);
    private static final TimeValue CONNECTION_LIFETIME = TimeValue.ofMinutes(5);
    private static final Limits LIMITS = new Limits(CONNECT_TIMEOUT, Timeout.DISABLED, POOL_WAIT, CONNECTION_LIFETIME,
        MAX_CONNECTIONS, MAX_CONNECTIONS, true);

    private final CloseableHttpClient httpsClient;
    private final CloseableHttpClient plainHttpClient;
    private final AiConnectScopes scopes;

    @Autowired
    public AiHttpTransport(AiAddressPolicy addressPolicy, AiConnectScopes scopes) {
        this(addressPolicy, HostLookup.SYSTEM, scopes);
    }

    AiHttpTransport(AiAddressPolicy addressPolicy, HostLookup lookup) {
        this(addressPolicy, lookup, new AiConnectScopes());
    }

    AiHttpTransport(AiAddressPolicy addressPolicy, HostLookup lookup, AiConnectScopes scopes) {
        this.httpsClient = client(addressPolicy, lookup, false);
        this.plainHttpClient = client(addressPolicy, lookup, true);
        this.scopes = scopes;
    }

    public AiHttpResponse exchange(AiHttpRequest request, AiDeadline deadline) throws AiTransportException {
        if (deadline.expired()) {
            throw new AiTransportException(AiFailureKind.TIMEOUT);
        }
        HttpUriRequestBase message = new HttpUriRequestBase(request.method(), request.uri());
        request.headers().forEach(message::setHeader);
        message.setConfig(within(deadline));
        try (RequestDeadline limit = RequestDeadline.start(message, deadline.remaining())) {
            return exchange(request, message, limit);
        }
    }

    private AiHttpResponse exchange(AiHttpRequest request, HttpUriRequestBase message, RequestDeadline limit)
        throws AiTransportException {
        HttpClientContext context = HttpClientContext.create();
        try {
            if (request.body() != null) {
                message.setEntity(entity(request.body()));
            }
            CloseableHttpClient client = "http".equalsIgnoreCase(request.uri().getScheme()) ? plainHttpClient : httpsClient;
            AiHttpResponse exchanged = client.execute(message, context, response -> read(message, request, response, scopeOf(context)));
            if (limit.passed()) {
                throw new AiTransportException(AiFailureKind.TIMEOUT);
            }
            remember(request, exchanged.resolvedScope());
            return exchanged;
        } catch (RedirectReceived redirect) {
            AiResolvedScope scope = scopeOf(context);
            remember(request, scope);
            return new AiHttpResponse(redirect.status, Map.of(), "", scope);
        } catch (BoundedBody.TooLargeException tooLarge) {
            throw new AiTransportException(AiFailureKind.RESPONSE_TOO_LARGE);
        } catch (IOException failure) {
            throw new AiTransportException(limit.passed() ? AiFailureKind.TIMEOUT : classify(failure));
        }
    }

    @Override
    public void destroy() throws IOException {
        try (plainHttpClient) {
            httpsClient.close();
        }
    }

    private void remember(AiHttpRequest request, @Nullable AiResolvedScope scope) {
        if (scope != null) {
            scopes.record(request.uri(), scope);
        }
    }

    static RequestConfig within(AiDeadline deadline) {
        return RequestConfig.custom()
            .setConnectionRequestTimeout(POOL_WAIT)
            .setResponseTimeout(Timeout.ofMilliseconds(Math.max(1, deadline.remaining().toMillis())))
            .setRedirectsEnabled(false)
            .build();
    }

    private static HttpEntity entity(AiRequestBody body) {
        return switch (body) {
            case AiRequestBody.JsonBody json -> new StringEntity(json.json(), ContentType.APPLICATION_JSON);
            case AiRequestBody.BinaryBody binary -> new LazyBinaryEntity(binary.content(), ContentType.parse(binary.contentType()));
            case AiRequestBody.MultipartBody multipart -> multipart(multipart);
        };
    }

    private static HttpEntity multipart(AiRequestBody.MultipartBody body) {
        MultipartEntityBuilder builder = MultipartEntityBuilder.create().setMode(HttpMultipartMode.STRICT)
            .setContentType(ContentType.create("multipart/form-data"));
        for (AiRequestBody.Part part : body.parts()) {
            switch (part) {
                case AiRequestBody.TextPart text -> builder.addTextBody(text.name(), text.value(),
                    ContentType.TEXT_PLAIN.withCharset(StandardCharsets.UTF_8));
                case AiRequestBody.FilePart file -> builder.addPart(file.name(),
                    new LazyBinaryBody(file.content(), ContentType.parse(file.contentType()), file.fileName()));
            }
        }
        return builder.build();
    }

    @Nullable
    private static AiResolvedScope scopeOf(HttpClientContext context) {
        EndpointDetails endpoint = context.getEndpointDetails();
        if (endpoint != null && endpoint.getRemoteAddress() instanceof InetSocketAddress remote && remote.getAddress() != null) {
            return AiResolvedScope.of(remote.getAddress());
        }
        return null;
    }

    private static AiHttpResponse read(HttpUriRequestBase message, AiHttpRequest request, ClassicHttpResponse response,
                                       @Nullable AiResolvedScope scope) throws IOException {
        int status = response.getCode();
        Map<String, String> headers = new HashMap<>();
        for (Header header : response.getHeaders()) {
            headers.putIfAbsent(header.getName().toLowerCase(Locale.ROOT), header.getValue());
        }
        if (status >= 300 && status < 400) {
            message.abort();
            throw new RedirectReceived(status);
        }
        int limit = status >= 200 && status < 300 ? request.responseLimit() : ERROR_BODY_LIMIT;
        byte[] body = BoundedBody.read(message, response.getEntity(), limit);
        return new AiHttpResponse(status, headers, new String(body, StandardCharsets.UTF_8), scope);
    }

    static AiFailureKind classify(IOException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectionRequestTimeoutException) {
                return AiFailureKind.BUSY;
            }
            if (cause instanceof AiBlockedAddressException) {
                return AiFailureKind.BLOCKED_ADDRESS;
            }
            if (cause instanceof SSLException) {
                return AiFailureKind.TLS;
            }
            if (cause instanceof SocketTimeoutException || cause instanceof ConnectTimeoutException) {
                return AiFailureKind.TIMEOUT;
            }
        }
        return failure instanceof InterruptedIOException ? AiFailureKind.TIMEOUT : AiFailureKind.CONNECT;
    }

    private static CloseableHttpClient client(AiAddressPolicy addressPolicy, HostLookup lookup, boolean plainHttp) {
        return GuardedHttpClients.create(new CheckedAddressResolver(lookup, new AiAddressCheck(addressPolicy, plainHttp)), LIMITS);
    }

    private static final class RedirectReceived extends IOException {
        private final int status;

        RedirectReceived(int status) {
            super("redirect " + status, null);
            this.status = status;
        }
    }
}
