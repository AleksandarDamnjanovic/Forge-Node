package com.aleksandar_damnjanovic.forge_node_delegate;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class DelegateApiClient {

    public static final class ApiHttpException extends Exception {
        public final int statusCode;

        public ApiHttpException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public boolean isUnauthorized() {
            return statusCode == 401;
        }
    }

    public static final class StreamFetchResult {
        public final int statusCode;
        public final boolean pending;
        public final byte[] bytes;
        public final String contentType;
        public final long updatedAt;
        public final String mode;
        public final String extension;
        public final String etag;

        public StreamFetchResult(int statusCode, boolean pending, byte[] bytes, String contentType, long updatedAt, String mode, String extension) {
            this(statusCode, pending, bytes, contentType, updatedAt, mode, extension, "");
        }

        public StreamFetchResult(int statusCode, boolean pending, byte[] bytes, String contentType, long updatedAt, String mode, String extension, String etag) {
            this.statusCode = statusCode;
            this.pending = pending;
            this.bytes = bytes;
            this.contentType = contentType;
            this.updatedAt = updatedAt;
            this.mode = mode;
            this.extension = extension;
            this.etag = etag == null ? "" : etag;
        }
    }

    public interface StreamFeedListener {
        void onConnected();
        void onBinaryMessage(byte[] data);
        void onTextMessage(String text);
        void onClosed(int code, String reason);
        void onError(String message);
    }

    public static final class StreamFeedHandle {
        private volatile boolean stopped = false;
        private volatile Socket socket;
        private final Object writeLock = new Object();
        private volatile OutputStream out;

        public boolean isStopped() {
            return stopped;
        }

        void attach(Socket s, OutputStream os) {
            this.socket = s;
            this.out = os;
            if (stopped && s != null) {
                try { s.close(); } catch (Exception ignored) {}
            }
        }

        void sendControlFrame(int opcode, byte[] payload) {
            synchronized (writeLock) {
                OutputStream os = out;
                if (os == null || stopped) return;
                try {
                    byte[] body = payload == null ? new byte[0] : payload;
                    if (body.length > 125) return;
                    byte[] mask = new byte[4];
                    WS_RANDOM.nextBytes(mask);
                    byte[] frame = new byte[6 + body.length];
                    frame[0] = (byte) (0x80 | (opcode & 0x0F));
                    frame[1] = (byte) (0x80 | body.length);
                    System.arraycopy(mask, 0, frame, 2, 4);
                    for (int i = 0; i < body.length; i++) {
                        frame[6 + i] = (byte) (body[i] ^ mask[i & 3]);
                    }
                    os.write(frame);
                    os.flush();
                } catch (Exception ignored) {
                }
            }
        }

        public void close() {
            stopped = true;
            sendControlFrame(0x8, new byte[]{0x03, (byte) 0xE8});
            Socket s = socket;
            socket = null;
            out = null;
            if (s != null) {
                try { s.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static final SecureRandom WS_RANDOM = new SecureRandom();
    private static final int MAX_WS_MESSAGE_BYTES = 32 * 1024 * 1024;

    private static final SSLSocketFactory TRUST_ALL_SOCKET_FACTORY = createTrustAllSocketFactory();

    private static SSLSocketFactory createTrustAllSocketFactory() {
        try {
            TrustManager[] trustAll = new TrustManager[]{
                    new X509TrustManager() {
                        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                        public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                        public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                    }
            };
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, trustAll, new SecureRandom());
            return sc.getSocketFactory();
        } catch (Exception e) {
            return null;
        }
    }

    public interface StreamListener {
        void onConnected();
        void onTelemetry(JSONObject values);
        void onStatus(String message);
        void onDisconnected(String reason, boolean authError);
    }

    private volatile boolean streamRunning = false;
    private Thread streamThread;

    public static String normalizeBaseUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "http://" + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static String normalizeStreamerUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "https://" + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static String normalizeDashboardSlug(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        if (s.startsWith("http://") || s.startsWith("https://")) {
            try {
                String path = new URI(s).getPath();
                s = path == null ? "" : path.trim();
            } catch (Exception ignored) {
            }
        }
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        if (s.startsWith("api/u/")) {
            s = s.substring("api/u/".length());
        } else if (s.startsWith("u/")) {
            s = s.substring(2);
        }
        int slash = s.indexOf('/');
        if (slash >= 0) {
            s = s.substring(0, slash);
        }
        return s.trim().toLowerCase(Locale.ROOT);
    }

    public static String extractServerRootFromDashboardUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            return "";
        }
        try {
            URI u = new URI(s);
            if (u.getHost() == null || u.getHost().isEmpty()) {
                return "";
            }
            String portPart = u.getPort() > 0 ? (":" + u.getPort()) : "";
            return u.getScheme() + "://" + u.getHost() + portPart;
        } catch (Exception ignored) {
            return "";
        }
    }

    public static String extractHost(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return "";
        }
        try {
            String s = rawUrl.trim();
            if (!s.startsWith("http://") && !s.startsWith("https://")) {
                s = "http://" + s;
            }
            String host = new URI(s).getHost();
            return host == null ? "" : host.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    public static boolean isInternalOrLoopbackHost(String host) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(java.util.Locale.ROOT);
        return h.equals("localhost")
                || h.equals("127.0.0.1")
                || h.equals("::1")
                || h.equals("fn-streamer")
                || h.equals("forge-node");
    }

    public static String replaceHostInUrl(String rawUrl, String newHost) {
        if (rawUrl == null || rawUrl.trim().isEmpty() || newHost == null || newHost.trim().isEmpty()) {
            return rawUrl == null ? "" : rawUrl.trim();
        }
        try {
            String s = rawUrl.trim();
            URI u = new URI(s);
            if (u.getScheme() == null) {
                return s;
            }
            URI rebuilt = new URI(u.getScheme(), u.getUserInfo(), newHost.trim(), u.getPort(), u.getPath(), u.getQuery(), u.getFragment());
            String out = rebuilt.toString();
            while (out.endsWith("/")) {
                out = out.substring(0, out.length() - 1);
            }
            return out;
        } catch (Exception ignored) {
            return rawUrl.trim();
        }
    }

    public static String replaceHostIfMatching(String targetUrl, String oldHost, String newHost) {
        if (targetUrl == null || targetUrl.trim().isEmpty()
                || oldHost == null || oldHost.trim().isEmpty()
                || newHost == null || newHost.trim().isEmpty()
                || oldHost.equalsIgnoreCase(newHost)) {
            return targetUrl == null ? "" : targetUrl.trim();
        }
        String currentHost = extractHost(targetUrl);
        if (oldHost.equalsIgnoreCase(currentHost)) {
            return replaceHostInUrl(targetUrl, newHost);
        }
        return targetUrl.trim();
    }

    public static String resolveReachableStreamerUrl(String candidateStreamerUrl, String serverUrl) {
        String cleanCandidate = normalizeStreamerUrl(candidateStreamerUrl);
        if (cleanCandidate.isEmpty()) {
            return "";
        }
        String candHost = extractHost(cleanCandidate);
        String srvHost = extractHost(normalizeBaseUrl(serverUrl));
        if (isInternalOrLoopbackHost(candHost) && !srvHost.isEmpty() && !isInternalOrLoopbackHost(srvHost)) {
            return replaceHostInUrl(cleanCandidate, srvHost);
        }
        return cleanCandidate;
    }

    private HttpURLConnection openConnection(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        if (conn instanceof HttpsURLConnection https) {
            if (TRUST_ALL_SOCKET_FACTORY != null) {
                https.setSSLSocketFactory(TRUST_ALL_SOCKET_FACTORY);
            }
            https.setHostnameVerifier((hostname, session) -> true);
        }
        return conn;
    }

    public JSONObject login(String baseUrl, String username, String password) throws Exception {
        return login(baseUrl, username, password, null, null);
    }

    public JSONObject login(String baseUrl, String username, String password, String topicOrName, Integer nodeId) throws Exception {
        JSONObject body = new JSONObject();
        body.put("username", username);
        body.put("password", password);
        if (topicOrName != null && !topicOrName.trim().isEmpty()) {
            body.put("topic", topicOrName.trim());
        }
        if (nodeId != null && nodeId > 0) {
            body.put("nodeId", nodeId);
        }
        return postJson(normalizeBaseUrl(baseUrl) + "/api/delegate/login", null, body);
    }

    public static final class ImageFetchResult {
        public final boolean notModified;
        public final byte[] bytes;
        public final String contentHash;

        public ImageFetchResult(boolean notModified, byte[] bytes, String contentHash) {
            this.notModified = notModified;
            this.bytes = bytes;
            this.contentHash = contentHash == null ? "" : contentHash;
        }
    }

    public JSONObject getConfig(String baseUrl, String token) throws Exception {
        return getConfig(baseUrl, token, null, false);
    }

    public JSONObject getConfig(String baseUrl, String token, String knownHash, boolean ignoreCache) throws Exception {
        StringBuilder url = new StringBuilder(normalizeBaseUrl(baseUrl)).append("/api/delegate/config");
        appendCacheParams(url, knownHash, ignoreCache);
        return getJson(url.toString(), token);
    }

    public JSONObject writeValue(String baseUrl, String token, String ref, String value) throws Exception {
        JSONObject body = new JSONObject();
        body.put("ref", ref);
        body.put("value", value);
        return postJson(normalizeBaseUrl(baseUrl) + "/api/delegate/write", token, body);
    }

    public JSONObject requestRead(String baseUrl, String token) throws Exception {
        return postJson(normalizeBaseUrl(baseUrl) + "/api/delegate/read", token, new JSONObject());
    }

    public void logout(String baseUrl, String token) {
        try {
            postJson(normalizeBaseUrl(baseUrl) + "/api/delegate/logout", token, new JSONObject());
        } catch (Exception ignored) {
        }
    }

    public synchronized void startStream(String baseUrl, String token, StreamListener listener) {
        stopStream();
        streamRunning = true;
        final String cleanBase = normalizeBaseUrl(baseUrl);
        streamThread = new Thread(() -> {
            while (streamRunning) {
                HttpURLConnection conn = null;
                try {
                    String encodedToken = URLEncoder.encode(token, "UTF-8");
                    conn = openConnection(cleanBase + "/api/delegate/stream?token=" + encodedToken);
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(0);
                    conn.setRequestProperty("Accept", "text/event-stream");
                    conn.setRequestProperty("Authorization", "Bearer " + token);

                    int code = conn.getResponseCode();
                    if (code != 200) {
                        if (code == 401) {
                            streamRunning = false;
                            listener.onDisconnected("Session expired (401)", true);
                            break;
                        }
                        throw new Exception("HTTP " + code);
                    }

                    listener.onConnected();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        String currentEvent = "message";
                        while (streamRunning && (line = reader.readLine()) != null) {
                            if (line.startsWith("event:")) {
                                currentEvent = line.substring(6).trim();
                            } else if (line.startsWith("data:")) {
                                String data = line.substring(5).trim();
                                handleSseData(currentEvent, data, listener);
                                currentEvent = "message";
                            }
                        }
                    }
                } catch (Exception e) {
                    if (streamRunning) {
                        listener.onStatus("Reconnecting...");
                    }
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
                if (streamRunning) {
                    try {
                        Thread.sleep(2500);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
        }, "fn-delegate-sse");
        streamThread.setDaemon(true);
        streamThread.start();
    }

    public synchronized void stopStream() {
        streamRunning = false;
        if (streamThread != null) {
            streamThread.interrupt();
            streamThread = null;
        }
    }

    private void handleSseData(String eventName, String data, StreamListener listener) {
        try {
            JSONObject obj = new JSONObject(data);
            String type = obj.optString("type", eventName);
            if ("telemetry".equals(type) || obj.has("values")) {
                JSONObject values = obj.optJSONObject("values");
                if (values != null) {
                    listener.onTelemetry(values);
                }
            } else if ("connected".equals(type)) {
                listener.onConnected();
            } else if ("status".equals(type)) {
                boolean connected = obj.optBoolean("connected", false);
                if (connected) {
                    listener.onConnected();
                } else {
                    listener.onStatus("Broker rc=" + obj.optInt("rc", -1));
                }
            }
        } catch (Exception ignored) {
        }
    }

    public JSONObject getStreamChannelInfo(String streamerUrl, String topic, String varName, String delegateUser, String delegatePass) throws Exception {
        String base = normalizeStreamerUrl(streamerUrl);
        String cleanTopic = URLEncoder.encode(topic == null ? "" : topic.trim(), "UTF-8").replace("+", "%20");
        String cleanVar = URLEncoder.encode(varName == null ? "" : varName.trim().replaceFirst("^\\$", ""), "UTF-8").replace("+", "%20");
        HttpURLConnection conn = openConnection(base + "/stream/info/" + cleanTopic + "/" + cleanVar);
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("X-Delegate-User", delegateUser == null ? "" : delegateUser);
        conn.setRequestProperty("X-Delegate-Pass", delegatePass == null ? "" : delegatePass);
        return readResponse(conn);
    }

    public StreamFetchResult fetchStreamOnce(
            String streamerUrl,
            String topic,
            String varName,
            String delegateUser,
            String delegatePass,
            Long sinceUpdatedAt
    ) throws Exception {
        return fetchStreamOnce(streamerUrl, topic, varName, delegateUser, delegatePass, sinceUpdatedAt, null);
    }

    public StreamFetchResult fetchStreamOnce(
            String streamerUrl,
            String topic,
            String varName,
            String delegateUser,
            String delegatePass,
            Long sinceUpdatedAt,
            String knownEtag
    ) throws Exception {
        String base = normalizeStreamerUrl(streamerUrl);
        String cleanTopic = URLEncoder.encode(topic == null ? "" : topic.trim(), "UTF-8").replace("+", "%20");
        String cleanVar = URLEncoder.encode(varName == null ? "" : varName.trim().replaceFirst("^\\$", ""), "UTF-8").replace("+", "%20");
        String url = base + "/stream/" + cleanTopic + "/" + cleanVar;
        if (sinceUpdatedAt != null) {
            url += "?since=" + sinceUpdatedAt;
        }
        HttpURLConnection conn = openConnection(url);
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("X-Delegate-User", delegateUser == null ? "" : delegateUser);
        conn.setRequestProperty("X-Delegate-Pass", delegatePass == null ? "" : delegatePass);
        if (knownEtag != null && !knownEtag.trim().isEmpty()) {
            conn.setRequestProperty("If-None-Match", knownEtag.trim());
        }
        try {
            int code = conn.getResponseCode();
            if (code == 304) {
                String respEtag = conn.getHeaderField("ETag");
                return new StreamFetchResult(304, true, null, "application/json",
                        sinceUpdatedAt != null ? sinceUpdatedAt : 0L, "", "",
                        respEtag != null ? respEtag : knownEtag);
            }
            if (code == 202) {
                return new StreamFetchResult(code, true, null, "application/json", sinceUpdatedAt != null ? sinceUpdatedAt : 0L, "", "", "");
            }
            if (code >= 200 && code < 300) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                try (InputStream is = conn.getInputStream()) {
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        baos.write(buf, 0, n);
                    }
                }
                long updatedAt = 0L;
                String rawUpdated = conn.getHeaderField("X-Stream-Updated-At");
                if (rawUpdated != null && !rawUpdated.trim().isEmpty()) {
                    try { updatedAt = Long.parseLong(rawUpdated.trim()); } catch (NumberFormatException ignored) {}
                }
                String mode = conn.getHeaderField("X-Stream-Mode");
                String ext = conn.getHeaderField("X-Stream-Extension");
                String etag = conn.getHeaderField("ETag");
                return new StreamFetchResult(
                        code,
                        false,
                        baos.toByteArray(),
                        conn.getContentType(),
                        updatedAt,
                        mode == null ? "" : mode,
                        ext == null ? "" : ext,
                        etag == null ? "" : etag
                );
            }
            InputStream errStream = conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (errStream != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(errStream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                }
            }
            String err = "Stream request failed (HTTP " + code + ")";
            if (sb.length() > 0) {
                try {
                    err = new JSONObject(sb.toString()).optString("error", err);
                } catch (Exception ignored) {
                }
            }
            throw new ApiHttpException(code, err);
        } finally {
            conn.disconnect();
        }
    }

    public StreamFeedHandle connectStreamFeed(
            String streamerUrl,
            String topic,
            String varName,
            String delegateUser,
            String delegatePass,
            StreamFeedListener listener
    ) {
        return connectStreamFeed(streamerUrl, topic, varName, delegateUser, delegatePass, null, listener);
    }

    public StreamFeedHandle connectStreamFeed(
            String streamerUrl,
            String topic,
            String varName,
            String delegateUser,
            String delegatePass,
            Integer maxFps,
            StreamFeedListener listener
    ) {
        final StreamFeedHandle handle = new StreamFeedHandle();
        Thread t = new Thread(() -> runStreamFeedLoop(
                handle, streamerUrl, topic, varName, delegateUser, delegatePass, maxFps, listener
        ), "fn-stream-feed");
        t.setDaemon(true);
        t.start();
        return handle;
    }

    private void runStreamFeedLoop(
            StreamFeedHandle handle,
            String streamerUrl,
            String topic,
            String varName,
            String delegateUser,
            String delegatePass,
            Integer maxFps,
            StreamFeedListener listener
    ) {
        Socket socket = null;
        try {
            String base = normalizeStreamerUrl(streamerUrl);
            URI uri = new URI(base);
            boolean useTls = "https".equalsIgnoreCase(uri.getScheme()) || "wss".equalsIgnoreCase(uri.getScheme());
            String host = uri.getHost();
            if (host == null || host.trim().isEmpty()) {
                throw new Exception("Invalid streamer URL: " + streamerUrl);
            }
            int port = uri.getPort();
            if (port <= 0) {
                port = useTls ? 443 : 80;
            }
            String basePath = uri.getRawPath();
            if (basePath == null || "/".equals(basePath)) {
                basePath = "";
            } else if (basePath.endsWith("/")) {
                basePath = basePath.substring(0, basePath.length() - 1);
            }

            String cleanTopic = URLEncoder.encode(topic == null ? "" : topic.trim(), "UTF-8").replace("+", "%20");
            String cleanVar = URLEncoder.encode(varName == null ? "" : varName.trim().replaceFirst("^\\$", ""), "UTF-8").replace("+", "%20");
            String qUser = URLEncoder.encode(delegateUser == null ? "" : delegateUser, "UTF-8");
            String qPass = URLEncoder.encode(delegatePass == null ? "" : delegatePass, "UTF-8");
            String fullPath = basePath + "/ws/feed/" + cleanTopic + "/" + cleanVar + "?user=" + qUser + "&pass=" + qPass;
            if (maxFps != null && maxFps > 0) {
                fullPath += "&maxFps=" + maxFps;
            }

            Socket rawSocket = new Socket();
            rawSocket.connect(new InetSocketAddress(host, port), 8000);
            rawSocket.setSoTimeout(10000);
            if (useTls && TRUST_ALL_SOCKET_FACTORY != null) {
                SSLSocket sslSocket = (SSLSocket) TRUST_ALL_SOCKET_FACTORY.createSocket(rawSocket, host, port, true);
                sslSocket.startHandshake();
                socket = sslSocket;
            } else {
                socket = rawSocket;
            }

            BufferedInputStream in = new BufferedInputStream(socket.getInputStream(), 65536);
            OutputStream out = socket.getOutputStream();
            handle.attach(socket, out);
            if (handle.isStopped()) {
                return;
            }

            byte[] keyBytes = new byte[16];
            WS_RANDOM.nextBytes(keyBytes);
            String wsKey = Base64.getEncoder().encodeToString(keyBytes);
            String hostHeader = ((useTls && port == 443) || (!useTls && port == 80)) ? host : (host + ":" + port);

            StringBuilder req = new StringBuilder();
            req.append("GET ").append(fullPath).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(hostHeader).append("\r\n");
            req.append("Upgrade: websocket\r\n");
            req.append("Connection: Upgrade\r\n");
            req.append("Sec-WebSocket-Key: ").append(wsKey).append("\r\n");
            req.append("Sec-WebSocket-Version: 13\r\n\r\n");
            out.write(req.toString().getBytes(StandardCharsets.US_ASCII));
            out.flush();

            String httpHeader = readHttpHeaderBlock(in);
            String[] headerLines = httpHeader.split("\r\n");
            String statusLine = headerLines.length > 0 ? headerLines[0] : "";
            if (!statusLine.contains(" 101 ")) {
                throw new Exception("WebSocket upgrade failed: " + statusLine);
            }

            String expectedAccept = computeWsAccept(wsKey);
            String actualAccept = "";
            for (int i = 1; i < headerLines.length; i++) {
                int colon = headerLines[i].indexOf(':');
                if (colon > 0 && "sec-websocket-accept".equalsIgnoreCase(headerLines[i].substring(0, colon).trim())) {
                    actualAccept = headerLines[i].substring(colon + 1).trim();
                    break;
                }
            }
            if (!expectedAccept.equals(actualAccept)) {
                throw new Exception("Invalid Sec-WebSocket-Accept from streamer");
            }

            socket.setSoTimeout(0);
            listener.onConnected();

            ByteArrayOutputStream fragBuf = new ByteArrayOutputStream();
            int fragOpcode = -1;

            while (!handle.isStopped()) {
                int b0 = in.read();
                if (b0 < 0) {
                    if (!handle.isStopped()) {
                        listener.onClosed(1006, "Connection ended");
                    }
                    return;
                }
                int b1 = in.read();
                if (b1 < 0) {
                    if (!handle.isStopped()) {
                        listener.onClosed(1006, "Connection ended");
                    }
                    return;
                }

                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0F;
                boolean masked = (b1 & 0x80) != 0;
                long len = b1 & 0x7F;
                if (len == 126) {
                    byte[] ext = readExact(in, 2);
                    len = ((ext[0] & 0xFF) << 8) | (ext[1] & 0xFF);
                } else if (len == 127) {
                    byte[] ext = readExact(in, 8);
                    len = 0;
                    for (int i = 0; i < 8; i++) {
                        len = (len << 8) | (ext[i] & 0xFFL);
                    }
                }
                if (len < 0 || len > MAX_WS_MESSAGE_BYTES) {
                    throw new Exception("WebSocket frame too large: " + len + " bytes");
                }
                byte[] maskKey = masked ? readExact(in, 4) : null;
                byte[] payload = readExact(in, (int) len);
                if (masked && maskKey != null) {
                    for (int i = 0; i < payload.length; i++) {
                        payload[i] = (byte) (payload[i] ^ maskKey[i & 3]);
                    }
                }

                if (opcode == 0x8) { // CLOSE
                    int closeCode = 1000;
                    String reason = "";
                    if (payload.length >= 2) {
                        closeCode = ((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF);
                        if (payload.length > 2) {
                            reason = new String(payload, 2, payload.length - 2, StandardCharsets.UTF_8);
                        }
                    }
                    if (!handle.isStopped()) {
                        listener.onClosed(closeCode, reason);
                    }
                    return;
                }
                if (opcode == 0x9) { // PING
                    handle.sendControlFrame(0xA, payload);
                    continue;
                }
                if (opcode == 0xA) { // PONG
                    continue;
                }

                if (opcode == 0x1 || opcode == 0x2) {
                    fragBuf.reset();
                    fragOpcode = opcode;
                } else if (opcode != 0x0 || fragOpcode == -1) {
                    continue;
                }

                if (fragBuf.size() + payload.length > MAX_WS_MESSAGE_BYTES) {
                    throw new Exception("Fragmented WebSocket message exceeded 32 MB");
                }
                fragBuf.write(payload);

                if (fin) {
                    byte[] complete = fragBuf.toByteArray();
                    int completedOpcode = fragOpcode;
                    fragBuf.reset();
                    fragOpcode = -1;
                    if (completedOpcode == 0x2) {
                        listener.onBinaryMessage(complete);
                    } else if (completedOpcode == 0x1) {
                        listener.onTextMessage(new String(complete, StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (Exception e) {
            if (!handle.isStopped()) {
                listener.onError(e.getMessage() != null ? e.getMessage() : "WebSocket feed error");
            }
        } finally {
            handle.close();
            if (socket != null) {
                try { socket.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static String readHttpHeaderBlock(InputStream in) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int matched = 0;
        while (baos.size() < 16384) {
            int b = in.read();
            if (b < 0) {
                throw new EOFException("Unexpected EOF during WebSocket handshake");
            }
            baos.write(b);
            if ((matched == 0 && b == '\r')
                    || (matched == 1 && b == '\n')
                    || (matched == 2 && b == '\r')
                    || (matched == 3 && b == '\n')) {
                matched++;
                if (matched == 4) {
                    return new String(baos.toByteArray(), StandardCharsets.ISO_8859_1);
                }
            } else {
                matched = (b == '\r') ? 1 : 0;
            }
        }
        throw new Exception("WebSocket HTTP handshake headers too large");
    }

    private static byte[] readExact(InputStream in, int length) throws Exception {
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = in.read(buf, offset, length - offset);
            if (read < 0) {
                throw new EOFException("Unexpected EOF reading WebSocket frame");
            }
            offset += read;
        }
        return buf;
    }

    private static String computeWsAccept(String wsKey) throws Exception {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        byte[] digest = sha1.digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII));
        return Base64.getEncoder().encodeToString(digest);
    }

    public interface VisualStreamListener {
        void onSnapshot(JSONObject data);
        void onTelemetry(JSONObject data);
        void onTopic(JSONObject data);
        void onStatus(boolean connected);
        void onDisconnected(String reason, boolean authError);
    }

    private volatile boolean visualStreamRunning = false;
    private volatile HttpURLConnection visualStreamConn = null;
    private Thread visualStreamThread = null;

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes == null ? new byte[0] : bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String sha256Hex(String raw) {
        return sha256Hex((raw == null ? "" : raw).getBytes(StandardCharsets.UTF_8));
    }

    public JSONObject loginVisual(String baseUrl, String setName, String username, String passwordHash) throws Exception {
        String url = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/login";
        JSONObject body = new JSONObject();
        body.put("setName", setName == null ? "" : setName.trim());
        body.put("username", username == null ? "" : username.trim());
        body.put("passwordHash", passwordHash == null ? "" : passwordHash.trim().toLowerCase(Locale.US));
        return postJson(url, null, body);
    }

    public JSONObject getVisualConfig(String baseUrl, String token) throws Exception {
        return getVisualConfig(baseUrl, token, null, false);
    }

    public JSONObject getVisualConfig(String baseUrl, String token, String knownHash, boolean ignoreCache) throws Exception {
        StringBuilder url = new StringBuilder(normalizeBaseUrl(baseUrl)).append("/api/delegate/visual/config");
        appendCacheParams(url, knownHash, ignoreCache);
        return getJson(url.toString(), token);
    }

    public JSONObject requestVisualRead(String baseUrl, String token) throws Exception {
        String url = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/read";
        return postJson(url, token, new JSONObject());
    }

    public JSONObject writeVisualForceVar(String baseUrl, String token, int nodeIndex, String varName, String value) throws Exception {
        String url = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/write";
        JSONObject body = new JSONObject();
        body.put("nodeIndex", nodeIndex);
        body.put("varName", varName);
        body.put("value", value);
        return postJson(url, token, body);
    }

    public void logoutVisual(String baseUrl, String token) {
        if (baseUrl == null || baseUrl.trim().isEmpty() || token == null || token.isEmpty()) {
            return;
        }
        try {
            String url = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/logout";
            postJson(url, token, new JSONObject());
        } catch (Exception ignored) {
        }
    }

    public JSONObject getUserDashboardConfig(String baseUrl, String slug, String token) throws Exception {
        return getUserDashboardConfig(baseUrl, slug, token, null, false);
    }

    public JSONObject getUserDashboardConfig(String baseUrl, String slug, String token, String knownHash, boolean ignoreCache) throws Exception {
        String cleanSlug = normalizeDashboardSlug(slug);
        if (cleanSlug.isEmpty()) {
            throw new IllegalArgumentException("Dashboard slug is required");
        }
        StringBuilder url = new StringBuilder(normalizeBaseUrl(baseUrl))
                .append("/api/u/")
                .append(URLEncoder.encode(cleanSlug, StandardCharsets.UTF_8.name()))
                .append("/config");
        appendCacheParams(url, knownHash, ignoreCache);
        return getJson(url.toString(), token);
    }

    public JSONObject loginUserDashboard(String baseUrl, String slug, String username, String password) throws Exception {
        String cleanSlug = normalizeDashboardSlug(slug);
        if (cleanSlug.isEmpty()) {
            throw new IllegalArgumentException("Dashboard slug is required");
        }
        String url = normalizeBaseUrl(baseUrl) + "/api/u/" + URLEncoder.encode(cleanSlug, StandardCharsets.UTF_8.name()) + "/login";
        JSONObject body = new JSONObject();
        body.put("username", username == null ? "" : username.trim());
        body.put("password", password == null ? "" : password);
        return postJson(url, null, body);
    }

    public JSONObject launchUserDashboardWidget(String baseUrl, String slug, String token, String widgetId) throws Exception {
        String cleanSlug = normalizeDashboardSlug(slug);
        if (cleanSlug.isEmpty()) {
            throw new IllegalArgumentException("Dashboard slug is required");
        }
        String url = normalizeBaseUrl(baseUrl) + "/api/u/" + URLEncoder.encode(cleanSlug, StandardCharsets.UTF_8.name()) + "/launch-widget";
        JSONObject body = new JSONObject();
        body.put("widgetId", widgetId == null ? "" : widgetId.trim());
        return postJson(url, token, body);
    }

    public void logoutUserDashboard(String baseUrl, String slug, String token) {
        if (baseUrl == null || baseUrl.trim().isEmpty() || token == null || token.isEmpty()) {
            return;
        }
        String cleanSlug = normalizeDashboardSlug(slug);
        if (cleanSlug.isEmpty()) {
            return;
        }
        try {
            String url = normalizeBaseUrl(baseUrl) + "/api/u/" + URLEncoder.encode(cleanSlug, StandardCharsets.UTF_8.name()) + "/logout";
            postJson(url, token, new JSONObject());
        } catch (Exception ignored) {
        }
    }

    public JSONObject resolveNumpad(String baseUrl, String idOrName) throws Exception {
        String needle = idOrName == null ? "" : idOrName.trim();
        if (needle.isEmpty()) {
            throw new IllegalArgumentException("Numpad name or ID is required");
        }
        String url = normalizeBaseUrl(baseUrl) + "/api/numpads/public/resolve?query="
                + URLEncoder.encode(needle, StandardCharsets.UTF_8.name());
        return getJson(url, null);
    }

    public JSONObject unlockNumpad(String baseUrl, String idOrName, String pin) throws Exception {
        String needle = idOrName == null ? "" : idOrName.trim();
        if (needle.isEmpty()) {
            throw new IllegalArgumentException("Numpad identifier is required");
        }
        String url = normalizeBaseUrl(baseUrl) + "/api/numpads/public/"
                + URLEncoder.encode(needle, StandardCharsets.UTF_8.name()).replace("+", "%20")
                + "/unlock";
        JSONObject body = new JSONObject();
        body.put("pin", pin == null ? "" : pin.trim());
        return postJson(url, null, body);
    }

    public byte[] fetchVisualImageBytes(String baseUrl, String token, String imageUrlOrFilename) throws Exception {
        ImageFetchResult res = fetchVisualImageResult(baseUrl, token, imageUrlOrFilename, null, false);
        return res.bytes != null ? res.bytes : new byte[0];
    }

    public ImageFetchResult fetchVisualImageResult(
            String baseUrl,
            String token,
            String imageUrlOrFilename,
            String knownEtagHash,
            boolean ignoreCache) throws Exception {
        if (imageUrlOrFilename == null || imageUrlOrFilename.trim().isEmpty()) {
            throw new Exception("Empty image path");
        }
        String raw = imageUrlOrFilename.trim();
        String targetUrl;
        boolean attachToken = true;
        int imgMarker = raw.indexOf("/images/");
        if (raw.startsWith("/api/visualizations/2d/images/") || raw.startsWith("/api/delegate/visual/images/")) {
            String fn = raw.substring(imgMarker + "/images/".length());
            targetUrl = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/images/" + URLEncoder.encode(fn, StandardCharsets.UTF_8.name());
        } else if (raw.startsWith("http://") || raw.startsWith("https://")) {
            if (imgMarker >= 0 && raw.contains("/api/visualizations/2d/images/")) {
                String fn = raw.substring(imgMarker + "/images/".length());
                targetUrl = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/images/" + URLEncoder.encode(fn, StandardCharsets.UTF_8.name());
            } else {
                targetUrl = raw;
                attachToken = false;
            }
        } else if (!raw.contains("/")) {
            targetUrl = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/images/" + URLEncoder.encode(raw, StandardCharsets.UTF_8.name());
        } else if (raw.startsWith("/")) {
            targetUrl = normalizeBaseUrl(baseUrl) + raw;
        } else {
            targetUrl = normalizeBaseUrl(baseUrl) + "/" + raw;
        }

        if (ignoreCache) {
            targetUrl += (targetUrl.contains("?") ? "&" : "?") + "ignoreCache=true";
        }

        HttpURLConnection conn = openConnection(targetUrl);
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        if (attachToken && token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        if (!ignoreCache && knownEtagHash != null && !knownEtagHash.trim().isEmpty()) {
            conn.setRequestProperty("If-None-Match", "\"" + knownEtagHash.trim() + "\"");
        }
        try {
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                String serverHash = extractHashFromHeaders(conn, knownEtagHash);
                return new ImageFetchResult(true, null, serverHash);
            }
            if (code < 200 || code >= 300) {
                throw new ApiHttpException(code, "Image load failed (HTTP " + code + ")");
            }
            try (InputStream is = new BufferedInputStream(conn.getInputStream());
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) {
                    baos.write(buf, 0, n);
                }
                byte[] data = baos.toByteArray();
                String serverHash = extractHashFromHeaders(conn, "");
                return new ImageFetchResult(false, data, serverHash);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static void appendCacheParams(StringBuilder url, String knownHash, boolean ignoreCache) throws Exception {
        boolean hasQuery = url.indexOf("?") >= 0;
        if (ignoreCache) {
            url.append(hasQuery ? '&' : '?').append("ignoreCache=true");
            return;
        }
        if (knownHash != null && !knownHash.trim().isEmpty()) {
            url.append(hasQuery ? '&' : '?')
                    .append("knownHash=")
                    .append(URLEncoder.encode(knownHash.trim(), StandardCharsets.UTF_8.name()));
        }
    }

    private static String extractHashFromHeaders(HttpURLConnection conn, String fallback) {
        String h = conn.getHeaderField("X-Content-Hash");
        if (h != null && !h.trim().isEmpty()) {
            return h.trim().toLowerCase(Locale.ROOT);
        }
        String etag = conn.getHeaderField("ETag");
        if (etag != null && !etag.trim().isEmpty()) {
            String clean = etag.trim();
            if (clean.startsWith("W/") || clean.startsWith("w/")) {
                clean = clean.substring(2).trim();
            }
            if (clean.length() >= 2 && clean.startsWith("\"") && clean.endsWith("\"")) {
                clean = clean.substring(1, clean.length() - 1);
            }
            if (!clean.isEmpty()) {
                return clean.toLowerCase(Locale.ROOT);
            }
        }
        return fallback == null ? "" : fallback.trim().toLowerCase(Locale.ROOT);
    }

    public synchronized void startVisualStream(String baseUrl, String token, VisualStreamListener listener) {
        stopVisualStream();
        visualStreamRunning = true;
        final String streamUrl = normalizeBaseUrl(baseUrl) + "/api/delegate/visual/stream";
        Thread t = new Thread(() -> {
            while (visualStreamRunning) {
                HttpURLConnection conn = null;
                try {
                    conn = openConnection(streamUrl);
                    visualStreamConn = conn;
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(0);
                    conn.setRequestProperty("Accept", "text/event-stream");
                    if (token != null && !token.isEmpty()) {
                        conn.setRequestProperty("Authorization", "Bearer " + token);
                    }
                    int code = conn.getResponseCode();
                    if (code == 401 || code == 403) {
                        visualStreamRunning = false;
                        if (listener != null) {
                            listener.onDisconnected("Unauthorized", true);
                        }
                        break;
                    }
                    if (code < 200 || code >= 300) {
                        if (listener != null) {
                            listener.onDisconnected("Stream HTTP " + code, false);
                        }
                    } else {
                        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                            String line;
                            String eventName = "message";
                            StringBuilder dataBuf = new StringBuilder();
                            while (visualStreamRunning && (line = br.readLine()) != null) {
                                if (line.isEmpty()) {
                                    if (dataBuf.length() > 0) {
                                        dispatchVisualSseEvent(eventName, dataBuf.toString(), listener);
                                        dataBuf.setLength(0);
                                    }
                                    eventName = "message";
                                } else if (line.startsWith("event:")) {
                                    eventName = line.substring(6).trim();
                                } else if (line.startsWith("data:")) {
                                    if (dataBuf.length() > 0) dataBuf.append('\n');
                                    dataBuf.append(line.substring(5).trim());
                                }
                            }
                        }
                    }
                } catch (Exception e) {
                    if (visualStreamRunning && listener != null) {
                        listener.onDisconnected(e.getMessage() != null ? e.getMessage() : "Disconnected", false);
                    }
                } finally {
                    if (conn != null) {
                        try { conn.disconnect(); } catch (Exception ignored) {}
                    }
                    visualStreamConn = null;
                }
                if (visualStreamRunning) {
                    try {
                        Thread.sleep(2500);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
        }, "fn-visual-sse");
        t.setDaemon(true);
        visualStreamThread = t;
        t.start();
    }

    public synchronized void stopVisualStream() {
        visualStreamRunning = false;
        HttpURLConnection conn = visualStreamConn;
        visualStreamConn = null;
        if (conn != null) {
            new Thread(() -> {
                try { conn.disconnect(); } catch (Exception ignored) {}
            }).start();
        }
        Thread t = visualStreamThread;
        visualStreamThread = null;
        if (t != null) {
            t.interrupt();
        }
    }

    private void dispatchVisualSseEvent(String eventName, String rawData, VisualStreamListener listener) {
        if (listener == null || rawData == null || rawData.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject obj = new JSONObject(rawData);
            String type = obj.optString("type", eventName);
            if ("snapshot".equals(type) || "snapshot".equals(eventName)) {
                listener.onSnapshot(obj);
            } else if ("telemetry".equals(type) || "telemetry".equals(eventName)) {
                listener.onTelemetry(obj);
            } else if ("topic".equals(type) || "topic".equals(eventName)) {
                listener.onTopic(obj);
            } else if ("status".equals(type) || "status".equals(eventName)) {
                listener.onStatus(obj.optBoolean("connected", false));
            }
        } catch (Exception ignored) {
        }
    }

    private JSONObject getJson(String urlStr, String token) throws Exception {
        HttpURLConnection conn = openConnection(urlStr);
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        return readResponse(conn);
    }

    private JSONObject postJson(String urlStr, String token, JSONObject body) throws Exception {
        HttpURLConnection conn = openConnection(urlStr);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
        return readResponse(conn);
    }

    private JSONObject readResponse(HttpURLConnection conn) throws Exception {
        try {
            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                }
            }
            JSONObject obj = sb.length() > 0 ? new JSONObject(sb.toString()) : new JSONObject();
            if (code < 200 || code >= 300) {
                String err = obj.optString("error", "Request failed (HTTP " + code + ")");
                throw new ApiHttpException(code, err);
            }
            return obj;
        } finally {
            conn.disconnect();
        }
    }
}
