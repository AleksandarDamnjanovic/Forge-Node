package com.aleksandar_damnjanovic.forge_node;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/api-bridge")
public class ApiBridgeController {

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final HttpClient httpClient;

	private volatile boolean connected = false;
	private volatile String bridgeUrl = "";
	private volatile String bridgeUser = "";
	private volatile String bridgePass = "";
	private volatile boolean certsSent = false;
	private volatile String brokerHost = "";
	private volatile int brokerPort = 8883;
	private volatile String lastSyncError = "";

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private MqttBridgeController mqttBridgeController;

	public ApiBridgeController() {
		this.httpClient = buildTrustAllHttpClient();
	}

	private HttpClient buildTrustAllHttpClient() {
		try {
			TrustManager[] trustAll = new TrustManager[]{
					new X509ExtendedTrustManager() {
						public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
						public void checkClientTrusted(X509Certificate[] certs, String authType) {}
						public void checkServerTrusted(X509Certificate[] certs, String authType) {}
						public void checkClientTrusted(X509Certificate[] certs, String authType, Socket socket) {}
						public void checkServerTrusted(X509Certificate[] certs, String authType, Socket socket) {}
						public void checkClientTrusted(X509Certificate[] certs, String authType, SSLEngine engine) {}
						public void checkServerTrusted(X509Certificate[] certs, String authType, SSLEngine engine) {}
					}
			};
			SSLContext sc = SSLContext.getInstance("TLS");
			sc.init(null, trustAll, new SecureRandom());
			return HttpClient.newBuilder()
					.version(HttpClient.Version.HTTP_2)
					.sslContext(sc)
					.connectTimeout(Duration.ofSeconds(6))
					.build();
		} catch (Exception e) {
			return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
		}
	}

	public String getConnectedBridgeUrl() {
		return connected ? bridgeUrl : "";
	}

