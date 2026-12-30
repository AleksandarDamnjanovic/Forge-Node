package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Tracks live inbound (RX) and outbound (TX) network bytes transferred specifically
 * to and from the Spark server, broken down across Spark subsystems with strict
 * internal (Docker container) vs external (outside container) separation and
 * deactivation support for AAU, API Bridge, and Media Streamer.
 */
@Component
public class NetworkTrafficTracker {

	static final String SERVICE_AAU = "aau";
	static final String SERVICE_API_BRIDGE = "api_bridge";
	static final String SERVICE_STREAMER = "streamer";
	static final String SERVICE_AI = "ai";

	static final String PART_ADMIN_UI = "admin_ui";
	static final String PART_USER_DASHBOARDS = "user_dashboards";
	static final String PART_DELEGATES = "delegates";
	static final String PART_TELEMETRY = "telemetry";
	static final String PART_AI = "ai_assistant";
	static final String PART_AAU_INTERNAL = "aau_internal";
	static final String PART_AAU_EXTERNAL = "aau_external";
	static final String PART_API_BRIDGE_INTERNAL = "api_bridge_internal";
	static final String PART_API_BRIDGE_EXTERNAL = "api_bridge_external";
	static final String PART_STREAMER_INTERNAL = "streamer_internal";
	static final String PART_STREAMER_EXTERNAL = "streamer_external";
	static final String PART_MQTT_EXTERNAL = "mqtt_external";

	private static final Map<String, String> PART_LABELS = createPartLabels();

	private static Map<String, String> createPartLabels() {
		Map<String, String> m = new LinkedHashMap<>();
		m.put(PART_ADMIN_UI, "Main Dashboard & Script Studio");
		m.put(PART_USER_DASHBOARDS, "User Dashboards & Viewer");
		m.put(PART_DELEGATES, "Delegates & 2D Visuals");
		m.put(PART_TELEMETRY, "Telemetry & Analytics");
		m.put(PART_AI, "AI Assistant & LLM Traffic");
		m.put(PART_AAU_INTERNAL, "AAU (Internal)");
		m.put(PART_AAU_EXTERNAL, "AAU (External)");
		m.put(PART_API_BRIDGE_INTERNAL, "API Bridge (Internal)");
		m.put(PART_API_BRIDGE_EXTERNAL, "API Bridge (External)");
		m.put(PART_STREAMER_INTERNAL, "Media Streamer (Internal)");
		m.put(PART_STREAMER_EXTERNAL, "Media Streamer (External)");
		m.put(PART_MQTT_EXTERNAL, "MQTT (External)");
		return m;
	}

	private static volatile String localContainerIp;

	private static final class PartCounters {
		final String id;
		final String label;
		final LongAdder internalRxBytes = new LongAdder();
		final LongAdder internalTxBytes = new LongAdder();
		final LongAdder internalRequests = new LongAdder();
		final LongAdder externalRxBytes = new LongAdder();
		final LongAdder externalTxBytes = new LongAdder();
		final LongAdder externalRequests = new LongAdder();

		PartCounters(String id, String label) {
			this.id = id;
			this.label = label;
		}
	}

	private static final class RatePoint {
		long rxBytes;
		long txBytes;
		long rxRateBps;
		long txRateBps;
		long timestampMs;
	}

	private static final long RATE_WINDOW_MIN_MS = 1000L;

	private final ConcurrentHashMap<String, PartCounters> parts = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, RatePoint> ratePoints = new ConcurrentHashMap<>();
	private final Set<String> deactivatedServices = ConcurrentHashMap.newKeySet();
	private volatile boolean remoteAauMode = false;
	private volatile boolean aauLocalActive = false;
	private volatile boolean apiBridgeActive = false;
	private volatile boolean streamerActive = false;
	private volatile boolean aiActive = false;
	private volatile long prevTotalRx = 0L;
	private volatile long prevTotalTx = 0L;
	private volatile long cachedTotalRxRate = 0L;
	private volatile long cachedTotalTxRate = 0L;
	private volatile long prevSampleMs = 0L;

	public NetworkTrafficTracker() {
		for (Map.Entry<String, String> e : PART_LABELS.entrySet()) {
			parts.put(e.getKey(), new PartCounters(e.getKey(), e.getValue()));
		}
		// API Bridge, Media Streamer, and AI/LLM start deactivated until explicitly activated/used
		deactivatedServices.add(SERVICE_API_BRIDGE);
		deactivatedServices.add(SERVICE_STREAMER);
		deactivatedServices.add(SERVICE_AI);
		this.prevSampleMs = System.currentTimeMillis();
	}

