package com.aleksandar_damnjanovic.forge_node_delegate;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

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
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "http://" + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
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

    public JSONObject getConfig(String baseUrl, String token) throws Exception {
        return getJson(normalizeBaseUrl(baseUrl) + "/api/delegate/config", token);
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
                    URL url = new URL(cleanBase + "/api/delegate/stream?token=" + encodedToken);
                    conn = (HttpURLConnection) url.openConnection();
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

    private JSONObject getJson(String urlStr, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        return readResponse(conn);
    }

    private JSONObject postJson(String urlStr, String token, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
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
