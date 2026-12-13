package com.healthmonitor.check;

import com.healthmonitor.common.BadRequestException;
import com.healthmonitor.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import javax.net.ssl.SSLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Performs one HTTP check with the JDK HttpClient. Redirects are not followed (3xx counts as up
 * by default) so a redirect cannot be used to reach a private address.
 */
@Component
public class HttpChecker {

    static final int MAX_BODY_BYTES = 512 * 1024;

    private final HttpClient client;
    private final UrlSafetyValidator urlSafety;
    private final String userAgent;

    @Autowired
    public HttpChecker(UrlSafetyValidator urlSafety, AppProperties properties) {
        this(urlSafety, properties.monitor().userAgent());
    }

    public HttpChecker(UrlSafetyValidator urlSafety, String userAgent) {
        this.urlSafety = urlSafety;
        this.userAgent = userAgent;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public CheckOutcome check(CheckTarget target) {
        Instant checkedAt = Instant.now();
        URI uri;
        try {
            uri = urlSafety.validate(target.url());
        } catch (BadRequestException ex) {
            return CheckOutcome.failure(checkedAt, null, null, "Blocked: " + ex.getMessage(), null);
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(target.timeoutMs()))
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .method(target.method(), HttpRequest.BodyPublishers.noBody())
                .build();

        long start = System.nanoTime();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            String body = readBody(response, target);
            int latency = elapsedMs(start);
            Instant sslExpiry = sslExpiry(response);
            int code = response.statusCode();

            boolean statusOk = target.expectedStatus() != null
                    ? code == target.expectedStatus()
                    : code >= 200 && code < 400;
            if (!statusOk) {
                String expected = target.expectedStatus() != null ? " (expected " + target.expectedStatus() + ")" : "";
                return CheckOutcome.failure(checkedAt, code, latency, "Unexpected status " + code + expected, sslExpiry);
            }
            if (hasKeyword(target) && (body == null || !body.contains(target.keyword()))) {
                return CheckOutcome.failure(checkedAt, code, latency,
                        "Keyword \"" + target.keyword() + "\" not found in response", sslExpiry);
            }
            return new CheckOutcome(checkedAt, true, code, latency, null, sslExpiry);
        } catch (HttpTimeoutException ex) {
            return CheckOutcome.failure(checkedAt, null, elapsedMs(start),
                    "Timed out after " + target.timeoutMs() + " ms", null);
        } catch (SSLException ex) {
            return CheckOutcome.failure(checkedAt, null, elapsedMs(start), describeSsl(ex), null);
        } catch (ConnectException ex) {
            return CheckOutcome.failure(checkedAt, null, elapsedMs(start), "Connection failed"
                    + (ex.getMessage() != null ? ": " + ex.getMessage() : ""), null);
        } catch (IOException ex) {
            return CheckOutcome.failure(checkedAt, null, elapsedMs(start), "Network error: " + ex, null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return CheckOutcome.failure(checkedAt, null, null, "Check interrupted", null);
        }
    }

    private static boolean hasKeyword(CheckTarget target) {
        return target.keyword() != null && !target.keyword().isBlank();
    }

    private static String readBody(HttpResponse<InputStream> response, CheckTarget target) throws IOException {
        try (InputStream in = response.body()) {
            if (hasKeyword(target) && !"HEAD".equals(target.method())) {
                return new String(in.readNBytes(MAX_BODY_BYTES), StandardCharsets.UTF_8);
            }
            return null;
        }
    }

    private static Instant sslExpiry(HttpResponse<?> response) {
        return response.sslSession().map(session -> {
            try {
                Certificate[] chain = session.getPeerCertificates();
                if (chain.length > 0 && chain[0] instanceof X509Certificate cert) {
                    return cert.getNotAfter().toInstant();
                }
            } catch (javax.net.ssl.SSLPeerUnverifiedException ignored) {
                // no certificate information
            }
            return null;
        }).orElse(null);
    }

    static String describeSsl(SSLException ex) {
        String message = String.valueOf(ex.getMessage()).toLowerCase(Locale.ROOT);
        if (message.contains("validity check failed") || message.contains("certificate expired")) {
            return "SSL certificate has expired or is not yet valid";
        }
        if (message.contains("unable to find valid certification path")) {
            return "SSL certificate is not trusted (self-signed or unknown issuer)";
        }
        if (message.contains("no subject alternative")) {
            return "SSL certificate does not match the host name";
        }
        return "SSL handshake failed";
    }

    private static int elapsedMs(long startNanos) {
        return (int) Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
    }
}