	public void setRemoteAauMode(boolean remoteAau) {
		this.remoteAauMode = remoteAau;
	}

	public void setServiceRuntimeActive(String serviceGroup, boolean active) {
		if (SERVICE_AAU.equals(serviceGroup)) {
			this.aauLocalActive = active;
			if (active) deactivatedServices.remove(SERVICE_AAU);
		} else if (SERVICE_API_BRIDGE.equals(serviceGroup)) {
			this.apiBridgeActive = active;
			if (active) deactivatedServices.remove(SERVICE_API_BRIDGE);
		} else if (SERVICE_STREAMER.equals(serviceGroup)) {
			this.streamerActive = active;
			if (active) deactivatedServices.remove(SERVICE_STREAMER);
		} else if (SERVICE_AI.equals(serviceGroup)) {
			this.aiActive = active;
			if (active) deactivatedServices.remove(SERVICE_AI);
		}
	}

	public synchronized void setServiceDeactivated(String serviceGroup, boolean deactivated) {
		if (serviceGroup == null || serviceGroup.isBlank()) return;
		if (deactivated) {
			deactivatedServices.add(serviceGroup);
			if (SERVICE_AAU.equals(serviceGroup)) {
				this.aauLocalActive = false;
				resetPart(PART_AAU_INTERNAL);
				resetPart(PART_AAU_EXTERNAL);
			} else if (SERVICE_API_BRIDGE.equals(serviceGroup)) {
				this.apiBridgeActive = false;
				resetPart(PART_API_BRIDGE_INTERNAL);
				resetPart(PART_API_BRIDGE_EXTERNAL);
			} else if (SERVICE_STREAMER.equals(serviceGroup)) {
				this.streamerActive = false;
				resetPart(PART_STREAMER_INTERNAL);
				resetPart(PART_STREAMER_EXTERNAL);
			} else if (SERVICE_AI.equals(serviceGroup)) {
				this.aiActive = false;
				resetPart(PART_AI);
			}
		} else {
			deactivatedServices.remove(serviceGroup);
		}
	}

	public boolean isServiceDeactivated(String serviceGroup) {
		return serviceGroup != null && deactivatedServices.contains(serviceGroup);
	}

	private void resetPart(String partId) {
		PartCounters pc = parts.get(partId);
		if (pc != null) {
			pc.internalRxBytes.reset();
			pc.internalTxBytes.reset();
			pc.internalRequests.reset();
			pc.externalRxBytes.reset();
			pc.externalTxBytes.reset();
			pc.externalRequests.reset();
		}
		ratePoints.remove(partId);
	}

	private static String serviceGroupForPart(String partId) {
		if (PART_AAU_INTERNAL.equals(partId) || PART_AAU_EXTERNAL.equals(partId)) return SERVICE_AAU;
		if (PART_API_BRIDGE_INTERNAL.equals(partId) || PART_API_BRIDGE_EXTERNAL.equals(partId)) return SERVICE_API_BRIDGE;
		if (PART_STREAMER_INTERNAL.equals(partId) || PART_STREAMER_EXTERNAL.equals(partId)) return SERVICE_STREAMER;
		if (PART_AI.equals(partId)) return SERVICE_AI;
		return "";
	}

	private static boolean isInternalOnlyPart(String partId) {
		return PART_AAU_INTERNAL.equals(partId)
				|| PART_API_BRIDGE_INTERNAL.equals(partId)
				|| PART_STREAMER_INTERNAL.equals(partId);
	}

	private static boolean isExternalOnlyPart(String partId) {
		return PART_AAU_EXTERNAL.equals(partId)
				|| PART_API_BRIDGE_EXTERNAL.equals(partId)
				|| PART_STREAMER_EXTERNAL.equals(partId)
				|| PART_MQTT_EXTERNAL.equals(partId);
	}

