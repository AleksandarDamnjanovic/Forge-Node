package com.aleksandar_damnjanovic.forge_node;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;

/**
 * Admin-authenticated Spark System & Network Resources Monitor API (/api/system/resources)
 * used by the Main Dashboard Network Resources Monitor widget.
 */
@RestController
@RequestMapping("/api/system")
public class SystemResourcesController {

	private final SystemResourcesSampler sampler;
	private final NetworkTrafficTracker networkTrafficTracker;

	@Autowired(required = false)
	@Lazy
	private AauConfigController aauConfigController;

	@Autowired(required = false)
	@Lazy
	private ApiBridgeController apiBridgeController;

	@Autowired(required = false)
	@Lazy
	private StreamerController streamerController;

	@Autowired
	public SystemResourcesController(NetworkTrafficTracker networkTrafficTracker) {
		this.networkTrafficTracker = networkTrafficTracker;
		this.sampler = new SystemResourcesSampler(resolveProjectRoot(), networkTrafficTracker);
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
	public ResponseEntity<Map<String, Object>> getSystemResources() {
		return ResponseEntity.ok(sampler.sample());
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
				aauConfigController.startLocalAau();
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
