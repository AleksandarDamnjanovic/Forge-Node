package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Admin-authenticated Spark System & Network Resources Monitor API (/api/system/resources)
 * used by the Main Dashboard Network Resources Monitor widget.
 */
@RestController
@RequestMapping("/api/system")
public class SystemResourcesController {

	private final SystemResourcesSampler sampler;
	private final NetworkTrafficTracker networkTrafficTracker;
	private final ObjectMapper objectMapper = new ObjectMapper();
	private final CopyOnWriteArrayList<HubSseSubscriber> hubSubscribers = new CopyOnWriteArrayList<>();
	private final Object hubStreamLock = new Object();
	private ScheduledExecutorService hubStreamScheduler;
	private ScheduledFuture<?> hubStreamTask;

	private static final class HubSseSubscriber {
		final SseEmitter emitter;
		final boolean includeResources;
		final boolean includeParts;
		volatile String lastStatusHash = "";
		volatile long lastSentAtMs = 0L;
		final SystemResourcesSampler.CompactDiffState diffState = new SystemResourcesSampler.CompactDiffState();

		HubSseSubscriber(SseEmitter emitter, boolean includeResources, boolean includeParts) {
			this.emitter = emitter;
			this.includeResources = includeResources;
			this.includeParts = includeParts;
		}
	}

	@PreDestroy
	public void shutdownHubStream() {
		synchronized (hubStreamLock) {
			if (hubStreamTask != null) {
				hubStreamTask.cancel(false);
				hubStreamTask = null;
			}
			if (hubStreamScheduler != null) {
				hubStreamScheduler.shutdownNow();
				hubStreamScheduler = null;
			}
		}
		for (HubSseSubscriber sub : hubSubscribers) {
			try {
				sub.emitter.complete();
			} catch (Exception ignored) {
			}
		}
		hubSubscribers.clear();
	}

	@Autowired(required = false)
	@Lazy
	private AauConfigController aauConfigController;

	@Autowired(required = false)
	@Lazy
	private AuConfigController auConfigController;

	@Autowired(required = false)
	@Lazy
	private MqttBridgeController mqttBridgeController;

	@Autowired(required = false)
	@Lazy
	private ApiBridgeController apiBridgeController;

	@Autowired(required = false)
	@Lazy
	private StreamerController streamerController;

	@Autowired
	public SystemResourcesController(NetworkTrafficTracker networkTrafficTracker, SystemResourcesSampler sampler) {
		this.networkTrafficTracker = networkTrafficTracker;
		this.sampler = sampler != null ? sampler : new SystemResourcesSampler(resolveProjectRoot(), networkTrafficTracker);
	}

