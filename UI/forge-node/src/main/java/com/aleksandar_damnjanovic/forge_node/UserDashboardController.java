package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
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
 * Manages configurable User Dashboards (Studio CRUD + scoped /u/{slug} runtime views).
 * Each dashboard supports optional credentials (anonymous when both username & password are unset)
 * and renders proportional multi-row widgets: Delegate panels, 2D Visuals, Node Map, Analytics Plots,
 * Clocks, and custom User / Banner Images with customizable backgrounds.
 */
@RestController
public class UserDashboardController {

	private static final long SESSION_TTL_MILLIS = TimeUnit.DAYS.toMillis(7);
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
	private static final Pattern SAFE_SLUG_PATTERN = Pattern.compile("^[a-z0-9_-]{1,64}$");
	private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");
	private static final Pattern SAFE_SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
	private static final Set<String> ALLOWED_IMAGE_EXTS = Set.of(
			".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".svg"
	);
	private static final Pattern WORKING_NODE_HEADER = Pattern.compile(
			"^([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[\\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\s*\\]\\s*\\)\\s*\\{");

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final ConcurrentHashMap<String, DashboardSession> sessions = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, DashboardMqttBridge> bridgesByDashId = new ConcurrentHashMap<>();
	private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
		Thread t = new Thread(r, "fn-user-dashboard-sched");
		t.setDaemon(true);
		return t;
	});

	private final DelegateController delegateController;
	private final DelegateVisualController delegateVisualController;
	private final Visualization2dController visualization2dController;
	private final SystemResourcesSampler systemResourcesSampler;

	@Autowired(required = false)
	private MonitorService monitorService;

	@Autowired(required = false)
	@Lazy
	private AauConfigController aauConfigController;

	@Autowired(required = false)
	@Lazy
	private MqttBridgeController mqttBridgeController;

	@Autowired(required = false)
	@Lazy
	private AuConfigController auConfigController;

	@Autowired(required = false)
	@Lazy
	private StreamerController streamerController;

	@Autowired(required = false)
	@Lazy
	private NumpadController numpadController;

	@Autowired(required = false)
	@Lazy
	private AiAssistantController aiAssistantController;

	@Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;

	public UserDashboardController(
			DelegateController delegateController,
			DelegateVisualController delegateVisualController,
			Visualization2dController visualization2dController,
			@Autowired(required = false) SystemResourcesSampler systemResourcesSampler) {
		this.delegateController = delegateController;
		this.delegateVisualController = delegateVisualController;
		this.visualization2dController = visualization2dController;
		this.systemResourcesSampler = systemResourcesSampler != null
				? systemResourcesSampler
				: new SystemResourcesSampler(resolveProjectRoot());
	}

	@PreDestroy
	public void shutdown() {
		for (DashboardMqttBridge bridge : bridgesByDashId.values()) {
			bridge.stop();
		}
		bridgesByDashId.clear();
		sessions.clear();
		scheduler.shutdownNow();
	}

	private static final class DashboardSession {
		final String token;
		final String dashboardId;
		final String slug;
		final String username;
		final boolean numpadOverride;
		volatile long lastAccessMillis;

		DashboardSession(String token, String dashboardId, String slug, String username) {
			this(token, dashboardId, slug, username, false);
		}

		DashboardSession(String token, String dashboardId, String slug, String username, boolean numpadOverride) {
			this.token = token;
			this.dashboardId = dashboardId;
			this.slug = slug;
			this.username = username;
			this.numpadOverride = numpadOverride;
			this.lastAccessMillis = System.currentTimeMillis();
		}
	}

	private final class DashboardMqttBridge {
		final String dashboardId;
		final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
		final ConcurrentHashMap<SseEmitter, Boolean> emitterIncludeParts = new ConcurrentHashMap<>();
		final ConcurrentHashMap<SseEmitter, SystemResourcesSampler.CompactDiffState> emitterDiffStates = new ConcurrentHashMap<>();
		final ConcurrentHashMap<String, String> liveRefValues = new ConcurrentHashMap<>();
		final ConcurrentHashMap<String, String> liveVarValues = new ConcurrentHashMap<>();
		final Object processLock = new Object();

		volatile Map<Integer, DelegateVisualController.WorkingNode> nodeByIndex = Collections.emptyMap();
		volatile Map<String, DelegateVisualController.WorkingNode> nodeByTopic = Collections.emptyMap();
		volatile List<Map<String, Object>> activeDelegateMaps = Collections.emptyList();
		volatile Set<Integer> referencedVizNodes = Collections.emptySet();
		volatile Map<String, List<String>> requestedRefsByTopic = Collections.emptyMap();
		volatile List<String> subscribedTopics = List.of("admin");
		volatile String topicsSignature = "";
		volatile boolean hasLiveWidgets = false;
		volatile boolean hasResourcesWidget = false;
		volatile int resourcesRefreshSec = 3;

		Process process;
		BufferedWriter stdinWriter;
		Thread readerThread;
		ScheduledFuture<?> pollTask;
		ScheduledFuture<?> resourcesTask;
		volatile boolean connected = false;
		volatile boolean brokerExternal = false;
		volatile Integer lastAdminQueryNodeIndex = null;

		DashboardMqttBridge(String dashboardId) {
			this.dashboardId = dashboardId;
		}

		synchronized void updateContext(Map<String, Object> dashboard) {
			Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
			Map<Integer, DelegateVisualController.WorkingNode> byIdx = new LinkedHashMap<>(nodes);
			Map<String, DelegateVisualController.WorkingNode> byTopic = new LinkedHashMap<>();
			for (DelegateVisualController.WorkingNode n : byIdx.values()) {
				if (n.topic != null && !n.topic.isEmpty()) {
					byTopic.put(n.topic, n);
				}
			}

			Set<String> topics = new LinkedHashSet<>();
			topics.add("admin");

			List<Map<String, Object>> delMaps = new ArrayList<>();
			Set<Integer> vizNodeRefs = new LinkedHashSet<>();
			boolean foundLive = false;
			boolean foundResources = false;
			int resSec = 3;

			Object widgetsObj = dashboard.get("widgets");
			if (widgetsObj instanceof List<?> list) {
				for (Object wObj : list) {
					if (!(wObj instanceof Map<?, ?> wm)) continue;
					String wType = stringVal(wm.get("type")).toLowerCase(Locale.ROOT);
					Object cfgObj = wm.get("config");
					Map<?, ?> cfg = cfgObj instanceof Map<?, ?> m ? m : Collections.emptyMap();
					if ("delegate".equals(wType)) {
						foundLive = true;
						int delIdx = parseInt(cfg.get("delegateIndex"), -1);
						if (delIdx >= 0) {
							Map<String, Object> delMap = delegateController.findPublicDelegateByIndex(delIdx);
							if (delMap != null) {
								delMaps.add(delMap);
								String dTopic = stringVal(delMap.get("topic"));
								if (!dTopic.isEmpty()) {
									topics.add(dTopic);
								}
							}
						}
					} else if ("viz2d".equals(wType)) {
						foundLive = true;
						String vizId = stringVal(cfg.get("vizWidgetId"));
						if (!vizId.isEmpty()) {
							Map<String, Object> vw = visualization2dController.findSanitizedWidgetById(vizId);
							if (vw != null) {
								vizNodeRefs.addAll(DelegateVisualController.collectReferencedNodeIndices(vw));
							}
						}
					} else if ("single_element".equals(wType)) {
						foundLive = true;
						int nIdx = parseInt(cfg.get("nodeIndex"), -1);
						if (nIdx > 0) {
							vizNodeRefs.add(nIdx);
						}
					} else if ("system_resources".equals(wType)) {
						foundResources = true;
						int cfgSec = parseInt(cfg.get("refreshIntervalSec"), 5);
						resSec = Math.max(5, Math.min(30, cfgSec));
					}
				}
			}

			this.hasLiveWidgets = foundLive;
			this.hasResourcesWidget = foundResources;
			this.resourcesRefreshSec = resSec;

			for (Integer nIdx : vizNodeRefs) {
				DelegateVisualController.WorkingNode n = byIdx.get(nIdx);
				if (n != null && n.topic != null && !n.topic.isEmpty()) {
					topics.add(n.topic);
				}
				if (n != null) {
					for (Map.Entry<String, String> e : n.variables.entrySet()) {
						String vKey = e.getKey().startsWith("$") ? e.getKey() : "$" + e.getKey();
						liveVarValues.putIfAbsent(nIdx + ":" + vKey, e.getValue());
						liveRefValues.putIfAbsent("$" + nIdx + vKey, e.getValue());
					}
				}
			}

			List<String> topicList = new ArrayList<>(topics);
			Collections.sort(topicList);
			String newSig = String.join(",", topicList);

			this.nodeByIndex = byIdx;
			this.nodeByTopic = byTopic;
			this.activeDelegateMaps = delMaps;
			this.referencedVizNodes = vizNodeRefs;
			boolean changed = !newSig.equals(this.topicsSignature);
			this.subscribedTopics = topicList;
			this.topicsSignature = newSig;

			if (changed && process != null && process.isAlive()) {
				stopProcessOnly();
				startProcess();
			}
		}

		synchronized void addEmitter(SseEmitter emitter, Map<String, Object> dashboard, boolean includeParts) {
			updateContext(dashboard);
			emitters.add(emitter);
			emitterIncludeParts.put(emitter, includeParts);
			emitter.onCompletion(() -> removeEmitter(emitter));
			emitter.onTimeout(() -> removeEmitter(emitter));
			emitter.onError(ex -> removeEmitter(emitter));

			if (hasLiveWidgets) {
				ensureStarted();
			}
			Map<String, Object> snap = new LinkedHashMap<>();
			snap.put("type", "snapshot");
			snap.put("mqttConnected", hasLiveWidgets ? connected : true);
			snap.put("refValues", new LinkedHashMap<>(liveRefValues));
			snap.put("varValues", new LinkedHashMap<>(liveVarValues));
			sendEventToEmitter(emitter, "snapshot", snap);

			if (hasResourcesWidget && systemResourcesSampler != null) {
				Map<String, Object> initRes = systemResourcesSampler.sample(networkTrafficTracker, includeParts);
				SystemResourcesSampler.CompactDiffState diffState = new SystemResourcesSampler.CompactDiffState();
				diffState.seedFromFull(initRes);
				emitterDiffStates.put(emitter, diffState);
				sendEventToEmitter(emitter, "resources", initRes);
				ensureResourcesTaskRunning();
			}
			if (hasLiveWidgets) {
				scheduler.schedule(this::requestAllReads, 280, TimeUnit.MILLISECONDS);
			}
		}

		synchronized void removeEmitter(SseEmitter emitter) {
			emitters.remove(emitter);
			emitterIncludeParts.remove(emitter);
			emitterDiffStates.remove(emitter);
			if (emitters.isEmpty()) {
				stop();
			}
		}

		private synchronized void ensureResourcesTaskRunning() {
			if (!hasResourcesWidget || systemResourcesSampler == null) {
				return;
			}
			if (resourcesTask != null && !resourcesTask.isCancelled() && !resourcesTask.isDone()) {
				return;
			}
			int sec = Math.max(5, Math.min(30, resourcesRefreshSec));
			resourcesTask = scheduler.scheduleAtFixedRate(this::pushResourcesIfActive, sec, sec, TimeUnit.SECONDS);
		}

		private void pushResourcesIfActive() {
			if (emitters.isEmpty() || !hasResourcesWidget || systemResourcesSampler == null) {
				return;
			}
			try {
				boolean anyPartsTrue = false;
				boolean anyPartsFalse = false;
				for (SseEmitter em : emitters) {
					if (Boolean.TRUE.equals(emitterIncludeParts.get(em))) anyPartsTrue = true;
					else anyPartsFalse = true;
				}
				Map<String, Object> payloadNoParts = anyPartsFalse
						? systemResourcesSampler.sample(networkTrafficTracker, false) : null;
				Map<String, Object> payloadWithParts = anyPartsTrue
						? systemResourcesSampler.sample(networkTrafficTracker, true) : null;
				for (SseEmitter em : emitters) {
					boolean wantParts = Boolean.TRUE.equals(emitterIncludeParts.get(em));
					Map<String, Object> src = wantParts ? payloadWithParts : payloadNoParts;
					if (src != null) {
						SystemResourcesSampler.CompactDiffState diffState = emitterDiffStates.computeIfAbsent(
								em, k -> new SystemResourcesSampler.CompactDiffState());
						Map<String, Object> compact = SystemResourcesSampler.toCompactDelta(src, wantParts, diffState);
						sendEventToEmitter(em, "resources", compact);
					}
				}
			} catch (Exception ignored) {
			}
		}

		synchronized void ensureStarted() {
			if (process != null && process.isAlive()) {
				return;
			}
			startProcess();
		}

		private void startProcess() {
			try {
				DelegateVisualController.VisualMqttParams params = delegateVisualController.resolveVisualMqttParams();
				this.brokerExternal = !NetworkTrafficTracker.isInternalHost(params.host);
				Path script = delegateVisualController.resolveWorkerScript();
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

				Thread rt = new Thread(() -> readLoop(proc), "fn-ud-mqtt-" + dashboardId);
				rt.setDaemon(true);
				this.readerThread = rt;
				rt.start();

				if (pollTask != null) {
					pollTask.cancel(false);
				}
				pollTask = scheduler.scheduleAtFixedRate(this::pollIfActive, 4, 4, TimeUnit.SECONDS);
			} catch (Exception e) {
				this.connected = false;
				broadcast("status", Map.of("type", "status", "connected", false, "error", String.valueOf(e.getMessage())));
			}
		}

		private void pollIfActive() {
			if (!emitters.isEmpty() && connected) {
				requestAllReads();
			}
		}

		synchronized void stop() {
			if (pollTask != null) {
				pollTask.cancel(false);
				pollTask = null;
			}
			if (resourcesTask != null) {
				resourcesTask.cancel(false);
				resourcesTask = null;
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
					if (!process.waitFor(700, TimeUnit.MILLISECONDS)) {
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

		@SuppressWarnings("unchecked")
		void requestAllReads() {
			if (emitters.isEmpty()) return;
			// 1. Poll delegates
			Map<String, List<String>> topicRefs = new LinkedHashMap<>();
			for (Map<String, Object> delMap : activeDelegateMaps) {
				String dTopic = stringVal(delMap.get("topic"));
				if (dTopic.isEmpty()) continue;
				List<String> refs = new ArrayList<>();
				Set<String> seen = new LinkedHashSet<>();
				StringBuilder cmd = new StringBuilder();
				Object itemsObj = delMap.get("items");
				if (itemsObj instanceof List<?> items) {
					for (Object itObj : items) {
						if (itObj instanceof Map<?, ?> im) {
							appendDelegateTelemetryItem((Map<String, Object>) im, seen, refs, cmd);
						}
					}
				}
				if (cmd.length() > 0) {
					topicRefs.put(dTopic, refs);
					publish(dTopic, cmd.toString());
				}
			}
			if (!topicRefs.isEmpty()) {
				this.requestedRefsByTopic = topicRefs;
			}

			// 2. Poll referenced 2D visual nodes via admin readVariables
			List<Integer> vizNodes = new ArrayList<>();
			for (Integer idx : referencedVizNodes) {
				DelegateVisualController.WorkingNode n = nodeByIndex.get(idx);
				if (n != null && !"DELEGATE".equals(n.type) && !"STREAM".equals(n.type)) {
					vizNodes.add(idx);
				}
			}
			for (int i = 0; i < vizNodes.size(); i++) {
				final int nIdx = vizNodes.get(i);
				scheduler.schedule(() -> {
					if (!emitters.isEmpty()) {
						lastAdminQueryNodeIndex = nIdx;
						publish("admin", "readVariables(" + nIdx + ")");
					}
				}, i * 140L, TimeUnit.MILLISECONDS);
			}
		}

		@SuppressWarnings("unchecked")
		private void appendDelegateTelemetryItem(Map<String, Object> item, Set<String> seen, List<String> refs, StringBuilder cmd) {
			Object subObj = item.get("subItems");
			if (subObj instanceof List<?> subList) {
				for (Object sub : subList) {
					if (sub instanceof Map<?, ?> sm) {
						appendDelegateTelemetryItem((Map<String, Object>) sm, seen, refs, cmd);
					}
				}
				return;
			}
			if (!Boolean.TRUE.equals(item.get("readable"))) {
				return;
			}
			if (item.get("memberRefs") instanceof List<?> mList && !mList.isEmpty()) {
				for (Object mObj : mList) {
					if (mObj != null) appendSingleTelemetryRef(String.valueOf(mObj).trim(), seen, refs, cmd);
				}
				if (item.get("companionRefs") instanceof List<?> cList) {
					for (Object cObj : cList) {
						if (cObj != null) appendSingleTelemetryRef(String.valueOf(cObj).trim(), seen, refs, cmd);
					}
				}
				return;
			}
			String ref = stringVal(item.get("ref"));
			Object idObj = item.get("targetNodeId");
			String varName = stringVal(item.get("varName"));
			if (!ref.isEmpty() && idObj instanceof Number num && !varName.isEmpty()) {
				int targetId = num.intValue();
				if (seen.add(ref)) {
					if (cmd.length() > 0) cmd.append(' ');
					cmd.append("TL_").append(targetId).append("_$").append(varName);
					refs.add(ref);
				}
			}
			String compRef = stringVal(item.get("companionRef"));
			if (!compRef.isEmpty()) {
				appendSingleTelemetryRef(compRef, seen, refs, cmd);
			}
		}

		private void appendSingleTelemetryRef(String rawRef, Set<String> seen, List<String> refs, StringBuilder cmd) {
			Matcher m = Pattern.compile("^\\$([0-9]+)\\$([A-Za-z0-9_]+)$").matcher(rawRef);
			if (m.matches() && seen.add(rawRef)) {
				if (cmd.length() > 0) cmd.append(' ');
				cmd.append("TL_").append(m.group(1)).append("_$").append(m.group(2));
				refs.add(rawRef);
			}
		}

		void recordVarUpdate(int nodeIndex, String varKey, String val) {
			String normVar = varKey.startsWith("$") ? varKey : ("$" + varKey);
			String cleanVal = "null".equalsIgnoreCase(val) ? "" : val;
			String prevVar = liveVarValues.put(nodeIndex + ":" + normVar, cleanVal);
			String ref = "$" + nodeIndex + normVar;
			String prevRef = liveRefValues.put(ref, cleanVal);
			if (cleanVal.equals(prevVar) && cleanVal.equals(prevRef)) {
				return;
			}
			broadcast("telemetry", Map.of(
					"type", "telemetry",
					"nodeIndex", nodeIndex,
					"varName", normVar,
					"value", cleanVal,
					"refValues", Map.of(ref, cleanVal),
					"updatedAt", LocalTime.now().format(TIME_FMT)
			));
		}

		private void readLoop(Process proc) {
			try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = br.readLine()) != null) {
					String trimmed = line.trim();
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
								scheduler.schedule(this::requestAllReads, 200, TimeUnit.MILLISECONDS);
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
			if (payload.isEmpty()) return;
			if (brokerExternal && networkTrafficTracker != null) {
				networkTrafficTracker.recordRx(NetworkTrafficTracker.PART_MQTT_EXTERNAL, payload.getBytes(StandardCharsets.UTF_8).length + 16L, false);
			}

			if (payload.contains("RD_")) {
				List<String> reqRefs = requestedRefsByTopic.get(topic);
				if (reqRefs != null && !reqRefs.isEmpty()) {
					Map<String, String> values = new LinkedHashMap<>();
					List<String> rdTokens = new ArrayList<>();
					for (String tok : payload.split("\\s+")) {
						if (tok.startsWith("RD_")) rdTokens.add(tok);
					}
					for (int i = 0; i < rdTokens.size() && i < reqRefs.size(); i++) {
						String[] parts = rdTokens.get(i).split("_", 3);
						if (parts.length == 3) {
							String r = reqRefs.get(i);
							String val = "NULL".equalsIgnoreCase(parts[2]) ? "" : parts[2];
							String prev = liveRefValues.put(r, val);
							if (!val.equals(prev)) {
								values.put(r, val);
							}
						}
					}
					if (!values.isEmpty()) {
						broadcast("telemetry", Map.of("type", "telemetry", "refValues", values));
					}
				}
			}

			if ("admin".equals(topic)) {
				if (payload.startsWith("--response--")) {
					String inner = payload
							.replaceFirst("^--response--", "")
							.replaceFirst("--end response--\\s*$", "")
							.trim();
					Integer activeIdx = lastAdminQueryNodeIndex;
					if (activeIdx != null && inner.contains("$") && inner.contains("=")) {
						Map<String, String> changedRefVals = new LinkedHashMap<>();
						Map<String, String> changedVarVals = new LinkedHashMap<>();
						for (String rawLine : inner.split("\\R")) {
							String clean = rawLine.trim().replaceAll("\\s+", " ");
							int eq = clean.indexOf('=');
							if (eq < 0) continue;
							Matcher vm = Pattern.compile("\\$[A-Za-z0-9_]+").matcher(clean.substring(0, eq));
							if (!vm.find()) continue;
							String vName = vm.group();
							String vVal = unquote(clean.substring(eq + 1).trim());
							if ("null".equalsIgnoreCase(vVal)) vVal = "";
							String normVar = vName.startsWith("$") ? vName : ("$" + vName);
							String varKey = activeIdx + ":" + normVar;
							String refKey = "$" + activeIdx + normVar;
							String prevVar = liveVarValues.put(varKey, vVal);
							String prevRef = liveRefValues.put(refKey, vVal);
							if (!vVal.equals(prevVar) || !vVal.equals(prevRef)) {
								changedVarVals.put(varKey, vVal);
								changedRefVals.put(refKey, vVal);
							}
						}
						if (!changedRefVals.isEmpty()) {
							broadcast("telemetry", Map.of(
									"type", "telemetry",
									"nodeIndex", activeIdx,
									"refValues", changedRefVals,
									"varValues", changedVarVals,
									"updatedAt", LocalTime.now().format(TIME_FMT)
							));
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
						recordVarUpdate(nIdx, vName, vVal);
					}
				}
			}

			DelegateVisualController.WorkingNode targetNode = nodeByTopic.get(topic);
			for (String tok : payload.split("\\s+")) {
				if (tok.isEmpty()) continue;
				if (tok.startsWith("RI_")) {
					int u1 = tok.indexOf('_');
					int u2 = tok.indexOf('_', u1 + 1);
					if (u2 > u1) {
						try {
							int reqNodeIdx = Integer.parseInt(tok.substring(u1 + 1, u2));
							String rest = tok.substring(u2 + 1);
							int u3 = rest.indexOf('_');
							if (u3 > 0) {
								String rawVar = rest.substring(0, u3).replaceFirst("^\\$", "");
								String writeVal = rest.substring(u3 + 1);
								recordVarUpdate(reqNodeIdx, "$" + rawVar, writeVal);
							}
						} catch (NumberFormatException ignored) {}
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
				emitter.send(SseEmitter.event().name(eventName).data(objectMapper.writeValueAsString(data)));
			} catch (Exception e) {
				removeEmitter(emitter);
			}
		}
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

	private Path resolveDashboardsDir() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("user-dashboards");
	}

	private Path resolveImagesDir() {
		return resolveDashboardsDir().resolve("images");
	}

	private Path resolveDashboardsFile() {
		return resolveDashboardsDir().resolve("dashboards.json");
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> readDashboardsLocked() throws IOException {
		Path file = resolveDashboardsFile();
		if (!Files.isRegularFile(file)) {
			return new ArrayList<>();
		}
		String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
		if (raw.isEmpty()) {
			return new ArrayList<>();
		}
		Object parsed = objectMapper.readValue(raw, Object.class);
		if (parsed instanceof List<?> list) {
			List<Map<String, Object>> out = new ArrayList<>();
			for (Object item : list) {
				if (item instanceof Map<?, ?> m) {
					out.add(new LinkedHashMap<>((Map<String, Object>) m));
				}
			}
			return out;
		}
		return new ArrayList<>();
	}

	private void writeDashboardsLocked(List<Map<String, Object>> dashboards) throws IOException {
		Files.createDirectories(resolveDashboardsDir());
		String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(dashboards);
		Files.writeString(resolveDashboardsFile(), json, StandardCharsets.UTF_8);
	}

	private static String sanitizeId(String raw) {
		if (raw == null) return null;
		String t = raw.trim();
		return SAFE_ID_PATTERN.matcher(t).matches() ? t : null;
	}

	private static String sanitizeSlug(String raw) {
		if (raw == null) return null;
		String cleaned = raw.trim().toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9_-]+", "-")
				.replaceAll("^-+|-+$", "");
		if (cleaned.length() > 64) {
			cleaned = cleaned.substring(0, 64);
		}
		return SAFE_SLUG_PATTERN.matcher(cleaned).matches() ? cleaned : null;
	}

	private static int clampInt(Object raw, int min, int max, int fallback) {
		if (raw == null) return fallback;
		try {
			int v = (int) Math.round(Double.parseDouble(String.valueOf(raw).trim()));
			return Math.max(min, Math.min(max, v));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static double clampDouble(Object raw, double min, double max, double fallback) {
		if (raw == null) return fallback;
		try {
			double v = Double.parseDouble(String.valueOf(raw).trim());
			if (Double.isNaN(v) || Double.isInfinite(v)) return fallback;
			return Math.max(min, Math.min(max, v));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String sanitizeSafeImageFile(Object raw) {
		String s = stringVal(raw);
		if (s.isEmpty() || !SAFE_FILENAME_PATTERN.matcher(s).matches() || s.contains("..")) {
			return "";
		}
		return s;
	}

	private static final List<String> BRIGHT_DEFAULT_GRADIENTS = List.of(
			"linear-gradient(135deg, #f1f5f9 0%, #e9eff7 52%, #eef2ff 100%)",
			"linear-gradient(135deg, #e0f2fe 0%, #f0f9ff 50%, #e0e7ff 100%)",
			"linear-gradient(135deg, #dcfce7 0%, #ecfeff 55%, #f0fdf4 100%)",
			"linear-gradient(135deg, #ffedd5 0%, #fef3c7 50%, #fce7f3 100%)",
			"linear-gradient(135deg, #f3e8ff 0%, #eef2ff 55%, #e0f2fe 100%)",
			"linear-gradient(135deg, #cffafe 0%, #e0f2fe 50%, #f8fafc 100%)",
			"linear-gradient(135deg, #ffe4e6 0%, #fce7f3 50%, #f5f3ff 100%)",
			"linear-gradient(135deg, #fef9c3 0%, #fef3c7 50%, #ecfccb 100%)",
			"linear-gradient(135deg, #f8fafc 0%, #e2e8f0 55%, #eef2ff 100%)",
			"linear-gradient(135deg, #d1fae5 0%, #e0f2fe 50%, #fef9c3 100%)"
	);

	private static Map<String, Object> sanitizeTheme(Object rawTheme) {
		Map<?, ?> src = rawTheme instanceof Map<?, ?> m ? m : Collections.emptyMap();
		Map<String, Object> t = new LinkedHashMap<>();
		String mode = stringVal(src.get("mode")).toLowerCase(Locale.ROOT);
		if ("dark".equals(mode)) mode = "cyber_dark";
		if ("midnight".equals(mode)) mode = "cobalt";
		if (!List.of("light", "cyber_dark", "obsidian", "cobalt", "slate").contains(mode)) mode = "light";
		t.put("mode", mode);
		boolean isLight = "light".equals(mode);

		String accent = stringVal(src.get("accentColor"));
		t.put("accentColor", accent.matches("^#[0-9a-fA-F]{6}$") ? accent : (isLight ? "#2f81f7" : "#38bdf8"));

		String bgType = stringVal(src.get("bgType")).toLowerCase(Locale.ROOT);
		if (!List.of("solid", "gradient", "image").contains(bgType)) bgType = "gradient";
		t.put("bgType", bgType);

		String bgColor = stringVal(src.get("bgColor"));
		t.put("bgColor", bgColor.matches("^#[0-9a-fA-F]{6}$") ? bgColor : (isLight ? "#f1f5f9" : "#060b16"));

		String bgGrad = stringVal(src.get("bgGradient"));
		if (bgGrad.isEmpty() || bgGrad.contains("<") || bgGrad.contains(";")) {
			bgGrad = BRIGHT_DEFAULT_GRADIENTS.get(0);
		}
		t.put("bgGradient", bgGrad);
		t.put("bgImage", sanitizeSafeImageFile(src.get("bgImage")));
		String bgImgSrc = stringVal(src.get("bgImageSource")).toLowerCase(Locale.ROOT);
		t.put("bgImageSource", "viz2d".equals(bgImgSrc) ? "viz2d" : "ud");
		double defaultOverlay = isLight ? 0.0 : 0.25;
		t.put("bgOverlayOpacity", clampDouble(src.get("bgOverlayOpacity"), 0.0, 0.9, defaultOverlay));
		t.put("cardBgOpacity", clampDouble(src.get("cardBgOpacity"), 0.55, 1.0, isLight ? 0.96 : 0.78));
		t.put("cardRadius", clampInt(src.get("cardRadius"), 4, 24, 14));
		t.put("showHeader", src.get("showHeader") == null || Boolean.parseBoolean(String.valueOf(src.get("showHeader"))));
		t.put("avatarImage", sanitizeSafeImageFile(src.get("avatarImage")));

		// Typography customization
		String fontFamily = stringVal(src.get("fontFamily")).toLowerCase(Locale.ROOT);
		if (!List.of("system", "clean", "rounded", "geometric", "serif", "classic", "mono").contains(fontFamily)) {
			fontFamily = "system";
		}
		t.put("fontFamily", fontFamily);
		t.put("fontSizePx", clampInt(src.get("fontSizePx"), 11, 28, 14));
		String fontColor = stringVal(src.get("fontColor"));
		t.put("fontColor", fontColor.matches("^#[0-9a-fA-F]{6}$") ? fontColor : "");

		// Top bar Clock configuration (replaces Clock card in Studio)
		t.put("showBannerClock", Boolean.parseBoolean(String.valueOf(src.get("showBannerClock"))));
		String bClockStyle = stringVal(src.get("bannerClockStyle")).toLowerCase(Locale.ROOT);
		if (!List.of("digital", "pill", "minimal").contains(bClockStyle)) bClockStyle = "digital";
		t.put("bannerClockStyle", bClockStyle);
		t.put("bannerClock24h", src.get("bannerClock24h") == null || Boolean.parseBoolean(String.valueOf(src.get("bannerClock24h"))));
		t.put("bannerClockSeconds", src.get("bannerClockSeconds") == null || Boolean.parseBoolean(String.valueOf(src.get("bannerClockSeconds"))));
		t.put("bannerClockDate", src.get("bannerClockDate") == null || Boolean.parseBoolean(String.valueOf(src.get("bannerClockDate"))));
		String tz = stringVal(src.get("bannerClockTz"));
		if (tz.length() > 64) tz = tz.substring(0, 64);
		t.put("bannerClockTz", tz);

		// AI Assistant visibility toggle and scoped control permission
		t.put("showAiAssistant", Boolean.parseBoolean(String.valueOf(src.get("showAiAssistant"))));
		t.put("aiAllowControl", src.get("aiAllowControl") == null || Boolean.parseBoolean(String.valueOf(src.get("aiAllowControl"))));
		return t;
	}

	private static Map<String, Object> sanitizeAnalyticsPlot(Map<?, ?> rawCfg, boolean autoRefresh) {
		String trackMode = stringVal(rawCfg.get("trackMode")).toLowerCase(Locale.ROOT);
		if (!List.of("user", "element", "calculated", "target", "system").contains(trackMode)) {
			String legacyRole = stringVal(rawCfg.get("chartRole"));
			if ("elements".equals(legacyRole)) trackMode = "element";
			else if ("actorIp".equals(legacyRole) || !stringVal(rawCfg.get("subject")).isEmpty()) trackMode = "user";
			else trackMode = "system";
		}
		String role = stringVal(rawCfg.get("chartRole"));
		if (!List.of("timeline", "distribution", "actorIp", "elements").contains(role)) {
			role = ("element".equals(trackMode) || "calculated".equals(trackMode))
					? "elements"
					: ("user".equals(trackMode) ? "actorIp" : "timeline");
		}
		String chartType = stringVal(rawCfg.get("chartType"));
		if (!List.of("bar", "line", "area", "donut", "pie", "heatmap", "step", "point").contains(chartType)) {
			chartType = "element".equals(trackMode) ? "step" : ("calculated".equals(trackMode) ? "area" : "bar");
		}
		String groupBy = stringVal(rawCfg.get("groupBy"));
		if (!List.of("category", "typeName", "severity").contains(groupBy)) groupBy = "typeName";
		String window = stringVal(rawCfg.get("window"));
		if (!List.of("1h", "6h", "24h", "today", "7d", "30d", "all").contains(window)) window = "24h";
		String bucket = stringVal(rawCfg.get("bucket"));
		if (!List.of("auto", "minute", "hour", "day").contains(bucket)) bucket = "auto";
		String plotTheme = stringVal(rawCfg.get("theme"));
		if (plotTheme.isEmpty()) plotTheme = "ggplot2";
		boolean isAdminFilter = Boolean.parseBoolean(String.valueOf(rawCfg.get("isAdminFilter")));
		String subjectVal = stringVal(rawCfg.get("subject"));
		String ipVal = isAdminFilter ? stringVal(rawCfg.get("ipAddress")) : "";
		String plotTitle = stringVal(rawCfg.get("title"));
		if (plotTitle.length() > 80) plotTitle = plotTitle.substring(0, 80);
		String xAxisTitle = stringVal(rawCfg.get("xAxisTitle"));
		if (xAxisTitle.length() > 80) xAxisTitle = xAxisTitle.substring(0, 80);
		String yAxisTitle = stringVal(rawCfg.get("yAxisTitle"));
		if (yAxisTitle.length() > 80) yAxisTitle = yAxisTitle.substring(0, 80);

		List<String> elementFilters = sanitizeElementFilters(rawCfg.get("elementFilters"), rawCfg.get("elementFilter"));
		String singleElem = elementFilters.size() == 1 ? elementFilters.get(0) : "";
		Map<String, String> elementLabels = sanitizeElementLabels(rawCfg.get("elementLabels"));
		Map<String, Double> elementRates = sanitizeElementRates(rawCfg.get("elementRates"));

		String calcMode = stringVal(rawCfg.get("calcMode")).toLowerCase(Locale.ROOT);
		if (!List.of("cumulative_total", "cumulative_by_element", "bucket_total", "bucket_by_element", "summary_by_element", "instant_total").contains(calcMode)) {
			calcMode = "cumulative_total";
		}
		String calcUnit = rawCfg.get("calcUnit") != null ? String.valueOf(rawCfg.get("calcUnit")).trim() : "kWh";
		if (calcUnit.length() > 24) calcUnit = calcUnit.substring(0, 24);

		String plotGroupBy = stringVal(rawCfg.get("plotGroupBy"));
		if (!List.of("auto", "element", "state", "time", "category", "typeName", "source", "severity", "subject").contains(plotGroupBy)) {
			plotGroupBy = "auto";
		}
		String plotMetric = stringVal(rawCfg.get("plotMetric")).toLowerCase(Locale.ROOT);
		if (!List.of("count", "on_off_split", "on_duration_min", "avg_value", "min_value", "max_value").contains(plotMetric)) {
			plotMetric = "count";
		}
		boolean showPoints = rawCfg.get("showPoints") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showPoints")));
		String curveStyle = stringVal(rawCfg.get("curveStyle")).toLowerCase(Locale.ROOT);
		if (!List.of("auto", "linear", "monotone", "step-after").contains(curveStyle)) {
			curveStyle = "auto";
		}
		double strokeWidth = clampDouble(rawCfg.get("strokeWidth"), 1.0, 6.0, 2.2);
		String barOrientation = stringVal(rawCfg.get("barOrientation")).toLowerCase(Locale.ROOT);
		if (!List.of("auto", "vertical", "horizontal").contains(barOrientation)) {
			barOrientation = "auto";
		}
		String barMode = stringVal(rawCfg.get("barMode")).toLowerCase(Locale.ROOT);
		if (!List.of("stacked", "grouped").contains(barMode)) {
			barMode = "stacked";
		}
		boolean showValues = rawCfg.get("showValues") != null && Boolean.parseBoolean(String.valueOf(rawCfg.get("showValues")));
		String legendPosition = stringVal(rawCfg.get("legendPosition")).toLowerCase(Locale.ROOT);
		if (!List.of("auto", "right", "bottom", "top", "none").contains(legendPosition)) {
			legendPosition = "auto";
		}

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("title", plotTitle);
		out.put("xAxisTitle", xAxisTitle);
		out.put("yAxisTitle", yAxisTitle);
		out.put("trackMode", trackMode);
		out.put("isAdminFilter", isAdminFilter);
		out.put("chartRole", role);
		out.put("chartType", chartType);
		out.put("groupBy", groupBy);
		out.put("plotGroupBy", plotGroupBy);
		out.put("plotMetric", plotMetric);
		out.put("window", window);
		out.put("bucket", bucket);
		out.put("theme", plotTheme);
		out.put("showPoints", showPoints);
		out.put("curveStyle", curveStyle);
		out.put("strokeWidth", strokeWidth);
		out.put("barOrientation", barOrientation);
		out.put("barMode", barMode);
		out.put("showValues", showValues);
		out.put("legendPosition", legendPosition);
		out.put("category", stringVal(rawCfg.get("category")));
		out.put("subject", subjectVal);
		out.put("ipAddress", ipVal);
		out.put("elementFilter", singleElem);
		out.put("elementFilters", elementFilters);
		out.put("elementLabels", elementLabels);
		out.put("elementRates", elementRates);
		out.put("calcMode", calcMode);
		out.put("calcUnit", calcUnit);
		out.put("targetFilter", stringVal(rawCfg.get("targetFilter")));
		out.put("autoRefresh", autoRefresh);
		return out;
	}

	private static Map<String, Double> sanitizeElementRates(Object rawRatesObj) {
		Map<String, Double> out = new LinkedHashMap<>();
		if (!(rawRatesObj instanceof Map<?, ?> map)) return out;
		for (Map.Entry<?, ?> e : map.entrySet()) {
			String k = stringVal(e.getKey());
			if (k.isEmpty()) continue;
			if (k.length() > 160) k = k.substring(0, 160);
			double rate = clampDouble(e.getValue(), -1e9, 1e9, 1.0);
			out.put(k, rate);
			if (out.size() >= 64) break;
		}
		return out;
	}

	private static Map<String, String> sanitizeElementLabels(Object rawLabelsObj) {
		Map<String, String> out = new LinkedHashMap<>();
		if (!(rawLabelsObj instanceof Map<?, ?> map)) return out;
		for (Map.Entry<?, ?> e : map.entrySet()) {
			String k = stringVal(e.getKey());
			String v = stringVal(e.getValue());
			if (k.isEmpty() || v.isEmpty()) continue;
			if (k.length() > 160) k = k.substring(0, 160);
			if (v.length() > 80) v = v.substring(0, 80);
			out.put(k, v);
			if (out.size() >= 64) break;
		}
		return out;
	}

	private static List<String> sanitizeElementFilters(Object rawListObj, Object rawSingleObj) {
		List<String> out = new ArrayList<>();
		if (rawListObj instanceof List<?> list) {
			for (Object o : list) {
				String s = stringVal(o);
				if (!s.isEmpty() && !out.contains(s)) {
					out.add(s);
					if (out.size() >= 64) break;
				}
			}
		}
		String single = stringVal(rawSingleObj);
		if (!single.isEmpty() && !out.contains(single) && out.size() < 64) {
			out.add(single);
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> sanitizeWidgets(Object rawWidgets) {
		List<Map<String, Object>> out = new ArrayList<>();
		if (!(rawWidgets instanceof List<?> list)) {
			return out;
		}
		for (Object wObj : list) {
			if (!(wObj instanceof Map<?, ?> src)) continue;
			String id = sanitizeId(src.get("id") == null ? null : String.valueOf(src.get("id")));
			if (id == null) id = "w_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
			String type = stringVal(src.get("type")).toLowerCase(Locale.ROOT);
			if (!List.of("delegate", "viz2d", "nodemap", "analytics", "analytics_table", "system_resources", "single_element", "clock", "image").contains(type)) {
				continue;
			}
			String title = stringVal(src.get("title"));
			if (title.length() > 80) title = title.substring(0, 80);

			int colSpan = clampInt(src.get("colSpan"), 1, 12, "single_element".equals(type) ? 2 : 6);
			boolean newRow = Boolean.parseBoolean(String.valueOf(src.get("newRow")));
			int heightPx = clampInt(src.get("heightPx"), 0, 1200, 0);
			if (heightPx > 0 && heightPx < 140) heightPx = 140;

			Map<String, Object> cfgOut = new LinkedHashMap<>();
			Map<String, Object> rawCfg = src.get("config") instanceof Map<?, ?> cm
					? new LinkedHashMap<>((Map<String, Object>) cm)
					: new LinkedHashMap<>();

			switch (type) {
				case "delegate" -> {
					cfgOut.put("delegateIndex", parseInt(rawCfg.get("delegateIndex"), -1));
					cfgOut.put("compact", Boolean.parseBoolean(String.valueOf(rawCfg.get("compact"))));
				}
				case "viz2d" -> {
					cfgOut.put("vizWidgetId", sanitizeId(stringVal(rawCfg.get("vizWidgetId"))) != null
							? sanitizeId(stringVal(rawCfg.get("vizWidgetId"))) : "");
				}
				case "nodemap" -> {
					cfgOut.put("interactive", rawCfg.get("interactive") != null && Boolean.parseBoolean(String.valueOf(rawCfg.get("interactive"))));
					cfgOut.put("showLegend", rawCfg.get("showLegend") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showLegend"))));
				}
				case "analytics" -> {
					String plotsLayout = stringVal(rawCfg.get("plotsLayout")).toLowerCase(Locale.ROOT);
					if (!List.of("stack", "grid").contains(plotsLayout)) plotsLayout = "stack";
					boolean autoRefresh = rawCfg.get("autoRefresh") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("autoRefresh")));

					List<Map<String, Object>> plotsOut = new ArrayList<>();
					if (rawCfg.get("plots") instanceof List<?> rawPlots) {
						for (Object pObj : rawPlots) {
							if (!(pObj instanceof Map<?, ?> pm)) continue;
							plotsOut.add(sanitizeAnalyticsPlot(pm, autoRefresh));
							if (plotsOut.size() >= 6) break;
						}
					}
					if (plotsOut.isEmpty()) {
						plotsOut.add(sanitizeAnalyticsPlot(rawCfg, autoRefresh));
					}

					Map<String, Object> primary = plotsOut.get(0);
					cfgOut.putAll(primary);
					cfgOut.remove("title");
					cfgOut.put("plotsLayout", plotsLayout);
					cfgOut.put("plots", plotsOut);
					cfgOut.put("autoRefresh", autoRefresh);
				}
				case "analytics_table" -> {
					String tableMode = stringVal(rawCfg.get("tableMode")).toLowerCase(Locale.ROOT);
					if (!List.of("delegate_logins", "user_activity", "element_changes", "system_events").contains(tableMode)) {
						tableMode = "user_activity";
					}
					String window = stringVal(rawCfg.get("window"));
					if (!List.of("1h", "6h", "24h", "7d", "30d", "all").contains(window)) {
						window = "24h";
					}
					String activityScope = stringVal(rawCfg.get("activityScope")).toLowerCase(Locale.ROOT);
					if (!List.of("all", "logins", "commands", "security").contains(activityScope)) {
						activityScope = "all";
					}
					String elementKind = stringVal(rawCfg.get("elementKind")).toLowerCase(Locale.ROOT);
					if (!List.of("all", "switch", "signal", "sensor", "trigger", "list").contains(elementKind)) {
						elementKind = "all";
					}
					boolean isAdminFilter = Boolean.parseBoolean(String.valueOf(rawCfg.get("isAdminFilter")));
					String ipVal = isAdminFilter ? stringVal(rawCfg.get("ipAddress")) : "";
					int rowLimit = clampInt(rawCfg.get("rowLimit"), 5, 500, 25);
					cfgOut.put("tableMode", tableMode);
					cfgOut.put("window", window);
					cfgOut.put("userFilter", stringVal(rawCfg.get("userFilter")));
					cfgOut.put("isAdminFilter", isAdminFilter);
					cfgOut.put("ipAddress", ipVal);
					cfgOut.put("targetFilter", stringVal(rawCfg.get("targetFilter")));
					cfgOut.put("activityScope", activityScope);
					cfgOut.put("elementKind", elementKind);
					cfgOut.put("elementFilter", stringVal(rawCfg.get("elementFilter")));
					cfgOut.put("category", stringVal(rawCfg.get("category")));
					cfgOut.put("search", stringVal(rawCfg.get("search")));
					cfgOut.put("rowLimit", rowLimit);
					cfgOut.put("autoRefresh", rawCfg.get("autoRefresh") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("autoRefresh"))));
					cfgOut.put("showIpColumn", Boolean.parseBoolean(String.valueOf(rawCfg.get("showIpColumn"))));
					cfgOut.put("showSearch", rawCfg.get("showSearch") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showSearch"))));
					cfgOut.put("compactRows", Boolean.parseBoolean(String.valueOf(rawCfg.get("compactRows"))));
				}
				case "system_resources" -> {
					String layout = stringVal(rawCfg.get("layout")).toLowerCase(Locale.ROOT);
					if (!List.of("cards", "bars").contains(layout)) layout = "cards";
					cfgOut.put("showCpu", rawCfg.get("showCpu") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showCpu"))));
					cfgOut.put("showRam", rawCfg.get("showRam") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showRam"))));
					cfgOut.put("showDisk", rawCfg.get("showDisk") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showDisk"))));
					cfgOut.put("showNetwork", rawCfg.get("showNetwork") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showNetwork"))));
					cfgOut.put("showNetworkBreakdown", rawCfg.get("showNetworkBreakdown") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showNetworkBreakdown"))));
					cfgOut.put("alwaysShowNetworkTable", Boolean.parseBoolean(String.valueOf(rawCfg.get("alwaysShowNetworkTable"))));
					cfgOut.put("showSparkDetails", rawCfg.get("showSparkDetails") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showSparkDetails"))));
					cfgOut.put("autoRefresh", rawCfg.get("autoRefresh") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("autoRefresh"))));
					cfgOut.put("refreshIntervalSec", clampInt(rawCfg.get("refreshIntervalSec"), 2, 60, 3));
					cfgOut.put("layout", layout);
				}
				case "single_element" -> {
					String kind = stringVal(rawCfg.get("elementKind")).toLowerCase(Locale.ROOT);
					if (!List.of("switch", "sensor", "signal", "trigger", "list").contains(kind)) {
						kind = "switch";
					}
					String rVar = DelegateVisualController.normalizeVarKey(stringVal(rawCfg.get("readingVar")));
					String fVar = DelegateVisualController.normalizeVarKey(stringVal(rawCfg.get("forceVar")));
					if ("sensor".equals(kind) || "signal".equals(kind)) {
						fVar = "";
					}
					String onVal = stringVal(rawCfg.get("onValue"));
					String offVal = stringVal(rawCfg.get("offValue"));
					String label = stringVal(rawCfg.get("label"));
					if (label.length() > 80) label = label.substring(0, 80);
					String unit = stringVal(rawCfg.get("unit"));
					if (unit.length() > 24) unit = unit.substring(0, 24);
					cfgOut.put("nodeIndex", Math.max(0, parseInt(rawCfg.get("nodeIndex"), 0)));
					cfgOut.put("elementKind", kind);
					cfgOut.put("readingVar", rVar);
					cfgOut.put("forceVar", fVar);
					cfgOut.put("label", label);
					cfgOut.put("unit", unit);
					cfgOut.put("onValue", onVal.isEmpty() ? "1" : onVal);
					cfgOut.put("offValue", offVal.isEmpty() ? "0" : offVal);
				}
				case "clock" -> {
					String style = stringVal(rawCfg.get("clockStyle")).toLowerCase(Locale.ROOT);
					if (!List.of("digital", "card", "minimal").contains(style)) style = "digital";
					cfgOut.put("clockStyle", style);
					cfgOut.put("format24h", rawCfg.get("format24h") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("format24h"))));
					cfgOut.put("showSeconds", rawCfg.get("showSeconds") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showSeconds"))));
					cfgOut.put("showDate", rawCfg.get("showDate") == null || Boolean.parseBoolean(String.valueOf(rawCfg.get("showDate"))));
					cfgOut.put("timeZone", stringVal(rawCfg.get("timeZone")));
				}
				case "image" -> {
					String srcKind = stringVal(rawCfg.get("imageSource")).toLowerCase(Locale.ROOT);
					if (!"viz2d".equals(srcKind)) srcKind = "ud";
					String fit = stringVal(rawCfg.get("fit")).toLowerCase(Locale.ROOT);
					if (!List.of("cover", "contain", "avatar").contains(fit)) fit = "cover";
					String imgRole = stringVal(rawCfg.get("imageRole")).toLowerCase(Locale.ROOT);
					if (!List.of("photo", "custom").contains(imgRole)) imgRole = "custom";
					int imgW = clampInt(rawCfg.get("imageWidthPx"), 0, 2400, 0);
					int imgH = clampInt(rawCfg.get("imageHeightPx"), 0, 1200, 180);
					cfgOut.put("imageSource", srcKind);
					cfgOut.put("filename", sanitizeSafeImageFile(rawCfg.get("filename")));
					cfgOut.put("fit", fit);
					cfgOut.put("imageRole", imgRole);
					cfgOut.put("imageWidthPx", imgW);
					cfgOut.put("imageHeightPx", imgH);
					cfgOut.put("caption", stringVal(rawCfg.get("caption")));
				}
			}

			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("id", id);
			entry.put("type", type);
			entry.put("title", title);
			entry.put("colSpan", colSpan);
			entry.put("newRow", newRow);
			entry.put("heightPx", heightPx);
			entry.put("config", cfgOut);
			out.add(entry);
		}
		return out;
	}

	private static Map<String, Object> sanitizeDashboardForAdmin(Map<String, Object> d) {
		Map<String, Object> copy = new LinkedHashMap<>(d);
		String hash = stringVal(d.get("passwordHash"));
		String user = stringVal(d.get("username"));
		boolean hasPass = SAFE_SHA256_PATTERN.matcher(hash).matches();
		copy.remove("password");
		copy.remove("passwordHash");
		copy.put("username", user);
		copy.put("hasPassword", hasPass);

		List<Map<String, Object>> safeUsers = new ArrayList<>();
		boolean anyExtraAuth = false;
		if (d.get("users") instanceof List<?> rawUsers) {
			for (Object uObj : rawUsers) {
				if (!(uObj instanceof Map<?, ?> um)) continue;
				String uName = stringVal(um.get("username"));
				String uHash = stringVal(um.get("passwordHash"));
				boolean uHasPass = SAFE_SHA256_PATTERN.matcher(uHash).matches();
				if (uName.isEmpty()) continue;
				if (uHasPass) anyExtraAuth = true;
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("username", uName);
				entry.put("hasPassword", uHasPass);
				safeUsers.add(entry);
			}
		}
		copy.put("users", safeUsers);
		copy.put("requiresAuth", (hasPass && !user.isEmpty()) || anyExtraAuth);
		copy.put("url", "/u/" + stringVal(d.get("slug")));
		return copy;
	}

	private static boolean requiresAuth(Map<String, Object> d) {
		String user = stringVal(d.get("username"));
		String hash = stringVal(d.get("passwordHash"));
		if (!user.isEmpty() && SAFE_SHA256_PATTERN.matcher(hash).matches()) {
			return true;
		}
		if (d.get("users") instanceof List<?> rawUsers) {
			for (Object uObj : rawUsers) {
				if (!(uObj instanceof Map<?, ?> um)) continue;
				if (!stringVal(um.get("username")).isEmpty()
						&& SAFE_SHA256_PATTERN.matcher(stringVal(um.get("passwordHash"))).matches()) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean hasUserAccount(Map<String, Object> d, String username) {
		if (username == null || username.isEmpty()) return false;
		String user = stringVal(d.get("username"));
		String hash = stringVal(d.get("passwordHash"));
		if (user.equals(username) && SAFE_SHA256_PATTERN.matcher(hash).matches()) {
			return true;
		}
		if (d.get("users") instanceof List<?> rawUsers) {
			for (Object uObj : rawUsers) {
				if (!(uObj instanceof Map<?, ?> um)) continue;
				if (stringVal(um.get("username")).equals(username)
						&& SAFE_SHA256_PATTERN.matcher(stringVal(um.get("passwordHash"))).matches()) {
					return true;
				}
			}
		}
		return false;
	}

	private static String authenticateDashboardUser(Map<String, Object> d, String username, String password) {
		String actualHash = sha256Hex(password);
		String expectedUser = stringVal(d.get("username"));
		String expectedHash = stringVal(d.get("passwordHash"));
		if (!expectedUser.isEmpty() && expectedUser.equals(username) && constantTimeEqualsHex(actualHash, expectedHash)) {
			return expectedUser;
		}
		if (d.get("users") instanceof List<?> rawUsers) {
			for (Object uObj : rawUsers) {
				if (!(uObj instanceof Map<?, ?> um)) continue;
				String uName = stringVal(um.get("username"));
				String uHash = stringVal(um.get("passwordHash"));
				if (!uName.isEmpty() && uName.equals(username) && SAFE_SHA256_PATTERN.matcher(uHash).matches()
						&& constantTimeEqualsHex(actualHash, uHash)) {
					return uName;
				}
			}
		}
		return null;
	}

	private Map<String, Object> findDashboardBySlugLocked(String rawSlug) throws IOException {
		String slug = sanitizeSlug(rawSlug);
		if (slug == null) return null;
		for (Map<String, Object> d : readDashboardsLocked()) {
			if (slug.equals(stringVal(d.get("slug")))) {
				return d;
			}
		}
		return null;
	}

	private Map<String, Object> buildScopedDashboardConfig(Map<String, Object> dashboard, boolean authenticated) {
		String dashId = stringVal(dashboard.get("id"));
		String slug = stringVal(dashboard.get("slug"));
		Map<String, Object> numpad = numpadController != null ? numpadController.findNumpadForDashboard(dashId) : null;
		boolean numpadProtected = numpad != null;
		boolean reqAuth = numpadProtected || requiresAuth(dashboard);
		Map<String, Object> res = new LinkedHashMap<>();
		res.put("ok", true);
		res.put("id", dashboard.get("id"));
		res.put("slug", slug);
		res.put("title", stringVal(dashboard.get("title")).isEmpty() ? ("User Dashboard: " + slug) : dashboard.get("title"));
		res.put("subtitle", stringVal(dashboard.get("subtitle")));
		res.put("requiresAuth", reqAuth);
		res.put("authenticated", authenticated || !reqAuth);
		res.put("authMode", numpadProtected ? "numpad" : (reqAuth ? "credentials" : "none"));
		if (numpadProtected) {
			res.put("numpadId", numpad.get("id"));
			res.put("numpadName", numpad.get("name"));
			res.put("numpadDescription", numpad.get("description"));
		}
		res.put("theme", dashboard.get("theme"));

		if (reqAuth && !authenticated) {
			return res;
		}

		res.put("username", stringVal(dashboard.get("username")));
		Map<Integer, DelegateVisualController.WorkingNode> workingNodes = delegateVisualController.parseWorkingNodes();
		res.put("activeNodeCount", workingNodes != null ? workingNodes.size() : 0);
		List<Map<String, Object>> widgetsOut = new ArrayList<>();
		Object widgetsObj = dashboard.get("widgets");
		if (widgetsObj instanceof List<?> list) {
			for (Object wObj : list) {
				if (!(wObj instanceof Map<?, ?> wm)) continue;
				@SuppressWarnings("unchecked")
				Map<String, Object> wCopy = new LinkedHashMap<>((Map<String, Object>) wm);
				String wType = stringVal(wCopy.get("type")).toLowerCase(Locale.ROOT);
				@SuppressWarnings("unchecked")
				Map<String, Object> cfg = wCopy.get("config") instanceof Map<?, ?> cm
						? new LinkedHashMap<>((Map<String, Object>) cm)
						: new LinkedHashMap<>();
				wCopy.put("config", cfg);

				if ("delegate".equals(wType)) {
					int delIdx = parseInt(cfg.get("delegateIndex"), -1);
					Map<String, Object> delMap = delIdx >= 0 ? delegateController.findPublicDelegateByIndex(delIdx) : null;
					wCopy.put("delegate", delMap);
				} else if ("viz2d".equals(wType)) {
					String vizId = stringVal(cfg.get("vizWidgetId"));
					Map<String, Object> vw = !vizId.isEmpty() ? visualization2dController.findSanitizedWidgetById(vizId) : null;
					if (vw != null) {
						if (workingNodes == null) {
							workingNodes = delegateVisualController.parseWorkingNodes();
						}
						wCopy.put("viz2d", delegateVisualController.buildEnrichedVisual(vw, workingNodes));
					} else {
						wCopy.put("viz2d", null);
					}
				} else if ("single_element".equals(wType)) {
					if (workingNodes == null) {
						workingNodes = delegateVisualController.parseWorkingNodes();
					}
					wCopy.put("singleElement", buildSingleElementPayload(cfg, workingNodes));
				}
				widgetsOut.add(wCopy);
			}
		}
		res.put("widgets", widgetsOut);
		return res;
	}

	private static String extractDashboardToken(HttpServletRequest request, String queryToken) {
		if (queryToken != null && !queryToken.trim().isEmpty()) {
			return queryToken.trim();
		}
		if (request != null) {
			String hdr = request.getHeader("X-Dashboard-Token");
			if (hdr != null && !hdr.trim().isEmpty()) {
				return hdr.trim();
			}
			String auth = request.getHeader("Authorization");
			if (auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
				String tok = auth.substring(7).trim();
				if (!tok.isEmpty()) return tok;
			}
		}
		return null;
	}

	private DashboardSession resolveValidSession(Map<String, Object> dashboard, HttpServletRequest request, String queryToken) {
		String tok = extractDashboardToken(request, queryToken);
		if (tok == null) return null;
		DashboardSession session = sessions.get(tok);
		if (session == null) return null;
		long now = System.currentTimeMillis();
		if (now - session.lastAccessMillis > SESSION_TTL_MILLIS) {
			sessions.remove(tok);
			return null;
		}
		String dashId = stringVal(dashboard.get("id"));
		if (!dashId.equals(session.dashboardId) || (!session.numpadOverride && !hasUserAccount(dashboard, session.username))) {
			sessions.remove(tok);
			return null;
		}
		session.lastAccessMillis = now;
		return session;
	}

	private boolean dashboardRequiresAnyAuth(Map<String, Object> dashboard) {
		if (numpadController != null && numpadController.findNumpadForDashboard(stringVal(dashboard.get("id"))) != null) {
			return true;
		}
		return requiresAuth(dashboard);
	}

	private boolean isAuthorized(Map<String, Object> dashboard, HttpServletRequest request, String queryToken) {
		if (!dashboardRequiresAnyAuth(dashboard)) {
			return true;
		}
		return resolveValidSession(dashboard, request, queryToken) != null;
	}

	Map<String, Object> issueNumpadOverrideLogin(String dashboardId, String actorSubject) throws IOException {
		Map<String, Object> found = null;
		for (Map<String, Object> d : readDashboardsLocked()) {
			if (dashboardId != null && dashboardId.equals(stringVal(d.get("id")))) {
				found = d;
				break;
			}
		}
		if (found == null) {
			return null;
		}
		String slug = stringVal(found.get("slug"));
		String dashId = stringVal(found.get("id"));
		String actor = (actorSubject == null || actorSubject.isBlank()) ? "numpad" : actorSubject;
		String token = generateToken();
		sessions.put(token, new DashboardSession(token, dashId, slug, actor, true));
		Map<String, Object> dashCfg = buildScopedDashboardConfig(found, true);
		dashCfg.put("hash", ContentHashUtils.canonicalJsonSha256(dashCfg));
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("token", token);
		resp.put("slug", slug);
		resp.put("username", actor);
		resp.put("dashboard", dashCfg);
		return resp;
	}

	List<Map<String, Object>> listDashboardSummariesForNumpad() {
		try {
			List<Map<String, Object>> out = new ArrayList<>();
			for (Map<String, Object> d : readDashboardsLocked()) {
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("id", d.get("id"));
				item.put("slug", d.get("slug"));
				item.put("title", d.get("title"));
				out.add(item);
			}
			return out;
		} catch (Exception e) {
			return List.of();
		}
	}

	/* ======================================================================
	 * Admin Studio Endpoints (/api/user-dashboards/** — guarded by AuthFilter)
	 * ====================================================================== */

	@GetMapping(value = "/api/user-dashboards", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> listDashboardsStudio() {
		try {
			List<Map<String, Object>> dashboardsOut = new ArrayList<>();
			for (Map<String, Object> d : readDashboardsLocked()) {
				dashboardsOut.add(sanitizeDashboardForAdmin(d));
			}

			List<Map<String, Object>> vizOptions = new ArrayList<>();
			ResponseEntity<Map<String, Object>> vizResp = visualization2dController.listWidgets();
			if (vizResp.getBody() != null && vizResp.getBody().get("widgets") instanceof List<?> vl) {
				for (Object vObj : vl) {
					if (vObj instanceof Map<?, ?> vm) {
						Map<String, Object> opt = new LinkedHashMap<>();
						opt.put("id", vm.get("id"));
						opt.put("name", vm.get("name"));
						opt.put("description", vm.get("description"));
						vizOptions.add(opt);
					}
				}
			}

			List<Map<String, Object>> imagesOut = listUploadedImagesMeta();
			List<Map<String, Object>> viz2dImagesOut = listViz2dImagesMeta();

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("dashboards", dashboardsOut);
			resp.put("delegates", delegateController.listPublicDelegates());
			resp.put("viz2dWidgets", vizOptions);
			resp.put("images", imagesOut);
			resp.put("viz2dImages", viz2dImagesOut);
			resp.put("scriptElements", listScriptElementsForStudio());
			if (monitorService != null) {
				resp.put("analyticsCatalog", monitorService.getAnalyticsCatalog());
			}
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load user dashboards: " + e.getMessage()));
		}
	}

	@PostMapping(value = "/api/user-dashboards", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> saveDashboardStudio(@RequestBody Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
		}
		try {
			List<Map<String, Object>> dashboards = readDashboardsLocked();
			String rawId = stringVal(body.get("id"));
			String id = rawId.isEmpty()
					? "ud_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
					: sanitizeId(rawId);
			if (id == null) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid dashboard ID"));
			}

			Map<String, Object> existing = null;
			int existingIdx = -1;
			for (int i = 0; i < dashboards.size(); i++) {
				if (id.equals(dashboards.get(i).get("id"))) {
					existing = dashboards.get(i);
					existingIdx = i;
					break;
				}
			}

			String username = stringVal(body.get("username"));
			String rawPassword = stringVal(body.get("password"));
			boolean clearCreds = Boolean.parseBoolean(String.valueOf(body.get("clearCredentials")));
			String rawSlug = stringVal(body.get("slug"));
			String title = stringVal(body.get("title"));
			String slug = sanitizeSlug(rawSlug.isEmpty() ? (!username.isEmpty() ? username : title) : rawSlug);
			if (slug == null) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "Valid URL slug required (lowercase letters, digits, '-' or '_', e.g. 'marko')"
				));
			}

			for (Map<String, Object> d : dashboards) {
				if (!id.equals(d.get("id")) && slug.equals(stringVal(d.get("slug")))) {
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"error", "URL slug '/u/" + slug + "' is already used by another dashboard"
					));
				}
			}

			String passwordHash = "";
			if (clearCreds) {
				username = "";
				passwordHash = "";
			} else if (!username.isEmpty()) {
				if (!rawPassword.isEmpty()) {
					passwordHash = sha256Hex(rawPassword);
				} else if (existing != null && SAFE_SHA256_PATTERN.matcher(stringVal(existing.get("passwordHash"))).matches()) {
					passwordHash = stringVal(existing.get("passwordHash"));
				} else {
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"error", "Password is required when setting a dashboard username (or leave both blank for anonymous access)"
					));
				}
			} else {
				if (!rawPassword.isEmpty()) {
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"error", "Username is required when setting a password (or leave both blank for anonymous access)"
					));
				}
				username = "";
				passwordHash = "";
			}

			Map<String, String> existingExtraHashes = new LinkedHashMap<>();
			if (existing != null && existing.get("users") instanceof List<?> prevUsers) {
				for (Object puObj : prevUsers) {
					if (puObj instanceof Map<?, ?> pm) {
						String puName = stringVal(pm.get("username"));
						String puHash = stringVal(pm.get("passwordHash"));
						if (!puName.isEmpty() && SAFE_SHA256_PATTERN.matcher(puHash).matches()) {
							existingExtraHashes.put(puName, puHash);
						}
					}
				}
			}

			List<Map<String, Object>> savedExtraUsers = new ArrayList<>();
			if (!clearCreds && body.get("users") instanceof List<?> rawExtraUsers) {
				Set<String> seenUsers = new LinkedHashSet<>();
				if (!username.isEmpty()) seenUsers.add(username);
				for (Object uObj : rawExtraUsers) {
					if (!(uObj instanceof Map<?, ?> um)) continue;
					String euName = stringVal(um.get("username"));
					if (euName.isEmpty() || !seenUsers.add(euName)) continue;
					String euPass = stringVal(um.get("password"));
					String euHash = !euPass.isEmpty()
							? sha256Hex(euPass)
							: existingExtraHashes.getOrDefault(euName, "");
					if (euHash.isEmpty()) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "Password is required for dashboard user \"" + euName + "\""
						));
					}
					savedExtraUsers.add(Map.of("username", euName, "passwordHash", euHash));
				}
			}

			if (title.isEmpty()) {
				title = !username.isEmpty() ? (username + " Dashboard") : ("Dashboard " + slug);
			}

			Map<String, Object> saved = new LinkedHashMap<>();
			saved.put("id", id);
			saved.put("slug", slug);
			saved.put("title", title);
			saved.put("subtitle", stringVal(body.get("subtitle")));
			saved.put("username", username);
			saved.put("passwordHash", passwordHash);
			saved.put("users", savedExtraUsers);
			saved.put("theme", sanitizeTheme(body.get("theme")));
			saved.put("widgets", sanitizeWidgets(body.get("widgets")));
			saved.put("updatedAt", System.currentTimeMillis());

			if (existingIdx >= 0) {
				dashboards.set(existingIdx, saved);
			} else {
				dashboards.add(saved);
			}
			writeDashboardsLocked(dashboards);

			// Force active bridge context refresh if live viewers are open
			DashboardMqttBridge liveBridge = bridgesByDashId.get(id);
			if (liveBridge != null) {
				liveBridge.updateContext(saved);
			}

			List<Map<String, Object>> sanitizedList = new ArrayList<>();
			for (Map<String, Object> d : dashboards) {
				sanitizedList.add(sanitizeDashboardForAdmin(d));
			}
			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("dashboard", sanitizeDashboardForAdmin(saved));
			resp.put("dashboards", sanitizedList);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to save dashboard: " + e.getMessage()));
		}
	}

	@DeleteMapping(value = "/api/user-dashboards/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> deleteDashboardStudio(@PathVariable("id") String rawId) {
		String id = sanitizeId(rawId);
		if (id == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid dashboard ID"));
		}
		try {
			List<Map<String, Object>> dashboards = readDashboardsLocked();
			List<Map<String, Object>> remaining = new ArrayList<>();
			boolean removed = false;
			for (Map<String, Object> d : dashboards) {
				if (id.equals(d.get("id"))) {
					removed = true;
				} else {
					remaining.add(d);
				}
			}
			if (!removed) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Dashboard not found"));
			}
			writeDashboardsLocked(remaining);

			sessions.entrySet().removeIf(e -> id.equals(e.getValue().dashboardId));
			DashboardMqttBridge bridge = bridgesByDashId.remove(id);
			if (bridge != null) bridge.stop();

			List<Map<String, Object>> sanitizedList = new ArrayList<>();
			for (Map<String, Object> d : remaining) {
				sanitizedList.add(sanitizeDashboardForAdmin(d));
			}
			return ResponseEntity.ok(Map.of("ok", true, "dashboards", sanitizedList));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to delete dashboard: " + e.getMessage()));
		}
	}

	private List<Map<String, Object>> listUploadedImagesMeta() {
		List<Map<String, Object>> out = new ArrayList<>();
		Path dir = resolveImagesDir();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (var stream = Files.list(dir)) {
			stream.filter(Files::isRegularFile).sorted().forEach(p -> {
				String fname = p.getFileName().toString();
				out.add(Map.of(
						"filename", fname,
						"source", "ud",
						"url", "/api/user-dashboards/images/" + fname
				));
			});
		} catch (Exception ignored) {
		}
		return out;
	}

	private List<Map<String, Object>> listViz2dImagesMeta() {
		List<Map<String, Object>> out = new ArrayList<>();
		Path dir = visualization2dController.resolveImagesDir();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (var stream = Files.list(dir)) {
			stream.filter(Files::isRegularFile).sorted().forEach(p -> {
				String fname = p.getFileName().toString();
				out.add(Map.of(
						"filename", fname,
						"source", "viz2d",
						"url", "/api/visualizations/2d/images/" + fname
				));
			});
		} catch (Exception ignored) {
		}
		return out;
	}

	@PostMapping(value = "/api/user-dashboards/images/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> uploadDashboardImage(@RequestParam("file") MultipartFile file) {
		if (file == null || file.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No image file provided"));
		}
		String origName = file.getOriginalFilename() == null ? "image.png" : file.getOriginalFilename().trim();
		String lower = origName.toLowerCase(Locale.ROOT);
		int dot = lower.lastIndexOf('.');
		String ext = dot >= 0 ? lower.substring(dot) : "";
		if (!ALLOWED_IMAGE_EXTS.contains(ext)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Unsupported image format"));
		}
		try {
			Path imagesDir = resolveImagesDir().normalize();
			Files.createDirectories(imagesDir);
			String storedName = "ud_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + ext;
			Path target = imagesDir.resolve(storedName).normalize();
			if (!target.startsWith(imagesDir)) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid path"));
			}
			Files.write(target, file.getBytes());
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"filename", storedName,
					"originalName", origName,
					"imageUrl", "/api/user-dashboards/images/" + storedName,
					"images", listUploadedImagesMeta()
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to upload image: " + e.getMessage()));
		}
	}

	@GetMapping("/api/user-dashboards/images/{filename}")
	public ResponseEntity<byte[]> serveStudioImage(
			@PathVariable("filename") String filename,
			HttpServletRequest request,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		return serveImageFromDir(resolveImagesDir(), filename, request, ignoreCache);
	}

	@DeleteMapping(value = "/api/user-dashboards/images/{filename}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> deleteStudioImage(@PathVariable("filename") String filename) {
		String safe = sanitizeSafeImageFile(filename);
		if (safe.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid filename"));
		}
		try {
			Path dir = resolveImagesDir().normalize();
			Path target = dir.resolve(safe).normalize();
			if (target.startsWith(dir)) {
				Files.deleteIfExists(target);
			}
			return ResponseEntity.ok(Map.of("ok", true, "images", listUploadedImagesMeta()));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to delete image: " + e.getMessage()));
		}
	}

	/* ======================================================================
	 * Public / Scoped User Dashboard View & Runtime Endpoints (/u/{slug}, /api/u/{slug}/**)
	 * ====================================================================== */

	@GetMapping(value = {"/u/{slug}", "/u/{slug}/"}, produces = MediaType.TEXT_HTML_VALUE)
	public ResponseEntity<byte[]> serveUserDashboardPage(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "reload", defaultValue = "0") String reload) {
		String slug = sanitizeSlug(rawSlug);
		if (slug == null) {
			return ResponseEntity.notFound().build();
		}
		try {
			ClassPathResource res = new ClassPathResource("static/user-dashboard-view.html");
			byte[] bytes = res.getInputStream().readAllBytes();
			boolean ignoreCache = "1".equals(reload) || "true".equalsIgnoreCase(reload);
			return ContentHashUtils.buildCachedBinaryResponse(
					request,
					new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8),
					bytes,
					"user-dashboard-view.html",
					ignoreCache
			);
		} catch (Exception e) {
			return ResponseEntity.status(500).build();
		}
	}

	@GetMapping(value = "/api/u/{slug}/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedConfig(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "knownHash", required = false) String knownHash,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			boolean authed = isAuthorized(dash, request, queryToken);
			Map<String, Object> cfg = buildScopedDashboardConfig(dash, authed);
			String hash = ContentHashUtils.canonicalJsonSha256(cfg);
			if (!ignoreCache && ContentHashUtils.hashMatches(hash, knownHash)) {
				Map<String, Object> light = new LinkedHashMap<>();
				light.put("ok", true);
				light.put("unchanged", true);
				light.put("hash", hash);
				light.put("requiresAuth", cfg.get("requiresAuth"));
				light.put("authenticated", cfg.get("authenticated"));
				light.put("authMode", cfg.get("authMode"));
				return ResponseEntity.ok(light);
			}
			cfg.put("unchanged", false);
			cfg.put("hash", hash);
			return ResponseEntity.ok(cfg);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load dashboard: " + e.getMessage()));
		}
	}

	@PostMapping(value = "/api/u/{slug}/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> loginScopedDashboard(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			if (numpadController != null && numpadController.findNumpadForDashboard(stringVal(dash.get("id"))) != null) {
				return ResponseEntity.status(403).body(Map.of(
						"ok", false,
						"error", "This user dashboard is protected by Numpad authentication"
				));
			}
			if (!requiresAuth(dash)) {
				Map<String, Object> dashCfg = buildScopedDashboardConfig(dash, true);
				dashCfg.put("hash", ContentHashUtils.canonicalJsonSha256(dashCfg));
				return ResponseEntity.ok(Map.of("ok", true, "requiresAuth", false, "dashboard", dashCfg));
			}
			String username = body == null ? "" : stringVal(body.get("username"));
			String password = body == null ? "" : stringVal(body.get("password"));
			if (username.isEmpty() || password.isEmpty()) {
				return ResponseEntity.status(400).body(Map.of("ok", false, "error", "Username and password are required"));
			}
			String authenticatedUser = authenticateDashboardUser(dash, username, password);
			String slug = stringVal(dash.get("slug"));
			String dashId = stringVal(dash.get("id"));
			if (authenticatedUser == null) {
				if (monitorService != null) {
					monitorService.recordEvent("Delegate Login Failed", username,
							"dashboard=\"" + dash.get("title") + "\" (/u/" + slug + "), user=\"" + username + "\"",
							MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
				}
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid username or password"));
			}

			String token = generateToken();
			sessions.put(token, new DashboardSession(token, dashId, slug, authenticatedUser));

			if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
				monitorService.recordEvent("User Access Delegate", authenticatedUser,
						"dashboard=\"" + dash.get("title") + "\" (/u/" + slug + "), user=\"" + authenticatedUser + "\"",
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}

			Map<String, Object> dashCfg = buildScopedDashboardConfig(dash, true);
			dashCfg.put("hash", ContentHashUtils.canonicalJsonSha256(dashCfg));
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"token", token,
					"username", authenticatedUser,
					"dashboard", dashCfg
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Login failed: " + e.getMessage()));
		}
	}

	@PostMapping(value = "/api/u/{slug}/logout", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> logoutScopedDashboard(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		String tok = extractDashboardToken(request, queryToken);
		if (tok != null) {
			DashboardSession removed = sessions.remove(tok);
			if (removed != null && monitorService != null && monitorService.isDelegateMonitored("dashboard:" + removed.dashboardId)) {
				monitorService.recordEvent("Delegate Logged Out", removed.username,
						"dashboard=/u/" + removed.slug + ", user=\"" + removed.username + "\"",
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}
		}
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@GetMapping(value = "/api/u/{slug}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<SseEmitter> streamScopedDashboard(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "includeParts", defaultValue = "false") boolean includeParts) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).build();
			}
			if (!isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).build();
			}
			String dashId = stringVal(dash.get("id"));
			SseEmitter emitter = new SseEmitter(0L);
			DashboardMqttBridge bridge = bridgesByDashId.computeIfAbsent(dashId, DashboardMqttBridge::new);
			bridge.addEmitter(emitter, dash, includeParts);
			return ResponseEntity.ok(emitter);
		} catch (Exception e) {
			return ResponseEntity.status(500).build();
		}
	}

	@PostMapping(value = "/api/u/{slug}/write", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> writeScopedDashboard(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			DashboardSession session = resolveValidSession(dash, request, queryToken);
			if (dashboardRequiresAnyAuth(dash) && session == null) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			if (body == null) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body required"));
			}
			String widgetId = stringVal(body.get("widgetId"));
			Map<String, Object> targetWidget = findWidgetInDashboard(dash, widgetId);
			if (targetWidget == null) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Widget is not part of this dashboard"));
			}

			String dashId = stringVal(dash.get("id"));
			String actor = session != null ? session.username : ("anonymous:/u/" + stringVal(dash.get("slug")));
			String wType = stringVal(targetWidget.get("type")).toLowerCase(Locale.ROOT);

			if ("delegate".equals(wType)) {
				String ref = stringVal(body.get("ref"));
				if (ref.isEmpty() || !body.containsKey("value") || body.get("value") == null) {
					return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Both 'ref' and 'value' are required"));
				}
				return performDelegateWrite(dash, targetWidget, actor, ref, String.valueOf(body.get("value")), request);
			}

			if ("viz2d".equals(wType)) {
				int nodeIndex = parseInt(body.get("nodeIndex"), -1);
				String rawVar = stringVal(body.get("varName"));
				return performViz2dWrite(dash, targetWidget, actor, nodeIndex, rawVar, body.get("value"), request);
			}

			if ("single_element".equals(wType)) {
				int nodeIndex = parseInt(body.get("nodeIndex"), -1);
				String rawVar = stringVal(body.get("varName"));
				return performSingleElementWrite(dash, targetWidget, actor, nodeIndex, rawVar, body.get("value"), request);
			}

			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Widget is read-only"));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Write failed: " + e.getMessage()));
		}
	}

	@SuppressWarnings("unchecked")
	private ResponseEntity<Map<String, Object>> performDelegateWrite(
			Map<String, Object> dash,
			Map<String, Object> targetWidget,
			String actor,
			String ref,
			String rawValue,
			HttpServletRequest request) {
		String dashId = stringVal(dash.get("id"));
		Map<String, Object> cfg = targetWidget.get("config") instanceof Map<?, ?> cm
				? (Map<String, Object>) cm : Collections.emptyMap();
		int delegateIndex = parseInt(cfg.get("delegateIndex"), -1);
		String value = rawValue == null ? "" : rawValue.trim();
		if (value.contains("\n") || value.contains("\r")) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Illegal newline characters"));
		}
		DelegateController.DelegateWritePlan plan = delegateController.buildDelegateWritePlan(delegateIndex, ref, value);
		if (!plan.allowed) {
			if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
				monitorService.recordEvent("Delegate Unauthorized Action", actor,
						"dashboard=/u/" + stringVal(dash.get("slug")) + ", blocked=" + ref,
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}
			return ResponseEntity.status(plan.status).body(Map.of("ok", false, "error", plan.error));
		}
		DashboardMqttBridge bridge = bridgesByDashId.computeIfAbsent(dashId, DashboardMqttBridge::new);
		bridge.updateContext(dash);
		boolean sent = bridge.publish(plan.topic, plan.combinedCommand);
		if (!sent) {
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "MQTT worker not ready"));
		}
		if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
			monitorService.recordEvent("Delegate Command Executed", actor,
					"dashboard=/u/" + stringVal(dash.get("slug")) + ", cmd=" + ref + "=" + value,
					MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
		}
		scheduler.schedule(bridge::requestAllReads, 260, TimeUnit.MILLISECONDS);
		return ResponseEntity.ok(Map.of("ok", true, "command", plan.combinedCommand));
	}

	@SuppressWarnings("unchecked")
	private ResponseEntity<Map<String, Object>> performViz2dWrite(
			Map<String, Object> dash,
			Map<String, Object> targetWidget,
			String actor,
			int nodeIndex,
			String rawVar,
			Object rawValObj,
			HttpServletRequest request) {
		String dashId = stringVal(dash.get("id"));
		Map<String, Object> cfg = targetWidget.get("config") instanceof Map<?, ?> cm
				? (Map<String, Object>) cm : Collections.emptyMap();
		String vizId = stringVal(cfg.get("vizWidgetId"));
		Map<String, Object> vizWidget = visualization2dController.findSanitizedWidgetById(vizId);
		if (vizWidget == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "2D visualization not found"));
		}
		String normVar = rawVar != null && rawVar.startsWith("$") ? rawVar : ("$" + (rawVar == null ? "" : rawVar));
		if (nodeIndex <= 0 || normVar.length() < 2) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Valid nodeIndex and varName are required"));
		}
		Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
		if (!DelegateVisualController.isForceVarAllowedInWidget(vizWidget, nodeIndex, normVar, nodes)) {
			if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
				monitorService.recordEvent("Delegate Unauthorized Action", actor,
						"dashboard=/u/" + stringVal(dash.get("slug")) + ", blocked=node:" + nodeIndex + ":" + normVar,
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "Write rejected: only configured force variables may be written"
			));
		}
		String rawVal = rawValObj == null ? "null" : String.valueOf(rawValObj).trim();
		return executeScopedNodeVarWrite(dash, dashId, actor, nodeIndex, normVar, rawVal, request);
	}

	@SuppressWarnings("unchecked")
	private ResponseEntity<Map<String, Object>> performSingleElementWrite(
			Map<String, Object> dash,
			Map<String, Object> targetWidget,
			String actor,
			int nodeIndex,
			String rawVar,
			Object rawValObj,
			HttpServletRequest request) {
		String dashId = stringVal(dash.get("id"));
		Map<String, Object> cfg = targetWidget.get("config") instanceof Map<?, ?> cm
				? (Map<String, Object>) cm : Collections.emptyMap();
		int cfgNodeIdx = parseInt(cfg.get("nodeIndex"), 0);
		String kind = stringVal(cfg.get("elementKind")).toLowerCase(Locale.ROOT);
		if ("sensor".equals(kind) || "signal".equals(kind)) {
			if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
				monitorService.recordEvent("Delegate Unauthorized Action", actor,
						"dashboard=/u/" + stringVal(dash.get("slug")) + ", blocked read-only " + kind + " write",
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}
			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Sensors and signals are read-only"));
		}

		Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
		Map<String, Object> resolved = buildSingleElementPayload(cfg, nodes);
		String effForce = stringVal(resolved.get("forceVar"));
		String normVar = DelegateVisualController.normalizeVarKey(rawVar);
		if (cfgNodeIdx <= 0 || nodeIndex != cfgNodeIdx) {
			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Target node does not match Single Element widget"));
		}
		if (effForce.isEmpty()) {
			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "This element does not expose a writable force variable"));
		}
		if (!normVar.equals(effForce)) {
			if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
				monitorService.recordEvent("Delegate Unauthorized Action", actor,
						"dashboard=/u/" + stringVal(dash.get("slug")) + ", blocked=node:" + nodeIndex + ":" + normVar,
						MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
			}
			return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Write rejected: variable does not match element force variable"));
		}

		String rawVal = rawValObj == null ? "null" : String.valueOf(rawValObj).trim();
		if ("trigger".equals(kind) && !rawVal.isEmpty() && !"null".equalsIgnoreCase(rawVal)) {
			rawVal = rawVal.replaceAll("\\s+", "_");
		}
		return executeScopedNodeVarWrite(dash, dashId, actor, nodeIndex, normVar, rawVal, request);
	}

	private ResponseEntity<Map<String, Object>> executeScopedNodeVarWrite(
			Map<String, Object> dash,
			String dashId,
			String actor,
			int nodeIndex,
			String normVar,
			String rawVal,
			HttpServletRequest request) {
		if (rawVal.contains("\n") || rawVal.contains("\r") || rawVal.contains(")")) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Illegal characters in value"));
		}
		DashboardMqttBridge bridge = bridgesByDashId.computeIfAbsent(dashId, DashboardMqttBridge::new);
		bridge.updateContext(dash);
		String formattedArg = DelegateVisualController.formatWriteVarArg(rawVal);
		String cmd = "writeVar(" + nodeIndex + ", " + normVar + ", " + formattedArg + ")";
		boolean sent = bridge.publish("admin", cmd);
		if (!sent) {
			return ResponseEntity.status(502).body(Map.of("ok", false, "error", "MQTT worker not ready"));
		}
		bridge.recordVarUpdate(nodeIndex, normVar, rawVal);
		if (monitorService != null && monitorService.isDelegateMonitored("dashboard:" + dashId)) {
			monitorService.recordEvent("Delegate Command Executed", actor,
					"dashboard=/u/" + stringVal(dash.get("slug")) + ", cmd=node:" + nodeIndex + ":" + normVar + "=" + ("null".equalsIgnoreCase(rawVal) ? "" : rawVal),
					MonitorService.detectDelegateSource(request, "USER_DASHBOARD"), request);
		}
		if (rawVal.isEmpty() || "null".equalsIgnoreCase(rawVal)) {
			scheduler.schedule(bridge::requestAllReads, 260, TimeUnit.MILLISECONDS);
		}
		return ResponseEntity.ok(Map.of("ok", true, "nodeIndex", nodeIndex, "varName", normVar, "value", rawVal));
	}

	private List<Map<String, Object>> listScriptElementsForStudio() {
		Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
		List<Map<String, Object>> out = new ArrayList<>();
		for (DelegateVisualController.WorkingNode n : nodes.values()) {
			if ("DELEGATE".equals(n.type) || "STREAM".equals(n.type)) continue;
			for (DelegateVisualController.WorkingSensor ws : n.sensors) {
				String rVar = DelegateVisualController.normalizeVarKey(ws.readings);
				if (rVar.isEmpty()) continue;
				String sKind = "signal".equalsIgnoreCase(ws.senType) ? "signal" : "sensor";
				String elName = stringVal(ws.name);
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("nodeIndex", n.index);
				item.put("nodeName", stringVal(n.name));
				item.put("nodeType", stringVal(n.type));
				item.put("elementKind", sKind);
				item.put("readingVar", rVar);
				item.put("forceVar", "");
				item.put("elementName", elName);
				item.put("label", !elName.isEmpty() ? elName : (sKind + " " + rVar));
				out.add(item);
			}
			for (DelegateVisualController.WorkingElement we : n.elements) {
				String eKind = stringVal(we.elType).toLowerCase(Locale.ROOT);
				if (!List.of("switch", "trigger", "list").contains(eKind)) continue;
				String rVar = DelegateVisualController.normalizeVarKey("list".equals(eKind) ? we.state : we.value);
				String fVar = DelegateVisualController.normalizeVarKey(we.force);
				if (rVar.isEmpty() && fVar.isEmpty()) continue;
				String elName = stringVal(we.name);
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("nodeIndex", n.index);
				item.put("nodeName", stringVal(n.name));
				item.put("nodeType", stringVal(n.type));
				item.put("elementKind", eKind);
				item.put("readingVar", rVar);
				item.put("forceVar", fVar);
				item.put("elementName", elName);
				item.put("label", !elName.isEmpty() ? elName : (eKind + " " + (!rVar.isEmpty() ? rVar : fVar)));
				if ("list".equals(eKind)) {
					Map<String, Object> lm = DelegateVisualController.buildListMetaEntry(
							we.state,
							we.force,
							n.variables.get(DelegateVisualController.normalizeVarKey(we.listValues)),
							n.variables.get(DelegateVisualController.normalizeVarKey(we.listNames))
					);
					item.put("isRangeList", Boolean.TRUE.equals(lm.get("isRangeList")));
				}
				out.add(item);
			}
		}
		return out;
	}

	private Map<String, Object> buildSingleElementPayload(
			Map<String, Object> cfg,
			Map<Integer, DelegateVisualController.WorkingNode> workingNodes) {
		int nodeIndex = Math.max(0, parseInt(cfg.get("nodeIndex"), 0));
		String kind = stringVal(cfg.get("elementKind")).toLowerCase(Locale.ROOT);
		if (!List.of("switch", "sensor", "signal", "trigger", "list").contains(kind)) {
			kind = "switch";
		}
		String rVar = DelegateVisualController.normalizeVarKey(stringVal(cfg.get("readingVar")));
		String fVar = ("sensor".equals(kind) || "signal".equals(kind))
				? "" : DelegateVisualController.normalizeVarKey(stringVal(cfg.get("forceVar")));
		String cfgLabel = stringVal(cfg.get("label"));
		String unit = stringVal(cfg.get("unit"));
		String onVal = stringVal(cfg.get("onValue"));
		String offVal = stringVal(cfg.get("offValue"));
		if (onVal.isEmpty()) onVal = "1";
		if (offVal.isEmpty()) offVal = "0";

		DelegateVisualController.WorkingNode wn = workingNodes.get(nodeIndex);
		String matchedName = "";
		Map<String, Object> listMeta = null;
		Map<String, String> initialVars = new LinkedHashMap<>();

		if (wn != null) {
			if ("sensor".equals(kind) || "signal".equals(kind)) {
				for (DelegateVisualController.WorkingSensor ws : wn.sensors) {
					if (DelegateVisualController.normalizeVarKey(ws.readings).equals(rVar)) {
						matchedName = stringVal(ws.name);
						break;
					}
				}
			} else {
				for (DelegateVisualController.WorkingElement we : wn.elements) {
					if (!kind.equalsIgnoreCase(we.elType)) continue;
					String elRead = DelegateVisualController.normalizeVarKey("list".equals(kind) ? we.state : we.value);
					String elForce = DelegateVisualController.normalizeVarKey(we.force);
					boolean match = (!rVar.isEmpty() && rVar.equals(elRead))
							|| (!fVar.isEmpty() && fVar.equals(elForce));
					if (!match) continue;
					matchedName = stringVal(we.name);
					if (rVar.isEmpty()) rVar = elRead;
					if (fVar.isEmpty()) fVar = elForce;
					if ("list".equals(kind)) {
						listMeta = DelegateVisualController.buildListMetaEntry(
								we.state,
								we.force,
								wn.variables.get(DelegateVisualController.normalizeVarKey(we.listValues)),
								wn.variables.get(DelegateVisualController.normalizeVarKey(we.listNames))
						);
					}
					break;
				}
			}
			if (!rVar.isEmpty() && wn.variables.containsKey(rVar)) {
				initialVars.put(rVar, wn.variables.get(rVar));
			}
			if (!fVar.isEmpty() && wn.variables.containsKey(fVar)) {
				initialVars.put(fVar, wn.variables.get(fVar));
			}
		}

		String effLabel = !cfgLabel.isEmpty()
				? cfgLabel
				: (!matchedName.isEmpty() ? matchedName : (!rVar.isEmpty() ? rVar : kind));

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("nodeIndex", nodeIndex);
		out.put("nodeName", wn != null ? stringVal(wn.name) : "");
		out.put("elementKind", kind);
		out.put("readingVar", rVar);
		out.put("forceVar", fVar);
		out.put("label", effLabel);
		out.put("unit", unit);
		out.put("onValue", onVal);
		out.put("offValue", offVal);
		out.put("initialVars", initialVars);
		if (listMeta != null) {
			out.put("listMeta", listMeta);
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	@PostMapping(value = "/api/u/{slug}/launch-widget", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> launchScopedWidget(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			DashboardSession session = resolveValidSession(dash, request, queryToken);
			if (dashboardRequiresAnyAuth(dash) && session == null) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			String widgetId = body == null ? "" : stringVal(body.get("widgetId"));
			Map<String, Object> targetWidget = findWidgetInDashboard(dash, widgetId);
			if (targetWidget == null) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Widget is not part of this dashboard"));
			}

			String slug = stringVal(dash.get("slug"));
			String actor = session != null ? ("dashboard:" + session.username) : ("dashboard:/u/" + slug);
			String wType = stringVal(targetWidget.get("type")).toLowerCase(Locale.ROOT);
			Map<String, Object> cfg = targetWidget.get("config") instanceof Map<?, ?> cm
					? (Map<String, Object>) cm : Collections.emptyMap();

			if ("delegate".equals(wType)) {
				int delIdx = parseInt(cfg.get("delegateIndex"), -1);
				Map<String, Object> unlockData = delegateController.issueNumpadOverrideLogin(delIdx, actor);
				if (unlockData == null) {
					return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Connected delegate node #" + delIdx + " was not found"));
				}
				Map<String, Object> resp = new LinkedHashMap<>();
				resp.put("ok", true);
				resp.put("targetType", "delegate");
				resp.putAll(unlockData);
				return ResponseEntity.ok(resp);
			}

			if ("viz2d".equals(wType)) {
				String vizId = stringVal(cfg.get("vizWidgetId"));
				Map<String, Object> unlockData = delegateVisualController.issueNumpadOverrideLogin(vizId, actor);
				if (unlockData == null) {
					return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Connected 2D visual widget was not found"));
				}
				Map<String, Object> resp = new LinkedHashMap<>();
				resp.put("ok", true);
				resp.put("targetType", "viz2d");
				resp.putAll(unlockData);
				return ResponseEntity.ok(resp);
			}

			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Widget type does not launch a separate Android activity"));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to launch widget: " + e.getMessage()));
		}
	}

	@GetMapping(value = "/api/u/{slug}/nodemap", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedNodeMap(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "knownNodesHash", required = false) String knownNodesHash,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			if (!isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			if (!dashboardHasWidgetType(dash, "nodemap")) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Node Map widget is not enabled on this dashboard"));
			}

			List<Map<String, Object>> nodes = parseSanitizedNodeMapNodes();
			String nodesHash = ContentHashUtils.canonicalJsonSha256(nodes);
			Map<String, Object> sys = buildSafeSystemFlags();
			if (!ignoreCache && ContentHashUtils.hashMatches(nodesHash, knownNodesHash)) {
				return ResponseEntity.ok(Map.of(
						"ok", true,
						"unchanged", true,
						"nodesHash", nodesHash,
						"sys", sys
				));
			}
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"unchanged", false,
					"nodesHash", nodesHash,
					"nodes", nodes,
					"sys", sys
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load node map: " + e.getMessage()));
		}
	}

	@GetMapping(value = "/api/u/{slug}/analytics", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedAnalytics(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "window", defaultValue = "24h") String window,
			@RequestParam(value = "bucket", defaultValue = "auto") String bucket,
			@RequestParam(value = "scope", required = false) String scope,
			@RequestParam(value = "agg", required = false) String agg,
			@RequestParam(value = "sinceId", required = false, defaultValue = "0") long sinceId,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam(value = "subject", required = false) String subject,
			@RequestParam(value = "ipAddress", required = false) String ipAddress,
			@RequestParam(value = "elementFilter", required = false) List<String> elementFilter,
			@RequestParam(value = "elementFilters", required = false) List<String> elementFilters,
			@RequestParam(value = "targetFilter", required = false) String targetFilter) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			if (!isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			if (!dashboardHasWidgetType(dash, "analytics")) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Analytics plot widget is not enabled on this dashboard"));
			}
			if (monitorService == null) {
				return ResponseEntity.status(503).body(Map.of("ok", false, "error", "Monitor service unavailable"));
			}

			List<String> mergedElems = sanitizeElementFilters(elementFilters, null);
			for (String e : sanitizeElementFilters(elementFilter, null)) {
				if (!mergedElems.contains(e)) mergedElems.add(e);
			}

			Map<String, Object> filters = new LinkedHashMap<>();
			filters.put("window", window);
			filters.put("bucket", bucket);
			if (scope != null && !scope.isBlank()) filters.put("scope", scope.trim());
			if (agg != null && !agg.isBlank()) filters.put("agg", agg.trim());
			if (sinceId > 0) filters.put("sinceId", sinceId);
			if (ifNoneMatch != null && !ifNoneMatch.isBlank()) filters.put("ifNoneMatch", ifNoneMatch.trim());
			filters.put("category", category == null ? "" : category.trim());
			filters.put("typeName", typeName == null ? "" : typeName.trim());
			filters.put("subject", subject == null ? "" : subject.trim());
			filters.put("ipAddress", ipAddress == null ? "" : ipAddress.trim());
			filters.put("elementFilters", mergedElems);
			filters.put("elementFilter", mergedElems.size() == 1 ? mergedElems.get(0) : "");
			filters.put("targetFilter", targetFilter == null ? "" : targetFilter.trim());
			Map<String, Object> res = monitorService.getAnalytics(filters);
			String etag = res.get("etag") != null ? String.valueOf(res.remove("etag")) : "";
			if (Boolean.TRUE.equals(res.get("notModified")) && !etag.isEmpty()) {
				return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
						.header(org.springframework.http.HttpHeaders.ETAG, etag)
						.build();
			}
			ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
			if (!etag.isEmpty()) builder.header(org.springframework.http.HttpHeaders.ETAG, etag);
			return builder.body(res);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load analytics: " + e.getMessage()));
		}
	}

	@GetMapping(value = "/api/u/{slug}/analytics-table", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedAnalyticsTable(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "tableMode", defaultValue = "user_activity") String tableMode,
			@RequestParam(value = "window", defaultValue = "24h") String window,
			@RequestParam(value = "userFilter", required = false) String userFilter,
			@RequestParam(value = "targetFilter", required = false) String targetFilter,
			@RequestParam(value = "activityScope", defaultValue = "all") String activityScope,
			@RequestParam(value = "elementFilter", required = false) String elementFilter,
			@RequestParam(value = "elementKind", defaultValue = "all") String elementKind,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "ipAddress", required = false) String ipAddress,
			@RequestParam(value = "search", required = false) String search,
			@RequestParam(value = "limit", defaultValue = "50") int limit) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			if (!isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			if (!dashboardHasWidgetType(dash, "analytics_table")) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Analytic table widget is not enabled on this dashboard"));
			}
			if (monitorService == null) {
				return ResponseEntity.status(503).body(Map.of("ok", false, "error", "Monitor service unavailable"));
			}

			Map<String, Object> filters = new LinkedHashMap<>();
			filters.put("tableMode", tableMode);
			filters.put("window", window);
			filters.put("activityScope", activityScope);
			filters.put("elementKind", elementKind);
			filters.put("limit", limit);
			filters.put("userFilter", userFilter == null ? "" : userFilter.trim());
			filters.put("targetFilter", targetFilter == null ? "" : targetFilter.trim());
			filters.put("elementFilter", elementFilter == null ? "" : elementFilter.trim());
			filters.put("category", category == null ? "" : category.trim());
			filters.put("ipAddress", ipAddress == null ? "" : ipAddress.trim());
			filters.put("search", search == null ? "" : search.trim());
			return ResponseEntity.ok(monitorService.getAnalyticsTable(filters));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load analytics table: " + e.getMessage()));
		}
	}

	@GetMapping(value = "/api/u/{slug}/system-resources", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedSystemResources(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "includeParts", defaultValue = "true") boolean includeParts) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found"));
			}
			if (!isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized"));
			}
			if (!dashboardHasWidgetType(dash, "system_resources")) {
				return ResponseEntity.status(403).body(Map.of("ok", false, "error", "System Resources widget is not enabled on this dashboard"));
			}
			return ResponseEntity.ok(systemResourcesSampler.sample(networkTrafficTracker, includeParts));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to sample system resources: " + e.getMessage()));
		}
	}

	// --- Scoped AI Assistant Endpoints for User Dashboards ---

	private static boolean isAiEnabledForDashboard(Map<String, Object> dash) {
		Object tObj = dash.get("theme");
		if (!(tObj instanceof Map<?, ?> tm)) return false;
		return Boolean.parseBoolean(String.valueOf(tm.get("showAiAssistant")));
	}

	private static boolean isAiControlAllowedForDashboard(Map<String, Object> dash) {
		Object tObj = dash.get("theme");
		if (!(tObj instanceof Map<?, ?> tm)) return false;
		return tm.get("aiAllowControl") == null || Boolean.parseBoolean(String.valueOf(tm.get("aiAllowControl")));
	}

	private static final class ScopedAiContext {
		final Map<String, Object> dash;
		final DashboardSession session;
		final String scopeKey;
		final ResponseEntity<Map<String, Object>> errorResponse;

		ScopedAiContext(Map<String, Object> dash, DashboardSession session, String scopeKey, ResponseEntity<Map<String, Object>> errorResponse) {
			this.dash = dash;
			this.session = session;
			this.scopeKey = scopeKey;
			this.errorResponse = errorResponse;
		}
	}

	private ScopedAiContext resolveScopedAiContext(String rawSlug, HttpServletRequest request, String queryToken) {
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return new ScopedAiContext(null, null, "",
						ResponseEntity.status(404).body(Map.of("ok", false, "error", "User dashboard not found")));
			}
			DashboardSession session = resolveValidSession(dash, request, queryToken);
			if (dashboardRequiresAnyAuth(dash) && session == null) {
				return new ScopedAiContext(null, null, "",
						ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized")));
			}
			if (!isAiEnabledForDashboard(dash)) {
				return new ScopedAiContext(null, null, "",
						ResponseEntity.status(403).body(Map.of("ok", false, "error", "AI Assistant is disabled on this dashboard")));
			}
			if (aiAssistantController == null) {
				return new ScopedAiContext(null, null, "",
						ResponseEntity.status(503).body(Map.of("ok", false, "error", "AI service unavailable")));
			}
			String dashId = stringVal(dash.get("id"));
			String slug = stringVal(dash.get("slug"));
			String actorKey = session != null ? session.username : "anon";
			return new ScopedAiContext(dash, session, dashId + ":" + slug + ":" + actorKey, null);
		} catch (Exception e) {
			return new ScopedAiContext(null, null, "",
					ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to resolve dashboard AI context")));
		}
	}

	@GetMapping(value = "/api/u/{slug}/ai/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getScopedAiStatus(
			@PathVariable("slug") String rawSlug,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		ScopedAiContext ctx = resolveScopedAiContext(rawSlug, request, queryToken);
		if (ctx.errorResponse != null) return ctx.errorResponse;
		boolean allowCtrl = isAiControlAllowedForDashboard(ctx.dash);
		Map<String, Object> status = new LinkedHashMap<>(aiAssistantController.getScopedAiStatus(allowCtrl));
		AiAssistantController.AccessMode eff = AiAssistantController.AccessMode.parse(stringVal(status.get("accessMode")));
		List<String> toolNames = new ArrayList<>();
		for (Map<String, Object> sp : buildDashboardAiRuntime(ctx.dash, ctx.session, request).buildToolSpecs(eff)) {
			toolNames.add(stringVal(sp.get("name")));
		}
		status.put("availableTools", toolNames);
		status.put("dashboardTitle", stringVal(ctx.dash.get("title")));
		status.put("dashboardSlug", stringVal(ctx.dash.get("slug")));
		return ResponseEntity.ok(status);
	}

	@PostMapping(value = "/api/u/{slug}/ai/chat", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> chatScopedAi(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		ScopedAiContext ctx = resolveScopedAiContext(rawSlug, request, queryToken);
		if (ctx.errorResponse != null) return ctx.errorResponse;
		return aiAssistantController.runScopedChat(
				ctx.scopeKey,
				body,
				isAiControlAllowedForDashboard(ctx.dash),
				buildDashboardAiRuntime(ctx.dash, ctx.session, request));
	}

	@PostMapping(value = "/api/u/{slug}/ai/approve", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> approveScopedAi(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		ScopedAiContext ctx = resolveScopedAiContext(rawSlug, request, queryToken);
		if (ctx.errorResponse != null) return ctx.errorResponse;
		return aiAssistantController.runScopedApprove(
				ctx.scopeKey,
				body,
				isAiControlAllowedForDashboard(ctx.dash),
				buildDashboardAiRuntime(ctx.dash, ctx.session, request));
	}

	@PostMapping(value = "/api/u/{slug}/ai/session/clear", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> clearScopedAiSession(
			@PathVariable("slug") String rawSlug,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken) {
		ScopedAiContext ctx = resolveScopedAiContext(rawSlug, request, queryToken);
		if (ctx.errorResponse != null) return ctx.errorResponse;
		String sid = body == null ? "" : stringVal(body.get("sessionId"));
		return aiAssistantController.clearScopedSession(ctx.scopeKey, sid);
	}

	AiAssistantController.ScopedAiRuntime buildDashboardAiRuntime(
			Map<String, Object> dash,
			DashboardSession session,
			HttpServletRequest request) {
		String dashId = stringVal(dash.get("id"));
		String slug = stringVal(dash.get("slug"));
		String dashTitle = stringVal(dash.get("title"));
		String actor = session != null ? session.username : ("anonymous:/u/" + slug);
		boolean hasDelegate = dashboardHasWidgetType(dash, "delegate");
		boolean hasViz2d = dashboardHasWidgetType(dash, "viz2d");
		boolean hasNodemap = dashboardHasWidgetType(dash, "nodemap");
		boolean hasAnalytics = dashboardHasWidgetType(dash, "analytics");
		boolean hasTable = dashboardHasWidgetType(dash, "analytics_table");
		boolean hasResources = dashboardHasWidgetType(dash, "system_resources");
		boolean hasSingleElement = dashboardHasWidgetType(dash, "single_element");

		return new AiAssistantController.ScopedAiRuntime() {
			private Map<String, Object> spec(String name, String description, Map<String, Object> props, List<String> req) {
				Map<String, Object> params = new LinkedHashMap<>();
				params.put("type", "object");
				params.put("properties", props);
				if (req != null && !req.isEmpty()) params.put("required", req);
				return Map.of("name", name, "description", description, "parameters", params);
			}

			@Override
			public String buildSystemPrompt(AiAssistantController.AccessMode effectiveMode, String pageContext) {
				StringBuilder sb = new StringBuilder();
				sb.append("You are the Scoped User Dashboard AI Assistant for Forge Node dashboard \"")
						.append(dashTitle.isEmpty() ? slug : dashTitle)
						.append("\" (/u/").append(slug).append(").\n");
				sb.append("STRICT SECURITY & SCOPE BOUNDARY:\n");
				sb.append("- The user is a dashboard viewer, NOT a Spark system administrator.\n");
				sb.append("- You may ONLY read data and perform control actions exposed by the widgets configured on THIS specific User Dashboard.\n");
				sb.append("- You have ZERO access to Spark .fn scripts, AAU/AU/MQTT/Streamer services, system configuration files, TLS certificates, or nodes/telemetry outside this dashboard's widgets.\n");
				sb.append("- If asked to inspect scripts, restart services, or control nodes not shown on this dashboard, clearly refuse and explain that this AI assistant is restricted strictly to the functionalities present on this dashboard.\n\n");
				switch (effectiveMode) {
					case PRIVACY -> sb.append("MODE: FULL PRIVACY — You have NO tools and cannot inspect live widgets on this dashboard.\n");
					case READ_ONLY -> sb.append("MODE: READ-ONLY DASHBOARD — You can inspect widgets presented on this dashboard, but you cannot change any switch or variable.\n");
					case FULL_ADMIN -> sb.append("MODE: SCOPED DASHBOARD CONTROL — You can inspect widgets on this dashboard and control ONLY interactive switches/force controls present in Delegate or 2D Visual widgets on this dashboard (after user confirmation).\n");
				}
				sb.append("\nWidgets on this dashboard:\n");
				for (Map<String, Object> item : describeDashboardWidgetsForAi(dash)) {
					sb.append("- widgetId=").append(item.get("widgetId"))
							.append(", type=").append(item.get("type"))
							.append(", title=\"").append(item.get("title")).append("\"");
					if (item.get("summary") != null && !stringVal(item.get("summary")).isEmpty()) {
						sb.append(" (").append(item.get("summary")).append(")");
					}
					sb.append('\n');
				}
				return sb.toString();
			}

			@Override
			public List<Map<String, Object>> buildToolSpecs(AiAssistantController.AccessMode effectiveMode) {
				if (effectiveMode == AiAssistantController.AccessMode.PRIVACY) {
					return List.of();
				}
				List<Map<String, Object>> specs = new ArrayList<>();
				specs.add(spec(
						"ud_get_dashboard_overview",
						"Get the list of widgets and layout exposed on this specific User Dashboard.",
						Map.of(),
						List.of()
				));
				if (hasDelegate) {
					specs.add(spec(
							"ud_read_delegate_widgets",
							"Read live values and available items/controls for the Delegate widgets present on this dashboard.",
							Map.of(),
							List.of()
					));
				}
				if (hasViz2d) {
					specs.add(spec(
							"ud_read_viz2d_widgets",
							"Read live state and items for the 2D Visual widgets present on this dashboard.",
							Map.of(),
							List.of()
					));
				}
				if (hasNodemap) {
					specs.add(spec(
							"ud_read_nodemap",
							"Read the Node Map connectivity topology and system flags displayed on this dashboard.",
							Map.of(),
							List.of()
					));
				}
				if (hasAnalytics) {
					specs.add(spec(
							"ud_read_analytics",
							"Read telemetry analytics for one of the Analytics Plot widgets configured on this dashboard.",
							Map.of(
									"widgetId", Map.of("type", "string", "description", "Analytics widgetId on this dashboard (optional if only one analytics widget exists)."),
									"plotIndex", Map.of("type", "integer", "description", "0-based plot index inside the analytics card (default 0)."),
									"window", Map.of("type", "string", "description", "Optional window override: 1h, 6h, 24h, 7d, 30d, all.")
							),
							List.of()
					));
				}
				if (hasTable) {
					specs.add(spec(
							"ud_read_analytics_table",
							"Read rows from an Analytic Table widget configured on this dashboard (using only that widget's allowed scope).",
							Map.of(
									"widgetId", Map.of("type", "string", "description", "Analytic table widgetId on this dashboard (optional if only one table widget exists)."),
									"limit", Map.of("type", "integer", "description", "Max rows to fetch (1..50, default 20)."),
									"search", Map.of("type", "string", "description", "Optional keyword filter within the table's allowed rows.")
							),
							List.of()
					));
				}
				if (hasResources) {
					specs.add(spec(
							"ud_read_system_resources",
							"Read live Spark CPU, RAM memory, and Hard Drive utilization metrics exposed by the System Resources widget on this dashboard.",
							Map.of(),
							List.of()
					));
				}
				if (hasSingleElement) {
					specs.add(spec(
							"ud_read_single_elements",
							"Read live values and metadata for the Single Element widgets configured on this dashboard.",
							Map.of(),
							List.of()
					));
				}
				if (effectiveMode == AiAssistantController.AccessMode.FULL_ADMIN && (hasDelegate || hasViz2d || hasSingleElement)) {
					specs.add(spec(
							"ud_control_widget_item",
							"Control a writable force switch/variable inside a Delegate, 2D Visual, or Single Element widget on this dashboard. Always requires user approval.",
							Map.of(
									"widgetId", Map.of("type", "string", "description", "Target delegate, viz2d, or single_element widgetId on this dashboard."),
									"ref", Map.of("type", "string", "description", "Delegate variable reference (e.g. #4.$sw1 or @sync) when widgetId is a delegate."),
									"nodeIndex", Map.of("type", "integer", "description", "Node index when widgetId is a viz2d or single_element widget."),
									"varName", Map.of("type", "string", "description", "Force variable name (e.g. $f1) when widgetId is a viz2d or single_element widget."),
									"value", Map.of("type", "string", "description", "New value to set (e.g. '1', '0', '22.5') or '' / 'null' to release force.")
							),
							List.of("widgetId", "value")
					));
				}
				return specs;
			}

			@Override
			public boolean isWriteTool(String toolName, Map<String, Object> args) {
				return "ud_control_widget_item".equals(toolName);
			}

			@Override
			public String summarizeToolCall(String toolName, Map<String, Object> args) {
				return switch (toolName) {
					case "ud_get_dashboard_overview" -> "Inspect widgets on /u/" + slug;
					case "ud_read_delegate_widgets" -> "Read Delegate widget values on /u/" + slug;
					case "ud_read_viz2d_widgets" -> "Read 2D Visual widget values on /u/" + slug;
					case "ud_read_nodemap" -> "Read Node Map widget";
					case "ud_read_analytics" -> "Read Analytics Plot (" + stringVal(args.get("widgetId")) + ")";
					case "ud_read_analytics_table" -> "Read Analytic Table (" + stringVal(args.get("widgetId")) + ")";
					case "ud_read_system_resources" -> "Read Spark System & Network Resources (CPU, RAM, Disk, Network)";
					case "ud_read_single_elements" -> "Read Single Element widget values on /u/" + slug;
					case "ud_control_widget_item" -> {
						String wId = stringVal(args.get("widgetId"));
						String target = !stringVal(args.get("ref")).isEmpty()
								? stringVal(args.get("ref"))
								: ("node:" + parseInt(args.get("nodeIndex"), -1) + ":" + stringVal(args.get("varName")));
						yield "Widget " + wId + ": set " + target + " = " + stringVal(args.get("value"));
					}
					default -> toolName;
				};
			}

			@Override
			public String approvalTitle(String toolName, Map<String, Object> args) {
				if ("ud_control_widget_item".equals(toolName)) {
					Map<String, Object> targetW = findWidgetInDashboard(dash, stringVal(args.get("widgetId")));
					String wTitle = targetW != null ? stringVal(targetW.get("title")) : "";
					return "Control Dashboard Widget" + (wTitle.isEmpty() ? "" : (": " + wTitle));
				}
				return "Dashboard Action: " + toolName;
			}

			@Override
			@SuppressWarnings("unchecked")
			public String executeTool(String toolName, Map<String, Object> args, AiAssistantController.AccessMode effectiveMode, boolean userApproved) {
				if (effectiveMode == AiAssistantController.AccessMode.PRIVACY) {
					return "{\"ok\":false,\"error\":\"Full Privacy mode is active: AI cannot access dashboard data.\"}";
				}
				if (isWriteTool(toolName, args) && (effectiveMode != AiAssistantController.AccessMode.FULL_ADMIN || !userApproved)) {
					return "{\"ok\":false,\"error\":\"Blocked: controlling a widget requires control permission and explicit user approval.\"}";
				}
				try {
					Object outObj = switch (toolName) {
						case "ud_get_dashboard_overview" -> Map.of(
								"ok", true,
								"slug", slug,
								"title", dashTitle,
								"widgets", describeDashboardWidgetsForAi(dash)
						);
						case "ud_read_delegate_widgets" -> {
							if (!hasDelegate) yield Map.of("ok", false, "error", "No Delegate widget exists on this dashboard.");
							yield readDelegateWidgetsSnapshotForAi(dash);
						}
						case "ud_read_viz2d_widgets" -> {
							if (!hasViz2d) yield Map.of("ok", false, "error", "No 2D Visual widget exists on this dashboard.");
							yield readViz2dWidgetsSnapshotForAi(dash);
						}
						case "ud_read_nodemap" -> {
							if (!hasNodemap) yield Map.of("ok", false, "error", "No Node Map widget exists on this dashboard.");
							yield Map.of("ok", true, "nodes", parseSanitizedNodeMapNodes(), "sys", buildSafeSystemFlags());
						}
						case "ud_read_analytics" -> {
							if (!hasAnalytics) yield Map.of("ok", false, "error", "No Analytics Plot widget exists on this dashboard.");
							yield readScopedAnalyticsForAi(dash, args);
						}
						case "ud_read_analytics_table" -> {
							if (!hasTable) yield Map.of("ok", false, "error", "No Analytic Table widget exists on this dashboard.");
							yield readScopedAnalyticsTableForAi(dash, args);
						}
						case "ud_read_system_resources" -> {
							if (!hasResources) yield Map.of("ok", false, "error", "No System Resources widget exists on this dashboard.");
							yield systemResourcesSampler.sample(networkTrafficTracker);
						}
						case "ud_read_single_elements" -> {
							if (!hasSingleElement) yield Map.of("ok", false, "error", "No Single Element widget exists on this dashboard.");
							yield readSingleElementsSnapshotForAi(dash);
						}
						case "ud_control_widget_item" -> {
							String wId = stringVal(args.get("widgetId"));
							Map<String, Object> targetW = findWidgetInDashboard(dash, wId);
							if (targetW == null) {
								yield Map.of("ok", false, "error", "Widget '" + wId + "' does not exist on this User Dashboard.");
							}
							String wType = stringVal(targetW.get("type")).toLowerCase(Locale.ROOT);
							if ("delegate".equals(wType)) {
								String ref = stringVal(args.get("ref"));
								if (ref.isEmpty()) yield Map.of("ok", false, "error", "Missing 'ref' for delegate widget.");
								ResponseEntity<Map<String, Object>> resp = performDelegateWrite(
										dash, targetW, actor + " (AI)", ref, String.valueOf(args.getOrDefault("value", "")), request);
								yield resp.getBody();
							} else if ("viz2d".equals(wType)) {
								int nIdx = parseInt(args.get("nodeIndex"), -1);
								String rawVar = stringVal(args.get("varName"));
								ResponseEntity<Map<String, Object>> resp = performViz2dWrite(
										dash, targetW, actor + " (AI)", nIdx, rawVar, args.get("value"), request);
								yield resp.getBody();
							} else if ("single_element".equals(wType)) {
								int nIdx = parseInt(args.get("nodeIndex"), -1);
								String rawVar = stringVal(args.get("varName"));
								ResponseEntity<Map<String, Object>> resp = performSingleElementWrite(
										dash, targetW, actor + " (AI)", nIdx, rawVar, args.get("value"), request);
								yield resp.getBody();
							} else {
								yield Map.of("ok", false, "error", "Widget type '" + wType + "' is read-only.");
							}
						}
						default -> Map.of("ok", false, "error", "Tool '" + toolName + "' is not permitted in User Dashboard scope.");
					};
					return objectMapper.writeValueAsString(outObj == null ? Map.of("ok", true) : outObj);
				} catch (Exception e) {
					return "{\"ok\":false,\"error\":\"Scoped AI tool error\"}";
				}
			}
		};
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> describeDashboardWidgetsForAi(Map<String, Object> dash) {
		List<Map<String, Object>> out = new ArrayList<>();
		if (!(dash.get("widgets") instanceof List<?> list)) return out;
		for (Object wObj : list) {
			if (!(wObj instanceof Map<?, ?> wm)) continue;
			String wId = stringVal(wm.get("id"));
			String wType = stringVal(wm.get("type")).toLowerCase(Locale.ROOT);
			String title = stringVal(wm.get("title"));
			Map<String, Object> cfg = wm.get("config") instanceof Map<?, ?> cm
					? (Map<String, Object>) cm : Collections.emptyMap();
			String summary = switch (wType) {
				case "delegate" -> "delegateIndex=" + parseInt(cfg.get("delegateIndex"), -1);
				case "viz2d" -> "vizWidgetId=" + stringVal(cfg.get("vizWidgetId"));
				case "analytics" -> "window=" + stringVal(cfg.get("window"));
				case "analytics_table" -> "tableMode=" + stringVal(cfg.get("tableMode")) + ", window=" + stringVal(cfg.get("window"));
				case "system_resources" -> "cpu/ram/disk/network, refresh=" + clampInt(cfg.get("refreshIntervalSec"), 2, 60, 3) + "s";
				case "single_element" -> stringVal(cfg.get("elementKind")) + " node:" + parseInt(cfg.get("nodeIndex"), 0) + " " + stringVal(cfg.get("readingVar"));
				default -> "";
			};
			out.add(Map.of("widgetId", wId, "type", wType, "title", title, "summary", summary));
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readDelegateWidgetsSnapshotForAi(Map<String, Object> dash) {
		String dashId = stringVal(dash.get("id"));
		DashboardMqttBridge bridge = bridgesByDashId.get(dashId);
		Map<String, String> liveRefs = bridge != null ? new LinkedHashMap<>(bridge.liveRefValues) : Collections.emptyMap();
		List<Map<String, Object>> dels = new ArrayList<>();
		if (dash.get("widgets") instanceof List<?> list) {
			for (Object wObj : list) {
				if (!(wObj instanceof Map<?, ?> wm)) continue;
				if (!"delegate".equalsIgnoreCase(stringVal(wm.get("type")))) continue;
				Map<String, Object> cfg = wm.get("config") instanceof Map<?, ?> cm
						? (Map<String, Object>) cm : Collections.emptyMap();
				int delIdx = parseInt(cfg.get("delegateIndex"), -1);
				Map<String, Object> delMap = delIdx >= 0 ? delegateController.findPublicDelegateByIndex(delIdx) : null;
				dels.add(Map.of(
						"widgetId", stringVal(wm.get("id")),
						"title", stringVal(wm.get("title")),
						"delegateIndex", delIdx,
						"delegate", delMap != null ? delMap : Map.of()
				));
			}
		}
		return Map.of("ok", true, "delegates", dels, "liveRefValues", liveRefs);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readViz2dWidgetsSnapshotForAi(Map<String, Object> dash) {
		String dashId = stringVal(dash.get("id"));
		DashboardMqttBridge bridge = bridgesByDashId.get(dashId);
		Map<String, String> liveVars = bridge != null ? new LinkedHashMap<>(bridge.liveVarValues) : Collections.emptyMap();
		Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
		List<Map<String, Object>> visuals = new ArrayList<>();
		if (dash.get("widgets") instanceof List<?> list) {
			for (Object wObj : list) {
				if (!(wObj instanceof Map<?, ?> wm)) continue;
				if (!"viz2d".equalsIgnoreCase(stringVal(wm.get("type")))) continue;
				Map<String, Object> cfg = wm.get("config") instanceof Map<?, ?> cm
						? (Map<String, Object>) cm : Collections.emptyMap();
				String vizId = stringVal(cfg.get("vizWidgetId"));
				Map<String, Object> vw = !vizId.isEmpty() ? visualization2dController.findSanitizedWidgetById(vizId) : null;
				Map<String, Object> enriched = vw != null ? delegateVisualController.buildEnrichedVisual(vw, nodes) : Map.of();
				visuals.add(Map.of(
						"widgetId", stringVal(wm.get("id")),
						"title", stringVal(wm.get("title")),
						"vizWidgetId", vizId,
						"visual", enriched
				));
			}
		}
		return Map.of("ok", true, "visuals", visuals, "liveVarValues", liveVars);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readSingleElementsSnapshotForAi(Map<String, Object> dash) {
		String dashId = stringVal(dash.get("id"));
		DashboardMqttBridge bridge = bridgesByDashId.get(dashId);
		Map<String, String> liveVars = bridge != null ? new LinkedHashMap<>(bridge.liveVarValues) : Collections.emptyMap();
		Map<Integer, DelegateVisualController.WorkingNode> nodes = delegateVisualController.parseWorkingNodes();
		List<Map<String, Object>> items = new ArrayList<>();
		if (dash.get("widgets") instanceof List<?> list) {
			for (Object wObj : list) {
				if (!(wObj instanceof Map<?, ?> wm)) continue;
				if (!"single_element".equalsIgnoreCase(stringVal(wm.get("type")))) continue;
				Map<String, Object> cfg = wm.get("config") instanceof Map<?, ?> cm
						? (Map<String, Object>) cm : Collections.emptyMap();
				items.add(Map.of(
						"widgetId", stringVal(wm.get("id")),
						"title", stringVal(wm.get("title")),
						"singleElement", buildSingleElementPayload(cfg, nodes)
				));
			}
		}
		return Map.of("ok", true, "elements", items, "liveVarValues", liveVars);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readScopedAnalyticsForAi(Map<String, Object> dash, Map<String, Object> args) throws Exception {
		if (monitorService == null) return Map.of("ok", false, "error", "Monitor service unavailable");
		Map<String, Object> targetW = findWidgetByIdOrType(dash, stringVal(args.get("widgetId")), "analytics");
		if (targetW == null) return Map.of("ok", false, "error", "Matching analytics widget not found on this dashboard.");
		Map<String, Object> cfg = targetW.get("config") instanceof Map<?, ?> cm ? (Map<String, Object>) cm : Collections.emptyMap();
		List<?> plots = cfg.get("plots") instanceof List<?> pl ? pl : List.of(cfg);
		int plotIdx = Math.max(0, Math.min(Math.max(0, plots.size() - 1), parseInt(args.get("plotIndex"), 0)));
		Map<?, ?> pCfg = plots.get(plotIdx) instanceof Map<?, ?> pm ? pm : cfg;

		String winOverride = stringVal(args.get("window"));
		String window = List.of("1h", "6h", "24h", "today", "7d", "30d", "all").contains(winOverride)
				? winOverride : stringVal(pCfg.get("window"));
		if (window.isEmpty()) window = "24h";

		Map<String, Object> filters = new LinkedHashMap<>();
		filters.put("window", window);
		filters.put("bucket", stringVal(pCfg.get("bucket")).isEmpty() ? "auto" : stringVal(pCfg.get("bucket")));
		filters.put("category", stringVal(pCfg.get("category")));
		filters.put("subject", stringVal(pCfg.get("subject")));
		List<String> elFilters = sanitizeElementFilters(pCfg.get("elementFilters"), pCfg.get("elementFilter"));
		filters.put("ipAddress", Boolean.TRUE.equals(pCfg.get("isAdminFilter")) ? stringVal(pCfg.get("ipAddress")) : "");
		filters.put("elementFilters", elFilters);
		filters.put("elementFilter", elFilters.size() == 1 ? elFilters.get(0) : "");
		filters.put("targetFilter", stringVal(pCfg.get("targetFilter")));
		return monitorService.getAnalytics(filters);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readScopedAnalyticsTableForAi(Map<String, Object> dash, Map<String, Object> args) throws Exception {
		if (monitorService == null) return Map.of("ok", false, "error", "Monitor service unavailable");
		Map<String, Object> targetW = findWidgetByIdOrType(dash, stringVal(args.get("widgetId")), "analytics_table");
		if (targetW == null) return Map.of("ok", false, "error", "Matching analytic table widget not found on this dashboard.");
		Map<String, Object> cfg = targetW.get("config") instanceof Map<?, ?> cm ? (Map<String, Object>) cm : Collections.emptyMap();

		int reqLimit = parseInt(args.get("limit"), 20);
		int limit = Math.max(1, Math.min(50, reqLimit));
		String mergedSearch = (stringVal(cfg.get("search")) + " " + stringVal(args.get("search"))).trim();

		Map<String, Object> filters = new LinkedHashMap<>();
		filters.put("tableMode", stringVal(cfg.get("tableMode")).isEmpty() ? "user_activity" : stringVal(cfg.get("tableMode")));
		filters.put("window", stringVal(cfg.get("window")).isEmpty() ? "24h" : stringVal(cfg.get("window")));
		filters.put("activityScope", stringVal(cfg.get("activityScope")).isEmpty() ? "all" : stringVal(cfg.get("activityScope")));
		filters.put("elementKind", stringVal(cfg.get("elementKind")).isEmpty() ? "all" : stringVal(cfg.get("elementKind")));
		filters.put("limit", limit);
		filters.put("userFilter", stringVal(cfg.get("userFilter")));
		filters.put("targetFilter", stringVal(cfg.get("targetFilter")));
		filters.put("elementFilter", stringVal(cfg.get("elementFilter")));
		filters.put("category", stringVal(cfg.get("category")));
		filters.put("ipAddress", Boolean.TRUE.equals(cfg.get("isAdminFilter")) ? stringVal(cfg.get("ipAddress")) : "");
		filters.put("search", mergedSearch);

		Map<String, Object> result = new LinkedHashMap<>(monitorService.getAnalyticsTable(filters));
		boolean exposeIp = Boolean.TRUE.equals(cfg.get("showIpColumn"));
		if (!exposeIp && result.get("rows") instanceof List<?> rowsList) {
			List<Map<String, Object>> cleanedRows = new ArrayList<>();
			for (Object ro : rowsList) {
				if (ro instanceof Map<?, ?> rm) {
					Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) rm);
					copy.remove("ipAddress");
					cleanedRows.add(copy);
				}
			}
			result.put("rows", cleanedRows);
		}
		return result;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> findWidgetByIdOrType(Map<String, Object> dash, String widgetId, String targetType) {
		if (!(dash.get("widgets") instanceof List<?> list)) return null;
		if (widgetId != null && !widgetId.isEmpty()) {
			for (Object wObj : list) {
				if (wObj instanceof Map<?, ?> wm
						&& widgetId.equals(stringVal(wm.get("id")))
						&& targetType.equalsIgnoreCase(stringVal(wm.get("type")))) {
					return (Map<String, Object>) wm;
				}
			}
			return null;
		}
		for (Object wObj : list) {
			if (wObj instanceof Map<?, ?> wm && targetType.equalsIgnoreCase(stringVal(wm.get("type")))) {
				return (Map<String, Object>) wm;
			}
		}
		return null;
	}

	@GetMapping("/api/u/{slug}/images/{source}/{filename}")
	public ResponseEntity<byte[]> serveScopedDashboardImage(
			@PathVariable("slug") String rawSlug,
			@PathVariable("source") String rawSource,
			@PathVariable("filename") String filename,
			HttpServletRequest request,
			@RequestParam(value = "token", required = false) String queryToken,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		String source = stringVal(rawSource).toLowerCase(Locale.ROOT);
		String safeFile = sanitizeSafeImageFile(filename);
		if (safeFile.isEmpty() || (!"ud".equals(source) && !"viz2d".equals(source))) {
			return ResponseEntity.badRequest().build();
		}
		try {
			Map<String, Object> dash = findDashboardBySlugLocked(rawSlug);
			if (dash == null) {
				return ResponseEntity.notFound().build();
			}
			boolean isThemeImage = isThemeImageInDashboard(dash, source, safeFile);
			boolean isWidgetImage = isWidgetImageInDashboard(dash, source, safeFile);
			if (!isThemeImage && !isWidgetImage) {
				return ResponseEntity.status(403).build();
			}
			if (!isThemeImage && !isAuthorized(dash, request, queryToken)) {
				return ResponseEntity.status(401).build();
			}
			Path dir = "viz2d".equals(source) ? visualization2dController.resolveImagesDir() : resolveImagesDir();
			return serveImageFromDir(dir, safeFile, request, ignoreCache);
		} catch (Exception e) {
			return ResponseEntity.status(500).build();
		}
	}

	private ResponseEntity<byte[]> serveImageFromDir(
			Path dir,
			String filename,
			HttpServletRequest request,
			boolean ignoreCache) {
		String safe = sanitizeSafeImageFile(filename);
		if (safe.isEmpty()) {
			return ResponseEntity.badRequest().build();
		}
		try {
			Path normDir = dir.normalize();
			Path target = normDir.resolve(safe).normalize();
			if (!target.startsWith(normDir) || !Files.isRegularFile(target)) {
				return ResponseEntity.notFound().build();
			}
			byte[] bytes = Files.readAllBytes(target);
			MediaType mt = visualization2dController.resolveImageMediaType(safe);
			return ContentHashUtils.buildCachedBinaryResponse(request, mt, bytes, safe, ignoreCache);
		} catch (Exception e) {
			return ResponseEntity.status(500).build();
		}
	}

	private static boolean isThemeImageInDashboard(Map<String, Object> dash, String source, String filename) {
		Object tObj = dash.get("theme");
		if (!(tObj instanceof Map<?, ?> tm)) return false;
		String bgSrc = "viz2d".equalsIgnoreCase(stringVal(tm.get("bgImageSource"))) ? "viz2d" : "ud";
		boolean matchBg = source.equals(bgSrc) && filename.equals(stringVal(tm.get("bgImage")));
		boolean matchAvatar = "ud".equals(source) && filename.equals(stringVal(tm.get("avatarImage")));
		return matchBg || matchAvatar;
	}

	private boolean isWidgetImageInDashboard(Map<String, Object> dash, String source, String filename) {
		Object wObj = dash.get("widgets");
		if (!(wObj instanceof List<?> list)) return false;
		for (Object item : list) {
			if (!(item instanceof Map<?, ?> wm)) continue;
			String wType = stringVal(wm.get("type")).toLowerCase(Locale.ROOT);
			Object cfgObj = wm.get("config");
			Map<?, ?> cfg = cfgObj instanceof Map<?, ?> cm ? cm : Collections.emptyMap();
			if ("image".equals(wType)) {
				String imgSrc = stringVal(cfg.get("imageSource")).toLowerCase(Locale.ROOT);
				if (imgSrc.isEmpty()) imgSrc = "ud";
				if (source.equals(imgSrc) && filename.equals(stringVal(cfg.get("filename")))) {
					return true;
				}
			} else if ("viz2d".equals(wType) && "viz2d".equals(source)) {
				String vizId = stringVal(cfg.get("vizWidgetId"));
				Map<String, Object> vw = visualization2dController.findSanitizedWidgetById(vizId);
				if (vw != null) {
					String topImg = stringVal(vw.get("imageUrl"));
					if (topImg.endsWith("/" + filename)) return true;
					if (vw.get("pages") instanceof List<?> pages) {
						for (Object pObj : pages) {
							if (pObj instanceof Map<?, ?> pm && stringVal(pm.get("imageUrl")).endsWith("/" + filename)) {
								return true;
							}
						}
					}
				}
			}
		}
		return false;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> findWidgetInDashboard(Map<String, Object> dash, String widgetId) {
		if (widgetId.isEmpty()) return null;
		Object wObj = dash.get("widgets");
		if (!(wObj instanceof List<?> list)) return null;
		for (Object item : list) {
			if (item instanceof Map<?, ?> wm && widgetId.equals(stringVal(wm.get("id")))) {
				return (Map<String, Object>) wm;
			}
		}
		return null;
	}

	private static boolean dashboardHasWidgetType(Map<String, Object> dash, String targetType) {
		Object wObj = dash.get("widgets");
		if (!(wObj instanceof List<?> list)) return false;
		for (Object item : list) {
			if (item instanceof Map<?, ?> wm && targetType.equalsIgnoreCase(stringVal(wm.get("type")))) {
				return true;
			}
		}
		return false;
	}

	private List<Map<String, Object>> parseSanitizedNodeMapNodes() {
		List<Map<String, Object>> nodesOut = new ArrayList<>();
		Path fnPath = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (!Files.isRegularFile(fnPath)) {
			return nodesOut;
		}
		String content;
		try {
			content = Files.readString(fnPath, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return nodesOut;
		}
		for (String block : splitTopLevelBlocks(content)) {
			String trimmed = block.trim();
			Matcher hm = WORKING_NODE_HEADER.matcher(trimmed);
			if (!hm.find()) continue;
			int idx = Integer.parseInt(hm.group(1));
			String name = hm.group(2).trim();
			String topic = hm.group(3).trim();
			String type = hm.group(4).trim();

			Map<String, Object> nodeObj = new LinkedHashMap<>();
			nodeObj.put("index", idx);
			nodeObj.put("name", name);
			nodeObj.put("topic", topic);
			nodeObj.put("type", type);

			Map<String, Object> metaObj = new LinkedHashMap<>();
			String metaText = extractTag(trimmed, "meta");
			if ("DELEGATE".equals(type)) {
				int epoh = 3;
				String uName = "";
				if (metaText != null) {
					for (String ml : metaText.split("\\R")) {
						String clean = ml.trim();
						if (clean.startsWith("epoh") && clean.contains("=")) {
							try { epoh = Math.max(1, Integer.parseInt(clean.substring(clean.indexOf('=') + 1).trim())); } catch (NumberFormatException ignored) {}
						} else if (clean.startsWith("username") && clean.contains("=")) {
							uName = unquote(clean.substring(clean.indexOf('=') + 1).trim());
						}
					}
				}
				metaObj.put("epoh", epoh);
				metaObj.put("username", uName);
				nodeObj.put("meta", metaObj);
				nodeObj.put("delegateReading", collectDelegateMapRefs(extractTag(trimmed, "reading")));
				nodeObj.put("delegateWriting", collectDelegateWritingSummary(extractTag(trimmed, "writing")));
			} else if ("STREAM".equals(type)) {
				String sUser = "";
				List<Map<String, String>> ctrls = new ArrayList<>();
				if (metaText != null) {
					for (String ml : metaText.split("\\R")) {
						String clean = ml.trim();
						if (clean.startsWith("user") && clean.contains("=")) {
							sUser = unquote(clean.substring(clean.indexOf('=') + 1).trim());
						} else if (clean.startsWith("$")) {
							String[] parts = clean.split("\\s+");
							if (parts.length >= 2) {
								ctrls.add(Map.of(
										"varName", parts[0],
										"mode", parts[1],
										"extension", parts.length >= 3 ? parts[2] : ".bin"
								));
							}
						}
					}
				}
				metaObj.put("streamUser", sUser);
				metaObj.put("streamControls", ctrls);
				nodeObj.put("meta", metaObj);
			} else {
				Integer masterId = null;
				List<Integer> slavesList = new ArrayList<>();
				if (metaText != null) {
					for (String ml : metaText.split("\\R")) {
						String clean = ml.trim();
						if (clean.startsWith("master") && clean.contains("=")) {
							String val = clean.substring(clean.indexOf('=') + 1).trim();
							if (!"null".equalsIgnoreCase(val)) {
								try { masterId = Integer.parseInt(val); } catch (NumberFormatException ignored) {}
							}
						} else if (clean.startsWith("slaves") && clean.contains("[")) {
							String inner = clean.substring(clean.indexOf('[') + 1, clean.lastIndexOf(']'));
							for (String p : inner.split(",")) {
								try { slavesList.add(Integer.parseInt(p.trim())); } catch (NumberFormatException ignored) {}
							}
						}
					}
				}
				if (masterId != null) metaObj.put("master", masterId);
				if (!slavesList.isEmpty()) metaObj.put("slaves", slavesList);
				nodeObj.put("meta", metaObj);
				nodeObj.put("variables", collectTextTagList(extractTag(trimmed, "variables"), "value"));
				nodeObj.put("sensors", collectTextTagList(extractTag(trimmed, "sensors"), "result"));
				nodeObj.put("elements", collectTextTagList(extractTag(trimmed, "elements"), "value"));
				nodeObj.put("programs", collectTextTagList(extractTag(trimmed, "programs"), "funName"));
			}
			nodesOut.add(nodeObj);
		}
		return nodesOut;
	}

	private static List<Object> collectDelegateMapRefs(String reading) {
		List<Object> out = new ArrayList<>();
		if (reading == null) return out;
		for (String line : reading.split("\\R")) {
			String clean = line.trim().replaceAll("\"[^\"]*\"", "").trim();
			if (clean.isEmpty()) continue;
			Matcher am = Pattern.compile("^array\\s*\\[([^\\]]*)\\]$").matcher(clean);
			if (am.find()) {
				List<String> refs = new ArrayList<>();
				for (String p : am.group(1).split(",")) {
					String t = p.trim();
					if (!t.isEmpty()) refs.add(t);
				}
				out.add(Map.of("type", "array", "ref", "[" + String.join(", ", refs) + "]", "refs", refs));
			} else {
				for (String tok : clean.split("\\s+")) {
					if (!tok.isEmpty()) out.add(tok);
				}
			}
		}
		return out;
	}

	private static List<Map<String, Object>> collectDelegateWritingSummary(String writing) {
		List<Map<String, Object>> out = new ArrayList<>();
		if (writing == null) return out;
		for (String line : writing.split("\\R")) {
			String clean = line.trim().replaceAll("\"[^\"]*\"", "").trim().replaceAll("\\s+", " ");
			if (clean.isEmpty()) continue;
			Matcher am = Pattern.compile("^array\\s*\\[([^\\]]*)\\]$").matcher(clean);
			if (am.find()) {
				List<String> refs = new ArrayList<>();
				for (String p : am.group(1).split(",")) {
					String t = p.trim();
					if (!t.isEmpty()) refs.add(t);
				}
				out.add(Map.of("type", "array", "ref", "[" + String.join(", ", refs) + "]", "refs", refs));
			} else {
				String[] parts = clean.split(" ");
				if (parts.length >= 2) {
					out.add(Map.of("type", parts[0], "ref", parts[1]));
				} else if (parts[0].startsWith("$")) {
					out.add(Map.of("type", "string", "ref", parts[0]));
				}
			}
		}
		return out;
	}

	private static List<Map<String, String>> collectTextTagList(String text, String key) {
		List<Map<String, String>> out = new ArrayList<>();
		if (text == null) return out;
		for (String line : text.split("\\R")) {
			String clean = line.trim();
			if (!clean.isEmpty()) {
				out.add(Map.of(key, clean));
			}
		}
		return out;
	}

	private Map<String, Object> buildSafeSystemFlags() {
		Map<String, Object> sys = new LinkedHashMap<>();
		if (aauConfigController != null) {
			try {
				Map<String, Object> b = aauConfigController.getStatus().getBody();
				if (b != null) {
					sys.put("aauLocal", !Boolean.TRUE.equals(b.get("remoteAau")));
					sys.put("aauRunning", Boolean.TRUE.equals(b.get("localAauRunning")));
				}
			} catch (Exception ignored) {}
		}
		if (mqttBridgeController != null) {
			try {
				Map<String, Object> b = mqttBridgeController.getMqttStatus().getBody();
				if (b != null) {
					sys.put("mqttLocal", !Boolean.TRUE.equals(b.get("remoteMqtt")));
					sys.put("mqttRunning", Boolean.TRUE.equals(b.get("localMqttRunning")));
					sys.put("mqttIp", "broker");
					if (b.get("config") instanceof Map<?, ?> cm && cm.get("port") != null) {
						sys.put("mqttPort", cm.get("port"));
					}
				}
			} catch (Exception ignored) {}
		}
		if (auConfigController != null) {
			try {
				Map<String, Object> b = auConfigController.getStatus().getBody();
				if (b != null) {
					sys.put("auLocal", Boolean.TRUE.equals(b.get("exposeAu")));
					sys.put("auRunning", Boolean.TRUE.equals(b.get("auRunning")));
					sys.put("auPort", b.getOrDefault("auPort", 10010));
				}
			} catch (Exception ignored) {}
		}
		if (streamerController != null) {
			try {
				Map<String, Object> b = streamerController.getStatus().getBody();
				if (b != null) {
					sys.put("streamerConnected", Boolean.TRUE.equals(b.get("connected")));
					sys.put("attachedStreamIndices", b.getOrDefault("attachedIndices", List.of()));
				}
			} catch (Exception ignored) {}
		}
		return sys;
	}

	private static List<String> splitTopLevelBlocks(String src) {
		List<String> blocks = new ArrayList<>();
		if (src == null || src.isBlank()) return blocks;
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
				if (depth == 0) blockStart = headerStart;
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

	private static String extractTag(String unit, String tag) {
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = unit.indexOf(open);
		int e = unit.indexOf(close);
		if (b < 0 || e < 0 || e <= b + open.length()) return null;
		return unit.substring(b + open.length(), e);
	}

	private static String sha256Hex(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
		} catch (Exception e) {
			return "";
		}
	}

	private static boolean constantTimeEqualsHex(String a, String b) {
		return MessageDigest.isEqual(
				a.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
				b.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
	}

	private static String generateToken() {
		byte[] bytes = new byte[32];
		SECURE_RANDOM.nextBytes(bytes);
		return HexFormat.of().formatHex(bytes);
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
