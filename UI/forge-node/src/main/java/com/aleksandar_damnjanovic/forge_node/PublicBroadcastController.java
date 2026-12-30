package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manages and serves AU Public Broadcast endpoints (/broadcast/<subpath>),
 * allowing read-only live values from AU (variables, sensors, signals) to be
 * queried anonymously or with a per-broadcast API key as plain text.
 */
@RestController
public class PublicBroadcastController {

	private static final String BROADCASTS_REL_PATH = "AAU/script/public-broadcast/broadcasts.json";
	private static final Pattern PATH_ALLOWED = Pattern.compile("^[a-z0-9/_-]{1,100}$");
	private static final Pattern VAR_NAME_ALLOWED = Pattern.compile("^\\$[A-Za-z0-9_]{1,80}$");
	private static final Pattern ELEMENT_NAME_ALLOWED = Pattern.compile("^[A-Za-z0-9_.+\\- ]{1,80}$");
	private static final Pattern NODE_HEADER_PATTERN = Pattern.compile(
			"^(?:MAIN|NODE)\\s+(\\d+)(?:\\s+(DELEGATE|STREAM|END))?(?:\\s+\"([^\"]*)\")?(?:\\s+\"([^\"]*)\")?\\s*$"
	);
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final MediaType PLAIN_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final Object storeLock = new Object();

	@Autowired
	@Lazy
	private AuConfigController auConfigController;

	@Autowired(required = false)
	private MonitorService monitorService;

	private Path resolveStoragePath() {
		Path root = auConfigController != null
				? auConfigController.resolveContainerRoot()
				: Path.of("").toAbsolutePath().normalize();
		return root.resolve(BROADCASTS_REL_PATH);
	}

	private Path resolveWorkingFnPath() {
		Path root = auConfigController != null
				? auConfigController.resolveContainerRoot()
				: Path.of("").toAbsolutePath().normalize();
		return root.resolve("AAU").resolve("script").resolve("working.fn");
	}

	private String generateBroadcastKey() {
		byte[] bytes = new byte[20];
		SECURE_RANDOM.nextBytes(bytes);
		return "fnpb_" + HexFormat.of().formatHex(bytes);
	}

