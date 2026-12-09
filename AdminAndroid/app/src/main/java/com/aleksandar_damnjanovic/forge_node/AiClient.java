package com.aleksandar_damnjanovic.forge_node;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight HTTP/JSON client for Google Gemini, OpenAI (ChatGPT), xAI Grok,
 * Anthropic Claude, and LM Studio / OpenAI-compatible local servers.
 */
public class AiClient {

    public static final class HttpResult {
        public final int statusCode;
        public final String body;

        public HttpResult(int statusCode, String body) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
        }

        public boolean isOk() {
            return statusCode >= 200 && statusCode < 300;
        }
    }

    public static String normalizeBaseUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (!s.isEmpty() && !s.startsWith("http://") && !s.startsWith("https://")) {
            s = "http://" + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static String resolveOpenAiV1Base(String raw) {
        String s = normalizeBaseUrl(raw);
        if (s.endsWith("/chat/completions")) {
            s = s.substring(0, s.length() - "/chat/completions".length());
        }
        if (!s.endsWith("/v1") && !s.contains("/v1/")) {
            s = s + "/v1";
        }
        return s;
    }

    public static HttpResult postJson(String urlStr, Map<String, String> headers, JSONObject body, int readTimeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            return readHttpResult(conn);
        } finally {
            conn.disconnect();
        }
    }

    public static HttpResult getJson(String urlStr, Map<String, String> headers) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("Accept", "application/json");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            return readHttpResult(conn);
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResult readHttpResult(HttpURLConnection conn) throws Exception {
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
        return new HttpResult(code, sb.toString());
    }

    public static List<String> fetchAvailableModels(AiConfigStore.AiProfile profile) throws Exception {
        List<String> models = new ArrayList<>();
        if (profile == null) return models;

        switch (profile.provider) {
            case GEMINI: {
                String base = normalizeBaseUrl(profile.baseUrl);
                String key = URLEncoder.encode(profile.apiKey == null ? "" : profile.apiKey.trim(), "UTF-8");
                HttpResult res = getJson(base + "/v1beta/models?key=" + key, null);
                if (!res.isOk()) {
                    throw new Exception(extractApiError(res));
                }
                JSONObject obj = new JSONObject(res.body);
                JSONArray arr = obj.optJSONArray("models");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.optJSONObject(i);
                        if (m == null) continue;
                        JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                        boolean supportsGen = false;
                        if (methods != null) {
                            for (int j = 0; j < methods.length(); j++) {
                                if ("generateContent".equals(methods.optString(j))) {
                                    supportsGen = true;
                                    break;
                                }
                            }
                        }
                        if (!supportsGen) continue;
                        String name = m.optString("name", "");
                        if (name.startsWith("models/")) {
                            name = name.substring("models/".length());
                        }
                        if (!name.isEmpty()) {
                            models.add(name);
                        }
                    }
                }
                break;
            }
            case ANTHROPIC: {
                String base = normalizeBaseUrl(profile.baseUrl);
                Map<String, String> headers = new HashMap<>();
                headers.put("x-api-key", profile.apiKey == null ? "" : profile.apiKey.trim());
                headers.put("anthropic-version", "2023-06-01");
                HttpResult res = getJson(base + "/v1/models", headers);
                if (!res.isOk()) {
                    throw new Exception(extractApiError(res));
                }
                JSONObject obj = new JSONObject(res.body);
                JSONArray arr = obj.optJSONArray("data");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.optJSONObject(i);
                        if (m != null) {
                            String id = m.optString("id", "").trim();
                            if (!id.isEmpty()) models.add(id);
                        }
                    }
                }
                break;
            }
            case OPENAI:
            case GROK:
            case LM_STUDIO:
            default: {
                String base = resolveOpenAiV1Base(profile.baseUrl);
                Map<String, String> headers = new HashMap<>();
                if (profile.apiKey != null && !profile.apiKey.trim().isEmpty()) {
                    headers.put("Authorization", "Bearer " + profile.apiKey.trim());
                }
                HttpResult res = getJson(base + "/models", headers);
                if (!res.isOk()) {
                    throw new Exception(extractApiError(res));
                }
                JSONObject obj = new JSONObject(res.body);
                JSONArray arr = obj.optJSONArray("data");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.optJSONObject(i);
                        if (m != null) {
                            String id = m.optString("id", "").trim();
                            if (!id.isEmpty()) models.add(id);
                        }
                    }
                }
                break;
            }
        }
        return models;
    }

    public static String extractApiError(HttpResult res) {
        if (res == null) return "Empty response";
        try {
            JSONObject obj = new JSONObject(res.body);
            JSONObject err = obj.optJSONObject("error");
            if (err != null) {
                String msg = err.optString("message", "").trim();
                if (!msg.isEmpty()) return "HTTP " + res.statusCode + ": " + msg;
            }
            String msg = obj.optString("message", obj.optString("error", "")).trim();
            if (!msg.isEmpty()) return "HTTP " + res.statusCode + ": " + msg;
        } catch (Exception ignored) {
        }
        String snippet = res.body == null ? "" : res.body.trim();
        if (snippet.length() > 220) snippet = snippet.substring(0, 220) + "...";
        return "HTTP " + res.statusCode + (snippet.isEmpty() ? "" : ": " + snippet);
    }
}