	@GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getStatus() {
		BrokerEndpoint suggested = resolveSuggestedBrokerEndpoint();
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("connected", connected);
		resp.put("bridgeUrl", bridgeUrl);
		resp.put("certsSent", certsSent);
		resp.put("brokerHost", brokerHost);
		resp.put("brokerPort", brokerPort);
		resp.put("suggestedBrokerHost", suggested.host);
		resp.put("suggestedBrokerPort", suggested.port);
		resp.put("lastSyncError", lastSyncError);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/connect", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> connect(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String rawUrl = str(body.get("url"));
		if (rawUrl.toLowerCase().startsWith("http://")) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "fn-api-bridge requires HTTPS (https://...)"));
		}
		String url = normalizeUrl(rawUrl);
		String user = str(body.get("username"));
		String pass = body.get("password") == null ? "" : String.valueOf(body.get("password"));

		if (url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "API Bridge URL, username, and password are required"));
		}

		String caCrt = readFirstExistingCert("ca.crt");
		String brokerCrt = readFirstExistingCert("broker.crt");
		if (caCrt.isEmpty() || brokerCrt.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"certsPresent", false,
					"error", "Certificates are not present in SHARED/ (missing ca.crt or broker.crt). Forge Node cannot run without certificates — please create, restore, or upload certificates first."
			));
		}

		BrokerEndpoint suggested = resolveSuggestedBrokerEndpoint();
		String reqBrokerHost = str(body.get("brokerHost"));
		if (reqBrokerHost.isEmpty()) {
			reqBrokerHost = suggested.host;
		}
		int reqBrokerPort = suggested.port;
		if (body.get("brokerPort") instanceof Number n) {
			reqBrokerPort = n.intValue();
		} else if (body.get("brokerPort") != null && !str(body.get("brokerPort")).isEmpty()) {
			try {
				reqBrokerPort = Integer.parseInt(str(body.get("brokerPort")));
			} catch (NumberFormatException ignored) {
			}
		}
		if (reqBrokerPort <= 0 || reqBrokerPort > 65535) {
			reqBrokerPort = 8883;
		}

		try {
			HttpResponse<String> connResp = postToBridge(url + "/api/admin/connect", user, pass, "{}");
			if (connResp.statusCode() < 200 || connResp.statusCode() >= 300) {
				String err = extractError(connResp.body(), "fn-api-bridge rejected connection (HTTP " + connResp.statusCode() + ")");
				return ResponseEntity.status(connResp.statusCode()).body(Map.of("ok", false, "error", err));
			}

			String certsJson = objectMapper.writeValueAsString(Map.of("caCrt", caCrt, "brokerCrt", brokerCrt));
			HttpResponse<String> certResp = postToBridge(url + "/api/admin/certs", user, pass, certsJson);
			if (certResp.statusCode() < 200 || certResp.statusCode() >= 300) {
				String err = extractError(certResp.body(), "fn-api-bridge rejected MQTT certificates (HTTP " + certResp.statusCode() + ")");
				return ResponseEntity.status(certResp.statusCode()).body(Map.of("ok", false, "error", err));
			}
			boolean pushedCerts = true;

			String syncErr = "";
			if (!reqBrokerHost.isEmpty()) {
				String brokerJson = objectMapper.writeValueAsString(Map.of(
						"host", reqBrokerHost,
						"port", reqBrokerPort,
						"resetSessions", true
				));
				HttpResponse<String> bResp = postToBridge(url + "/api/admin/broker", user, pass, brokerJson);
				if (bResp.statusCode() < 200 || bResp.statusCode() >= 300) {
					syncErr = extractError(bResp.body(), "Failed to configure MQTT broker on fn-api-bridge");
				}
			}

			this.connected = true;
			this.bridgeUrl = url;
			this.bridgeUser = user;
			this.bridgePass = pass;
			this.certsSent = pushedCerts;
			this.brokerHost = reqBrokerHost;
			this.brokerPort = reqBrokerPort;
			this.lastSyncError = syncErr;
			if (networkTrafficTracker != null) {
				networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_API_BRIDGE, true);
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("connected", true);
			resp.put("bridgeUrl", url);
			resp.put("certsSent", pushedCerts);
			resp.put("brokerHost", reqBrokerHost);
			resp.put("brokerPort", reqBrokerPort);
			resp.put("lastSyncError", syncErr);
			if (monitorService != null) {
				monitorService.recordAdminAction("Companion Service Connected", "fn-api-bridge: " + url + " (broker=" + reqBrokerHost + ":" + reqBrokerPort + ")");
			}
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			this.connected = false;
			String detail = e.getMessage();
			if ((detail == null || detail.isBlank()) && e.getCause() != null) {
				detail = e.getCause().getMessage();
			}
			if (detail == null || detail.isBlank()) {
				detail = e.getClass().getSimpleName();
			}
			if (monitorService != null) {
				monitorService.recordAdminAction("Companion Service Error", "fn-api-bridge connect failed: " + detail);
			}
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "Failed to connect to fn-api-bridge: " + detail));
		}
	}

	@PostMapping(value = "/disconnect", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> disconnect() {
		if (this.connected && !this.bridgeUrl.isEmpty()) {
			try {
				postToBridge(this.bridgeUrl + "/api/admin/disconnect", this.bridgeUser, this.bridgePass, "{}");
			} catch (Exception ignored) {
			}
		}
		this.connected = false;
		this.certsSent = false;
		this.brokerHost = "";
		this.lastSyncError = "";
		if (networkTrafficTracker != null) {
			networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_API_BRIDGE, false);
		}
		if (monitorService != null) {
			monitorService.recordAdminAction("Companion Service Disconnected", "fn-api-bridge disconnected");
		}
		return ResponseEntity.ok(Map.of("ok", true, "connected", false));
	}

	private HttpResponse<String> postToBridge(String url, String user, String pass, String jsonBody) throws Exception {
		String payload = jsonBody == null ? "{}" : jsonBody;
		HttpRequest req = HttpRequest.newBuilder()
				.uri(URI.create(url))
				.timeout(Duration.ofSeconds(8))
				.header("Content-Type", "application/json")
				.header("Accept-Encoding", "gzip")
				.header("X-Bridge-User", user)
				.header("X-Bridge-Pass", pass)
				.POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
				.build();
		HttpResponse<byte[]> rawResp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
		byte[] rawBytes = rawResp.body() == null ? new byte[0] : rawResp.body();
		String decodedBody = decodeMaybeGzip(rawResp, rawBytes);
		HttpResponse<String> resp = wrapStringResponse(rawResp, decodedBody);
		if (networkTrafficTracker != null) {
			long tx = payload.getBytes(StandardCharsets.UTF_8).length + 128L;
			long rx = rawBytes.length + 96L;
			boolean isInt = NetworkTrafficTracker.isInternalUrl(url);
			networkTrafficTracker.recordComponentExchange(
					isInt ? NetworkTrafficTracker.PART_API_BRIDGE_INTERNAL : NetworkTrafficTracker.PART_API_BRIDGE_EXTERNAL,
					tx, rx, false, isInt);
		}
		return resp;
	}

	private static String decodeMaybeGzip(HttpResponse<byte[]> resp, byte[] bytes) {
		if (bytes == null || bytes.length == 0) {
			return "";
		}
		String ce = resp.headers().firstValue("Content-Encoding").orElse("");
		if (ce.toLowerCase(java.util.Locale.ROOT).contains("gzip")) {
			try (java.util.zip.GZIPInputStream gzis = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(bytes))) {
				return new String(gzis.readAllBytes(), StandardCharsets.UTF_8);
			} catch (Exception ignored) {
			}
		}
		return new String(bytes, StandardCharsets.UTF_8);
	}

	private static HttpResponse<String> wrapStringResponse(HttpResponse<byte[]> raw, String bodyText) {
		return new HttpResponse<>() {
			@Override public int statusCode() { return raw.statusCode(); }
			@Override public HttpRequest request() { return raw.request(); }
			@Override public java.util.Optional<HttpResponse<String>> previousResponse() { return java.util.Optional.empty(); }
			@Override public java.net.http.HttpHeaders headers() { return raw.headers(); }
			@Override public String body() { return bodyText; }
			@Override public java.util.Optional<javax.net.ssl.SSLSession> sslSession() { return raw.sslSession(); }
			@Override public URI uri() { return raw.uri(); }
			@Override public HttpClient.Version version() { return raw.version(); }
		};
	}

	private static final class BrokerEndpoint {
		final String host;
		final int port;

		BrokerEndpoint(String host, int port) {
			this.host = host;
			this.port = port;
		}
	}

	private BrokerEndpoint resolveSuggestedBrokerEndpoint() {
		Path root = resolveProjectRoot();
		for (Path p : List.of(
				root.resolve("UI/forge-node/src/main/resources/static/mqtt-monitor/mqtt.conf"),
				root.resolve("AAU/configuration.conf")
		)) {
			if (Files.isRegularFile(p)) {
				Map<String, String> kv = parseKeyValues(p);
				String ip = kv.getOrDefault("ip", kv.getOrDefault("address", ""));
				if (!ip.isEmpty()) {
					int port = 8883;
					try {
						port = Integer.parseInt(kv.getOrDefault("port", "8883"));
					} catch (NumberFormatException ignored) {
					}
					return new BrokerEndpoint(ip, port > 0 ? port : 8883);
				}
			}
		}
		return new BrokerEndpoint("", 8883);
	}

	private Map<String, String> parseKeyValues(Path path) {
		Map<String, String> out = new LinkedHashMap<>();
		try {
			for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
				String line = raw.trim();
				if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) continue;
				int eq = line.indexOf('=');
				String k = line.substring(0, eq).trim();
				String v = line.substring(eq + 1).trim();
				if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
					v = v.substring(1, v.length() - 1);
				}
				out.put(k, v);
			}
		} catch (Exception ignored) {
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private String extractError(String body, String fallback) {
		if (body == null || body.isBlank()) return fallback;
		try {
			Map<String, Object> m = objectMapper.readValue(body, Map.class);
			if (m != null && m.get("error") != null) return String.valueOf(m.get("error"));
		} catch (Exception ignored) {
		}
		return fallback;
	}

	private String readFirstExistingCert(String fileName) {
		Path root = resolveProjectRoot();
		for (Path p : List.of(
				root.resolve("SHARED").resolve(fileName),
				root.resolve("AAU").resolve("certs").resolve(fileName),
				root.resolve("AU").resolve("certs").resolve(fileName)
		)) {
			if (Files.isRegularFile(p)) {
				try {
					return Files.readString(p, StandardCharsets.UTF_8);
				} catch (Exception ignored) {
				}
			}
		}
		return "";
	}

	private String normalizeUrl(String raw) {
		if (raw.isEmpty()) return "";
		String u = raw.startsWith("http://") || raw.startsWith("https://") ? raw : ("https://" + raw);
		while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
		return u;
	}

	private Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("AAU")) || Files.isDirectory(cwd.resolve("SHARED"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	private String str(Object o) {
		return o == null ? "" : String.valueOf(o).trim();
	}
}
