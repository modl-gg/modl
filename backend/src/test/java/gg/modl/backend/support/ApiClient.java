package gg.modl.backend.support;

import com.google.gson.Gson;
import com.google.protobuf.MessageLite;
import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.update.version.CompatibilityHeaders;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

public final class ApiClient {
    private static final String PLUGIN_VERSION = ReleaseBuild.current().versionText();
    static final int RATE_LIMIT_RETRIES = 5;
    private static final Duration RATE_LIMIT_BUDGET = Duration.ofSeconds(15);
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int OCTET = 256;
    private static final int HTTP_PORT = 80;
    private static final int UNREAD_ANSWER_TIMEOUT_MILLIS = 10_000;
    private static final AtomicInteger REQUESTS = new AtomicInteger();

    private final HttpClient httpClient;
    private final String baseUrl;
    private final String apiKey;
    private final String sessionToken;
    private final String sessionKey;
    private final RateLimitWait rateLimitWait;
    private final Gson gson = new Gson();

    public ApiClient() {
        this(InProcessServer.get());
    }

    private ApiClient(InProcessServer server) {
        this(server.baseUrl(), server.apiKey(), server.sessionToken(), server.sessionKey(), server::skipRateLimits);
    }

    ApiClient(String baseUrl, String apiKey, String sessionToken, String sessionKey, RateLimitWait rateLimitWait) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.sessionToken = sessionToken;
        this.sessionKey = sessionKey;
        this.rateLimitWait = rateLimitWait;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    }

    public HttpResponse<String> minecraftGet(String path) throws IOException, InterruptedException {
        return send(minecraftBuilder(path)
            .GET()
            .build());
    }

    public HttpResponse<String> minecraftPost(String path, Object body) throws IOException, InterruptedException {
        return send(minecraftBuilder(path)
            .header("Content-Type", "application/json")
            .POST(jsonBody(body))
            .build());
    }

    public HttpResponse<byte[]> minecraftPostProto(String path, MessageLite body) throws IOException, InterruptedException {
        return send(minecraftBuilder(path)
            .header("Content-Type", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
            .setHeader("Accept", ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    public HttpResponse<String> minecraftPatch(String path, Object body) throws IOException, InterruptedException {
        return send(minecraftBuilder(path)
            .header("Content-Type", "application/json")
            .method("PATCH", jsonBody(body))
            .build());
    }

    public HttpResponse<String> panelGet(String path) throws IOException, InterruptedException {
        return send(panelBuilder(path).GET().build());
    }

    public HttpResponse<String> panelPost(String path, Object body) throws IOException, InterruptedException {
        return send(panelBuilder(path)
            .header("Content-Type", "application/json")
            .POST(jsonBody(body))
            .build());
    }

    public HttpResponse<String> panelPut(String path, Object body) throws IOException, InterruptedException {
        return send(panelBuilder(path)
            .header("Content-Type", "application/json")
            .PUT(jsonBody(body))
            .build());
    }

    public HttpResponse<String> panelPatch(String path, Object body) throws IOException, InterruptedException {
        return send(panelBuilder(path)
            .header("Content-Type", "application/json")
            .method("PATCH", jsonBody(body))
            .build());
    }

    public HttpResponse<String> panelDelete(String path) throws IOException, InterruptedException {
        return send(panelBuilder(path).DELETE().build());
    }

    public HttpResponse<String> publicGet(String path) throws IOException, InterruptedException {
        return send(newBuilder(path)
            .GET()
            .build());
    }

    public HttpResponse<String> publicPost(String path, Object body) throws IOException, InterruptedException {
        return send(newBuilder(path)
            .header("Content-Type", "application/json")
            .POST(jsonBody(body))
            .build());
    }

    public HttpResponse<String> recordGet(String path, String recordToken) throws IOException, InterruptedException {
        return send(newBuilder(path)
            .header(RequestHeader.RECORD_TOKEN, recordToken)
            .GET()
            .build());
    }

    public HttpResponse<String> recordPost(String path, String recordToken, Object body) throws IOException, InterruptedException {
        return send(newBuilder(path)
            .header(RequestHeader.RECORD_TOKEN, recordToken)
            .header("Content-Type", "application/json")
            .POST(jsonBody(body))
            .build());
    }

    public HttpResponse<String> rawGet(String path) throws IOException, InterruptedException {
        return send(newBuilder(path).GET().build());
    }

    public ApiClient withSession(String token, String key) {
        return new ApiClient(baseUrl, apiKey, token, key, rateLimitWait);
    }

    public HttpResponse<String> minecraftPutFile(String path, HttpRequest.BodyPublisher body)
        throws IOException, InterruptedException {
        return send(minecraftBuilder(path)
            .header("Content-Type", "application/octet-stream")
            .PUT(body)
            .build());
    }

    public int minecraftDeclareFile(String path, long declaredLength) throws IOException {
        URI uri = URI.create(baseUrl + path);
        int port = uri.getPort() > 0 ? uri.getPort() : HTTP_PORT;
        try (Socket socket = new Socket(uri.getHost(), port)) {
            socket.setSoTimeout(UNREAD_ANSWER_TIMEOUT_MILLIS);
            String headers = String.join("\r\n",
                "PUT " + uri.getRawPath() + " HTTP/1.1",
                "Host: " + uri.getAuthority(),
                "X-API-Key: " + apiKey,
                CompatibilityHeaders.PLUGIN_VERSION + ": " + PLUGIN_VERSION,
                "Accept: application/json",
                "Content-Type: application/octet-stream",
                "Content-Length: " + declaredLength,
                "Connection: close",
                "", "");
            socket.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            BufferedReader answer = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String statusLine = answer.readLine();
            if (statusLine == null) {
                throw new IOException("The server closed the connection without an answer");
            }
            return Integer.parseInt(statusLine.split(" ")[1]);
        }
    }

    public HttpURLConnection minecraftPostFromJava8(String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(baseUrl + path).toURL().openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty(RequestHeader.API_KEY, apiKey);
        connection.setRequestProperty(CompatibilityHeaders.PLUGIN_VERSION, PLUGIN_VERSION);
        connection.setDoOutput(true);
        return connection;
    }

    private HttpRequest.Builder minecraftBuilder(String path) {
        return newBuilder(path)
            .header("X-API-Key", apiKey)
            .header(CompatibilityHeaders.PLUGIN_VERSION, PLUGIN_VERSION);
    }

    private HttpRequest.Builder panelBuilder(String path) {
        return newBuilder(path)
            .header("Origin", baseUrl)
            .header("Referer", baseUrl + "/panel")
            .header("Cookie", "MODL_SESSION=" + sessionToken)
            .header("X-Modl-Session-Key", sessionKey);
    }

    private HttpRequest.Builder newBuilder(String path) {
        return HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + path))
            .timeout(Duration.ofSeconds(30))
            .header("Accept", "application/json")
            .header("X-Forwarded-For", distinctClientAddress())
            .header("User-Agent", "modl-backend-test-suite");
    }

    private static String distinctClientAddress() {
        int request = REQUESTS.incrementAndGet();
        return "203.0." + (request / OCTET % OCTET) + "." + (request % OCTET);
    }

    private HttpRequest.BodyPublisher jsonBody(Object body) {
        if (body == null) {
            return HttpRequest.BodyPublishers.noBody();
        }
        String json = (body instanceof String s) ? s : gson.toJson(body);
        return HttpRequest.BodyPublishers.ofString(json);
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        return send(request, HttpResponse.BodyHandlers.ofString());
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> body)
        throws IOException, InterruptedException {
        Duration waited = Duration.ZERO;
        HttpResponse<T> response = httpClient.send(request, body);
        for (int retry = 0; retry < RATE_LIMIT_RETRIES && response.statusCode() == TOO_MANY_REQUESTS; retry++) {
            Duration wait = retryAfter(response);
            waited = waited.plus(wait);
            if (waited.compareTo(RATE_LIMIT_BUDGET) > 0) {
                return response;
            }
            rateLimitWait.pass(wait);
            response = httpClient.send(request, body);
        }
        return response;
    }

    private static Duration retryAfter(HttpResponse<?> refusal) {
        return Duration.ofSeconds(refusal.headers().firstValueAsLong("Retry-After")
            .orElseThrow(() -> new IllegalStateException(refusal.uri() + " answered 429 without Retry-After")));
    }
}
