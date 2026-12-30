package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Public mobile API for FN Delegate Android 2D Visual viewers.
 * Exempted by AuthFilter (/api/delegate/**); requires per-widget credentials
 * (blank username or password disables login completely) and restricts writes
 * exclusively to forceVar variables defined on interactive controls in the visual.
 */
@RestController
@RequestMapping("/api/delegate/visual")
public class DelegateVisualController {

	private static final long SESSION_TTL_MILLIS = TimeUnit.DAYS.toMillis(30);
	private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final Pattern NODE_HEADER_PATTERN = Pattern.compile(
			"^([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[([^\\]]+)\\]\\s*\\)\\s*\\{");
	private static final Pattern VAR_NAME_PATTERN = Pattern.compile("^\\$?[A-Za-z0-9_]+$");

	private final Visualization2dController visualization2dController;
	private final ObjectMapper objectMapper = new ObjectMapper();
	private final ConcurrentHashMap<String, VisualSession> sessions = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, VisualMqttBridge> bridgesByWidgetId = new ConcurrentHashMap<>();
	private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
		Thread t = new Thread(r, "fn-delegate-visual-sched");
		t.setDaemon(true);
		return t;
	});
	private volatile Path extractedWorkerScript;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;

	public DelegateVisualController(Visualization2dController visualization2dController) {
		this.visualization2dController = visualization2dController;
	}

	@PreDestroy
	public void shutdown() {
		for (VisualMqttBridge bridge : bridgesByWidgetId.values()) {
			bridge.stop();
		}
		bridgesByWidgetId.clear();
		sessions.clear();
		scheduler.shutdownNow();
	}

	private static final class VisualSession {
		final String token;
		final String widgetId;
		final String setName;
		final String username;
		final boolean numpadOverride;
		volatile long lastAccessMillis;

		VisualSession(String token, String widgetId, String setName, String username) {
			this(token, widgetId, setName, username, false);
		}

		VisualSession(String token, String widgetId, String setName, String username, boolean numpadOverride) {
			this.token = token;
			this.widgetId = widgetId;
			this.setName = setName;
			this.username = username;
			this.numpadOverride = numpadOverride;
			this.lastAccessMillis = System.currentTimeMillis();
		}
	}

	private static final class MqttConnectionParams {
		String host = "127.0.0.1";
		int port = 8883;
		String user = "";
		String password = "";
		String caPath = "";
	}

	static final class WorkingNode {
		int index;
		String name;
		String topic;
		String type;
		int epoh = 5;
		final Map<String, String> variables = new LinkedHashMap<>();
		final Map<String, String> varTypes = new LinkedHashMap<>();
		final List<WorkingSensor> sensors = new ArrayList<>();
		final List<WorkingElement> elements = new ArrayList<>();
	}

	static final class WorkingSensor {
		String senType;
		String name;
		int index;
		String readings;
	}

	static final class WorkingElement {
		String elType;
		String name;
		int index;
		String value;
		String force;
		String listValues;
		String listNames;
		String state;
	}

	private final class VisualMqttBridge {
		final String widgetId;
		final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
		final ConcurrentHashMap<String, String> liveVarValues = new ConcurrentHashMap<>();
		final ConcurrentHashMap<String, Map<String, Object>> topicActivity = new ConcurrentHashMap<>();
		final Object processLock = new Object();

		volatile Map<Integer, WorkingNode> nodeByIndex = Collections.emptyMap();
		volatile Map<String, WorkingNode> nodeByTopic = Collections.emptyMap();
		volatile Set<Integer> referencedNodes = Collections.emptySet();
		volatile List<String> subscribedTopics = List.of("admin");
		volatile String topicsSignature = "";

		Process process;
		BufferedWriter stdinWriter;
		Thread readerThread;
		volatile boolean connected = false;
		volatile boolean brokerExternal = false;
		volatile Integer lastAdminQueryNodeIndex = null;
		ScheduledFuture<?> pollTask;

		VisualMqttBridge(String widgetId) {
			this.widgetId = widgetId;
		}

		void updateContext(Map<String, Object> widget, Map<Integer, WorkingNode> nodes) {
			Map<Integer, WorkingNode> byIdx = new LinkedHashMap<>(nodes);
			Map<String, WorkingNode> byTopic = new LinkedHashMap<>();
			for (WorkingNode n : byIdx.values()) {
				if (n.topic != null && !n.topic.isEmpty()) {
					byTopic.put(n.topic, n);
				}
			}
			Set<Integer> refs = collectReferencedNodeIndices(widget);
			Set<String> topics = new LinkedHashSet<>();
			topics.add("admin");
			for (Integer idx : refs) {
				WorkingNode n = byIdx.get(idx);
				if (n != null && n.topic != null && !n.topic.isEmpty()) {
					topics.add(n.topic);
				}
			}
			// Seed initial script defaults without overwriting live values
			for (Integer idx : refs) {
				WorkingNode n = byIdx.get(idx);
				if (n == null) continue;
				for (Map.Entry<String, String> e : n.variables.entrySet()) {
					String key = idx + ":" + normalizeVarKey(e.getKey());
					liveVarValues.putIfAbsent(key, e.getValue());
				}
			}

			List<String> topicList = new ArrayList<>(topics);
			Collections.sort(topicList);
			String newSig = String.join(",", topicList);

			this.nodeByIndex = byIdx;
			this.nodeByTopic = byTopic;
			this.referencedNodes = refs;
			boolean topicsChanged = !newSig.equals(this.topicsSignature);
			this.subscribedTopics = topicList;
			this.topicsSignature = newSig;

			if (topicsChanged && process != null && process.isAlive()) {
				restartProcess();
			}
		}

		synchronized void addEmitter(SseEmitter emitter, Map<String, Object> widget, Map<Integer, WorkingNode> nodes) {
			updateContext(widget, nodes);
			emitters.add(emitter);
			emitter.onCompletion(() -> removeEmitter(emitter));
			emitter.onTimeout(() -> removeEmitter(emitter));
			emitter.onError(ex -> removeEmitter(emitter));

			ensureStarted();

			Map<String, Object> snap = new LinkedHashMap<>();
			snap.put("type", "snapshot");
			snap.put("mqttConnected", connected);
			snap.put("values", new LinkedHashMap<>(liveVarValues));
			snap.put("topics", new LinkedHashMap<>(topicActivity));
			sendEventToEmitter(emitter, "snapshot", snap);

			scheduler.schedule(this::requestReferencedReads, 300, TimeUnit.MILLISECONDS);
		}

		synchronized void removeEmitter(SseEmitter emitter) {
			emitters.remove(emitter);
			if (emitters.isEmpty()) {
				stop();
			}
		}

		synchronized void ensureStarted() {
			if (process != null && process.isAlive()) {
				return;
			}
			startProcess();
		}

		synchronized void restartProcess() {
			stopProcessOnly();
			startProcess();
		}

		private void startProcess() {
			try {
				MqttConnectionParams params = resolveMqttParams();
				this.brokerExternal = !NetworkTrafficTracker.isInternalHost(params.host);
				Path script = resolveWorkerScript();
				List<String> topics = subscribedTopics.isEmpty() ? List.of("admin") : subscribedTopics;

				List<String> cmd = new ArrayList<>();
				cmd.add("python3");
				cmd.add("-u");
				cmd.add(script.toAbsolutePath().toString());
				cmd.add("--host");
				cmd.add(params.host);
				cmd.add("--port");
				cmd.add(String.valueOf(params.port));
				cmd.add("--topics");
				cmd.add(String.join(",", topics));
				if (!params.user.isEmpty()) {
					cmd.add("--user");
					cmd.add(params.user);
					cmd.add("--password");
					cmd.add(params.password);
				}
				if (!params.caPath.isEmpty()) {
					cmd.add("--ca");
					cmd.add(params.caPath);
				}

				ProcessBuilder pb = new ProcessBuilder(cmd);
				pb.redirectErrorStream(true);
				Process proc = pb.start();
				this.process = proc;
				this.stdinWriter = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
				this.connected = false;

				Thread rt = new Thread(() -> readLoop(proc), "fn-visual-mqtt-" + widgetId);
				rt.setDaemon(true);
				this.readerThread = rt;
				rt.start();

				if (pollTask != null) {
					pollTask.cancel(false);
				}
				pollTask = scheduler.scheduleAtFixedRate(this::pollIfSubscribed, 5, 5, TimeUnit.SECONDS);
			} catch (Exception e) {
				connected = false;
				broadcast("status", Map.of("type", "status", "connected", false, "error", String.valueOf(e.getMessage())));
			}
		}

		private void pollIfSubscribed() {
			if (!emitters.isEmpty() && connected) {
				requestReferencedReads();
			}
		}

		synchronized void stop() {
			if (pollTask != null) {
				pollTask.cancel(false);
				pollTask = null;
			}
			stopProcessOnly();
		}

		private void stopProcessOnly() {
			connected = false;
			if (stdinWriter != null) {
				try { stdinWriter.close(); } catch (Exception ignored) {}
				stdinWriter = null;
			}
			if (process != null) {
				process.destroy();
				try {
					if (!process.waitFor(800, TimeUnit.MILLISECONDS)) {
						process.destroyForcibly();
					}
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
				}
				process = null;
			}
		}

		boolean publish(String targetTopic, String payload) {
			ensureStarted();
			synchronized (processLock) {
				if (stdinWriter == null || process == null || !process.isAlive()) {
					return false;
				}
				try {
					Map<String, String> msg = new LinkedHashMap<>();
					msg.put("topic", targetTopic);
					msg.put("payload", payload);
					stdinWriter.write(objectMapper.writeValueAsString(msg));
					stdinWriter.newLine();
					stdinWriter.flush();
					if (brokerExternal && networkTrafficTracker != null && payload != null) {
						networkTrafficTracker.recordTx(NetworkTrafficTracker.PART_MQTT_EXTERNAL, payload.getBytes(StandardCharsets.UTF_8).length + 16L, false);
					}
					return true;
				} catch (Exception e) {
					return false;
				}
			}
		}

		void requestReferencedReads() {
			List<Integer> list = new ArrayList<>();
			for (Integer idx : referencedNodes) {
				WorkingNode n = nodeByIndex.get(idx);
				if (n != null && ("DELEGATE".equals(n.type) || "STREAM".equals(n.type))) {
					continue;
				}
				list.add(idx);
			}
			if (list.isEmpty()) {
				return;
			}
			for (int i = 0; i < list.size(); i++) {
				final int nodeIdx = list.get(i);
				scheduler.schedule(() -> {
					if (!emitters.isEmpty()) {
						lastAdminQueryNodeIndex = nodeIdx;
						publish("admin", "readVariables(" + nodeIdx + ")");
					}
				}, i * 140L, TimeUnit.MILLISECONDS);
			}
		}

		void recordLocalWrite(int nodeIndex, String varKey, String val) {
			String cleanVal = "null".equalsIgnoreCase(val) ? "" : val;
			String mapKey = nodeIndex + ":" + varKey;
			String prevVal = liveVarValues.put(mapKey, cleanVal);
			if (cleanVal.equals(prevVal)) {
				return;
			}
			String nowStr = LocalTime.now().format(TIME_FMT);
			Map<String, Object> ev = new LinkedHashMap<>();
			ev.put("type", "telemetry");
			ev.put("nodeIndex", nodeIndex);
			ev.put("varName", varKey);
			ev.put("value", cleanVal);
			ev.put("updatedAt", nowStr);
			broadcast("telemetry", ev);
		}

		private void readLoop(Process proc) {
			try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = br.readLine()) != null) {
					String trimmed = line.trim();
					if (trimmed.isEmpty()) continue;
					if (!trimmed.startsWith("{")) continue;
					try {
						@SuppressWarnings("unchecked")
						Map<String, Object> obj = objectMapper.readValue(trimmed, Map.class);
						String type = stringVal(obj.get("type"));
						if ("status".equals(type)) {
							boolean isConn = Boolean.TRUE.equals(obj.get("connected"));
							this.connected = isConn;
							broadcast("status", Map.of("type", "status", "connected", isConn));
							if (isConn) {
								scheduler.schedule(this::requestReferencedReads, 200, TimeUnit.MILLISECONDS);
							}
						} else if ("message".equals(type)) {
							handleIncomingMqtt(stringVal(obj.get("topic")), stringVal(obj.get("payload")));
						}
					} catch (Exception ignored) {
					}
				}
			} catch (Exception ignored) {
			} finally {
				this.connected = false;
			}
		}

		private void handleIncomingMqtt(String topic, String payload) {
			if (payload.isEmpty()) {
				return;
			}
			if (brokerExternal && networkTrafficTracker != null) {
				networkTrafficTracker.recordRx(NetworkTrafficTracker.PART_MQTT_EXTERNAL, payload.getBytes(StandardCharsets.UTF_8).length + 16L, false);
			}
			String nowStr = LocalTime.now().format(TIME_FMT);
			Map<String, Object> act = topicActivity.compute(topic, (k, existing) -> {
				int prev = existing != null && existing.get("count") instanceof Number n ? n.intValue() : 0;
				Map<String, Object> m = new LinkedHashMap<>();
				m.put("count", prev + 1);
				m.put("updatedAt", nowStr);
				return m;
			});
			broadcast("topic", Map.of(
					"type", "topic",
					"topic", topic,
					"count", act.get("count"),
					"updatedAt", nowStr));

			WorkingNode targetNode = nodeByTopic.get(topic);

			if ("admin".equals(topic)) {
				if (payload.startsWith("--response--")) {
					String inner = payload
							.replaceFirst("^--response--", "")
							.replaceFirst("--end response--\\s*$", "")
							.trim();
					Integer activeIdx = lastAdminQueryNodeIndex;
					if (activeIdx != null && inner.contains("$") && inner.contains("=")) {
						for (String rawLine : inner.split("\\R")) {
							String clean = rawLine.trim().replaceAll("\\s+", " ");
							int eq = clean.indexOf('=');
							if (eq < 0) continue;
							Matcher vm = Pattern.compile("\\$[A-Za-z0-9_]+").matcher(clean.substring(0, eq));
							if (!vm.find()) continue;
							String vName = vm.group();
							String vVal = unquote(clean.substring(eq + 1).trim());
							if ("null".equalsIgnoreCase(vVal)) vVal = "";
							recordLocalWrite(activeIdx, vName, vVal);
						}
					}
				} else if (payload.contains("readVariables(")) {
					Matcher m = Pattern.compile("readVariables\\s*\\(\\s*([0-9]+)\\s*\\)").matcher(payload);
					if (m.find()) {
						lastAdminQueryNodeIndex = Integer.parseInt(m.group(1));
					}
				} else if (payload.contains("writeVar(")) {
					Matcher m = Pattern.compile("writeVar\\s*\\(\\s*([0-9]+)\\s*,\\s*(\\$[A-Za-z0-9_]+)\\s*,\\s*([^)]+)\\)").matcher(payload);
					if (m.find()) {
						int nIdx = Integer.parseInt(m.group(1));
						String vName = m.group(2).trim();
						String vVal = unquote(m.group(3).trim());
						if ("null".equalsIgnoreCase(vVal)) vVal = "";
						recordLocalWrite(nIdx, vName, vVal);
					}
				}
			}

			String[] tokens = payload.split("\\s+");
			for (String tok : tokens) {
				if (tok.isEmpty()) continue;
				if (tok.startsWith("RI_")) {
					int firstU = tok.indexOf('_');
					int secondU = tok.indexOf('_', firstU + 1);
					if (secondU > firstU) {
						try {
							int reqNodeIdx = Integer.parseInt(tok.substring(firstU + 1, secondU));
							String rest = tok.substring(secondU + 1);
							int thirdU = rest.indexOf('_');
							if (thirdU > 0) {
								String rawVar = rest.substring(0, thirdU).replaceFirst("^\\$", "");
								String writeVal = rest.substring(thirdU + 1);
								recordLocalWrite(reqNodeIdx, "$" + rawVar, writeVal);
							}
						} catch (NumberFormatException ignored) {
						}
					}
					continue;
				}

				String[] parts = tok.split("_");
				if (parts.length >= 5 && ("I".equals(parts[0]) || "Ci".equals(parts[0]) || "Cr".equals(parts[0]))) {
					try {
						int nIdx = Integer.parseInt(parts[1]);
						WorkingNode nodeObj = nodeByIndex.getOrDefault(nIdx, targetNode);
						if (nodeObj == null) continue;

						if (nodeObj.topic != null && !nodeObj.topic.isEmpty() && !nodeObj.topic.equals(topic)) {
							Map<String, Object> nAct = topicActivity.compute(nodeObj.topic, (k, existing) -> {
								int prev = existing != null && existing.get("count") instanceof Number n ? n.intValue() : 0;
								Map<String, Object> m = new LinkedHashMap<>();
								m.put("count", prev + 1);
								m.put("updatedAt", nowStr);
								return m;
							});
							broadcast("topic", Map.of(
									"type", "topic",
									"topic", nodeObj.topic,
									"count", nAct.get("count"),
									"updatedAt", nowStr));
						}

						String kind = parts[2];
						int itemIdx = Integer.parseInt(parts[3]);
						StringBuilder valSb = new StringBuilder();
						for (int p = 4; p < parts.length; p++) {
							if (parts[p].isEmpty()) continue;
							if (valSb.length() > 0) valSb.append("_");
							valSb.append(parts[p]);
						}
						String val = valSb.toString();
						if (val.isEmpty()) continue;

						if ("SI".equals(kind)) {
							for (WorkingSensor s : nodeObj.sensors) {
								if ("signal".equals(s.senType) && s.index == itemIdx && s.readings != null && !s.readings.isEmpty()) {
									recordLocalWrite(nodeObj.index, normalizeVarKey(s.readings), val);
								}
							}
						} else if ("S".equals(kind) || "R".equals(kind)) {
							for (WorkingSensor s : nodeObj.sensors) {
								if (!"signal".equals(s.senType) && s.index == itemIdx && s.readings != null && !s.readings.isEmpty()) {
									recordLocalWrite(nodeObj.index, normalizeVarKey(s.readings), val);
								}
							}
						} else if ("C".equals(kind)) {
							for (WorkingElement el : nodeObj.elements) {
								if ("switch".equals(el.elType) && el.index == itemIdx && el.value != null && !el.value.isEmpty()) {
									recordLocalWrite(nodeObj.index, normalizeVarKey(el.value), val);
								}
							}
						} else if ("T".equals(kind)) {
							for (WorkingElement el : nodeObj.elements) {
								if (("trigger".equals(el.elType) || "list".equals(el.elType)) && el.index == itemIdx) {
									String targetVar = "list".equals(el.elType) ? el.state : el.value;
									if (targetVar != null && !targetVar.isEmpty()) {
										recordLocalWrite(nodeObj.index, normalizeVarKey(targetVar), val);
									}
								}
							}
						}
					} catch (NumberFormatException ignored) {
					}
				}
			}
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

		Map<String, String> getValuesSnapshot() {
			return new LinkedHashMap<>(liveVarValues);
		}

		Map<String, Map<String, Object>> getTopicsSnapshot() {
			return new LinkedHashMap<>(topicActivity);
		}

		boolean isConnected() {
			return connected;
		}
	}

	@PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> login(
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing login request body"));
		}
		String setName = stringVal(body.get("setName"));
		if (setName.isEmpty()) {
			setName = stringVal(body.get("name"));
		}
		String username = stringVal(body.get("username"));
		String passwordHash = stringVal(body.get("passwordHash"));

		if (setName.isEmpty() || username.isEmpty() || !Visualization2dController.isValidSha256Hex(passwordHash)) {
			if (monitorService != null) {
				monitorService.recordEvent(
						"Delegate Login Failed",
						username.isEmpty() ? "(empty)" : username,
						"visual=\"" + setName + "\" (missing/invalid credentials)",
						MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"),
						request
				);
			}
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("ok", false, "error", "Set name, username, and SHA-256 hashed password are required"));
		}

		Map<String, Object> widget = visualization2dController.authenticateVisualWidget(setName, username, passwordHash);
		if (widget == null) {
			if (monitorService != null) {
				monitorService.recordEvent(
						"Delegate Login Failed",
						username,
						"visual=\"" + setName + "\" (invalid credentials or access disabled)",
						MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"),
						request
				);
			}
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("ok", false, "error", "Invalid set name, username, or password (or Android access disabled)"));
		}

		String widgetId = stringVal(widget.get("id"));
		String resolvedName = stringVal(widget.get("name"));
		String token = "fnv_" + UUID.randomUUID().toString().replace("-", "");
		VisualSession session = new VisualSession(token, widgetId, resolvedName, username);
		sessions.put(token, session);

		if (monitorService != null && monitorService.isDelegateMonitored("visual:" + widgetId)) {
			monitorService.recordEvent(
					"User Access Delegate",
					username,
					"visual=\"" + resolvedName + "\" (" + widgetId + "), user=\"" + username + "\"",
					MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"),
					request
			);
		}

		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(widgetId, VisualMqttBridge::new);
		bridge.updateContext(widget, nodes);

		Map<String, Object> enrichedVisual = buildEnrichedVisual(widget, nodes);
		String hash = ContentHashUtils.canonicalJsonSha256(enrichedVisual);

		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("token", token);
		resp.put("hash", hash);
		resp.put("visual", enrichedVisual);
		resp.put("values", bridge.getValuesSnapshot());
		resp.put("topics", bridge.getTopicsSnapshot());
		resp.put("mqttConnected", bridge.isConnected());
		return ResponseEntity.ok(resp);
	}

	Map<String, Object> issueNumpadOverrideLogin(String widgetId, String actorSubject) {
		Map<String, Object> widget = visualization2dController.findSanitizedWidgetById(widgetId);
		if (widget == null) {
			return null;
		}
		String resolvedName = stringVal(widget.get("name"));
		String actor = (actorSubject == null || actorSubject.isBlank()) ? "numpad" : actorSubject;
		String token = "fnv_" + UUID.randomUUID().toString().replace("-", "");
		sessions.put(token, new VisualSession(token, widgetId, resolvedName, actor, true));

		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(widgetId, VisualMqttBridge::new);
		bridge.updateContext(widget, nodes);

		Map<String, Object> enrichedVisual = buildEnrichedVisual(widget, nodes);
		String hash = ContentHashUtils.canonicalJsonSha256(enrichedVisual);

		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("token", token);
		resp.put("username", actor);
		resp.put("hash", hash);
		resp.put("visual", enrichedVisual);
		resp.put("values", bridge.getValuesSnapshot());
		resp.put("topics", bridge.getTopicsSnapshot());
		resp.put("mqttConnected", bridge.isConnected());
		return resp;
	}

	boolean publishAdminCommand(String command) {
		if (command == null || command.isBlank()) {
			return false;
		}
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent("__numpad_admin__", VisualMqttBridge::new);
		bridge.ensureStarted();
		long deadline = System.currentTimeMillis() + 2500L;
		while (!bridge.isConnected() && System.currentTimeMillis() < deadline) {
			try {
				Thread.sleep(50L);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
				break;
			}
		}
		return bridge.publish("admin", command);
	}

	@GetMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> config(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "knownHash", required = false) String knownHash,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		VisualSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		Map<String, Object> widget = findActiveAuthenticatedWidget(session);
		if (widget == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("ok", false, "error", "Visual unavailable or Android access disabled"));
		}
		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(session.widgetId, VisualMqttBridge::new);
		bridge.updateContext(widget, nodes);

		Map<String, Object> enrichedVisual = buildEnrichedVisual(widget, nodes);
		String hash = ContentHashUtils.canonicalJsonSha256(enrichedVisual);
		boolean unchanged = !ignoreCache && ContentHashUtils.hashMatches(hash, knownHash);

		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("unchanged", unchanged);
		resp.put("hash", hash);
		if (!unchanged) {
			resp.put("visual", enrichedVisual);
		}
		resp.put("values", bridge.getValuesSnapshot());
		resp.put("topics", bridge.getTopicsSnapshot());
		resp.put("mqttConnected", bridge.isConnected());
		return ResponseEntity.ok(resp);
	}

	@GetMapping("/images/{filename}")
	public ResponseEntity<byte[]> serveImage(
			HttpServletRequest request,
			@PathVariable("filename") String filename,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		VisualSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		Map<String, Object> widget = findActiveAuthenticatedWidget(session);
		if (widget == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		if (!isImageReferencedByWidget(widget, filename)) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
		}
		try {
			byte[] bytes = visualization2dController.readStoredImageBytes(filename);
			if (bytes == null) {
				return ResponseEntity.notFound().build();
			}
			MediaType mediaType = visualization2dController.resolveImageMediaType(filename);
			return ContentHashUtils.buildCachedBinaryResponse(request, mediaType, bytes, filename, ignoreCache);
		} catch (IOException e) {
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		}
	}

	@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<SseEmitter> stream(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		VisualSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		Map<String, Object> widget = findActiveAuthenticatedWidget(session);
		if (widget == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(session.widgetId, VisualMqttBridge::new);
		SseEmitter emitter = new SseEmitter(0L);
		bridge.addEmitter(emitter, widget, nodes);
		return ResponseEntity.ok(emitter);
	}

	@PostMapping(value = "/read", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> requestRead(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		VisualSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		Map<String, Object> widget = findActiveAuthenticatedWidget(session);
		if (widget == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(session.widgetId, VisualMqttBridge::new);
		bridge.updateContext(widget, nodes);
		bridge.ensureStarted();
		bridge.requestReferencedReads();
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@PostMapping(value = "/write", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> writeForceVar(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestBody(required = false) Map<String, Object> body) {
		VisualSession session = requireSession(request, queryToken);
		if (session == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "error", "Unauthorized"));
		}
		Map<String, Object> widget = findActiveAuthenticatedWidget(session);
		if (widget == null) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
					.body(Map.of("ok", false, "error", "Visual unavailable or Android access disabled"));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing write payload"));
		}
		Object nodeObj = body.get("nodeIndex");
		if (nodeObj == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing nodeIndex"));
		}
		int nodeIndex;
		try {
			nodeIndex = Integer.parseInt(String.valueOf(nodeObj).trim());
		} catch (NumberFormatException e) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid nodeIndex"));
		}
		String rawVar = stringVal(body.get("varName"));
		if (rawVar.isEmpty() || !VAR_NAME_PATTERN.matcher(rawVar).matches()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid varName"));
		}
		String normVar = normalizeVarKey(rawVar);

		// Enforce strict "force variables only" policy: (nodeIndex, normVar) MUST match forceVar of an interactive item in this visual
		Map<Integer, WorkingNode> nodes = parseWorkingNodes();
		if (!isForceVarAllowedInWidget(widget, nodeIndex, normVar, nodes)) {
			if (monitorService != null && monitorService.isDelegateMonitored("visual:" + session.widgetId)) {
				monitorService.recordEvent("Delegate Unauthorized Action", session.username,
						"visual=\"" + session.setName + "\" (" + session.widgetId + "), user=\"" + session.username + "\", blocked=node:" + nodeIndex + ":" + normVar,
						MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"), request);
			}
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
					"ok", false,
					"error", "Write rejected: only configured force variables may be written from Delegate Visual"
			));
		}

		String rawVal = body.get("value") == null ? "null" : String.valueOf(body.get("value")).trim();
		if (rawVal.contains("\n") || rawVal.contains("\r") || rawVal.contains(")")) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Illegal characters in value"));
		}
		String formattedArg = formatWriteVarArg(rawVal);

		VisualMqttBridge bridge = bridgesByWidgetId.computeIfAbsent(session.widgetId, VisualMqttBridge::new);
		bridge.updateContext(widget, nodes);
		String command = "writeVar(" + nodeIndex + ", " + normVar + ", " + formattedArg + ")";
		boolean sent = bridge.publish("admin", command);
		if (!sent) {
			return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
					.body(Map.of("ok", false, "error", "MQTT worker not ready"));
		}
		bridge.recordLocalWrite(nodeIndex, normVar, rawVal);
		if (monitorService != null && monitorService.isDelegateMonitored("visual:" + session.widgetId)) {
			monitorService.recordEvent("Delegate Command Executed", session.username,
					"visual=\"" + session.setName + "\" (" + session.widgetId + "), user=\"" + session.username + "\", cmd=node:" + nodeIndex + ":" + normVar + "=" + ("null".equalsIgnoreCase(rawVal) ? "" : rawVal),
					MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"), request);
		}
		if (rawVal.isEmpty() || "null".equalsIgnoreCase(rawVal)) {
			scheduler.schedule(bridge::requestReferencedReads, 260, TimeUnit.MILLISECONDS);
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"nodeIndex", nodeIndex,
				"varName", normVar,
				"value", "null".equalsIgnoreCase(rawVal) ? "" : rawVal
		));
	}

	@PostMapping(value = "/logout", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> logout(
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		String token = extractToken(request, queryToken);
		if (token != null) {
			VisualSession removed = sessions.remove(token);
			if (removed != null && monitorService != null && monitorService.isDelegateMonitored("visual:" + removed.widgetId)) {
				monitorService.recordEvent(
						"Delegate Logged Out",
						removed.username,
						"visual=\"" + removed.setName + "\" (" + removed.widgetId + "), user=\"" + removed.username + "\"",
						MonitorService.detectDelegateSource(request, "DELEGATE_VISUAL"),
						request
				);
			}
		}
		return ResponseEntity.ok(Map.of("ok", true));
	}

	private VisualSession requireSession(HttpServletRequest request, String queryToken) {
		String token = extractToken(request, queryToken);
		if (token == null || token.isEmpty()) {
			return null;
		}
		VisualSession session = sessions.get(token);
		if (session == null) {
			return null;
		}
		long now = System.currentTimeMillis();
		if (now - session.lastAccessMillis > SESSION_TTL_MILLIS) {
			sessions.remove(token);
			return null;
		}
		session.lastAccessMillis = now;
		return session;
	}

	private Map<String, Object> findActiveAuthenticatedWidget(VisualSession session) {
		Map<String, Object> w = visualization2dController.findSanitizedWidgetById(session.widgetId);
		if (w == null) {
			sessions.remove(session.token);
			return null;
		}
		if (session.numpadOverride) {
			return w;
		}
		String user = stringVal(w.get("username"));
		boolean hasPass = Boolean.TRUE.equals(w.get("hasPassword"));
		if (!user.isEmpty() && hasPass && user.equals(session.username)) {
			return w;
		}
		if (w.get("users") instanceof List<?> extraUsers) {
			for (Object uObj : extraUsers) {
				if (uObj instanceof Map<?, ?> um) {
					String euName = stringVal(um.get("username"));
					boolean euPass = Boolean.TRUE.equals(um.get("hasPassword"));
					if (!euName.isEmpty() && euPass && euName.equals(session.username)) {
						return w;
					}
				}
			}
		}
		sessions.remove(session.token);
		return null;
	}

	private static String extractToken(HttpServletRequest request, String queryToken) {
		if (queryToken != null && !queryToken.trim().isEmpty()) {
			return queryToken.trim();
		}
		if (request != null) {
			String auth = request.getHeader("Authorization");
			if (auth != null && auth.startsWith("Bearer ")) {
				String tok = auth.substring(7).trim();
				if (!tok.isEmpty()) {
					return tok;
				}
			}
		}
		return null;
	}

	static String formatWriteVarArg(String rawVal) {
		if (rawVal.isEmpty() || "null".equalsIgnoreCase(rawVal)) {
			return "null";
		}
		if ("true".equals(rawVal) || "false".equals(rawVal) || rawVal.matches("^-?[0-9]+(\\.[0-9]+)?$")) {
			return rawVal;
		}
		String inner = unquote(rawVal).replace("\"", "\\\"");
		return "\"" + inner + "\"";
	}

	static boolean isForceVarAllowedInWidget(Map<String, Object> widget, int nodeIndex, String normalizedVarName) {
		return isForceVarAllowedInWidget(widget, nodeIndex, normalizedVarName, null);
	}

	static boolean isForceVarAllowedInWidget(
			Map<String, Object> widget,
			int nodeIndex,
			String normalizedVarName,
			Map<Integer, WorkingNode> workingNodes) {
		if (widget == null || normalizedVarName == null || normalizedVarName.isEmpty()) {
			return false;
		}
		for (Map<String, Object> item : collectAllItems(widget)) {
			String kind = stringVal(item.get("kind")).toLowerCase(Locale.ROOT);
			if ("sensor".equals(kind) || "signal".equals(kind) || "node".equals(kind)
					|| "group".equals(kind) || "array".equals(kind)) {
				continue;
			}
			int itemNode = parseInt(item.get("nodeIndex"), -1);
			if (itemNode != nodeIndex) {
				continue;
			}
			String forceVar = resolveItemForceVar(item, itemNode, workingNodes);
			if (forceVar.isEmpty()) {
				continue;
			}
			if (normalizedVarName.equals(normalizeVarKey(forceVar))) {
				return true;
			}
		}
		return false;
	}

	private static String resolveItemForceVar(
			Map<String, Object> item,
			int nodeIndex,
			Map<Integer, WorkingNode> workingNodes) {
		String forceVar = stringVal(item.get("forceVar"));
		if (!forceVar.isEmpty() && !"null".equalsIgnoreCase(forceVar)) {
			return forceVar;
		}
		if (workingNodes == null) {
			return "";
		}
		WorkingNode n = workingNodes.get(nodeIndex);
		if (n == null) {
			return "";
		}
		String kind = stringVal(item.get("kind")).toLowerCase(Locale.ROOT);
		String elType = stringVal(item.get("elementType")).toLowerCase(Locale.ROOT);
		String rVar = normalizeVarKey(stringVal(item.get("readingVar")));
		if (rVar.isEmpty()) {
			return "";
		}
		for (WorkingElement el : n.elements) {
			if ("switch".equals(kind) && "switch".equals(el.elType) && rVar.equals(normalizeVarKey(el.value))) {
				if (el.force != null && !el.force.isEmpty() && !"NULL".equalsIgnoreCase(el.force)) {
					return el.force;
				}
			} else if (("list".equals(kind) || "list".equals(elType)) && "list".equals(el.elType)
					&& rVar.equals(normalizeVarKey(el.state))) {
				if (el.force != null && !el.force.isEmpty() && !"NULL".equalsIgnoreCase(el.force)) {
					return el.force;
				}
			} else if (("trigger".equals(kind) || "trigger".equals(elType)) && "trigger".equals(el.elType)
					&& rVar.equals(normalizeVarKey(el.state))) {
				if (el.force != null && !el.force.isEmpty() && !"NULL".equalsIgnoreCase(el.force)) {
					return el.force;
				}
			}
		}
		return "";
	}

	private static boolean isImageReferencedByWidget(Map<String, Object> widget, String filename) {
		if (widget == null || filename == null || filename.isBlank()) {
			return false;
		}
		String clean = filename.trim();
		String suffix = "/images/" + clean;
		String topImg = stringVal(widget.get("imageUrl"));
		if (topImg.endsWith(suffix) || topImg.equals(clean)) {
			return true;
		}
		Object pagesObj = widget.get("pages");
		if (pagesObj instanceof List<?> pages) {
			for (Object pObj : pages) {
				if (pObj instanceof Map<?, ?> pm) {
					String img = stringVal(pm.get("imageUrl"));
					if (img.endsWith(suffix) || img.equals(clean)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	@SuppressWarnings("unchecked")
	private static void collectItemsRecursive(List<?> items, List<Map<String, Object>> out, int depth) {
		if (items == null || depth > 5) {
			return;
		}
		for (Object itemObj : items) {
			if (!(itemObj instanceof Map<?, ?> im)) {
				continue;
			}
			Map<String, Object> map = (Map<String, Object>) im;
			out.add(map);
			if (map.get("members") instanceof List<?> subMembers) {
				collectItemsRecursive(subMembers, out, depth + 1);
			}
		}
	}

	private static List<Map<String, Object>> collectAllItems(Map<String, Object> widget) {
		List<Map<String, Object>> out = new ArrayList<>();
		Object pagesObj = widget.get("pages");
		if (pagesObj instanceof List<?> pages && !pages.isEmpty()) {
			for (Object pObj : pages) {
				if (pObj instanceof Map<?, ?> pm && pm.get("items") instanceof List<?> items) {
					collectItemsRecursive(items, out, 0);
				}
			}
		}
		if (out.isEmpty() && widget.get("items") instanceof List<?> topItems) {
			collectItemsRecursive(topItems, out, 0);
		}
		return out;
	}

	static Set<Integer> collectReferencedNodeIndices(Map<String, Object> widget) {
		Set<Integer> refs = new LinkedHashSet<>();
		for (Map<String, Object> item : collectAllItems(widget)) {
			String kind = stringVal(item.get("kind")).toLowerCase(Locale.ROOT);
			if ("group".equals(kind) || "array".equals(kind)) {
				continue;
			}
			int idx = parseInt(item.get("nodeIndex"), -1);
			if (idx >= 0) {
				refs.add(idx);
			}
		}
		return refs;
	}

	Map<String, Object> buildEnrichedVisual(Map<String, Object> widget, Map<Integer, WorkingNode> workingNodes) {
		Map<String, Object> visual = new LinkedHashMap<>(widget);
		visual.remove("password");
		visual.remove("passwordHash");
		visual.remove("hasPassword");

		String topImgUrl = stringVal(visual.get("imageUrl"));
		if (!topImgUrl.isEmpty()) {
			String topHash = visualization2dController.getImageSha256Hex(topImgUrl);
			if (!topHash.isEmpty()) {
				visual.put("imageHash", topHash);
			}
		}

		if (visual.get("pages") instanceof List<?> rawPages) {
			List<Map<String, Object>> pagesWithHashes = new ArrayList<>(rawPages.size());
			for (Object pObj : rawPages) {
				if (pObj instanceof Map<?, ?> pm) {
					@SuppressWarnings("unchecked")
					Map<String, Object> pageCopy = new LinkedHashMap<>((Map<String, Object>) pm);
					String pImgUrl = stringVal(pageCopy.get("imageUrl"));
					if (!pImgUrl.isEmpty()) {
						String pHash = visualization2dController.getImageSha256Hex(pImgUrl);
						if (!pHash.isEmpty()) {
							pageCopy.put("imageHash", pHash);
						}
					}
					pagesWithHashes.add(pageCopy);
				}
			}
			visual.put("pages", pagesWithHashes);
		}

		Set<Integer> refIndices = collectReferencedNodeIndices(widget);
		List<Map<String, Object>> nodesMeta = new ArrayList<>();
		for (WorkingNode n : workingNodes.values()) {
			if (!refIndices.contains(n.index)) {
				continue;
			}
			if ("DELEGATE".equals(n.type) || "STREAM".equals(n.type)) {
				continue;
			}
			Map<String, Object> nm = new LinkedHashMap<>();
			nm.put("index", n.index);
			nm.put("name", n.name);
			nm.put("type", n.type);
			nm.put("topic", n.topic);
			nm.put("initialVars", new LinkedHashMap<>(n.variables));

			List<Map<String, Object>> listElements = new ArrayList<>();
			for (WorkingElement el : n.elements) {
				if (!"list".equals(el.elType)) continue;
				listElements.add(buildListMetaEntry(
						el.state,
						el.force,
						n.variables.get(normalizeVarKey(el.listValues)),
						n.variables.get(normalizeVarKey(el.listNames))
				));
			}
			if (!listElements.isEmpty()) {
				nm.put("lists", listElements);
			}
			nodesMeta.add(nm);
		}
		visual.put("nodesMeta", nodesMeta);
		return visual;
	}

	static Map<String, Object> buildListMetaEntry(String stateVar, String forceVar, String rawVals, String rawNames) {
		ParsedArray valRes = parseArrayTokensWithMeta(rawVals);
		ParsedArray nameRes = parseArrayTokensWithMeta(rawNames);
		List<String> vals = valRes.items;
		List<String> names = nameRes.items;
		int optCount = Math.max(names.size(), vals.size());
		List<Map<String, String>> opts = new ArrayList<>();
		boolean allLabelsNumeric = optCount > 0;
		for (int i = 0; i < optCount; i++) {
			String idxStr = String.valueOf(i);
			String lbl = i < names.size() ? names.get(i) : (i < vals.size() ? vals.get(i) : idxStr);
			if (!lbl.trim().matches("^-?[0-9]+(\\.[0-9]+)?$")) {
				allLabelsNumeric = false;
			}
			Map<String, String> opt = new LinkedHashMap<>();
			opt.put("value", idxStr);
			opt.put("label", lbl);
			opts.add(opt);
		}
		boolean hasRangeNames = nameRes.isRangeExpr || (names.isEmpty() && valRes.isRangeExpr);
		boolean isRangeList = allLabelsNumeric && ((valRes.isRangeExpr && hasRangeNames && opts.size() > 1) || opts.size() > 10);
		Map<String, Object> lem = new LinkedHashMap<>();
		lem.put("state", normalizeVarKey(stateVar));
		lem.put("force", (forceVar == null || "NULL".equalsIgnoreCase(forceVar)) ? "" : normalizeVarKey(forceVar));
		lem.put("isRangeList", isRangeList);
		lem.put("options", opts);
		return lem;
	}

	Map<Integer, WorkingNode> parseWorkingNodes() {
		Map<Integer, WorkingNode> out = new LinkedHashMap<>();
		Path fnPath = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (!Files.isRegularFile(fnPath)) {
			return out;
		}
		String content;
		try {
			content = Files.readString(fnPath, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return out;
		}
		List<String> blocks = splitTopLevelBlocks(content);
		for (String block : blocks) {
			Matcher hm = NODE_HEADER_PATTERN.matcher(block.trim());
			if (!hm.find()) continue;
			WorkingNode node = new WorkingNode();
			node.index = Integer.parseInt(hm.group(1));
			node.name = hm.group(2).trim();
			node.topic = hm.group(3).trim();
			node.type = hm.group(4).trim();

			String meta = extractTag(block, "meta");
			if (meta != null) {
				for (String line : meta.split("\\R")) {
					String clean = line.trim();
					if (clean.startsWith("epoh") && clean.contains("=")) {
						try {
							node.epoh = Math.max(1, Integer.parseInt(clean.substring(clean.indexOf('=') + 1).trim()));
						} catch (NumberFormatException ignored) {
						}
					}
				}
			}

			String vars = extractTag(block, "variables");
			if (vars != null) {
				for (String rawLine : vars.split("\\R")) {
					String clean = rawLine.trim().replaceAll("\\s+", " ");
					int eq = clean.indexOf('=');
					if (eq < 0) continue;
					String[] left = clean.substring(0, eq).trim().split("\\s+");
					String vType = left.length >= 3 && "global".equals(left[0]) ? left[1] : left[0];
					String vName = left.length >= 3 && "global".equals(left[0]) ? left[2] : (left.length >= 2 ? left[1] : "");
					if (vName.isEmpty()) continue;
					String right = clean.substring(eq + 1).trim();
					if ("string".equals(vType)) {
						right = unquote(right);
					}
					String normKey = normalizeVarKey(vName);
					node.variables.put(normKey, right);
					node.varTypes.put(normKey, vType);
				}
			}

			String sensors = extractTag(block, "sensors");
			if (sensors != null) {
				for (String rawLine : sensors.split("\\R")) {
					String clean = rawLine.trim().replaceFirst(";$", "").trim();
					if (clean.startsWith("signal")) {
						Matcher sm = Pattern.compile("^signal\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*([^,]+)\\s*,\\s*([^)]+)\\s*\\)").matcher(clean);
						if (sm.find()) {
							WorkingSensor ws = new WorkingSensor();
							ws.senType = "signal";
							ws.name = sm.group(1).trim();
							ws.index = parseInt(sm.group(2), 0);
							ws.readings = sm.group(3).trim();
							node.sensors.add(ws);
						}
					} else if (clean.startsWith("sensor")) {
						Matcher sm = Pattern.compile("^sensor\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*([^,]+)\\s*,\\s*[^,]+\\s*,\\s*([^)]+)\\s*\\)").matcher(clean);
						if (sm.find()) {
							WorkingSensor ws = new WorkingSensor();
							ws.senType = "sensor";
							ws.name = sm.group(1).trim();
							ws.index = parseInt(sm.group(2), 0);
							ws.readings = sm.group(3).trim();
							node.sensors.add(ws);
						}
					}
				}
			}

			String elements = extractTag(block, "elements");
			if (elements != null) {
				for (String rawLine : elements.split("\\R")) {
					String clean = rawLine.trim().replaceFirst(";$", "").trim();
					if (clean.startsWith("switch") || clean.startsWith("trigger")) {
						Matcher em = Pattern.compile("^(switch|trigger)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*([^,]+)\\s*,\\s*([^,]+)\\s*,\\s*([^)]+)\\s*\\)").matcher(clean);
						if (em.find()) {
							WorkingElement we = new WorkingElement();
							we.elType = em.group(1);
							we.name = em.group(2).trim();
							we.index = parseInt(em.group(3), 0);
							we.value = em.group(4).trim();
							we.force = em.group(5).trim();
							node.elements.add(we);
						}
					} else if (clean.startsWith("list")) {
						Matcher em = Pattern.compile("^list\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*([^,]+)\\s*,\\s*([^,]+)\\s*,\\s*([^,]+)\\s*,\\s*([^,]+)\\s*,\\s*([^)]+)\\s*\\)").matcher(clean);
						if (em.find()) {
							WorkingElement we = new WorkingElement();
							we.elType = "list";
							we.name = em.group(1).trim();
							we.index = parseInt(em.group(2), 0);
							we.listValues = em.group(3).trim();
							we.listNames = em.group(4).trim();
							we.state = em.group(5).trim();
							we.force = em.group(6).trim();
							node.elements.add(we);
						}
					}
				}
			}

			out.put(node.index, node);
		}
		return out;
	}

	private static List<String> splitTopLevelBlocks(String src) {
		List<String> blocks = new ArrayList<>();
		int depth = 0;
		boolean inQuote = false;
		int blockStart = -1;
		int headerStart = 0;
		for (int i = 0; i < src.length(); i++) {
			char c = src.charAt(i);
			if (c == '"' && (i == 0 || src.charAt(i - 1) != '\\')) {
				inQuote = !inQuote;
				continue;
			}
			if (inQuote) continue;
			if (c == '{') {
				if (depth == 0) {
					blockStart = headerStart;
				}
				depth++;
			} else if (c == '}') {
				if (depth > 0) {
					depth--;
					if (depth == 0 && blockStart >= 0) {
						blocks.add(src.substring(blockStart, i + 1));
						blockStart = -1;
						headerStart = i + 1;
					}
				}
			}
		}
		return blocks;
	}

	private static final class ParsedArray {
		final List<String> items;
		final boolean isRangeExpr;

		ParsedArray(List<String> items, boolean isRangeExpr) {
			this.items = items;
			this.isRangeExpr = isRangeExpr;
		}
	}

	private static ParsedArray parseArrayTokensWithMeta(String rawArr) {
		if (rawArr == null) return new ParsedArray(List.of(), false);
		String s = rawArr.trim();
		if (!s.startsWith("[") || !s.endsWith("]")) return new ParsedArray(List.of(), false);
		String inner = s.substring(1, s.length() - 1).trim();
		if (inner.isEmpty()) return new ParsedArray(List.of(), false);
		String[] rawParts = inner.split(",");
		Pattern rangePattern = Pattern.compile("^(-?[0-9]+)\\s*-\\s*(-?[0-9]+)$");
		List<String> res = new ArrayList<>();
		boolean isRangeExpr = false;
		for (String part : rawParts) {
			String tok = unquote(part.trim());
			Matcher rm = rangePattern.matcher(tok);
			if (rm.matches()) {
				try {
					int start = Integer.parseInt(rm.group(1));
					int end = Integer.parseInt(rm.group(2));
					if (end >= start && (end - start) <= 2048) {
						if (rawParts.length == 1) {
							isRangeExpr = true;
						}
						for (int n = start; n <= end; n++) {
							res.add(String.valueOf(n));
						}
						continue;
					}
				} catch (NumberFormatException ignored) {
				}
			}
			res.add(tok);
		}
		return new ParsedArray(res, isRangeExpr);
	}

	static List<String> parseArrayTokens(String rawArr) {
		return parseArrayTokensWithMeta(rawArr).items;
	}

	private static String extractTag(String unit, String tag) {
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = unit.indexOf(open);
		int e = unit.indexOf(close);
		if (b < 0 || e < 0 || e <= b + open.length()) {
			return null;
		}
		return unit.substring(b + open.length(), e);
	}

	synchronized Path resolveWorkerScript() throws Exception {
		if (extractedWorkerScript != null && Files.isRegularFile(extractedWorkerScript)) {
			return extractedWorkerScript;
		}
		Path temp = Files.createTempFile("forge-node-visual-worker-", ".py");
		ClassPathResource res = new ClassPathResource("delegate_mqtt_worker.py");
		try (InputStream in = res.getInputStream()) {
			Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
		}
		temp.toFile().deleteOnExit();
		extractedWorkerScript = temp;
		return temp;
	}

	static final class VisualMqttParams {
		String host = "127.0.0.1";
		int port = 8883;
		String user = "";
		String password = "";
		String caPath = "";
	}

	VisualMqttParams resolveVisualMqttParams() {
		MqttConnectionParams src = resolveMqttParams();
		VisualMqttParams out = new VisualMqttParams();
		out.host = src.host;
		out.port = src.port;
		out.user = src.user;
		out.password = src.password;
		out.caPath = src.caPath;
		return out;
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

	private static Map<String, String> parseKeyValues(Path path) {
		Map<String, String> map = new LinkedHashMap<>();
		try {
			for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
				String line = raw.trim();
				if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) continue;
				int eq = line.indexOf('=');
				String k = line.substring(0, eq).trim();
				String v = unquote(line.substring(eq + 1).trim());
				map.put(k, v);
			}
		} catch (Exception ignored) {
		}
		return map;
	}

	private static Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("AAU")) || Files.isDirectory(cwd.resolve("SHARED"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	static String normalizeVarKey(String raw) {
		String s = stringVal(raw);
		if (s.isEmpty() || "NULL".equalsIgnoreCase(s)) return "";
		return s.startsWith("$") ? s : "$" + s;
	}

	private static String unquote(String val) {
		if (val != null && val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
			return val.substring(1, val.length() - 1);
		}
		return val == null ? "" : val;
	}

	private static int parseInt(Object raw, int fallback) {
		if (raw == null) return fallback;
		try {
			return Integer.parseInt(String.valueOf(raw).trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String stringVal(Object val) {
		return val == null ? "" : String.valueOf(val).trim();
	}
}