	private static Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("SHARED")) || Files.isDirectory(cwd.resolve("AAU"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	@GetMapping(value = "/resources", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getSystemResources(
			@RequestParam(value = "includeParts", defaultValue = "true") boolean includeParts) {
		return ResponseEntity.ok(sampler.sample(networkTrafficTracker, includeParts));
	}

	/**
	 * Single consolidated polling endpoint for the Admin Hub (replaces 8 parallel status polls).
	 */
	@GetMapping(value = "/hub-snapshot", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getHubSnapshot(
			@RequestParam(value = "includeResources", defaultValue = "false") boolean includeResources,
			@RequestParam(value = "includeParts", defaultValue = "false") boolean includeParts,
			@RequestParam(value = "includeConfig", defaultValue = "true") boolean includeConfig) {
		return ResponseEntity.ok(buildHubSnapshotMap(includeConfig, includeResources, includeParts));
	}

	/**
	 * Server-Sent Events stream for Admin Hub status + optional resources, eliminating repeated HTTP polling headers.
	 */
	@GetMapping(value = "/hub/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<SseEmitter> streamHubSnapshot(
			@RequestParam(value = "includeResources", defaultValue = "false") boolean includeResources,
			@RequestParam(value = "includeParts", defaultValue = "false") boolean includeParts,
			@RequestParam(value = "includeConfig", defaultValue = "true") boolean includeConfig) {
		SseEmitter emitter = new SseEmitter(0L);
		HubSseSubscriber sub = new HubSseSubscriber(emitter, includeResources, includeParts);

		emitter.onCompletion(() -> removeHubSubscriber(sub));
		emitter.onTimeout(() -> removeHubSubscriber(sub));
		emitter.onError(ex -> removeHubSubscriber(sub));

		Map<String, Object> statusOnly = buildHubSnapshotMap(false, false, false);
		sub.lastStatusHash = ContentHashUtils.canonicalJsonSha256(statusOnly);

		Map<String, Object> initialSnap = includeConfig
				? buildHubSnapshotMap(true, includeResources, includeParts)
				: (includeResources ? buildHubSnapshotMap(false, true, includeParts) : statusOnly);
		if (includeResources && initialSnap.get("resources") instanceof Map<?, ?> initRes) {
			@SuppressWarnings("unchecked")
			Map<String, Object> resMap = (Map<String, Object>) initRes;
			sub.diffState.seedFromFull(resMap);
		}
		hubSubscribers.add(sub);
		try {
			emitter.send(SseEmitter.event().name("snapshot").data(objectMapper.writeValueAsString(initialSnap)));
			sub.lastSentAtMs = System.currentTimeMillis();
		} catch (Exception e) {
			removeHubSubscriber(sub);
			return ResponseEntity.ok(emitter);
		}
		ensureHubStreamRunning();
		return ResponseEntity.ok(emitter);
	}

	private Map<String, Object> buildHubSnapshotMap(boolean includeConfig, boolean includeResources, boolean includeParts) {
		Map<String, Object> out = new java.util.LinkedHashMap<>();
		out.put("ok", true);
		if (aauConfigController != null) {
			out.put("aau", aauConfigController.getStatus().getBody());
		}
		if (auConfigController != null) {
			out.put("au", auConfigController.getStatus().getBody());
		}
		if (mqttBridgeController != null) {
			out.put("bridge", mqttBridgeController.getBridgeStatus().getBody());
			out.put("mqtt", mqttBridgeController.getMqttStatus(includeConfig).getBody());
			out.put("certs", mqttBridgeController.getCertsStatus().getBody());
			String wfEtag = mqttBridgeController.getWorkingFnEtag();
			if (!wfEtag.isEmpty()) {
				out.put("workingFnEtag", wfEtag);
			}
		}
		if (streamerController != null) {
			out.put("streamer", streamerController.getStatus().getBody());
		}
		if (apiBridgeController != null) {
			out.put("apiBridge", apiBridgeController.getStatus().getBody());
		}
		if (includeResources) {
			out.put("resources", sampler.sample(networkTrafficTracker, includeParts));
		}
		return out;
	}

	private void ensureHubStreamRunning() {
		synchronized (hubStreamLock) {
			if (hubStreamScheduler == null || hubStreamScheduler.isShutdown()) {
				hubStreamScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
					Thread t = new Thread(r, "fn-hub-sse-tick");
					t.setDaemon(true);
					return t;
				});
			}
			if (hubStreamTask == null || hubStreamTask.isCancelled() || hubStreamTask.isDone()) {
				hubStreamTask = hubStreamScheduler.scheduleAtFixedRate(this::tickHubSubscribers, 5, 5, TimeUnit.SECONDS);
			}
		}
	}

	private void removeHubSubscriber(HubSseSubscriber sub) {
		hubSubscribers.remove(sub);
		if (hubSubscribers.isEmpty()) {
			synchronized (hubStreamLock) {
				if (hubStreamTask != null) {
					hubStreamTask.cancel(false);
					hubStreamTask = null;
				}
			}
		}
	}

	private void tickHubSubscribers() {
		if (hubSubscribers.isEmpty()) {
			return;
		}
		try {
			Map<String, Object> slimStatus = buildHubSnapshotMap(false, false, false);
			String statusHash = ContentHashUtils.canonicalJsonSha256(slimStatus);
			String statusJson = null;

			boolean anyResNoParts = false;
			boolean anyResWithParts = false;
			for (HubSseSubscriber sub : hubSubscribers) {
				if (sub.includeResources) {
					if (sub.includeParts) anyResWithParts = true;
					else anyResNoParts = true;
				}
			}
			Map<String, Object> fullNoParts = anyResNoParts ? sampler.sample(networkTrafficTracker, false) : null;
			Map<String, Object> fullWithParts = anyResWithParts ? sampler.sample(networkTrafficTracker, true) : null;

			long now = System.currentTimeMillis();
			for (HubSseSubscriber sub : hubSubscribers) {
				try {
					boolean sentAnything = false;
					if (!statusHash.equals(sub.lastStatusHash)) {
						if (statusJson == null) {
							statusJson = objectMapper.writeValueAsString(slimStatus);
						}
						sub.emitter.send(SseEmitter.event().name("status").data(statusJson));
						sub.lastStatusHash = statusHash;
						sub.lastSentAtMs = now;
						sentAnything = true;
					}
					if (sub.includeResources) {
						Map<String, Object> src = sub.includeParts ? fullWithParts : fullNoParts;
						if (src != null) {
							Map<String, Object> compact = SystemResourcesSampler.toCompactDelta(
									src, sub.includeParts, sub.diffState);
							sub.emitter.send(SseEmitter.event().name("resources").data(objectMapper.writeValueAsString(compact)));
							sub.lastSentAtMs = now;
							sentAnything = true;
						}
					}
					if (!sentAnything && (now - sub.lastSentAtMs) >= 25_000L) {
						sub.emitter.send(SseEmitter.event().name("ping").data("{\"ok\":true}"));
						sub.lastSentAtMs = now;
					}
				} catch (Exception e) {
					removeHubSubscriber(sub);
				}
			}
		} catch (Exception ignored) {
		}
	}

	@PostMapping(value = "/resources/service-state", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> setServiceState(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
		}
		String svc = String.valueOf(body.getOrDefault("service", "")).trim().toLowerCase(Locale.ROOT);
		boolean active = Boolean.parseBoolean(String.valueOf(body.get("active")));
		if (!java.util.List.of(
				NetworkTrafficTracker.SERVICE_AAU,
				NetworkTrafficTracker.SERVICE_API_BRIDGE,
				NetworkTrafficTracker.SERVICE_STREAMER,
				NetworkTrafficTracker.SERVICE_AI).contains(svc)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid service: " + svc));
		}

		networkTrafficTracker.setServiceDeactivated(svc, !active);
		if (!active) {
			if (NetworkTrafficTracker.SERVICE_AAU.equals(svc) && aauConfigController != null) {
				aauConfigController.stopLocalAau();
			} else if (NetworkTrafficTracker.SERVICE_API_BRIDGE.equals(svc) && apiBridgeController != null) {
				apiBridgeController.disconnect();
			} else if (NetworkTrafficTracker.SERVICE_STREAMER.equals(svc) && streamerController != null) {
				streamerController.disconnect();
			}
		} else {
			if (NetworkTrafficTracker.SERVICE_AAU.equals(svc) && aauConfigController != null && !aauConfigController.isRemoteAau()) {
				ResponseEntity<Map<String, Object>> aauRes = aauConfigController.startLocalAau();
				if (aauRes != null && !aauRes.getStatusCode().is2xxSuccessful()) {
					networkTrafficTracker.setServiceDeactivated(svc, true);
					Map<String, Object> errBody = new java.util.LinkedHashMap<>();
					if (aauRes.getBody() != null) {
						errBody.putAll(aauRes.getBody());
					}
					errBody.put("ok", false);
					errBody.put("service", svc);
					errBody.put("active", false);
					return ResponseEntity.status(aauRes.getStatusCode()).body(errBody);
				}
			}
		}
		return ResponseEntity.ok(Map.of("ok", true, "service", svc, "active", active, "network", networkTrafficTracker.snapshot()));
	}

	@PostMapping(value = "/internal/aau-mqtt-traffic", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> recordAauMqttTraffic(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null || networkTrafficTracker == null) {
			return ResponseEntity.ok(Map.of("ok", true));
		}
		long rx = toNonNegativeLong(body.get("rxBytes"));
		long tx = toNonNegativeLong(body.get("txBytes"));
		boolean isInternal = body.get("internal") == null || Boolean.parseBoolean(String.valueOf(body.get("internal")));
		boolean countRequest = rx > 0 || tx > 0;
		String targetPart = isInternal
				? NetworkTrafficTracker.PART_AAU_INTERNAL
				: NetworkTrafficTracker.PART_AAU_EXTERNAL;
		networkTrafficTracker.recordComponentExchange(targetPart, tx, rx, countRequest, isInternal);
		return ResponseEntity.ok(Map.of("ok", true));
	}

	private static long toNonNegativeLong(Object val) {
		if (val == null) return 0L;
		try {
			return Math.max(0L, Long.parseLong(String.valueOf(val).trim()));
		} catch (Exception e) {
			return 0L;
		}
	}
}
