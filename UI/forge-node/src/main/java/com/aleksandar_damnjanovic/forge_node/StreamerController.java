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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/streamer")
public class StreamerController {

	private static final Pattern HEADER_PATTERN = Pattern.compile(
			"^([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[\\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\s*\\]\\s*\\)",
			Pattern.DOTALL
	);

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final HttpClient httpClient;

	private volatile boolean connected = false;
	private volatile String streamerUrl = "";
	private volatile String streamerUser = "";
	private volatile String streamerPass = "";
	private volatile boolean certsSent = false;
	private volatile List<Integer> attachedIndices = new ArrayList<>();
	private volatile String lastSyncError = "";

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private MqttBridgeController mqttBridgeController;

	public StreamerController() {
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

	public String getConnectedStreamerUrl() {
		return connected ? streamerUrl : "";
	}

	@GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getStatus() {
		List<Map<String, Object>> streamNodes = parseStreamNodesFromWorkingFn();
		Set<Integer> attachedSet = new LinkedHashSet<>(attachedIndices);
		boolean allStreamsConnected = connected;
		for (Map<String, Object> node : streamNodes) {
			int idx = ((Number) node.get("index")).intValue();
			boolean nodeConnected = connected && attachedSet.contains(idx);
			node.put("connected", nodeConnected);
			if (!nodeConnected) {
				allStreamsConnected = false;
			}
		}
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("connected", connected);
		resp.put("streamerUrl", streamerUrl);
		resp.put("certsSent", certsSent);
		resp.put("attachedIndices", attachedIndices);
		resp.put("attachedCount", connected ? attachedIndices.size() : 0);
		resp.put("totalStreamCount", streamNodes.size());
		resp.put("allStreamsConnected", allStreamsConnected);
		resp.put("lastSyncError", lastSyncError);
		resp.put("streamNodes", streamNodes);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/connect", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> connect(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String url = normalizeUrl(str(body.get("url")));
		String user = str(body.get("username"));
		String pass = body.get("password") == null ? "" : String.valueOf(body.get("password"));

		if (url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Streamer URL, username, and password are required"));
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

		try {
			HttpResponse<String> connResp = postToStreamer(url + "/api/admin/connect", user, pass, "{}");
			if (connResp.statusCode() < 200 || connResp.statusCode() >= 300) {
				String err = extractError(connResp.body(), "Streamer rejected connection (HTTP " + connResp.statusCode() + ")");
				return ResponseEntity.status(connResp.statusCode()).body(Map.of("ok", false, "error", err));
			}

			String certsJson = objectMapper.writeValueAsString(Map.of("caCrt", caCrt, "brokerCrt", brokerCrt));
			HttpResponse<String> certResp = postToStreamer(url + "/api/admin/certs", user, pass, certsJson);
			if (certResp.statusCode() < 200 || certResp.statusCode() >= 300) {
				String err = extractError(certResp.body(), "fn-streamer rejected MQTT certificates (HTTP " + certResp.statusCode() + ")");
				return ResponseEntity.status(certResp.statusCode()).body(Map.of("ok", false, "error", err));
			}
			boolean pushedCerts = true;

			this.connected = true;
			this.streamerUrl = url;
			this.streamerUser = user;
			this.streamerPass = pass;
			this.certsSent = pushedCerts;
			this.lastSyncError = "";
			if (networkTrafficTracker != null) {
				networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_STREAMER, true);
			}

			SyncResult syncRes = syncAllStreamsInternal(true);
			if (!syncRes.ok) {
				this.connected = false;
				this.certsSent = false;
				this.attachedIndices = new ArrayList<>();
				this.lastSyncError = syncRes.error;
				return ResponseEntity.status(syncRes.statusCode).body(Map.of("ok", false, "error", syncRes.error));
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("connected", true);
			resp.put("streamerUrl", url);
			resp.put("certsSent", pushedCerts);
			resp.put("attachedIndices", this.attachedIndices);
			resp.put("streamCount", syncRes.streamCount);
			resp.put("delegateCount", syncRes.delegateCount);
			if (monitorService != null) {
				monitorService.recordAdminAction("Companion Service Connected", "fn-streamer: " + url + " (streams=" + syncRes.streamCount + ")");
			}
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			this.connected = false;
			this.attachedIndices = new ArrayList<>();
			String detail = e.getMessage();
			if ((detail == null || detail.isBlank()) && e.getCause() != null) {
				detail = e.getCause().getMessage();
			}
			if (detail == null || detail.isBlank()) {
				detail = e.getClass().getSimpleName();
			}
			if (monitorService != null) {
				monitorService.recordAdminAction("Companion Service Error", "fn-streamer connect failed: " + detail);
			}
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "Failed to connect to fn-streamer: " + detail));
		}
	}