	private boolean isRecordingAllowed(String partId, boolean internal) {
		String svc = serviceGroupForPart(partId);
		if (!svc.isEmpty() && deactivatedServices.contains(svc)) {
			return false;
		}
		if (PART_AAU_INTERNAL.equals(partId)) {
			return internal;
		}
		if (PART_AAU_EXTERNAL.equals(partId)) {
			return !internal && remoteAauMode;
		}
		if (isInternalOnlyPart(partId) && !internal) return false;
		if (isExternalOnlyPart(partId) && internal) return false;
		return true;
	}

	public static boolean isInternalRequest(HttpServletRequest request) {
		if (request == null) {
			return true;
		}
		String ip = MonitorService.extractClientIp(request);
		return isInternalHost(ip);
	}

	public static boolean isInternalUrl(String url) {
		if (url == null || url.isBlank()) {
			return true;
		}
		try {
			URI uri = URI.create(url.trim());
			return isInternalHost(uri.getHost());
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean isInternalHost(String rawHost) {
		if (rawHost == null || rawHost.isBlank()) {
			return false;
		}
		String host = rawHost.trim().toLowerCase(Locale.ROOT);
		if (host.startsWith("[") && host.endsWith("]")) {
			host = host.substring(1, host.length() - 1);
		}
		if ("localhost".equals(host)
				|| "127.0.0.1".equals(host)
				|| "::1".equals(host)
				|| "0:0:0:0:0:0:0:1".equals(host)
				|| host.startsWith("127.")) {
			return true;
		}
		String selfIp = resolveLocalContainerIp();
		return !selfIp.isEmpty() && selfIp.equalsIgnoreCase(host);
	}

	private static String resolveLocalContainerIp() {
		String cached = localContainerIp;
		if (cached != null) {
			return cached;
		}
		try {
			String ip = InetAddress.getLocalHost().getHostAddress();
			localContainerIp = ip != null ? ip : "";
		} catch (Exception e) {
			localContainerIp = "";
		}
		return localContainerIp;
	}

	public String classifyHttpPath(String rawPath) {
		return classifyHttpPath(rawPath, false);
	}

	public String classifyHttpPath(String rawPath, boolean internal) {
		String p = rawPath == null ? "" : rawPath.trim().toLowerCase(Locale.ROOT);
		if (p.equals("/api/ai/chat")
				|| p.equals("/api/ai/approve")
				|| p.equals("/api/ai/models")
				|| p.startsWith("/api/ai/session")) {
			return PART_AI;
		}
		if (p.startsWith("/api/u/") && (p.endsWith("/ai/chat") || p.endsWith("/ai/approve"))) {
			return PART_AI;
		}
		if (p.startsWith("/u/") || p.equals("/u")
				|| p.startsWith("/api/u/")
				|| p.startsWith("/api/user-dashboards")
				|| p.startsWith("/user-dashboard")) {
			return PART_USER_DASHBOARDS;
		}
		if (p.startsWith("/api/delegate")
				|| p.startsWith("/api/visualizations")
				|| p.startsWith("/api/numpads")
				|| p.startsWith("/visualization-2d")
				|| p.startsWith("/viz-2d")
				|| p.startsWith("/numpads")) {
			return PART_DELEGATES;
		}
		if (p.equals("/api/monitor/internal/event") || p.equals("/api/streamer/internal/channel")) {
			return internal ? PART_AAU_INTERNAL : PART_AAU_EXTERNAL;
		}
		if (p.startsWith("/api/monitor")
				|| p.startsWith("/telemetry")
				|| p.startsWith("/analytics-charts")
				|| p.startsWith("/vendor/vega")) {
			return PART_TELEMETRY;
		}
		if (p.equals("/api/au/command") || p.startsWith("/broadcast/")) {
			return internal ? PART_API_BRIDGE_INTERNAL : PART_API_BRIDGE_EXTERNAL;
		}
		if (p.startsWith("/api/streamer/channel") || (p.startsWith("/api/streamer/") && !p.equals("/api/streamer/status") && !p.equals("/api/streamer/connect") && !p.equals("/api/streamer/disconnect") && !p.equals("/api/streamer/sync"))) {
			return internal ? PART_STREAMER_INTERNAL : PART_STREAMER_EXTERNAL;
		}
		return PART_ADMIN_UI;
	}

	public void recordRx(String partId, long bytes) {
		recordRx(partId, bytes, false);
	}

	public void recordRx(String partId, long bytes, boolean internal) {
		if (bytes <= 0 || !isRecordingAllowed(partId, internal)) return;
		PartCounters pc = resolvePart(partId);
		(internal ? pc.internalRxBytes : pc.externalRxBytes).add(bytes);
	}

	public void recordTx(String partId, long bytes) {
		recordTx(partId, bytes, false);
	}

	public void recordTx(String partId, long bytes, boolean internal) {
		if (bytes <= 0 || !isRecordingAllowed(partId, internal)) return;
		PartCounters pc = resolvePart(partId);
		(internal ? pc.internalTxBytes : pc.externalTxBytes).add(bytes);
	}

	public void incrementRequests(String partId) {
		incrementRequests(partId, false);
	}

	public void incrementRequests(String partId, boolean internal) {
		if (!isRecordingAllowed(partId, internal)) return;
		PartCounters pc = resolvePart(partId);
		(internal ? pc.internalRequests : pc.externalRequests).increment();
	}

	public void recordComponentExchange(String partId, long txBytes, long rxBytes, boolean countRequest) {
		recordComponentExchange(partId, txBytes, rxBytes, countRequest, false);
	}

	public void recordComponentExchange(String partId, long txBytes, long rxBytes, boolean countRequest, boolean internal) {
		if (!isRecordingAllowed(partId, internal)) return;
		PartCounters pc = resolvePart(partId);
		if (rxBytes > 0) (internal ? pc.internalRxBytes : pc.externalRxBytes).add(rxBytes);
		if (txBytes > 0) (internal ? pc.internalTxBytes : pc.externalTxBytes).add(txBytes);
		if (countRequest) (internal ? pc.internalRequests : pc.externalRequests).increment();
	}

	private PartCounters resolvePart(String partId) {
		String key = (partId != null && PART_LABELS.containsKey(partId)) ? partId : PART_ADMIN_UI;
		return parts.computeIfAbsent(key, k -> new PartCounters(k, PART_LABELS.getOrDefault(k, k)));
	}

	public synchronized Map<String, Object> snapshot() {
		return snapshot(true);
	}

	public synchronized Map<String, Object> snapshot(boolean includeParts) {
		long now = System.currentTimeMillis();
		long elapsedMs = prevSampleMs > 0 ? (now - prevSampleMs) : 0L;
		boolean advanceWindow = prevSampleMs <= 0 || elapsedMs >= RATE_WINDOW_MIN_MS;

		long totalRx = 0L;
		long totalTx = 0L;
		long intTotalRx = 0L;
		long intTotalTx = 0L;
		long extTotalRx = 0L;
		long extTotalTx = 0L;

		for (Map.Entry<String, String> entry : PART_LABELS.entrySet()) {
			PartCounters pc = parts.get(entry.getKey());
			if (pc == null) continue;
			long irx = pc.internalRxBytes.sum();
			long itx = pc.internalTxBytes.sum();
			long erx = pc.externalRxBytes.sum();
			long etx = pc.externalTxBytes.sum();
			intTotalRx += irx;
			intTotalTx += itx;
			extTotalRx += erx;
			extTotalTx += etx;
			totalRx += irx + erx;
			totalTx += itx + etx;
		}
		long totalAll = totalRx + totalTx;

		if (advanceWindow) {
			if (prevSampleMs > 0 && elapsedMs > 0) {
				cachedTotalRxRate = Math.max(0L, Math.round(((totalRx - prevTotalRx) * 1000.0) / elapsedMs));
				cachedTotalTxRate = Math.max(0L, Math.round(((totalTx - prevTotalTx) * 1000.0) / elapsedMs));
			}
			prevTotalRx = totalRx;
			prevTotalTx = totalTx;
			prevSampleMs = now;
		}
		long rxRate = cachedTotalRxRate;
		long txRate = cachedTotalTxRate;
		int extMqttPeers = countExternalMqttPeers();

		List<Map<String, Object>> partRows = includeParts ? new ArrayList<>() : null;
		if (includeParts) {
			for (Map.Entry<String, String> entry : PART_LABELS.entrySet()) {
				String id = entry.getKey();
				PartCounters pc = parts.get(id);
				long irx = pc != null ? pc.internalRxBytes.sum() : 0L;
			long itx = pc != null ? pc.internalTxBytes.sum() : 0L;
			long erx = pc != null ? pc.externalRxBytes.sum() : 0L;
			long etx = pc != null ? pc.externalTxBytes.sum() : 0L;
			long ireq = pc != null ? pc.internalRequests.sum() : 0L;
			long ereq = pc != null ? pc.externalRequests.sum() : 0L;

			long rx = irx + erx;
			long tx = itx + etx;
			long tot = rx + tx;
			long intBytes = irx + itx;
			long extBytes = erx + etx;
			long reqs = ireq + ereq;

			String svcGroup = serviceGroupForPart(id);
			boolean svcDeactivated = !svcGroup.isEmpty() && deactivatedServices.contains(svcGroup);
			boolean svcActive = svcGroup.isEmpty()
					|| (!svcDeactivated && (
							(SERVICE_AAU.equals(svcGroup) && (aauLocalActive || remoteAauMode))
							|| (SERVICE_API_BRIDGE.equals(svcGroup) && apiBridgeActive)
							|| (SERVICE_STREAMER.equals(svcGroup) && streamerActive)
							|| (SERVICE_AI.equals(svcGroup) && aiActive)
							|| tot > 0
					));
			boolean isInternalOnly = isInternalOnlyPart(id);
			boolean isExternalOnly = isExternalOnlyPart(id);
			boolean hasInt = !isExternalOnly && (intBytes > 0 || ireq > 0);
			boolean hasExt = !isInternalOnly && (extBytes > 0 || ereq > 0);
			String scope;
			String scopeLabel;
			if (svcDeactivated) {
				scope = "deactivated";
				scopeLabel = isInternalOnly ? "Deactivated (Internal)" : (isExternalOnly ? "Deactivated (External)" : "Deactivated");
			} else if (PART_MQTT_EXTERNAL.equals(id)) {
				if (hasExt) {
					scope = "external";
					scopeLabel = extMqttPeers > 0 ? ("External Only (" + extMqttPeers + " node" + (extMqttPeers == 1 ? "" : "s") + ")") : "External Only";
				} else if (extMqttPeers > 0) {
					scope = "external";
					scopeLabel = "External Nodes (" + extMqttPeers + " active)";
				} else {
					scope = "idle";
					scopeLabel = "Idle (External Only)";
				}
			} else if (isInternalOnly) {
				scope = hasInt ? "internal" : "idle";
				scopeLabel = hasInt ? "Internal (Docker)" : "Idle (Internal Only)";
			} else if (isExternalOnly) {
				if (PART_AAU_EXTERNAL.equals(id) && !remoteAauMode) {
					scope = "deactivated";
					scopeLabel = "Inactive (Internal AAU)";
				} else {
					scope = hasExt ? "external" : "idle";
					scopeLabel = hasExt ? "External" : "Idle (External Only)";
				}
			} else if (hasInt && hasExt) {
				scope = "mixed";
				scopeLabel = "Internal + External";
			} else if (hasInt) {
				scope = "internal";
				scopeLabel = "Internal (Docker)";
			} else if (hasExt) {
				scope = "external";
				scopeLabel = "External";
			} else {
				scope = "idle";
				scopeLabel = "Idle";
			}

			RatePoint rp = ratePoints.computeIfAbsent(id, k -> {
				RatePoint init = new RatePoint();
				init.rxBytes = rx;
				init.txBytes = tx;
				init.timestampMs = now;
				return init;
			});
			long partElapsed = rp.timestampMs > 0 && now > rp.timestampMs ? (now - rp.timestampMs) : 0L;
			if (advanceWindow && partElapsed >= RATE_WINDOW_MIN_MS) {
				rp.rxRateBps = Math.max(0L, Math.round(((rx - rp.rxBytes) * 1000.0) / partElapsed));
				rp.txRateBps = Math.max(0L, Math.round(((tx - rp.txBytes) * 1000.0) / partElapsed));
				rp.rxBytes = rx;
				rp.txBytes = tx;
				rp.timestampMs = now;
			}
			long pRxRate = rp.rxRateBps;
			long pTxRate = rp.txRateBps;

			double share = totalAll > 0 ? Math.round((tot * 1000.0) / totalAll) / 10.0 : 0.0;
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("id", id);
			row.put("label", entry.getValue());
			row.put("serviceGroup", svcGroup);
			row.put("serviceActive", svcActive);
			row.put("deactivated", svcDeactivated);
			row.put("internalOnly", isInternalOnly);
			row.put("externalOnly", isExternalOnly);
			row.put("rxRateBps", pRxRate);
			row.put("txRateBps", pTxRate);
			row.put("scope", scope);
			row.put("scopeLabel", scopeLabel);
			row.put("internalRxBytes", irx);
			row.put("internalTxBytes", itx);
			row.put("internalBytes", intBytes);
			row.put("externalRxBytes", erx);
			row.put("externalTxBytes", etx);
			row.put("externalBytes", extBytes);
			row.put("rxBytes", rx);
			row.put("txBytes", tx);
			row.put("totalBytes", tot);
				row.put("sharePercent", share);
				row.put("requests", reqs);
				partRows.add(row);
			}
			partRows.sort(Comparator.comparingLong((Map<String, Object> m) -> ((Number) m.get("totalBytes")).longValue()).reversed());
		}

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("totalRxBytes", totalRx);
		out.put("totalTxBytes", totalTx);
		out.put("totalBytes", totalAll);
		out.put("rxRateBps", rxRate);
		out.put("txRateBps", txRate);
		out.put("internalRxBytes", intTotalRx);
		out.put("internalTxBytes", intTotalTx);
		out.put("internalBytes", intTotalRx + intTotalTx);
		out.put("externalRxBytes", extTotalRx);
		out.put("externalTxBytes", extTotalTx);
		out.put("externalBytes", extTotalRx + extTotalTx);
		out.put("externalMqttPeers", extMqttPeers);
		out.put("remoteAauMode", remoteAauMode);
		out.put("deactivatedServices", Map.of(
				SERVICE_AAU, deactivatedServices.contains(SERVICE_AAU),
				SERVICE_API_BRIDGE, deactivatedServices.contains(SERVICE_API_BRIDGE),
				SERVICE_STREAMER, deactivatedServices.contains(SERVICE_STREAMER),
				SERVICE_AI, deactivatedServices.contains(SERVICE_AI)
		));
		out.put("sparkOnly", true);
		if (partRows != null) {
			out.put("parts", partRows);
		}
		return out;
	}

	private static int countExternalMqttPeers() {
		int count = 0;
		count += scanProcNetTcpForExternalPeers(Path.of("/proc/net/tcp"), false);
		count += scanProcNetTcpForExternalPeers(Path.of("/proc/net/tcp6"), true);
		return count;
	}

	private static int scanProcNetTcpForExternalPeers(Path procPath, boolean ipv6) {
		if (!Files.isReadable(procPath)) {
			return 0;
		}
		int count = 0;
		try {
			List<String> lines = Files.readAllLines(procPath);
			for (int i = 1; i < lines.size(); i++) {
				String[] cols = lines.get(i).trim().split("\\s+");
				if (cols.length < 4 || !"01".equals(cols[3])) continue;
				int sepLocal = cols[1].indexOf(':');
				int sepRem = cols[2].indexOf(':');
				if (sepLocal < 0 || sepRem < 0) continue;
				int localPort = Integer.parseInt(cols[1].substring(sepLocal + 1), 16);
				if (localPort != 8883 && localPort != 1883) continue;
				String remHexIp = cols[2].substring(0, sepRem);
				String remIp = decodeProcHexIp(remHexIp, ipv6);
				if (!remIp.isEmpty() && !"0.0.0.0".equals(remIp) && !"::".equals(remIp) && !isInternalHost(remIp)) {
					count++;
				}
			}
		} catch (Exception ignored) {
		}
		return count;
	}

	private static String decodeProcHexIp(String hex, boolean ipv6) {
		if (!ipv6 && hex.length() == 8) {
			long v = Long.parseLong(hex, 16);
			return ((v & 0xFF)) + "." + ((v >> 8) & 0xFF) + "." + ((v >> 16) & 0xFF) + "." + ((v >> 24) & 0xFF);
		}
		if (ipv6 && hex.length() == 32) {
			if ("00000000000000000000000000000001".equals(hex)) return "::1";
			if ("00000000000000000000000000000000".equals(hex)) return "::";
			if (hex.startsWith("0000000000000000FFFF0000") || hex.startsWith("0000000000000000ffff0000")) {
				long v = Long.parseLong(hex.substring(24), 16);
				return ((v & 0xFF)) + "." + ((v >> 8) & 0xFF) + "." + ((v >> 16) & 0xFF) + "." + ((v >> 24) & 0xFF);
			}
			return hex;
		}
		return "";
	}
}
