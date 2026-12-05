package org.tvrenamer.controller.net;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * One-request-at-a-time JDK HttpClient transport. Provider clients should use
 * {@code controller.net.SharedHttp.transport()}, which adds the shared rate
 * limit and retries on top of this.
 */
public class JdkHttpTransport implements HttpTransport {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(TIMEOUT)
        .build();

    @Override
    public TransportResponse post(String url, String jsonBody, Map<String, String> headers)
        throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
            .timeout(TIMEOUT)
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        headers.forEach(b::header);
        return send(b.build());
    }

    @Override
    public TransportResponse get(String url, Map<String, String> headers) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
            .timeout(TIMEOUT)
            .GET();
        headers.forEach(b::header);
        return send(b.build());
    }

    private TransportResponse send(HttpRequest req) throws IOException {
        try {
            HttpResponse<String> resp =
                client.send(req, HttpResponse.BodyHandlers.ofString());
            Map<String, String> headers = new HashMap<>();
            resp.headers().map().forEach((name, values) -> {
                if (!values.isEmpty()) {
                    headers.put(name.toLowerCase(Locale.ROOT), values.get(0));
                }
            });
            return new TransportResponse(resp.statusCode(), resp.body(), headers);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }
}
