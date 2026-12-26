package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/delegate")
public class DelegateController {

	private static final long TOKEN_TTL_SECONDS = 24 * 60 * 60;
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final Pattern HEADER_PATTERN = Pattern.compile(
			"^([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[\\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\s*\\]\\s*\\)",
			Pattern.DOTALL
	);

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final Map<String, DelegateSession> sessions = new ConcurrentHashMap<>();
	private final Map<Integer, DelegateMqttBridge> bridges = new ConcurrentHashMap<>();
	private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
	private volatile Path extractedWorkerScript;
	private final StreamerController streamerController;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;

	public DelegateController(
			@org.springframework.beans.factory.annotation.Autowired(required = false)
			@org.springframework.context.annotation.Lazy
			StreamerController streamerController
	) {
		this.streamerController = streamerController;
	}

	private static final class DelegateSession {
		final String token;
		final int delegateIndex;
		final String topic;
		final String username;
		final boolean numpadOverride;
		volatile long expiresAt;

		DelegateSession(String token, int delegateIndex, String topic, String username) {
			this(token, delegateIndex, topic, username, false);
		}

		DelegateSession(String token, int delegateIndex, String topic, String username, boolean numpadOverride) {
			this.token = token;
			this.delegateIndex = delegateIndex;
			this.topic = topic;
			this.username = username;
			this.numpadOverride = numpadOverride;
			this.expiresAt = Instant.now().getEpochSecond() + TOKEN_TTL_SECONDS;
		}

		boolean isExpired() {
			return Instant.now().getEpochSecond() > expiresAt;
		}

		void touch() {
			this.expiresAt = Instant.now().getEpochSecond() + TOKEN_TTL_SECONDS;
		}
	}

	private static final class TargetNodeInfo {
		final int index;
		final String name;
		final String topic;
		final boolean isStream;
		final Map<String, String> varTypes = new LinkedHashMap<>();
		final Map<String, List<String>> arrayLiterals = new LinkedHashMap<>();
		final Set<String> switchVars = new LinkedHashSet<>();
		final Set<String> sensorVars = new LinkedHashSet<>();
		final Map<String, String> elementRoles = new LinkedHashMap<>();
		final Map<String, List<Map<String, String>>> listOptionsByVar = new LinkedHashMap<>();
		final Map<String, String> forceToProgVar = new LinkedHashMap<>();
		final Set<String> elementProgVars = new LinkedHashSet<>();
		final Map<String, String> elementLabels = new LinkedHashMap<>();
		final Map<String, Map<String, String>> streamControls = new LinkedHashMap<>();

		TargetNodeInfo(int index, String name, String topic, boolean isStream) {
			this.index = index;
			this.name = name;
			this.topic = topic;
			this.isStream = isStream;
		}
	}

	private static final class WritingEntry {
		final String type;
		final String ref;
		final List<String> refs;
		final String unit;
		final String label;

		WritingEntry(String type, String ref, List<String> refs, String unit, String label) {
			this.type = type;
			this.ref = ref;
			this.refs = refs;
			this.unit = unit;
			this.label = label;
		}
	}

	private static final class ReadingEntry {
		final boolean isGroup;
		final String ref;
		final List<String> refs;
		final String unit;
		final String label;

		ReadingEntry(boolean isGroup, String ref, List<String> refs, String unit, String label) {
			this.isGroup = isGroup;
			this.ref = ref;
			this.refs = refs;
			this.unit = unit;
			this.label = label;
		}
	}

	private record DelegateAccount(String username, String password) {}

	private static final class DelegateDef {
		final int index;
		final String name;
		final String topic;
		final int epoh;
		final String username;
		final String password;
		final List<DelegateAccount> accounts = new ArrayList<>();
		final List<String> readingRefs = new ArrayList<>();
		final List<ReadingEntry> readingEntries = new ArrayList<>();
		final List<WritingEntry> writingEntries = new ArrayList<>();
		final Map<String, String> writingRefTypes = new LinkedHashMap<>();
		final Map<String, String> itemUnits = new LinkedHashMap<>();
		final Map<String, String> itemLabels = new LinkedHashMap<>();
		final Map<String, List<String>> syncGroups = new LinkedHashMap<>();
		final Map<String, String> syncGroupLabels = new LinkedHashMap<>();
		final List<Map<String, Object>> items = new ArrayList<>();

		DelegateDef(int index, String name, String topic, int epoh, String username, String password, List<DelegateAccount> extraAccounts) {
			this.index = index;
			this.name = name;
			this.topic = topic;
			this.epoh = epoh;
			this.username = username;
			this.password = password;
			if (!username.isEmpty() && !password.isEmpty()) {
				this.accounts.add(new DelegateAccount(username, password));
			}
			if (extraAccounts != null) {
				for (DelegateAccount acc : extraAccounts) {
					if (acc != null && !acc.username().isEmpty() && !acc.password().isEmpty()) {
						boolean dup = this.accounts.stream().anyMatch(a -> a.username().equals(acc.username()));
						if (!dup) {
							this.accounts.add(acc);
						}
					}
				}
			}
		}

		boolean hasAccount(String u) {
			if (u == null || u.isEmpty()) return false;
			for (DelegateAccount acc : accounts) {
				if (acc.username().equals(u)) return true;
			}
			return false;
		}

		Map<String, Object> toPublicMap(String connectedStreamerUrl) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("index", index);
			m.put("name", name);
			m.put("topic", topic);
			m.put("epoh", epoh);
			m.put("streamerUrl", connectedStreamerUrl == null ? "" : connectedStreamerUrl);
			m.put("items", items);
			return m;
		}

