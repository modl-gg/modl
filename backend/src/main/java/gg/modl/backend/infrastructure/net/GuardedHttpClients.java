package gg.modl.backend.infrastructure.net;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.jspecify.annotations.Nullable;

public final class GuardedHttpClients {
    private GuardedHttpClients() {
    }

    public static CloseableHttpClient create(DnsResolver resolver, Limits limits) {
        HttpClientBuilder client = HttpClients.custom()
            .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(resolver)
                .setMaxConnTotal(limits.maxConnections())
                .setMaxConnPerRoute(limits.maxConnectionsPerRoute())
                .setDefaultConnectionConfig(connections(limits))
                .build())
            .setDefaultRequestConfig(RequestConfig.custom()
                .setConnectionRequestTimeout(limits.poolWait())
                .setResponseTimeout(limits.response())
                .setRedirectsEnabled(false)
                .setProtocolUpgradeEnabled(false)
                .build())
            .disableRedirectHandling()
            .disableAutomaticRetries()
            .disableCookieManagement()
            .disableAuthCaching();
        if (!limits.contentCompression()) {
            client.disableContentCompression();
        }
        return client.build();
    }

    private static ConnectionConfig connections(Limits limits) {
        ConnectionConfig.Builder connections = ConnectionConfig.custom()
            .setConnectTimeout(limits.connect())
            .setSocketTimeout(limits.response());
        if (limits.connectionLifetime() != null) {
            connections.setTimeToLive(limits.connectionLifetime());
        }
        return connections.build();
    }

    public record Limits(
        Timeout connect,
        Timeout response,
        Timeout poolWait,
        @Nullable TimeValue connectionLifetime,
        int maxConnections,
        int maxConnectionsPerRoute,
        boolean contentCompression
    ) {
    }
}
