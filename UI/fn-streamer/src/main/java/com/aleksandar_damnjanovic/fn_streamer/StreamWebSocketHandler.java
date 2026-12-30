package com.aleksandar_damnjanovic.fn_streamer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class StreamWebSocketHandler extends AbstractWebSocketHandler {

	private static final Logger log = LoggerFactory.getLogger(StreamWebSocketHandler.class);
	private final StreamerStateService state;

	public StreamWebSocketHandler(StreamerStateService state) {
		this.state = state;
	}

	@Override
	public void afterConnectionEstablished(WebSocketSession session) throws Exception {
		session.setBinaryMessageSizeLimit(StreamWebSocketConfig.MAX_BINARY_MESSAGE_BYTES);
		session.setTextMessageSizeLimit(StreamWebSocketConfig.MAX_TEXT_MESSAGE_BYTES);
		URI uri = session.getUri();
		if (uri == null) {
			session.close(CloseStatus.BAD_DATA);
			return;
		}
		String path = uri.getPath();
		Map<String, String> query = parseQuery(uri.getRawQuery());
		String user = query.getOrDefault("user", "");
		String pass = query.getOrDefault("pass", "");

		if (path.startsWith("/ws/ingest/")) {
			String[] tv = splitTopicVar(path.substring("/ws/ingest/".length()));
			if (tv == null || !state.authenticateStreamNode(tv[0], user, pass)) {
				log.warn("Rejecting WS ingest {}: invalid stream node credentials (user={})", path, user);
				session.close(CloseStatus.POLICY_VIOLATION.withReason("Invalid stream node credentials"));
				return;
			}
			if (!state.isChannelOpen(tv[0], tv[1])) {
				log.warn("Rejecting WS ingest {}/{}: stream channel is closed", tv[0], tv[1]);
				session.close(new CloseStatus(1013, "Stream channel is closed"));
				return;
			}
			StreamerStateService.ChannelState cs = state.getChannel(tv[0], tv[1]);
			boolean wantsViewerEvents = "1".equals(query.get("viewerEvents")) || "true".equalsIgnoreCase(query.get("viewerEvents"));
			session.getAttributes().put("role", "ingest");
			session.getAttributes().put("topic", tv[0]);
			session.getAttributes().put("varName", tv[1]);
			if (wantsViewerEvents) {
				session.getAttributes().put(StreamerStateService.ATTR_VIEWER_EVENTS, Boolean.TRUE);
			}
			cs.ingestSessions.add(session);
			if (wantsViewerEvents) {
				state.sendViewerStateToSession(cs, session);
			}
			log.info("WS ingest connected: {}/{} (session={}, viewerEvents={})", tv[0], tv[1], session.getId(), wantsViewerEvents);
		} else if (path.startsWith("/ws/feed/")) {
			String[] tv = splitTopicVar(path.substring("/ws/feed/".length()));
			if (tv == null || !state.authenticateDelegate(tv[0], tv[1], user, pass)) {
				log.warn("Rejecting WS feed {}: unauthorized delegate (user={})", path, user);
				session.close(CloseStatus.POLICY_VIOLATION.withReason("Unauthorized delegate"));
				return;
			}
			StreamerStateService.ChannelState cs = state.getChannel(tv[0], tv[1]);
			if (cs == null || !cs.open) {
				log.warn("Rejecting WS feed {}/{}: stream channel is closed", tv[0], tv[1]);
				session.close(new CloseStatus(1013, "Stream channel is closed"));
				return;
			}
			long minIntervalMs = 0L;
			String rawMaxFps = query.get("maxFps");
			if (rawMaxFps != null && !rawMaxFps.isBlank()) {
				try {
					double fps = Double.parseDouble(rawMaxFps.trim());
					if (fps > 0 && fps <= 60) {
						minIntervalMs = Math.max(16L, Math.round(1000.0 / fps));
					}
				} catch (NumberFormatException ignored) {
				}
			}
			if (minIntervalMs > 0L) {
				session.getAttributes().put(StreamerStateService.ATTR_MIN_INTERVAL_MS, minIntervalMs);
				session.getAttributes().put(StreamerStateService.ATTR_LAST_SENT_AT_MS, new java.util.concurrent.atomic.AtomicLong(0L));
			}
			boolean wasEmpty = cs.feedSessions.isEmpty();
			cs.feedSessions.add(session);
			session.getAttributes().put("role", "feed");
			session.getAttributes().put("topic", tv[0]);
			session.getAttributes().put("varName", tv[1]);
			if (wasEmpty) {
				state.notifyIngestViewerState(cs);
			}
			log.info("WS feed connected: {}/{} (session={}, maxFps={})", tv[0], tv[1], session.getId(), rawMaxFps == null ? "full" : rawMaxFps);
		} else {
			log.warn("Rejecting WS unknown path {}", path);
			session.close(CloseStatus.BAD_DATA);
		}
	}

	@Override
	protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
		if (!"ingest".equals(session.getAttributes().get("role"))) {
			return;
		}
		String topic = (String) session.getAttributes().get("topic");
		String varName = (String) session.getAttributes().get("varName");
		byte[] bytes = new byte[message.getPayloadLength()];
		message.getPayload().get(bytes);
		state.broadcastBinary(topic, varName, bytes);
	}

	@Override
	protected void handleTextMessage(WebSocketSession session, TextMessage message) {
		if (!"ingest".equals(session.getAttributes().get("role"))) {
			return;
		}
		String topic = (String) session.getAttributes().get("topic");
		String varName = (String) session.getAttributes().get("varName");
		state.broadcastText(topic, varName, message.getPayload());
	}

	@Override
	public void handleTransportError(WebSocketSession session, Throwable exception) {
		Object role = session.getAttributes().get("role");
		Object topic = session.getAttributes().get("topic");
		Object varName = session.getAttributes().get("varName");
		log.warn("WS transport error ({} {}/{} session={}): {}", role, topic, varName, session.getId(), exception.toString());
	}

	@Override
	public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
		String role = (String) session.getAttributes().get("role");
		String topic = (String) session.getAttributes().get("topic");
		String varName = (String) session.getAttributes().get("varName");
		if (topic != null && varName != null) {
			log.info("WS {} closed ({}/{} session={}): code={} reason={}",
					role, topic, varName, session.getId(), status.getCode(), status.getReason());
			StreamerStateService.ChannelState cs = state.getChannel(topic, varName);
			if (cs != null) {
				cs.ingestSessions.remove(session);
				boolean removedFeed = cs.feedSessions.remove(session);
				if (removedFeed && cs.feedSessions.isEmpty()) {
					state.notifyIngestViewerState(cs);
				}
			}
		}
	}

	private String[] splitTopicVar(String rest) {
		int slash = rest.indexOf('/');
		if (slash <= 0 || slash >= rest.length() - 1) {
			return null;
		}
		return new String[]{rest.substring(0, slash), rest.substring(slash + 1)};
	}

	private Map<String, String> parseQuery(String raw) {
		Map<String, String> map = new LinkedHashMap<>();
		if (raw == null || raw.isBlank()) return map;
		for (String pair : raw.split("&")) {
			int eq = pair.indexOf('=');
			if (eq > 0) {
				String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
				String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
				map.put(k, v);
			}
		}
		return map;
	}
}