		Map<String, Object> toPublicMap() {
			return toPublicMap("");
		}
	}

	private static final class MqttConnectionParams {
		String host = "127.0.0.1";
		int port = 8883;
		String user = "";
		String password = "";
		String caPath = "";
	}

	private final class DelegateMqttBridge {
		final int delegateIndex;
		final String topic;
		final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
		final Object writeLock = new Object();
		Process process;
		BufferedWriter stdinWriter;
		Thread readerThread;
		ScheduledFuture<?> pollFuture;
		volatile List<String> lastRequestedRefs = List.of();
		volatile int activeEpoh = 3;
		volatile boolean brokerExternal = false;

		DelegateMqttBridge(int delegateIndex, String topic) {
			this.delegateIndex = delegateIndex;
			this.topic = topic;
		}

		synchronized void addEmitter(SseEmitter emitter, DelegateDef def) {
			emitters.add(emitter);
			this.activeEpoh = Math.max(1, def.epoh);
			ensureConnected();
			startPollingIfNeeded();
			emitter.onCompletion(() -> removeEmitter(emitter));
			emitter.onTimeout(() -> removeEmitter(emitter));
			emitter.onError((e) -> removeEmitter(emitter));
			sendEventToEmitter(emitter, "connected", Map.of(
					"type", "connected",
					"topic", topic,
					"delegateIndex", delegateIndex
			));
			scheduler.schedule(() -> requestTelemetry(def), 250, TimeUnit.MILLISECONDS);
		}

		synchronized void removeEmitter(SseEmitter emitter) {
			emitters.remove(emitter);
			if (emitters.isEmpty()) {
				stop();
			}
		}

		synchronized void ensureConnected() {
			if (process != null && process.isAlive()) {
				return;
			}
			try {
				Path worker = resolveWorkerScript();
				MqttConnectionParams mqtt = resolveMqttParams();
				this.brokerExternal = !NetworkTrafficTracker.isInternalHost(mqtt.host);
				List<String> cmd = new ArrayList<>();
				cmd.add("python3");
				cmd.add("-u");
				cmd.add(worker.toAbsolutePath().toString());
				cmd.add("--host");
				cmd.add(mqtt.host);
				cmd.add("--port");
				cmd.add(String.valueOf(mqtt.port));
				cmd.add("--user");
				cmd.add(mqtt.user);
				cmd.add("--password");
				cmd.add(mqtt.password);
				cmd.add("--ca");
				cmd.add(mqtt.caPath);
				cmd.add("--topic");
				cmd.add(topic);

				ProcessBuilder pb = new ProcessBuilder(cmd);
				pb.redirectErrorStream(false);
				process = pb.start();
				stdinWriter = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));

				Process startedProc = process;
				readerThread = new Thread(() -> readWorkerLoop(startedProc), "delegate-mqtt-" + delegateIndex);
				readerThread.setDaemon(true);
				readerThread.start();
			} catch (Exception e) {
				broadcast("error", Map.of("type", "error", "error", "Failed to start MQTT worker: " + e.getMessage()));
			}
		}

		private void startPollingIfNeeded() {
			if (pollFuture != null && !pollFuture.isCancelled()) {
				return;
			}
			int period = Math.max(1, activeEpoh);
			pollFuture = scheduler.scheduleAtFixedRate(() -> {
				if (emitters.isEmpty()) {
					return;
				}
				DelegateDef latest = findDelegateByIndex(delegateIndex);
				if (latest != null) {
					requestTelemetry(latest);
				}
			}, period, period, TimeUnit.SECONDS);
		}

		void requestTelemetry(DelegateDef def) {
			List<String> refs = new ArrayList<>();
			Set<String> seenRefs = new LinkedHashSet<>();
			StringBuilder cmd = new StringBuilder();
			for (Map<String, Object> item : def.items) {
				appendTelemetryItem(item, seenRefs, refs, cmd);
			}
			if (cmd.length() > 0) {
				this.lastRequestedRefs = refs;
				publishLine(cmd.toString());
			}
		}

		@SuppressWarnings("unchecked")
		private void appendTelemetryItem(Map<String, Object> item, Set<String> seenRefs, List<String> refs, StringBuilder cmd) {
			Object subObj = item.get("subItems");
			if (subObj instanceof List) {
				for (Object sub : (List<?>) subObj) {
					if (sub instanceof Map) {
						appendTelemetryItem((Map<String, Object>) sub, seenRefs, refs, cmd);
					}
				}
				return;
			}
			if (!Boolean.TRUE.equals(item.get("readable"))) {
				return;
			}
			if (item.get("memberRefs") instanceof List<?> mList && !mList.isEmpty()) {
				for (Object mObj : mList) {
					if (mObj != null) {
						appendSingleTelemetryRef(String.valueOf(mObj).trim(), seenRefs, refs, cmd);
					}
				}
				if (item.get("companionRefs") instanceof List<?> cList) {
					for (Object cObj : cList) {
						if (cObj != null) {
							appendSingleTelemetryRef(String.valueOf(cObj).trim(), seenRefs, refs, cmd);
						}
					}
				}
				return;
			}
			Object refObj = item.get("ref");
			Object idObj = item.get("targetNodeId");
			Object varObj = item.get("varName");
			if (refObj == null || !(idObj instanceof Number) || varObj == null) {
				return;
			}
			String ref = String.valueOf(refObj);
			int targetId = ((Number) idObj).intValue();
			String varName = String.valueOf(varObj);
			if (seenRefs.add(ref)) {
				if (cmd.length() > 0) cmd.append(' ');
				cmd.append("TL_").append(targetId).append("_$").append(varName);
				refs.add(ref);
			}
			Object compObj = item.get("companionRef");
			if (compObj != null) {
				appendSingleTelemetryRef(String.valueOf(compObj).trim(), seenRefs, refs, cmd);
			}
		}

		private void appendSingleTelemetryRef(String rawRef, Set<String> seenRefs, List<String> refs, StringBuilder cmd) {
			int[] parsed = parseRef(rawRef);
			if (parsed != null && seenRefs.add(rawRef)) {
				String cleanVar = rawRef.substring(rawRef.indexOf('$', 1) + 1);
				if (cmd.length() > 0) cmd.append(' ');
				cmd.append("TL_").append(parsed[0]).append("_$").append(cleanVar);
				refs.add(rawRef);
			}
		}

		boolean publishLine(String payload) {
			ensureConnected();
			synchronized (writeLock) {
				if (stdinWriter == null || process == null || !process.isAlive()) {
					return false;
				}
				try {
					stdinWriter.write(payload);
					stdinWriter.newLine();
					stdinWriter.flush();
					if (brokerExternal && networkTrafficTracker != null) {
						networkTrafficTracker.recordTx(NetworkTrafficTracker.PART_MQTT_EXTERNAL, payload.getBytes(StandardCharsets.UTF_8).length + 16L, false);
					}
					return true;
				} catch (Exception e) {
					return false;
				}
			}
		}

		private void readWorkerLoop(Process proc) {
			try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = reader.readLine()) != null) {
					handleWorkerLine(line);
				}
			} catch (Exception ignored) {
			}
		}

		@SuppressWarnings("unchecked")
		private void handleWorkerLine(String line) {
			try {
				Map<String, Object> msg = objectMapper.readValue(line, Map.class);
				String type = String.valueOf(msg.getOrDefault("type", ""));
				if ("status".equals(type)) {
					broadcast("status", msg);
					return;
				}
				if ("message".equals(type)) {
					String payload = String.valueOf(msg.getOrDefault("payload", "")).trim();
					if (payload.isEmpty()) {
						return;
					}
					if (brokerExternal && networkTrafficTracker != null) {
						networkTrafficTracker.recordRx(NetworkTrafficTracker.PART_MQTT_EXTERNAL, payload.getBytes(StandardCharsets.UTF_8).length + 16L, false);
					}
					if (payload.contains("RD_")) {
						Map<String, String> values = parseRdResponses(payload, lastRequestedRefs);
						if (!values.isEmpty()) {
							broadcast("telemetry", Map.of(
									"type", "telemetry",
									"values", values,
									"raw", payload
							));
						}
					}
				}
			} catch (Exception ignored) {
			}
		}

		private Map<String, String> parseRdResponses(String payload, List<String> requestedRefs) {
			Map<String, String> values = new LinkedHashMap<>();
			String[] tokens = payload.trim().split("\\s+");
			List<String> rdTokens = new ArrayList<>();
			for (String tok : tokens) {
				if (tok.startsWith("RD_")) {
					rdTokens.add(tok);
				}
			}
			for (int i = 0; i < rdTokens.size() && i < requestedRefs.size(); i++) {
				String rd = rdTokens.get(i);
				String[] parts = rd.split("_", 3);
				if (parts.length == 3) {
					values.put(requestedRefs.get(i), parts[2]);
				}
			}
			return values;
		}

		private void broadcast(String eventName, Object data) {
			for (SseEmitter emitter : emitters) {
				sendEventToEmitter(emitter, eventName, data);
			}
		}

		private void sendEventToEmitter(SseEmitter emitter, String eventName, Object data) {
			try {
				String json = objectMapper.writeValueAsString(data);
				emitter.send(SseEmitter.event().name(eventName).data(json));
			} catch (Exception e) {
				emitters.remove(emitter);
			}
		}

		synchronized void stop() {
			if (pollFuture != null) {
				pollFuture.cancel(true);
				pollFuture = null;
			}
			if (process != null && process.isAlive()) {
				process.destroy();
			}
			process = null;
			stdinWriter = null;
		}
	}

	@PreDestroy
	public void shutdown() {
		for (DelegateMqttBridge b : bridges.values()) {
			b.stop();
		}
		bridges.clear();
		scheduler.shutdownNow();
	}

	@PostMapping(value = "/login", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> login(
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String username = stringVal(body.get("username"));
		String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
		String requestedTopic = stringVal(body.get("topic"));
		String requestedName = stringVal(body.get("delegateName"));
		String delegateFilter = !requestedTopic.isEmpty() ? requestedTopic : requestedName;
		Integer requestedNodeId = null;
		if (body.get("nodeId") != null) {
			try {
				requestedNodeId = Integer.parseInt(String.valueOf(body.get("nodeId")).trim());
			} catch (NumberFormatException ignored) {
			}
		}

		if (username.isEmpty() || password.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username and password are required"));
		}

		List<DelegateDef> delegates = parseDelegatesFromWorkingFn();
		DelegateDef matched = null;
		DelegateAccount matchedAccount = null;
		for (DelegateDef d : delegates) {
			if (requestedNodeId != null && d.index != requestedNodeId) {
				continue;
			}
			if (!delegateFilter.isEmpty() && !d.topic.equals(delegateFilter) && !d.name.equals(delegateFilter)) {
				continue;
			}
			for (DelegateAccount acc : d.accounts) {
				if (acc.username().equals(username) && verifyDelegatePassword(password, acc.password())) {
					matched = d;
					matchedAccount = acc;
					break;
				}
			}
			if (matched != null) {
				break;
			}
		}

		if (matched == null || matchedAccount == null) {
			if (monitorService != null) {
				monitorService.recordEvent(
						"Delegate Login Failed",
						username,
						"filter=" + (delegateFilter.isEmpty() ? "(any)" : delegateFilter),
						MonitorService.detectDelegateSource(request, "DELEGATE"),
						request
				);
			}
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid delegate credentials"));
		}

		byte[] raw = new byte[32];
		SECURE_RANDOM.nextBytes(raw);
		String token = "fnd_" + HexFormat.of().formatHex(raw);
		sessions.put(token, new DelegateSession(token, matched.index, matched.topic, matchedAccount.username()));

		if (monitorService != null && monitorService.isDelegateMonitored("delegate:" + matched.index)) {
			monitorService.recordEvent(
					"User Access Delegate",
					matchedAccount.username(),
					"delegate=\"" + matched.name + "\" (node=" + matched.index + ", topic=\"" + matched.topic + "\"), user=\"" + matchedAccount.username() + "\"",
					MonitorService.detectDelegateSource(request, "DELEGATE"),
					request
			);
		}

		String sUrl = streamerController != null ? streamerController.getConnectedStreamerUrl() : "";
		Map<String, Object> delegateMap = matched.toPublicMap(sUrl);
		String hash = ContentHashUtils.canonicalJsonSha256(delegateMap);
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"token", token,
				"username", matchedAccount.username(),
				"hash", hash,
				"delegate", delegateMap
		));
	}

	@PostMapping(value = "/logout", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request) {
		String token = extractBearerToken(request, null);
		if (token != null) {
			DelegateSession removed = sessions.remove(token);
			if (removed != null && monitorService != null && monitorService.isDelegateMonitored("delegate:" + removed.delegateIndex)) {
				monitorService.recordEvent(
						"Delegate Logged Out",
						removed.username,
						"delegateNode=" + removed.delegateIndex + ", topic=\"" + removed.topic + "\", user=\"" + removed.username + "\"",
						MonitorService.detectDelegateSource(request, "DELEGATE"),
						request
				);
			}
		}
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@GetMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getConfig(
			HttpServletRequest request,
			@RequestParam(value = "knownHash", required = false) String knownHash,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		DelegateSession session = requireSession(request, null);
		if (session == null) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		DelegateDef def = findDelegateByIndex(session.delegateIndex);
		if (def == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Delegate node not found in working.fn"));
		}
		if (!session.numpadOverride && !def.hasAccount(session.username)) {
			sessions.remove(extractBearerToken(request, null));
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "User access revoked"));
		}
		String sUrl = streamerController != null ? streamerController.getConnectedStreamerUrl() : "";
		Map<String, Object> delegateMap = def.toPublicMap(sUrl);
		String hash = ContentHashUtils.canonicalJsonSha256(delegateMap);
		if (!ignoreCache && ContentHashUtils.hashMatches(hash, knownHash)) {
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"unchanged", true,
					"hash", hash
			));
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"unchanged", false,
				"hash", hash,
				"delegate", delegateMap
		));
	}

	@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<SseEmitter> stream(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		DelegateSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(401).build();
		}
		DelegateDef def = findDelegateByIndex(session.delegateIndex);
		if (def == null) {
			return ResponseEntity.status(404).build();
		}
		SseEmitter emitter = new SseEmitter(0L);
		DelegateMqttBridge bridge = bridges.computeIfAbsent(def.index, idx -> new DelegateMqttBridge(idx, def.topic));
		bridge.addEmitter(emitter, def);
		return ResponseEntity.ok(emitter);
	}

	@PostMapping(value = "/read", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> triggerRead(HttpServletRequest request) {
		DelegateSession session = requireSession(request, null);
		if (session == null) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		DelegateDef def = findDelegateByIndex(session.delegateIndex);
		if (def == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Delegate node not found"));
		}
		DelegateMqttBridge bridge = bridges.computeIfAbsent(def.index, idx -> new DelegateMqttBridge(idx, def.topic));
		bridge.requestTelemetry(def);
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@PostMapping(value = "/write", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> writeVariable(
			HttpServletRequest request,
			@RequestBody(required = false) Map<String, Object> body) {
		DelegateSession session = requireSession(request, null);
		if (session == null) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String ref = stringVal(body.get("ref"));
		if (ref.isEmpty() || !body.containsKey("value") || body.get("value") == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Both 'ref' and 'value' are required"));
		}
		String value = String.valueOf(body.get("value")).trim();

		DelegateDef def = findDelegateByIndex(session.delegateIndex);
		if (def == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Delegate node not found"));
		}
		List<String> targetRefs = def.syncGroups.containsKey(ref)
				? def.syncGroups.get(ref)
				: List.of(ref);
		if (targetRefs.isEmpty()) {
			if (monitorService != null && monitorService.isDelegateMonitored("delegate:" + def.index)) {
				monitorService.recordEvent("Delegate Unauthorized Action", session.username,
						"delegate=\"" + def.name + "\" (node=" + def.index + "), user=\"" + session.username + "\", blocked=" + ref,
						MonitorService.detectDelegateSource(request, "DELEGATE"), request);
			}
			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Variable is not permitted in <writing>"));
		}

		List<String> riCommands = new ArrayList<>();
		for (String targetRef : targetRefs) {
			if (!def.writingRefTypes.containsKey(targetRef)) {
				if (monitorService != null && monitorService.isDelegateMonitored("delegate:" + def.index)) {
					monitorService.recordEvent("Delegate Unauthorized Action", session.username,
							"delegate=\"" + def.name + "\" (node=" + def.index + "), user=\"" + session.username + "\", blocked=" + targetRef,
							MonitorService.detectDelegateSource(request, "DELEGATE"), request);
				}
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Variable is not permitted in <writing>"));
			}
			for (Map<String, Object> item : def.items) {
				if (isNonWritableItemMatch(item, targetRef)) {
					if (monitorService != null && monitorService.isDelegateMonitored("delegate:" + def.index)) {
						monitorService.recordEvent("Delegate Unauthorized Action", session.username,
								"delegate=\"" + def.name + "\" (node=" + def.index + "), user=\"" + session.username + "\", blockedProg=" + targetRef,
								MonitorService.detectDelegateSource(request, "DELEGATE"), request);
					}
					return ResponseEntity.status(403).body(Map.of(
							"ok", false,
							"error", "Only force variables can be written by a delegate; programmable variables are controlled by programs."
					));
				}
			}
			int[] parsed = parseRef(targetRef);
			if (parsed == null) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid variable reference: " + targetRef));
			}
			String varName = targetRef.substring(targetRef.indexOf('$', 1) + 1);
			riCommands.add("RI_" + parsed[0] + "_$" + varName + "_" + value);
		}

		String combinedCommand = String.join(" ", riCommands);
		DelegateMqttBridge bridge = bridges.computeIfAbsent(def.index, idx -> new DelegateMqttBridge(idx, def.topic));
		boolean sent = bridge.publishLine(combinedCommand);
		if (!sent) {
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "Failed to publish to MQTT broker"));
		}
		if (monitorService != null && monitorService.isDelegateMonitored("delegate:" + def.index)) {
			monitorService.recordEvent("Delegate Command Executed", session.username,
					"delegate=\"" + def.name + "\" (node=" + def.index + "), user=\"" + session.username + "\", cmd=" + ref + "=" + value,
					MonitorService.detectDelegateSource(request, "DELEGATE"), request);
		}
		scheduler.schedule(() -> bridge.requestTelemetry(def), 250, TimeUnit.MILLISECONDS);
		return ResponseEntity.ok(Map.of("ok", true, "command", combinedCommand, "commands", riCommands));
	}

	private DelegateSession requireSession(HttpServletRequest request, String queryToken) {
		String token = extractBearerToken(request, queryToken);
		if (token == null || token.isBlank()) {
			return null;
		}
		DelegateSession session = sessions.get(token);
		if (session == null) {
			return null;
		}
		if (session.isExpired()) {
			sessions.remove(token);
			return null;
		}
		session.touch();
		return session;
	}

	private String extractBearerToken(HttpServletRequest request, String queryToken) {
		String auth = request.getHeader("Authorization");
		if (auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
			String b = auth.substring(7).trim();
			if (!b.isEmpty()) {
				return b;
			}
		}
		if (queryToken != null && !queryToken.isBlank()) {
			return queryToken.trim();
		}
		return null;
	}

	private boolean verifyDelegatePassword(String rawPassword, String storedPassword) {
		String stored = storedPassword.trim();
		if (stored.matches("(?i)^[0-9a-f]{64}$")) {
			String hashed = sha256Hex(rawPassword);
			return MessageDigest.isEqual(
					hashed.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
					stored.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
			);
		}
		return MessageDigest.isEqual(
				rawPassword.getBytes(StandardCharsets.UTF_8),
				stored.getBytes(StandardCharsets.UTF_8)
		);
	}

	private String sha256Hex(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (Exception e) {
			return "";
		}
	}

	List<Map<String, Object>> listPublicDelegates() {
		String sUrl = streamerController != null ? streamerController.getConnectedStreamerUrl() : "";
		List<Map<String, Object>> out = new ArrayList<>();
		for (DelegateDef d : parseDelegatesFromWorkingFn()) {
			out.add(d.toPublicMap(sUrl));
		}
		return out;
	}

	Map<String, Object> findPublicDelegateByIndex(int index) {
		DelegateDef d = findDelegateByIndex(index);
		if (d == null) {
			return null;
		}
		String sUrl = streamerController != null ? streamerController.getConnectedStreamerUrl() : "";
		return d.toPublicMap(sUrl);
	}

	Map<String, Object> issueNumpadOverrideLogin(int delegateIndex, String actorSubject) {
		DelegateDef d = findDelegateByIndex(delegateIndex);
		if (d == null) {
			return null;
		}
		byte[] raw = new byte[32];
		SECURE_RANDOM.nextBytes(raw);
		String token = "fnd_" + HexFormat.of().formatHex(raw);
		String actor = (actorSubject == null || actorSubject.isBlank()) ? "numpad" : actorSubject;
		sessions.put(token, new DelegateSession(token, d.index, d.topic, actor, true));
		String sUrl = streamerController != null ? streamerController.getConnectedStreamerUrl() : "";
		Map<String, Object> delegateMap = d.toPublicMap(sUrl);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("token", token);
		res.put("username", actor);
		res.put("hash", ContentHashUtils.canonicalJsonSha256(delegateMap));
		res.put("delegate", delegateMap);
		return res;
	}

	static final class DelegateWritePlan {
		final boolean allowed;
		final int status;
		final String error;
		final String topic;
		final String combinedCommand;
		final List<String> commands;

		DelegateWritePlan(boolean allowed, int status, String error, String topic, String combinedCommand, List<String> commands) {
			this.allowed = allowed;
			this.status = status;
			this.error = error;
			this.topic = topic;
			this.combinedCommand = combinedCommand;
			this.commands = commands;
		}
	}

	DelegateWritePlan buildDelegateWritePlan(int delegateIndex, String ref, String value) {
		DelegateDef def = findDelegateByIndex(delegateIndex);
		if (def == null) {
			return new DelegateWritePlan(false, 404, "Delegate node not found", "", "", List.of());
		}
		List<String> targetRefs = def.syncGroups.containsKey(ref)
				? def.syncGroups.get(ref)
				: List.of(ref);
		if (targetRefs.isEmpty()) {
			return new DelegateWritePlan(false, 403, "Variable is not permitted in <writing>", def.topic, "", List.of());
		}
		List<String> riCommands = new ArrayList<>();
		for (String targetRef : targetRefs) {
			if (!def.writingRefTypes.containsKey(targetRef)) {
				return new DelegateWritePlan(false, 403, "Variable is not permitted in <writing>", def.topic, "", List.of());
			}
			for (Map<String, Object> item : def.items) {
				if (isNonWritableItemMatch(item, targetRef)) {
					return new DelegateWritePlan(
							false,
							403,
							"Only force variables can be written by a delegate; programmable variables and sensors are read-only.",
							def.topic,
							"",
							List.of()
					);
				}
			}
			int[] parsed = parseRef(targetRef);
			if (parsed == null) {
				return new DelegateWritePlan(false, 400, "Invalid variable reference: " + targetRef, def.topic, "", List.of());
			}
			String varName = targetRef.substring(targetRef.indexOf('$', 1) + 1);
			riCommands.add("RI_" + parsed[0] + "_$" + varName + "_" + value);
		}
		return new DelegateWritePlan(true, 200, "", def.topic, String.join(" ", riCommands), riCommands);
	}

	private DelegateDef findDelegateByIndex(int index) {
		for (DelegateDef d : parseDelegatesFromWorkingFn()) {
			if (d.index == index) {
				return d;
			}
		}
		return null;
	}

	private List<DelegateDef> parseDelegatesFromWorkingFn() {
		Path workingFn = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (!Files.isRegularFile(workingFn)) {
			return List.of();
		}
		String content;
		try {
			content = Files.readString(workingFn, StandardCharsets.UTF_8);
		} catch (Exception e) {
			return List.of();
		}

		Map<Integer, TargetNodeInfo> targetNodes = new LinkedHashMap<>();
		List<DelegateDef> delegates = new ArrayList<>();

		String[] units = content.split("\\}");
		for (String rawUnit : units) {
			String unit = rawUnit.trim();
			if (unit.isEmpty()) {
				continue;
			}
			int braceIdx = unit.indexOf('{');
			if (braceIdx < 0) {
				continue;
			}
			String header = unit.substring(0, braceIdx).trim();
			Matcher hm = HEADER_PATTERN.matcher(header);
			if (!hm.find()) {
				continue;
			}
			int idx = Integer.parseInt(hm.group(1));
			String name = hm.group(2);
			String topic = hm.group(3);
			String type = hm.group(4);

			if ("DELEGATE".equals(type)) {
				String meta = extractTag(unit, "meta");
				int epoh = 3;
				String username = "";
				String password = "";
				List<DelegateAccount> extraAccounts = new ArrayList<>();
				Map<String, List<String>> parsedSyncGroups = new LinkedHashMap<>();
				Map<String, String> parsedSyncGroupLabels = new LinkedHashMap<>();
				if (meta != null) {
					for (String mLine : meta.split("\\R")) {
						String line = mLine.trim();
						if (line.startsWith("epoh")) {
							Matcher nm = Pattern.compile("[0-9]+").matcher(line);
							if (nm.find()) {
								epoh = Math.max(1, Integer.parseInt(nm.group()));
							}
						} else if (line.startsWith("username") && line.contains("=")) {
							username = unquote(line.substring(line.indexOf('=') + 1).trim());
						} else if (line.startsWith("password") && line.contains("=")) {
							password = unquote(line.substring(line.indexOf('=') + 1).trim());
						} else if (line.startsWith("user") && !line.contains("=")) {
							Matcher uM = Pattern.compile("^user\\s+\"([^\"]+)\"\\s+\"([^\"]*)\"\\s*$").matcher(line);
							if (uM.matches()) {
								extraAccounts.add(new DelegateAccount(uM.group(1).trim(), uM.group(2).trim()));
							}
						} else if (line.startsWith("array")) {
							Matcher sgM = Pattern.compile("^array\\s+(\\$[A-Za-z0-9_]+)\\s*=\\s*\\[([^\\]]*)\\](?:\\s+\"([^\"]*)\")?\\s*$").matcher(line);
							if (sgM.matches()) {
								String sgName = sgM.group(1).trim();
								List<String> members = new ArrayList<>();
								for (String rawM : sgM.group(2).split(",")) {
									String trimmedM = rawM.trim();
									if (!trimmedM.isEmpty()) members.add(trimmedM);
								}
								if (!members.isEmpty()) {
									parsedSyncGroups.put(sgName, members);
									if (sgM.group(3) != null && !sgM.group(3).trim().isEmpty()) {
										parsedSyncGroupLabels.put(sgName, sgM.group(3).trim());
									}
								}
							}
						}
					}
				}

				DelegateDef def = new DelegateDef(idx, name, topic, epoh, username, password, extraAccounts);
				def.syncGroups.putAll(parsedSyncGroups);
				def.syncGroupLabels.putAll(parsedSyncGroupLabels);
				String reading = extractTag(unit, "reading");
				if (reading != null) {
					for (String rLine : reading.split("\\R")) {
						String line = rLine.trim();
						if (line.isEmpty()) {
							continue;
						}
						String[] ulMeta = extractUnitAndLabel(line);
						String stripped = ulMeta[0];
						String cleanRead = stripped.replaceAll("\\s+", " ").trim();
						Matcher arrReadM = Pattern.compile("^array\\s*\\[([^\\]]*)\\]\\s*$").matcher(cleanRead);
						if (arrReadM.matches()) {
							List<String> groupRefs = new ArrayList<>();
							for (String rawRef : arrReadM.group(1).split(",")) {
								String trimmed = rawRef.trim();
								if (!trimmed.isEmpty()) {
									groupRefs.add(trimmed);
								}
							}
							if (!groupRefs.isEmpty()) {
								String normRef = "[" + String.join(", ", groupRefs) + "]";
								def.readingEntries.add(new ReadingEntry(true, normRef, groupRefs, ulMeta[1], ulMeta[2]));
								for (String gr : groupRefs) {
									def.readingRefs.add(gr);
								}
							}
							continue;
						}
						String[] toks = stripped.split("\\s+");
						if (toks.length == 1 && !toks[0].isBlank()) {
							String ref = toks[0].trim();
							def.readingRefs.add(ref);
							def.readingEntries.add(new ReadingEntry(false, ref, List.of(ref), ulMeta[1], ulMeta[2]));
							if (!ulMeta[1].isEmpty()) def.itemUnits.putIfAbsent(ref, ulMeta[1]);
							if (!ulMeta[2].isEmpty()) def.itemLabels.putIfAbsent(ref, ulMeta[2]);
						} else {
							for (String tok : toks) {
								if (!tok.isBlank()) {
									String ref = tok.trim();
									def.readingRefs.add(ref);
									def.readingEntries.add(new ReadingEntry(false, ref, List.of(ref), "", ""));
								}
							}
						}
					}
				}
				String writing = extractTag(unit, "writing");
				if (writing != null) {
					for (String wLine : writing.split("\\R")) {
						String line = wLine.trim();
						if (line.isEmpty()) {
							continue;
						}
						String[] ulMeta = extractUnitAndLabel(line);
						String clean = ulMeta[0].replaceAll("\\s+", " ").trim();
						if (clean.isEmpty()) {
							continue;
						}
						Matcher arrM = Pattern.compile("^array\\s*\\[([^\\]]*)\\]\\s*$").matcher(clean);
						if (arrM.matches()) {
							List<String> groupRefs = new ArrayList<>();
							for (String rawRef : arrM.group(1).split(",")) {
								String trimmed = rawRef.trim();
								if (!trimmed.isEmpty()) {
									groupRefs.add(trimmed);
								}
							}
							if (!groupRefs.isEmpty()) {
								String normRef = "[" + String.join(", ", groupRefs) + "]";
								def.writingEntries.add(new WritingEntry("array", normRef, groupRefs, ulMeta[1], ulMeta[2]));
								for (String memberRef : groupRefs) {
									if (def.syncGroups.containsKey(memberRef)) {
										for (String syncM : def.syncGroups.get(memberRef)) {
											def.writingRefTypes.putIfAbsent(syncM, "string");
										}
									} else {
										def.writingRefTypes.putIfAbsent(memberRef, "string");
									}
								}
							}
							continue;
						}
						String[] parts = clean.split(" ");
						String ref = null;
						String wType = "string";
						if (parts.length >= 2) {
							wType = parts[0].trim();
							ref = parts[1].trim();
						} else if (parts[0].startsWith("$")) {
							ref = parts[0].trim();
						}
						if (ref != null) {
							def.writingEntries.add(new WritingEntry(wType, ref, List.of(ref), ulMeta[1], ulMeta[2]));
							if (def.syncGroups.containsKey(ref)) {
								for (String syncM : def.syncGroups.get(ref)) {
									def.writingRefTypes.putIfAbsent(syncM, "string");
								}
							} else {
								def.writingRefTypes.put(ref, wType);
							}
							if (!ulMeta[1].isEmpty()) def.itemUnits.put(ref, ulMeta[1]);
							if (!ulMeta[2].isEmpty()) def.itemLabels.put(ref, ulMeta[2]);
						}
					}
				}
				delegates.add(def);
			} else {
				boolean isStream = "STREAM".equals(type);
				TargetNodeInfo info = new TargetNodeInfo(idx, name, topic, isStream);
				if (isStream) {
					String meta = extractTag(unit, "meta");
					if (meta != null) {
						for (String rawLine : meta.split("\\R")) {
							String line = rawLine.trim();
							if (!line.startsWith("$")) continue;
							String[] parts = line.split("\\s+");
							if (parts.length >= 2) {
								String cVar = parts[0].trim();
								String cMode = parts[1].trim().toLowerCase(Locale.ROOT).startsWith("continu") ? "continuous" : "once";
								String cExt = parts.length >= 3 ? parts[2].trim() : ".bin";
								info.varTypes.put(cVar, "int");
								info.streamControls.put(cVar, Map.of("mode", cMode, "extension", cExt));
							}
						}
					}
					targetNodes.put(idx, info);
					continue;
				}
				String vars = extractTag(unit, "variables");
				if (vars != null) {
					for (String vLine : vars.split("\\R")) {
						String clean = vLine.trim();
						if (clean.isEmpty()) {
							continue;
						}
						Matcher vm = Pattern.compile("(?:global\\s+)?(int|float|double|string|array|fun)\\s+(\\$[A-Za-z0-9_]+)").matcher(clean);
						if (vm.find()) {
							String vType = vm.group(1);
							String vName = vm.group(2);
							info.varTypes.put(vName, vType);
							if ("array".equals(vType)) {
								int lb = clean.indexOf('[');
								int rb = clean.lastIndexOf(']');
								if (lb >= 0 && rb > lb) {
									String inner = clean.substring(lb + 1, rb).trim();
									List<String> arrItems = new ArrayList<>();
									if (!inner.isEmpty()) {
										for (String part : inner.split(",")) {
											String itemVal = unquote(part.trim());
											if (!itemVal.isEmpty()) {
												Matcher rangeM = Pattern.compile("^([0-9]+)\\s*-\\s*([0-9]+)$").matcher(itemVal);
												if (rangeM.matches()) {
													int startNum = Integer.parseInt(rangeM.group(1));
													int endNum = Integer.parseInt(rangeM.group(2));
													if (endNum >= startNum && (endNum - startNum) <= 2000) {
														for (int rv = startNum; rv <= endNum; rv++) {
															arrItems.add(String.valueOf(rv));
														}
														continue;
													}
												}
												arrItems.add(itemVal);
											}
										}
									}
									info.arrayLiterals.put(vName, arrItems);
								}
							}
						}
					}
				}
				String elements = extractTag(unit, "elements");
				if (elements != null) {
					for (String eLine : elements.split("\\R")) {
						String clean = eLine.trim();
						if (clean.isEmpty()) {
							continue;
						}
						String elemDisplayName = "";
						Matcher qNameM = Pattern.compile("\"([^\"]+)\"").matcher(clean);
						if (qNameM.find()) {
							elemDisplayName = qNameM.group(1).trim();
						}
						List<String> eVars = new ArrayList<>();
						Matcher refM = Pattern.compile("\\$[A-Za-z0-9_]+").matcher(clean);
						while (refM.find()) {
							eVars.add(refM.group());
						}
						if (clean.startsWith("switch")) {
							if (eVars.size() >= 1) {
								info.switchVars.add(eVars.get(0));
								info.elementRoles.put(eVars.get(0), "switch");
								info.elementProgVars.add(eVars.get(0));
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(0), elemDisplayName);
							}
							if (eVars.size() >= 2) {
								info.elementRoles.put(eVars.get(1), "switch_force");
								if (!eVars.get(1).equals(eVars.get(0))) {
									info.forceToProgVar.put(eVars.get(1), eVars.get(0));
								}
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(1), elemDisplayName);
							}
						} else if (clean.startsWith("trigger")) {
							if (eVars.size() >= 1) {
								info.elementRoles.put(eVars.get(0), "trigger");
								info.elementProgVars.add(eVars.get(0));
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(0), elemDisplayName);
							}
							if (eVars.size() >= 2) {
								info.elementRoles.put(eVars.get(1), "trigger_force");
								if (!eVars.get(1).equals(eVars.get(0))) {
									info.forceToProgVar.put(eVars.get(1), eVars.get(0));
								}
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(1), elemDisplayName);
							}
						} else if (clean.startsWith("list")) {
							List<String> idxVals = eVars.size() >= 1 ? info.arrayLiterals.getOrDefault(eVars.get(0), List.of()) : List.of();
							List<String> lblVals = eVars.size() >= 2 ? info.arrayLiterals.getOrDefault(eVars.get(1), List.of()) : List.of();
							int optCount = Math.max(idxVals.size(), lblVals.size());
							List<Map<String, String>> opts = new ArrayList<>();
							for (int oi = 0; oi < optCount; oi++) {
								String val = oi < idxVals.size() ? idxVals.get(oi) : String.valueOf(oi);
								String lbl = oi < lblVals.size() ? lblVals.get(oi) : val;
								opts.add(Map.of("value", val, "label", lbl));
							}
							if (eVars.size() >= 3) {
								info.elementRoles.put(eVars.get(2), "list");
								info.elementProgVars.add(eVars.get(2));
								if (!opts.isEmpty()) {
									info.listOptionsByVar.put(eVars.get(2), opts);
								}
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(2), elemDisplayName);
							}
							if (eVars.size() >= 4) {
								info.elementRoles.put(eVars.get(3), "list_force");
								if (!eVars.get(3).equals(eVars.get(2))) {
									info.forceToProgVar.put(eVars.get(3), eVars.get(2));
								}
								if (!opts.isEmpty()) {
									info.listOptionsByVar.put(eVars.get(3), opts);
								}
								if (!elemDisplayName.isEmpty()) info.elementLabels.putIfAbsent(eVars.get(3), elemDisplayName);
							}
						}
					}
				}
				String sensors = extractTag(unit, "sensors");
				if (sensors != null) {
					for (String sLine : sensors.split("\\R")) {
						String clean = sLine.trim().replaceAll(";+$", "").trim();
						if (clean.isEmpty()) {
							continue;
						}
						String sensorDisplayName = "";
						Matcher qNameM = Pattern.compile("\"([^\"]+)\"").matcher(clean);
						if (qNameM.find()) {
							sensorDisplayName = qNameM.group(1).trim();
						}
						if (clean.startsWith("signal")) {
							Matcher sm = Pattern.compile("^signal\\s*\\(\\s*\"[^\"]*\"\\s*,\\s*[^,]+\\s*,\\s*(\\$[A-Za-z0-9_]+)\\s*\\)").matcher(clean);
							if (sm.find()) {
								String sigVar = sm.group(1).trim();
								info.sensorVars.add(sigVar);
								if (!sensorDisplayName.isEmpty()) {
									info.elementLabels.putIfAbsent(sigVar, sensorDisplayName);
								}
								continue;
							}
						} else if (clean.startsWith("sensor")) {
							Matcher sm = Pattern.compile("^sensor\\s*\\(\\s*\"[^\"]*\"\\s*,\\s*[^,]+\\s*,\\s*[^,]+\\s*,\\s*(\\$[A-Za-z0-9_]+)\\s*\\)").matcher(clean);
							if (sm.find()) {
								String resVar = sm.group(1).trim();
								info.sensorVars.add(resVar);
								if (!sensorDisplayName.isEmpty()) {
									info.elementLabels.putIfAbsent(resVar, sensorDisplayName);
								}
								continue;
							}
						}
						Matcher refM = Pattern.compile("\\$[A-Za-z0-9_]+").matcher(clean);
						while (refM.find()) {
							info.sensorVars.add(refM.group());
						}
					}
				}
				targetNodes.put(idx, info);
			}
		}

		for (DelegateDef def : delegates) {
			Set<String> emittedWritingRefs = new LinkedHashSet<>();

			for (ReadingEntry rEntry : def.readingEntries) {
				if (rEntry.isGroup) {
					List<Map<String, Object>> subItems = new ArrayList<>();
					String firstNodeName = "";
					for (String memberRef : rEntry.refs) {
						String subLabel = def.itemLabels.getOrDefault(memberRef, "");
						String subUnit = def.itemUnits.getOrDefault(memberRef, rEntry.unit);
						Map<String, Object> sub = buildDelegateItem(
								memberRef,
								null,
								subLabel,
								subUnit,
								true,
								false,
								targetNodes
						);
						if (sub != null) {
							subItems.add(sub);
							if (firstNodeName.isEmpty()) {
								firstNodeName = String.valueOf(sub.getOrDefault("targetNodeName", ""));
							}
						}
					}
					if (!subItems.isEmpty()) {
						Map<String, Object> groupItem = new LinkedHashMap<>();
						groupItem.put("ref", "reading_group:" + rEntry.ref);
						groupItem.put("targetNodeId", 0);
						groupItem.put("targetNodeName", firstNodeName);
						groupItem.put("varName", rEntry.ref);
						groupItem.put("label", rEntry.label.isEmpty() ? "Sensor Group" : rEntry.label);
						groupItem.put("unit", rEntry.unit);
						groupItem.put("dataType", "array");
						groupItem.put("readable", true);
						groupItem.put("writable", false);
						groupItem.put("kind", "group");
						groupItem.put("role", "group");
						groupItem.put("subItems", subItems);
						def.items.add(groupItem);
					}
					continue;
				}
				String ref = rEntry.ref;
				if (def.writingRefTypes.containsKey(ref)) {
					continue;
				}
				Map<String, Object> item = buildDelegateItem(
						ref,
						null,
						def.itemLabels.getOrDefault(ref, ""),
						def.itemUnits.getOrDefault(ref, ""),
						true,
						false,
						targetNodes
				);
				if (item != null) {
					def.items.add(item);
				}
			}

			for (WritingEntry entry : def.writingEntries) {
				if ("array".equals(entry.type) && entry.ref.startsWith("[")) {
					List<Map<String, Object>> subItems = new ArrayList<>();
					String firstNodeName = "";
					for (String memberRef : entry.refs) {
						String resolvedSubLabel = def.itemLabels.getOrDefault(
								memberRef,
								def.syncGroupLabels.getOrDefault(memberRef, "")
						);
						Map<String, Object> sub = def.syncGroups.containsKey(memberRef)
								? buildSyncGroupItem(
										memberRef,
										def.syncGroups.get(memberRef),
										resolvedSubLabel,
										def.itemUnits.getOrDefault(memberRef, ""),
										targetNodes
								)
								: buildDelegateItem(
										memberRef,
										null,
										resolvedSubLabel,
										def.itemUnits.getOrDefault(memberRef, ""),
										true,
										true,
										targetNodes
								);
						if (sub != null) {
							subItems.add(sub);
							emittedWritingRefs.add(memberRef);
							if (def.syncGroups.containsKey(memberRef)) {
								emittedWritingRefs.addAll(def.syncGroups.get(memberRef));
							}
							if (firstNodeName.isEmpty()) {
								firstNodeName = String.valueOf(sub.getOrDefault("targetNodeName", ""));
							}
						}
					}
					if (!subItems.isEmpty()) {
						boolean anyWritableSub = false;
						for (Map<String, Object> sub : subItems) {
							if (Boolean.TRUE.equals(sub.get("writable"))) {
								anyWritableSub = true;
								break;
							}
						}
						Map<String, Object> groupItem = new LinkedHashMap<>();
						groupItem.put("ref", "group:" + entry.ref);
						groupItem.put("targetNodeId", 0);
						groupItem.put("targetNodeName", firstNodeName);
						groupItem.put("varName", entry.ref);
						groupItem.put("label", entry.label.isEmpty() ? (anyWritableSub ? "Control Group" : "Sensor Group") : entry.label);
						groupItem.put("unit", entry.unit);
						groupItem.put("dataType", "array");
						groupItem.put("readable", true);
						groupItem.put("writable", anyWritableSub);
						groupItem.put("kind", "group");
						groupItem.put("role", "group");
						groupItem.put("subItems", subItems);
						def.items.add(groupItem);
					}
				} else if (def.syncGroups.containsKey(entry.ref) && !emittedWritingRefs.contains(entry.ref)) {
					String resolvedLabel = (entry.label != null && !entry.label.isEmpty())
							? entry.label
							: def.syncGroupLabels.getOrDefault(entry.ref, "");
					Map<String, Object> syncItem = buildSyncGroupItem(
							entry.ref,
							def.syncGroups.get(entry.ref),
							resolvedLabel,
							entry.unit,
							targetNodes
					);
					if (syncItem != null) {
						def.items.add(syncItem);
						emittedWritingRefs.add(entry.ref);
						emittedWritingRefs.addAll(def.syncGroups.get(entry.ref));
					}
				} else if (!emittedWritingRefs.contains(entry.ref)) {
					Map<String, Object> item = buildDelegateItem(
							entry.ref,
							entry.type,
							entry.label,
							entry.unit,
							true,
							true,
							targetNodes
					);
					if (item != null) {
						def.items.add(item);
						emittedWritingRefs.add(entry.ref);
					}
				}
			}
		}

		return delegates;
	}

	@SuppressWarnings("unchecked")
	private boolean isNonWritableItemMatch(Map<String, Object> item, String ref) {
		Object subObj = item.get("subItems");
		if (subObj instanceof List) {
			for (Object sub : (List<?>) subObj) {
				if (sub instanceof Map && isNonWritableItemMatch((Map<String, Object>) sub, ref)) {
					return true;
				}
			}
			return false;
		}
		return ref.equals(item.get("ref")) && Boolean.FALSE.equals(item.get("writable"));
	}

	private Map<String, Object> buildDelegateItem(
			String ref,
			String declaredType,
			String labelOverride,
			String unitOverride,
			boolean readable,
			boolean allowWrite,
			Map<Integer, TargetNodeInfo> targetNodes) {
		int[] parsed = parseRef(ref);
		if (parsed == null) {
			return null;
		}
		int targetId = parsed[0];
		String varWithDollar = ref.substring(ref.indexOf('$', 1));
		String varName = varWithDollar.substring(1);
		TargetNodeInfo target = targetNodes.get(targetId);

		boolean isSensor = target != null && target.sensorVars.contains(varWithDollar);
		boolean isProgVar = target != null && target.elementProgVars.contains(varWithDollar);
		boolean writable = allowWrite;
		if (writable && (isProgVar || isSensor)) {
			writable = false;
		}
		String dataType = (declaredType != null && !declaredType.isBlank())
				? declaredType
				: (target != null ? target.varTypes.getOrDefault(varWithDollar, "string") : "string");

		String kind = "sensor";
		if (target != null && target.isStream) {
			kind = "stream";
		} else if (isSensor) {
			kind = "sensor";
		} else if (target != null && target.switchVars.contains(varWithDollar)) {
			kind = "switch";
		} else if (writable) {
			String lower = varName.toLowerCase(Locale.ROOT);
			if ("int".equals(dataType) && (lower.contains("switch") || lower.contains("light") || lower.contains("relay") || lower.contains("power") || lower.contains("led"))) {
				kind = "switch";
			} else {
				kind = "control";
			}
		}

		String role = target != null ? target.elementRoles.getOrDefault(varWithDollar, "") : "";
		if (target != null && target.isStream) {
			role = "stream";
		} else if (isSensor) {
			role = "sensor";
		} else if (role.isEmpty()) {
			if (writable) {
				role = "fun".equals(dataType) ? "fun" : "variable";
			} else {
				role = "sensor";
			}
		}

		String elementLabel = target != null ? target.elementLabels.getOrDefault(varWithDollar, "") : "";
		String effectiveLabel = (labelOverride != null && !labelOverride.isEmpty())
				? labelOverride
				: (!elementLabel.isEmpty() ? elementLabel : formatFriendlyLabel(varName));

		Map<String, Object> item = new LinkedHashMap<>();
		item.put("ref", ref);
		item.put("targetNodeId", targetId);
		item.put("targetNodeName", target != null ? target.name : ("Node " + targetId));
		item.put("varName", varName);
		item.put("label", effectiveLabel);
		item.put("unit", unitOverride == null ? "" : unitOverride);
		item.put("dataType", dataType);
		item.put("readable", readable);
		item.put("writable", writable);
		item.put("kind", kind);
		item.put("role", role);
		if (target != null && target.forceToProgVar.containsKey(varWithDollar)) {
			item.put("companionRef", "$" + targetId + target.forceToProgVar.get(varWithDollar));
		}
		if (target != null && target.listOptionsByVar.containsKey(varWithDollar)) {
			item.put("options", target.listOptionsByVar.get(varWithDollar));
		}
		if (target != null && target.isStream) {
			Map<String, String> sc = target.streamControls.get(varWithDollar);
			item.put("streamTopic", target.topic);
			item.put("streamMode", sc != null ? sc.getOrDefault("mode", "once") : "once");
			item.put("streamExtension", sc != null ? sc.getOrDefault("extension", ".bin") : ".bin");
			item.put("streamerUrl", streamerController != null ? streamerController.getConnectedStreamerUrl() : "");
		}
		return item;
	}

	private Map<String, Object> buildSyncGroupItem(
			String groupName,
			List<String> memberRefs,
			String labelOverride,
			String unitOverride,
			Map<Integer, TargetNodeInfo> targetNodes) {
		if (memberRefs == null || memberRefs.isEmpty()) {
			return null;
		}
		Map<String, Object> template = null;
		List<String> validMembers = new ArrayList<>();
		List<String> companionRefs = new ArrayList<>();
		boolean allWritable = true;

		for (String mRef : memberRefs) {
			Map<String, Object> sub = buildDelegateItem(mRef, null, labelOverride, unitOverride, true, true, targetNodes);
			if (sub == null) continue;
			validMembers.add(mRef);
			if (Boolean.FALSE.equals(sub.get("writable"))) {
				allWritable = false;
			}
			Object compObj = sub.get("companionRef");
			if (compObj != null) {
				String compStr = String.valueOf(compObj).trim();
				if (!compStr.isEmpty() && !companionRefs.contains(compStr)) {
					companionRefs.add(compStr);
				}
			}
			if (template == null) {
				template = sub;
			}
		}
		if (template == null || validMembers.isEmpty()) {
			return null;
		}

		String cleanGroupVar = groupName.startsWith("$") ? groupName.substring(1) : groupName;
		Map<String, Object> synced = new LinkedHashMap<>(template);
		synced.put("ref", groupName);
		synced.put("syncGroup", true);
		synced.put("memberRefs", validMembers);
		if (!companionRefs.isEmpty()) {
			synced.put("companionRefs", companionRefs);
		}
		synced.put("targetNodeId", 0);
		synced.put("targetNodeName", validMembers.size() + " synced nodes");
		synced.put("varName", cleanGroupVar);
		synced.put("label", (labelOverride != null && !labelOverride.isEmpty())
				? labelOverride
				: formatFriendlyLabel(cleanGroupVar));
		synced.put("unit", unitOverride == null ? "" : unitOverride);
		synced.put("writable", allWritable);
		return synced;
	}

	private String[] extractUnitAndLabel(String rawLine) {
		List<String> quoted = new ArrayList<>();
		Matcher qm = Pattern.compile("\"([^\"]*)\"").matcher(rawLine);
		while (qm.find()) {
			quoted.add(qm.group(1));
		}
		String stripped = rawLine.replaceAll("\"[^\"]*\"", "").trim();
		String unit = "";
		String label = "";
		if (quoted.size() >= 2) {
			unit = quoted.get(0);
			label = quoted.get(1);
		} else if (quoted.size() == 1) {
			label = quoted.get(0);
		}
		return new String[]{stripped, unit, label};
	}

	private String formatFriendlyLabel(String raw) {
		if (raw == null || raw.isBlank()) {
			return "Item";
		}
		String spaced = raw
				.replace('_', ' ')
				.replaceAll("([a-z])([A-Z])", "$1 $2")
				.replaceAll("([A-Za-z])([0-9])", "$1 $2")
				.trim();
		if (spaced.isEmpty()) {
			return raw;
		}
		return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	private int[] parseRef(String ref) {
		Matcher m = Pattern.compile("^\\$([0-9]+)\\$([A-Za-z0-9_]+)$").matcher(ref);
		if (!m.matches()) {
			return null;
		}
		return new int[]{Integer.parseInt(m.group(1))};
	}

	private String extractTag(String unit, String tag) {
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = unit.indexOf(open);
		int e = unit.indexOf(close);
		if (b < 0 || e < 0 || e <= b + open.length()) {
			return null;
		}
		return unit.substring(b + open.length(), e);
	}

	private String unquote(String val) {
		if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
			return val.substring(1, val.length() - 1);
		}
		return val;
	}

	private synchronized Path resolveWorkerScript() throws Exception {
		if (extractedWorkerScript != null && Files.isRegularFile(extractedWorkerScript)) {
			return extractedWorkerScript;
		}
		Path temp = Files.createTempFile("forge-node-delegate-worker-", ".py");
		ClassPathResource res = new ClassPathResource("delegate_mqtt_worker.py");
		try (InputStream in = res.getInputStream()) {
			Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
		}
		temp.toFile().deleteOnExit();
		extractedWorkerScript = temp;
		return temp;
	}

	private MqttConnectionParams resolveMqttParams() {
		MqttConnectionParams params = new MqttConnectionParams();
		Path root = resolveProjectRoot();

		Path aauConf = root.resolve("AAU").resolve("configuration.conf");
		if (Files.isRegularFile(aauConf)) {
			Map<String, String> map = parseKeyValues(aauConf);
			if (!stringVal(map.get("address")).isEmpty()) params.host = map.get("address");
			if (!stringVal(map.get("port")).isEmpty()) {
				try { params.port = Integer.parseInt(map.get("port")); } catch (NumberFormatException ignored) {}
			}
			if (!stringVal(map.get("user")).isEmpty()) params.user = map.get("user");
			if (!stringVal(map.get("password")).isEmpty()) params.password = map.get("password");
			if (!stringVal(map.get("certificate")).isEmpty()) params.caPath = map.get("certificate");
		}

		Path monitorConf = root.resolve("UI/forge-node/src/main/resources/static/mqtt-monitor/mqtt.conf");
		if (Files.isRegularFile(monitorConf)) {
			Map<String, String> map = parseKeyValues(monitorConf);
			if (!stringVal(map.get("ip")).isEmpty()) params.host = map.get("ip");
			if (!stringVal(map.get("port")).isEmpty()) {
				try { params.port = Integer.parseInt(map.get("port")); } catch (NumberFormatException ignored) {}
			}
			if (!stringVal(map.get("username")).isEmpty()) params.user = map.get("username");
			if (!stringVal(map.get("password")).isEmpty()) params.password = map.get("password");
			if (!stringVal(map.get("ca_cert_path")).isEmpty()) params.caPath = map.get("ca_cert_path");
		}

		if (params.caPath.isEmpty()) {
			Path sharedCa = root.resolve("SHARED").resolve("ca.crt");
			if (Files.isRegularFile(sharedCa)) {
				params.caPath = sharedCa.toAbsolutePath().normalize().toString();
			}
		}
		return params;
	}

	private Map<String, String> parseKeyValues(Path path) {
		Map<String, String> map = new LinkedHashMap<>();
		try {
			for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
				String line = raw.trim();
				if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
					continue;
				}
				int eq = line.indexOf('=');
				String k = line.substring(0, eq).trim();
				String v = unquote(line.substring(eq + 1).trim());
				map.put(k, v);
			}
		} catch (Exception ignored) {
		}
		return map;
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

	private String stringVal(Object val) {
		return val == null ? "" : String.valueOf(val).trim();
	}
}
