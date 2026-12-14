package com.forge_node.wrapper;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Collection;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * HTTPS (SSE + POST /publish or POST /sync) transport targeting FN-API-BRIDGE.
 */
public class FnApiBridgeTransport extends AbstractNodeTransport {

    private final String bridgeUrl;
    private final HttpClient httpClient;
    private volatile boolean syncMode = false;
    private volatile InputStream activeSseStream;

    public FnApiBridgeTransport(NODE node, String bridgeUrl, String user, String password) {
        this(node, bridgeUrl, user, password, user, "", "", false);
    }

    public FnApiBridgeTransport(
            NODE node,
            String bridgeUrl,
            String user,
            String password,
            String certOrKeystorePath,
            String keystorePassword,
            boolean verifyTls) {
        this(node, bridgeUrl, user, password, user, certOrKeystorePath, keystorePassword, verifyTls);
    }

    public FnApiBridgeTransport(
            NODE node,
            String bridgeUrl,
            String user,
            String password,
            String topic,
            String certOrKeystorePath,
            String keystorePassword,
            boolean verifyTls) {
        super(node, topic, user, password);
        String cleanUrl = bridgeUrl == null ? "https://127.0.0.1:10444" : bridgeUrl.trim();
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            cleanUrl = "https://" + cleanUrl;
        }
        while (cleanUrl.endsWith("/")) {
            cleanUrl = cleanUrl.substring(0, cleanUrl.length() - 1);
        }
        this.bridgeUrl = cleanUrl;
        this.httpClient = buildHttpClient(certOrKeystorePath, keystorePassword, verifyTls);
    }

    public void setSyncMode(boolean syncMode) {
        this.syncMode = syncMode;
    }

    public boolean isSyncMode() {
        return this.syncMode;
    }

    private static HttpClient buildHttpClient(String certOrKeystorePath, String keystorePassword, boolean verifyTls) {
        try {
            HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10));
            SSLContext sslContext = SSLContext.getInstance("TLS");
            if (!verifyTls) {
                TrustManager[] trustAll = new TrustManager[]{new X509ExtendedTrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] c, String a, Socket s) {}
                    @Override public void checkServerTrusted(X509Certificate[] c, String a, Socket s) {}
                    @Override public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine e) {}
                    @Override public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine e) {}
                    @Override public void checkClientTrusted(X509Certificate[] c, String a) {}
                    @Override public void checkServerTrusted(X509Certificate[] c, String a) {}
                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }};
                sslContext.init(null, trustAll, new SecureRandom());
                builder.sslContext(sslContext);
            } else if (certOrKeystorePath != null && !certOrKeystorePath.isBlank()) {
                TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                KeyStore ks;
                if (certOrKeystorePath.toLowerCase().endsWith(".jks") || certOrKeystorePath.toLowerCase().endsWith(".p12")) {
                    ks = KeyStore.getInstance(certOrKeystorePath.toLowerCase().endsWith(".p12") ? "PKCS12" : "JKS");
                    try (FileInputStream fis = new FileInputStream(certOrKeystorePath)) {
                        ks.load(fis, (keystorePassword == null ? "" : keystorePassword).toCharArray());
                    }
                } else {
                    ks = KeyStore.getInstance(KeyStore.getDefaultType());
                    ks.load(null, null);
                    CertificateFactory cf = CertificateFactory.getInstance("X.509");
                    try (FileInputStream fis = new FileInputStream(certOrKeystorePath)) {
                        Collection<? extends Certificate> certs = cf.generateCertificates(fis);
                        int idx = 0;
                        for (Certificate cert : certs) {
                            ks.setCertificateEntry("fn-api-bridge-" + (idx++), cert);
                        }
                    }
                }
                tmf.init(ks);
                sslContext.init(null, tmf.getTrustManagers(), new SecureRandom());
                builder.sslContext(sslContext);
            }
            return builder.build();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize HTTPS client for FN-API-BRIDGE", e);
        }
    }

    private URI endpoint(String action) {
        String encodedTopic = URLEncoder.encode(this.topic, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create(this.bridgeUrl + "/api/node/" + action + "/" + encodedTopic);
    }

    private HttpRequest.Builder baseRequest(String action) {
        return HttpRequest.newBuilder(endpoint(action))
                .header("X-Node-User", this.user.isEmpty() ? this.topic : this.user)
                .header("X-Node-Pass", this.password);
    }

    @Override
    public void startListening() {
        if (this.syncMode) {
            return;
        }
        Thread sseThread = new Thread(() -> {
            while (getControl()) {
                try {
                    consumeSseStream();
                } catch (Exception e) {
                    if (getControl()) {
                        System.err.println("[BRIDGE] SSE reconnect in 2s (" + e.getMessage() + ")");
                    }
                }
                if (getControl()) {
                    sleepSafely(2000L);
                }
            }
        }, "fn-bridge-sse");
        sseThread.setDaemon(true);
        sseThread.start();
    }

    private void consumeSseStream() throws Exception {
        HttpRequest req = baseRequest("stream")
                .header("Accept", "text/event-stream")
                .GET()
                .build();
        HttpResponse<InputStream> resp = this.httpClient.send(req, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream is = resp.body();
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            this.activeSseStream = is;
            if (resp.statusCode() != 200) {
                String err = reader.readLine();
                throw new IllegalStateException("SSE HTTP " + resp.statusCode() + (err != null ? ": " + err : ""));
            }

            String eventName = "";
            StringBuilder dataBuf = new StringBuilder();
            String line;
            while (getControl() && (line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    if (dataBuf.length() > 0) {
                        String payload = dataBuf.toString().trim();
                        if ("instruction".equals(eventName)
                                || (eventName.isEmpty() && !payload.isEmpty() && !payload.startsWith("CONNECTED "))) {
                            handleIncoming(payload);
                        }
                    }
                    eventName = "";
                    dataBuf.setLength(0);
                } else if (line.startsWith(":")) {
                    continue;
                } else if (line.startsWith("event:")) {
                    eventName = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (dataBuf.length() > 0) {
                        dataBuf.append('\n');
                    }
                    dataBuf.append(line.substring(5).stripLeading());
                }
            }
        } finally {
            this.activeSseStream = null;
        }
    }

    @Override
    public void startPublishing() {
        Thread publisher = new Thread(() -> {
            while (getControl()) {
                String text = nextOutboundMessage();
                if (this.syncMode) {
                    syncOnce(text);
                } else if (!text.isEmpty()) {
                    publishPayload(text);
                }
                sleepSafely(getPublishIntervalMillis());
            }
        }, "fn-bridge-publisher");
        publisher.setDaemon(true);
        publisher.start();
    }

    @Override
    public boolean publishPayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return false;
        }
        try {
            HttpRequest req = baseRequest("publish")
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "text/plain; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.trim(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = this.httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 400) {
                System.err.println("[BRIDGE] Publish HTTP " + resp.statusCode() + ": " + resp.body());
                return false;
            }
            return true;
        } catch (Exception e) {
            System.err.println("[BRIDGE] Publish error: " + e.getMessage());
            return false;
        }
    }

    public boolean syncOnce(String payload) {
        try {
            String clean = payload == null ? "" : payload.trim();
            HttpRequest req = baseRequest("sync")
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "text/plain; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(clean, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = this.httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 400) {
                System.err.println("[BRIDGE] Sync HTTP " + resp.statusCode() + ": " + resp.body());
                return false;
            }
            String body = resp.body() == null ? "" : resp.body().trim();
            if (!body.isEmpty()) {
                handleIncoming(body);
            }
            return true;
        } catch (Exception e) {
            System.err.println("[BRIDGE] Sync error: " + e.getMessage());
            return false;
        }
    }

    @Override
    public void stop() {
        setControl(false);
        InputStream stream = this.activeSseStream;
        this.activeSseStream = null;
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {
            }
        }
    }
}