	private String generateBroadcastId() {
		byte[] bytes = new byte[6];
		SECURE_RANDOM.nextBytes(bytes);
		return "pb_" + HexFormat.of().formatHex(bytes);
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> loadBroadcastsLocked() {
		Path file = resolveStoragePath();
		List<Map<String, Object>> out = new ArrayList<>();
		if (!Files.isRegularFile(file)) {
			return out;
		}
		try {
			String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
			if (raw.isEmpty()) {
				return out;
			}
			Object parsed = objectMapper.readValue(raw, Object.class);
			if (parsed instanceof List<?> list) {
				for (Object o : list) {
					if (o instanceof Map<?, ?> m) {
						out.add(normalizeStoredItem((Map<String, Object>) m));
					}
				}
			}
		} catch (Exception ignored) {
		}
		return out;
	}

	private void saveBroadcastsLocked(List<Map<String, Object>> items) throws Exception {
		Path file = resolveStoragePath();
		Files.createDirectories(file.getParent());
		String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(items);
		Files.writeString(file, json + "\n", StandardCharsets.UTF_8);
	}

	private Map<String, Object> normalizeStoredItem(Map<String, Object> raw) {
		Map<String, Object> m = new LinkedHashMap<>();
		String id = stringVal(raw.get("id"));
		if (id.isEmpty()) id = generateBroadcastId();
		String path = normalizeSubPath(stringVal(raw.get("path")));
		String name = stringVal(raw.get("name"));
		int nodeIdx = parseInt(raw.get("nodeIndex"), 1);
		if (nodeIdx < 1) nodeIdx = 1;
		String sourceType = stringVal(raw.get("sourceType")).toLowerCase(Locale.ROOT);
		if (!List.of("variable", "sensor", "signal").contains(sourceType)) {
			sourceType = "variable";
		}
		String target = normalizeTarget(sourceType, stringVal(raw.get("target")));
		String authMode = "api_key".equalsIgnoreCase(stringVal(raw.get("authMode"))) ? "api_key" : "anonymous";
		String apiKey = stringVal(raw.get("apiKey"));
		boolean enabled = raw.get("enabled") == null || Boolean.parseBoolean(String.valueOf(raw.get("enabled")));
		String createdAt = stringVal(raw.get("createdAt"));
		String updatedAt = stringVal(raw.get("updatedAt"));

		m.put("id", id);
		m.put("name", name);
		m.put("path", path);
		m.put("urlPath", path.isEmpty() ? "" : "/broadcast/" + path);
		m.put("nodeIndex", nodeIdx);
		m.put("sourceType", sourceType);
		m.put("target", target);
		m.put("authMode", authMode);
		m.put("apiKey", "api_key".equals(authMode) ? apiKey : "");
		m.put("enabled", enabled);
		m.put("createdAt", createdAt);
		m.put("updatedAt", updatedAt);
		return m;
	}

	private static String normalizeSubPath(String raw) {
		if (raw == null) return "";
		String s = raw.trim().toLowerCase(Locale.ROOT)
				.replace('\\', '/')
				.replaceAll("/{2,}", "/");
		while (s.startsWith("/")) s = s.substring(1);
		while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
		if (s.startsWith("broadcast/")) {
			s = s.substring("broadcast/".length());
		}
		return s;
	}

	private static String normalizeTarget(String sourceType, String rawTarget) {
		String t = rawTarget == null ? "" : rawTarget.trim();
		if (t.isEmpty()) return "";
		if ("variable".equals(sourceType)) {
			return t.startsWith("$") ? t : ("$" + t);
		}
		return t;
	}

	// --- Admin Management Endpoints (behind AuthFilter admin session) ---

	@GetMapping(value = "/api/au/public-broadcasts", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> listBroadcasts() {
		List<Map<String, Object>> items;
		synchronized (storeLock) {
			items = loadBroadcastsLocked();
		}
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("broadcasts", items);
		out.put("nodes", parseWorkingFnCatalog());
		out.put("auExposed", auConfigController != null && auConfigController.isExposeAu());
		out.put("auRunning", auConfigController != null && auConfigController.isLocalAuRunning());
		out.put("auPort", auConfigController != null ? auConfigController.getAuPort() : 10010);
		out.put("path", BROADCASTS_REL_PATH);
		return ResponseEntity.ok(out);
	}

	@PostMapping(value = "/api/au/public-broadcasts", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> saveBroadcast(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required."));
		}
		String reqId = stringVal(body.get("id"));
		String name = stringVal(body.get("name"));
		if (name.length() > 120) name = name.substring(0, 120);

		String path = normalizeSubPath(stringVal(body.get("path")));
		if (path.isEmpty() || path.contains("..") || !PATH_ALLOWED.matcher(path).matches()) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"error", "Broadcast path must be 1-100 lowercase characters using only a-z, 0-9, '-', '_', or '/' (e.g. temp)."
			));
		}