	@PostMapping(value = "/disconnect", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> disconnect() {
		if (this.connected && !this.streamerUrl.isEmpty()) {
			try {
				String clearPayload = objectMapper.writeValueAsString(Map.of(
						"streamNodes", List.of(),
						"delegates", List.of()
				));
				postToStreamer(this.streamerUrl + "/api/admin/attach", this.streamerUser, this.streamerPass, clearPayload);
			} catch (Exception ignored) {
			}
		}
		this.connected = false;
		this.certsSent = false;
		this.attachedIndices = new ArrayList<>();
		this.lastSyncError = "";
		if (networkTrafficTracker != null) {
			networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_STREAMER, false);
		}
		if (monitorService != null) {
			monitorService.recordAdminAction("Companion Service Disconnected", "fn-streamer disconnected");
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"connected", false,
				"attachedIndices", List.of()
		));
	}

	public synchronized void syncAllStreamsIfConnected() {
		if (!this.connected || this.streamerUrl.isEmpty()) {
			return;
		}
		SyncResult res = syncAllStreamsInternal(true);
		this.lastSyncError = res.ok ? "" : res.error;
	}

	private static final class SyncResult {
		final boolean ok;
		final int statusCode;
		final int streamCount;
		final int delegateCount;
		final String error;

		SyncResult(boolean ok, int statusCode, int streamCount, int delegateCount, String error) {
			this.ok = ok;
			this.statusCode = statusCode;
			this.streamCount = streamCount;
			this.delegateCount = delegateCount;
			this.error = error;
		}
	}

	private SyncResult syncAllStreamsInternal(boolean allowEmptyAttach404) {
		List<Map<String, Object>> allStreams = parseStreamNodesFromWorkingFn();
		Set<Integer> selectedIds = new LinkedHashSet<>();
		for (Map<String, Object> s : allStreams) {
			selectedIds.add(((Number) s.get("index")).intValue());
		}
		List<Map<String, Object>> authorizedDelegates = selectedIds.isEmpty()
				? List.of()
				: findAuthorizedDelegatesForStreams(selectedIds);
		try {
			String payload = objectMapper.writeValueAsString(Map.of(
					"streamNodes", allStreams,
					"delegates", authorizedDelegates
			));
			HttpResponse<String> resp = postToStreamer(streamerUrl + "/api/admin/attach", streamerUser, streamerPass, payload);
			if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
				if (allowEmptyAttach404 && allStreams.isEmpty() && resp.statusCode() == 404) {
					this.attachedIndices = new ArrayList<>();
					return new SyncResult(true, 200, 0, 0, "");
				}
				String err = extractError(resp.body(), "Failed to attach stream nodes to fn-streamer (HTTP " + resp.statusCode() + ")");
				return new SyncResult(false, resp.statusCode(), 0, 0, err);
			}
			this.attachedIndices = new ArrayList<>(selectedIds);
			return new SyncResult(true, 200, allStreams.size(), authorizedDelegates.size(), "");
		} catch (Exception e) {
			return new SyncResult(false, 502, 0, 0, "Failed to attach stream nodes: " + e.getMessage());
		}
	}

	@PostMapping(value = "/attach", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> attach(@RequestBody(required = false) Map<String, Object> body) {
		if (!connected) {
			return ResponseEntity.status(400).body(Map.of("ok", false, "error", "Connect to fn-streamer first"));
		}

		Set<Integer> targetIndices = new LinkedHashSet<>();
		if (body != null && body.get("nodeIndex") instanceof Number n) {
			targetIndices.add(n.intValue());
		}
		if (body != null && body.get("nodeIndices") instanceof List<?> list) {
			for (Object o : list) {
				if (o instanceof Number n) targetIndices.add(n.intValue());
			}
		}

		List<Map<String, Object>> allStreams = parseStreamNodesFromWorkingFn();
		List<Map<String, Object>> selectedStreams = new ArrayList<>();
		Set<Integer> selectedIds = new LinkedHashSet<>();
		for (Map<String, Object> s : allStreams) {
			int idx = ((Number) s.get("index")).intValue();
			if (targetIndices.isEmpty() || targetIndices.contains(idx)) {
				selectedStreams.add(s);
				selectedIds.add(idx);
			}
		}

		if (selectedStreams.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No matching [STREAM] nodes found in working.fn"));
		}

		List<Map<String, Object>> authorizedDelegates = findAuthorizedDelegatesForStreams(selectedIds);
		try {
			String payload = objectMapper.writeValueAsString(Map.of(
					"streamNodes", selectedStreams,
					"delegates", authorizedDelegates
			));
			HttpResponse<String> resp = postToStreamer(streamerUrl + "/api/admin/attach", streamerUser, streamerPass, payload);
			if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
				return ResponseEntity.status(resp.statusCode()).body(Map.of(
						"ok", false,
						"error", extractError(resp.body(), "Failed to attach nodes to fn-streamer")
				));
			}
			this.attachedIndices = new ArrayList<>(selectedIds);
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"attachedIndices", this.attachedIndices,
					"streamCount", selectedStreams.size(),
					"delegateCount", authorizedDelegates.size()
			));
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "Failed to attach nodes: " + e.getMessage()));
		}
	}

	@PostMapping(value = "/internal/channel", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> handleInternalChannelEvent(@RequestBody(required = false) Map<String, Object> body) {
		if (!connected || body == null) {
			return ResponseEntity.ok(Map.of("ok", false, "ignored", true));
		}
		String topic = str(body.get("topic"));
		String varName = str(body.get("varName"));
		int state = body.get("state") instanceof Number n ? n.intValue() : 0;
		String mode = str(body.get("mode"));
		String extension = str(body.get("extension"));

		String endpoint = state == 1 ? "/api/admin/channel/open" : "/api/admin/channel/close";
		try {
			String json = objectMapper.writeValueAsString(Map.of(
					"topic", topic,
					"varName", varName,
					"mode", mode,
					"extension", extension
			));
			HttpResponse<String> resp = postToStreamer(streamerUrl + endpoint, streamerUser, streamerPass, json);
			if (monitorService != null && resp.statusCode() < 300) {
				monitorService.recordEvent(
						state == 1 ? "Stream Channel Opened" : "Stream Channel Closed",
						"topic:" + topic,
						"var=" + varName + ", mode=" + mode + ", ext=" + extension,
						"AAU",
						MonitorService.currentRequest()
				);
			}
			return ResponseEntity.status(resp.statusCode()).body(Map.of("ok", resp.statusCode() < 300));
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", e.getMessage()));
		}
	}

	private HttpResponse<String> postToStreamer(String url, String user, String pass, String jsonBody) throws Exception {
		String payload = jsonBody == null ? "{}" : jsonBody;
		HttpRequest req = HttpRequest.newBuilder()
				.uri(URI.create(url))
				.timeout(Duration.ofSeconds(8))
				.header("Content-Type", "application/json")
				.header("Accept-Encoding", "gzip")
				.header("X-Streamer-User", user)
				.header("X-Streamer-Pass", pass)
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
					isInt ? NetworkTrafficTracker.PART_STREAMER_INTERNAL : NetworkTrafficTracker.PART_STREAMER_EXTERNAL,
					tx, rx, false, isInt);
		}
		return resp;
	}

	private static String decodeMaybeGzip(HttpResponse<byte[]> resp, byte[] bytes) {
		if (bytes == null || bytes.length == 0) {
			return "";
		}
		String ce = resp.headers().firstValue("Content-Encoding").orElse("");
		if (ce.toLowerCase(Locale.ROOT).contains("gzip")) {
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

	@SuppressWarnings("unchecked")
	private String extractError(String body, String fallback) {
		try {
			Map<String, Object> m = objectMapper.readValue(body, Map.class);
			if (m != null && m.get("error") != null) return String.valueOf(m.get("error"));
		} catch (Exception ignored) {
		}
		return fallback;
	}

	private List<Map<String, Object>> parseStreamNodesFromWorkingFn() {
		String content = readWorkingFn();
		if (content.isEmpty()) return List.of();

		List<Map<String, Object>> out = new ArrayList<>();
		for (String rawUnit : content.split("\\}")) {
			String unit = rawUnit.trim();
			int braceIdx = unit.indexOf('{');
			if (braceIdx < 0) continue;
			Matcher hm = HEADER_PATTERN.matcher(unit.substring(0, braceIdx).trim());
			if (!hm.find()) continue;
			if (!"STREAM".equals(hm.group(4))) continue;

			int idx = Integer.parseInt(hm.group(1));
			String name = hm.group(2);
			String topic = hm.group(3);
			String meta = extractTag(unit, "meta");
			String user = "";
			String password = "";
			List<Map<String, String>> controls = new ArrayList<>();

			if (meta != null) {
				for (String rawLine : meta.split("\\R")) {
					String line = rawLine.trim();
					if (line.isEmpty()) continue;
					if (line.startsWith("user") && line.contains("=")) {
						user = unquote(line.substring(line.indexOf('=') + 1).trim());
					} else if (line.startsWith("password") && line.contains("=")) {
						password = unquote(line.substring(line.indexOf('=') + 1).trim());
					} else if (line.startsWith("$")) {
						String[] parts = line.split("\\s+");
						if (parts.length >= 2) {
							String mode = parts[1].trim().toLowerCase(Locale.ROOT).startsWith("continu") ? "continuous" : "once";
							String ext = parts.length >= 3 ? parts[2].trim() : ".bin";
							controls.add(Map.of("varName", parts[0].trim(), "mode", mode, "extension", ext));
						}
					}
				}
			}

			Map<String, Object> nodeMap = new LinkedHashMap<>();
			nodeMap.put("index", idx);
			nodeMap.put("name", name);
			nodeMap.put("topic", topic);
			nodeMap.put("user", user);
			nodeMap.put("password", password);
			nodeMap.put("controls", controls);
			out.add(nodeMap);
		}
		return out;
	}

	private List<Map<String, Object>> findAuthorizedDelegatesForStreams(Set<Integer> streamIds) {
		String content = readWorkingFn();
		if (content.isEmpty()) return List.of();

		List<Map<String, Object>> out = new ArrayList<>();
		for (String rawUnit : content.split("\\}")) {
			String unit = rawUnit.trim();
			int braceIdx = unit.indexOf('{');
			if (braceIdx < 0) continue;
			Matcher hm = HEADER_PATTERN.matcher(unit.substring(0, braceIdx).trim());
			if (!hm.find()) continue;
			if (!"DELEGATE".equals(hm.group(4))) continue;

			int idx = Integer.parseInt(hm.group(1));
			String meta = extractTag(unit, "meta");
			String username = "";
			String password = "";
			if (meta != null) {
				for (String rawLine : meta.split("\\R")) {
					String line = rawLine.trim();
					if (line.startsWith("username") && line.contains("=")) {
						username = unquote(line.substring(line.indexOf('=') + 1).trim());
					} else if (line.startsWith("password") && line.contains("=")) {
						password = unquote(line.substring(line.indexOf('=') + 1).trim());
					}
				}
			}
			if (username.isEmpty() || password.isEmpty()) continue;

			Set<String> allowed = new LinkedHashSet<>();
			collectStreamRefs(extractTag(unit, "reading"), streamIds, allowed);
			collectStreamRefs(extractTag(unit, "writing"), streamIds, allowed);

			if (!allowed.isEmpty()) {
				out.add(Map.of(
						"index", idx,
						"username", username,
						"password", password,
						"allowedRefs", new ArrayList<>(allowed)
				));
			}
		}
		return out;
	}

	private void collectStreamRefs(String block, Set<Integer> streamIds, Set<String> out) {
		if (block == null) return;
		Matcher m = Pattern.compile("\\$([0-9]+)\\$([A-Za-z0-9_]+)").matcher(block);
		while (m.find()) {
			int nodeId = Integer.parseInt(m.group(1));
			if (streamIds.contains(nodeId)) {
				out.add(m.group());
			}
		}
	}

	private String readWorkingFn() {
		Path p = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (!Files.isRegularFile(p)) return "";
		try {
			return Files.readString(p, StandardCharsets.UTF_8);
		} catch (Exception e) {
			return "";
		}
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

	private String extractTag(String unit, String tag) {
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = unit.indexOf(open);
		int e = unit.indexOf(close);
		if (b < 0 || e < 0 || e <= b + open.length()) return null;
		return unit.substring(b + open.length(), e);
	}

	private String unquote(String val) {
		if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
			return val.substring(1, val.length() - 1);
		}
		return val;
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