		int nodeIdx = parseInt(body.get("nodeIndex"), -1);
		if (nodeIdx < 1 || nodeIdx > 10000) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"error", "Node index must be a positive integer (e.g. 2)."
			));
		}

		String sourceType = stringVal(body.get("sourceType")).toLowerCase(Locale.ROOT);
		if (!List.of("variable", "sensor", "signal").contains(sourceType)) {
			sourceType = "variable";
		}
		String target = normalizeTarget(sourceType, stringVal(body.get("target")));
		if ("variable".equals(sourceType)) {
			if (!VAR_NAME_ALLOWED.matcher(target).matches()) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "Variable name must use letters, digits, or underscores (e.g. RES or $RES)."
				));
			}
		} else {
			if (!ELEMENT_NAME_ALLOWED.matcher(target).matches()) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "Sensor/signal name contains invalid characters or is empty."
				));
			}
		}

		String authMode = "api_key".equalsIgnoreCase(stringVal(body.get("authMode"))) ? "api_key" : "anonymous";
		String rawApiKey = stringVal(body.get("apiKey"));
		boolean enabled = body.get("enabled") == null || Boolean.parseBoolean(String.valueOf(body.get("enabled")));
		String nowIso = DateTimeFormatter.ISO_INSTANT.format(Instant.now());

		synchronized (storeLock) {
			List<Map<String, Object>> list = loadBroadcastsLocked();
			Map<String, Object> existing = null;
			for (Map<String, Object> it : list) {
				String itId = stringVal(it.get("id"));
				String itPath = stringVal(it.get("path"));
				if (!reqId.isEmpty() && itId.equals(reqId)) {
					existing = it;
				} else if (itPath.equalsIgnoreCase(path)) {
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"error", "Another broadcast is already using '/broadcast/" + path + "'."
					));
				}
			}

			String effectiveKey = "";
			if ("api_key".equals(authMode)) {
				if (!rawApiKey.isEmpty()) {
					if (rawApiKey.length() < 8 || rawApiKey.length() > 128) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "API key must be between 8 and 128 characters."
						));
					}
					effectiveKey = rawApiKey;
				} else if (existing != null && !stringVal(existing.get("apiKey")).isEmpty()) {
					effectiveKey = stringVal(existing.get("apiKey"));
				} else {
					effectiveKey = generateBroadcastKey();
				}
			}

			Map<String, Object> saved = new LinkedHashMap<>();
			saved.put("id", existing != null ? stringVal(existing.get("id")) : generateBroadcastId());
			saved.put("name", name.isEmpty() ? ("Node #" + nodeIdx + " " + target) : name);
			saved.put("path", path);
			saved.put("urlPath", "/broadcast/" + path);
			saved.put("nodeIndex", nodeIdx);
			saved.put("sourceType", sourceType);
			saved.put("target", target);
			saved.put("authMode", authMode);
			saved.put("apiKey", effectiveKey);
			saved.put("enabled", enabled);
			saved.put("createdAt", existing != null && !stringVal(existing.get("createdAt")).isEmpty()
					? stringVal(existing.get("createdAt")) : nowIso);
			saved.put("updatedAt", nowIso);

			if (existing != null) {
				int idx = list.indexOf(existing);
				list.set(idx, saved);
			} else {
				list.add(saved);
			}

			try {
				saveBroadcastsLocked(list);
			} catch (Exception e) {
				return ResponseEntity.status(500).body(Map.of(
						"ok", false,
						"error", "Failed to save broadcasts configuration: " + e.getMessage()
				));
			}

			if (monitorService != null) {
				monitorService.recordAdminAction("AU Public Broadcast Saved",
						"path=/broadcast/" + path + ", node=" + nodeIdx + ", target=" + target + ", auth=" + authMode + ", enabled=" + enabled);
			}
			return ResponseEntity.ok(Map.of("ok", true, "broadcast", saved));
		}
	}

	@DeleteMapping(value = "/api/au/public-broadcasts/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> deleteBroadcast(@PathVariable("id") String id) {
		String cleanId = stringVal(id);
		synchronized (storeLock) {
			List<Map<String, Object>> list = loadBroadcastsLocked();
			Map<String, Object> removed = null;
			for (int i = 0; i < list.size(); i++) {
				if (cleanId.equals(stringVal(list.get(i).get("id")))) {
					removed = list.remove(i);
					break;
				}
			}
			if (removed == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Broadcast not found."));
			}
			try {
				saveBroadcastsLocked(list);
			} catch (Exception e) {
				return ResponseEntity.status(500).body(Map.of(
						"ok", false,
						"error", "Failed to delete broadcast: " + e.getMessage()
				));
			}
			if (monitorService != null) {
				monitorService.recordAdminAction("AU Public Broadcast Deleted",
						"path=/broadcast/" + stringVal(removed.get("path")));
			}
			return ResponseEntity.ok(Map.of("ok", true));
		}
	}

	@PostMapping(value = "/api/au/public-broadcasts/{id}/regenerate-key", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> regenerateKey(@PathVariable("id") String id) {
		String cleanId = stringVal(id);
		synchronized (storeLock) {
			List<Map<String, Object>> list = loadBroadcastsLocked();
			Map<String, Object> target = null;
			for (Map<String, Object> it : list) {
				if (cleanId.equals(stringVal(it.get("id")))) {
					target = it;
					break;
				}
			}
			if (target == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Broadcast not found."));
			}
			String newKey = generateBroadcastKey();
			target.put("authMode", "api_key");
			target.put("apiKey", newKey);
			target.put("updatedAt", DateTimeFormatter.ISO_INSTANT.format(Instant.now()));
			try {
				saveBroadcastsLocked(list);
			} catch (Exception e) {
				return ResponseEntity.status(500).body(Map.of(
						"ok", false,
						"error", "Failed to save regenerated API key: " + e.getMessage()
				));
			}
			return ResponseEntity.ok(Map.of("ok", true, "broadcast", target, "apiKey", newKey));
		}
	}

	@PostMapping(value = "/api/au/public-broadcasts/{id}/test", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> testBroadcast(@PathVariable("id") String id) {
		Map<String, Object> item = findBroadcastById(id);
		if (item == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Broadcast not found."));
		}
		long t0 = System.currentTimeMillis();
		ReadOutcome outcome = executeBroadcastRead(item);
		long elapsed = System.currentTimeMillis() - t0;
		if (!outcome.ok()) {
			return ResponseEntity.status(outcome.status()).body(Map.of(
					"ok", false,
					"status", outcome.status(),
					"latencyMs", elapsed,
					"error", outcome.body()
			));
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"status", 200,
				"latencyMs", elapsed,
				"value", outcome.body()
		));
	}

	// --- Public Serving Endpoint (/broadcast/<subpath>) ---

	@GetMapping(value = "/broadcast/**", produces = MediaType.TEXT_PLAIN_VALUE)
	public ResponseEntity<String> servePublicBroadcast(HttpServletRequest request) {
		String uri = request.getRequestURI();
		String rawSubPath = uri != null && uri.startsWith("/broadcast/")
				? uri.substring("/broadcast/".length())
				: "";
		String subPath = normalizeSubPath(rawSubPath);
		if (subPath.isEmpty() || subPath.contains("..") || !PATH_ALLOWED.matcher(subPath).matches()) {
			return plainResponse(HttpStatus.NOT_FOUND, "Broadcast not found.");
		}

		Map<String, Object> item = findBroadcastByPath(subPath);
		if (item == null || !Boolean.TRUE.equals(item.get("enabled"))) {
			return plainResponse(HttpStatus.NOT_FOUND, "Broadcast '/broadcast/" + subPath + "' not found or disabled.");
		}

		if ("api_key".equals(stringVal(item.get("authMode")))) {
			String expectedKey = stringVal(item.get("apiKey"));
			String candidate = extractBroadcastApiKey(request);
			if (expectedKey.isEmpty() || candidate == null || !constantTimeEquals(expectedKey, candidate)) {
				return plainResponse(HttpStatus.UNAUTHORIZED, "Unauthorized: valid API key required.");
			}
		}

		ReadOutcome outcome = executeBroadcastRead(item);
		return plainResponse(HttpStatus.valueOf(outcome.status()), outcome.body());
	}

	private record ReadOutcome(boolean ok, int status, String body) {}

	private ReadOutcome executeBroadcastRead(Map<String, Object> item) {
		int nodeIdx = parseInt(item.get("nodeIndex"), 0);
		String sourceType = stringVal(item.get("sourceType"));
		String target = stringVal(item.get("target"));
		String cmd = buildAuReadCommand(nodeIdx, sourceType, target);
		if (cmd == null) {
			return new ReadOutcome(false, 400, "Invalid broadcast target configuration.");
		}
		if (auConfigController == null) {
			return new ReadOutcome(false, 503, "AU controller is unavailable.");
		}
		AuConfigController.AuCommandResult res = auConfigController.executeCommandInternal(cmd, false);
		if (!res.ok()) {
			return new ReadOutcome(false, res.status(), res.error());
		}
		String resp = res.response() == null ? "" : res.response().trim();
		if (resp.startsWith("Error:") || "--no result--".equalsIgnoreCase(resp)
				|| "--message not properly formated--".equalsIgnoreCase(resp)) {
			return new ReadOutcome(false, 502, "AU read failed: " + resp);
		}
		if ("(empty)".equals(resp)) {
			return new ReadOutcome(true, 200, "");
		}
		return new ReadOutcome(true, 200, resp);
	}

	private static String buildAuReadCommand(int nodeIdx, String sourceType, String rawTarget) {
		if (nodeIdx < 1) return null;
		String cleanType = sourceType == null ? "variable" : sourceType.trim().toLowerCase(Locale.ROOT);
		String target = normalizeTarget(cleanType, rawTarget);
		if ("variable".equals(cleanType)) {
			if (!VAR_NAME_ALLOWED.matcher(target).matches()) return null;
			return "read-var " + nodeIdx + " " + target;
		}
		if ("sensor".equals(cleanType)) {
			if (!ELEMENT_NAME_ALLOWED.matcher(target).matches()) return null;
			return "get-sensor-readings " + nodeIdx + " " + (target.contains(" ") ? ("\"" + target + "\"") : target);
		}
		if ("signal".equals(cleanType)) {
			if (!ELEMENT_NAME_ALLOWED.matcher(target).matches()) return null;
			return "get-signal-readings " + nodeIdx + " " + (target.contains(" ") ? ("\"" + target + "\"") : target);
		}
		return null;
	}

	private static ResponseEntity<String> plainResponse(HttpStatus status, String body) {
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(PLAIN_UTF8);
		headers.setCacheControl(CacheControl.noStore());
		return new ResponseEntity<>(body != null ? body : "", headers, status);
	}

	private Map<String, Object> findBroadcastByPath(String path) {
		synchronized (storeLock) {
			for (Map<String, Object> it : loadBroadcastsLocked()) {
				if (path.equalsIgnoreCase(stringVal(it.get("path")))) {
					return it;
				}
			}
		}
		return null;
	}

	private Map<String, Object> findBroadcastById(String id) {
		String cleanId = stringVal(id);
		synchronized (storeLock) {
			for (Map<String, Object> it : loadBroadcastsLocked()) {
				if (cleanId.equals(stringVal(it.get("id")))) {
					return it;
				}
			}
		}
		return null;
	}

	private static String extractBroadcastApiKey(HttpServletRequest request) {
		String header = request.getHeader("X-API-Key");
		if (header != null && !header.isBlank()) return header.trim();
		String fnHeader = request.getHeader("X-Forge-Node-Key");
		if (fnHeader != null && !fnHeader.isBlank()) return fnHeader.trim();
		String auth = request.getHeader("Authorization");
		if (auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
			String bearer = auth.substring(7).trim();
			if (!bearer.isEmpty()) return bearer;
		}
		String qp = request.getParameter("apiKey");
		if (qp != null && !qp.isBlank()) return qp.trim();
		String qk = request.getParameter("key");
		if (qk != null && !qk.isBlank()) return qk.trim();
		return null;
	}

	private static boolean constantTimeEquals(String a, String b) {
		return MessageDigest.isEqual(
				a.getBytes(StandardCharsets.UTF_8),
				b.getBytes(StandardCharsets.UTF_8)
		);
	}

	private List<Map<String, Object>> parseWorkingFnCatalog() {
		List<Map<String, Object>> nodesOut = new ArrayList<>();
		Path workingFn = resolveWorkingFnPath();
		if (!Files.isRegularFile(workingFn)) {
			return nodesOut;
		}
		try {
			String content = Files.readString(workingFn, StandardCharsets.UTF_8);
			String[] lines = content.split("\\R");
			int i = 0;
			while (i < lines.length) {
				String line = lines[i].trim();
				if (line.endsWith("{")) {
					String hdr = line.substring(0, line.length() - 1).trim();
					Matcher m = NODE_HEADER_PATTERN.matcher(hdr);
					if (m.matches()) {
						int nodeIdx = Integer.parseInt(m.group(1));
						String kind = m.group(2) != null ? m.group(2).toUpperCase(Locale.ROOT) : "";
						String nodeName = m.group(3) != null ? m.group(3).trim() : ("Node #" + nodeIdx);
						StringBuilder body = new StringBuilder();
						int depth = 1;
						i++;
						while (i < lines.length && depth > 0) {
							String bl = lines[i];
							for (int c = 0; c < bl.length(); c++) {
								char ch = bl.charAt(c);
								if (ch == '{') depth++;
								else if (ch == '}') depth--;
							}
							if (depth > 0) body.append(bl).append('\n');
							i++;
						}
						if (!"DELEGATE".equals(kind) && !"STREAM".equals(kind)) {
							nodesOut.add(extractNodeCatalogEntry(nodeIdx, nodeName, body.toString()));
						}
						continue;
					}
				}
				i++;
			}
		} catch (Exception ignored) {
		}
		return nodesOut;
	}

	private static Map<String, Object> extractNodeCatalogEntry(int nodeIdx, String nodeName, String body) {
		List<Map<String, String>> variables = new ArrayList<>();
		List<String> sensors = new ArrayList<>();
		List<String> signals = new ArrayList<>();

		String varsBlock = extractTag(body, "variables");
		if (varsBlock != null) {
			for (String raw : varsBlock.split("\\R")) {
				String clean = raw.trim();
				if (clean.isEmpty()) continue;
				Matcher vm = Pattern.compile("(?:global\\s+)?(int|float|double|string|array|fun)\\s+(\\$[A-Za-z0-9_]+)").matcher(clean);
				if (vm.find()) {
					variables.add(Map.of(
							"name", vm.group(2),
							"type", vm.group(1)
					));
				}
			}
		}

		String sensorsBlock = extractTag(body, "sensors");
		if (sensorsBlock != null) {
			for (String raw : sensorsBlock.split("\\R")) {
				String clean = raw.trim();
				if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("//")) continue;
				Matcher qm = Pattern.compile("\"([^\"]+)\"").matcher(clean);
				if (!qm.find()) continue;
				String elemName = qm.group(1).trim();
				if (clean.startsWith("sensor")) {
					sensors.add(elemName);
				} else if (clean.startsWith("signal")) {
					signals.add(elemName);
				}
			}
		}

		Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("nodeIndex", nodeIdx);
		entry.put("nodeName", nodeName);
		entry.put("variables", variables);
		entry.put("sensors", sensors);
		entry.put("signals", signals);
		return entry;
	}

	private static String extractTag(String text, String tag) {
		if (text == null) return null;
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = text.indexOf(open);
		int e = text.indexOf(close);
		if (b < 0 || e <= b) return null;
		return text.substring(b + open.length(), e);
	}

	private static String stringVal(Object obj) {
		return obj == null ? "" : String.valueOf(obj).trim();
	}

	private static int parseInt(Object obj, int fallback) {
		if (obj == null) return fallback;
		try {
			return Integer.parseInt(String.valueOf(obj).trim());
		} catch (Exception e) {
			return fallback;
		}
	}
}
