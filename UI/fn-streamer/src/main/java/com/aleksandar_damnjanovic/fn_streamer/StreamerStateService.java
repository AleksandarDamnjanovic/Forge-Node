package com.aleksandar_damnjanovic.fn_streamer;

import org.springframework.stereotype.Service;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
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

@Service
public class StreamerStateService {

	public static final class ControlSpec {
		public String varName;
		public String mode; // once | continuous
		public String extension;
	}

	public static final class StreamNodeConfig {
		public int index;
		public String name;
		public String topic;
		public String user;
		public String password;
		public List<ControlSpec> controls = new ArrayList<>();
	}

	public static final class DelegateAuthConfig {
		public int index;
		public String username;
		public String password;
		public Set<String> allowedRefs = new LinkedHashSet<>();
	}

	public static final class ChannelState {
		public final String key;
		public volatile boolean open = false;
		public volatile String mode = "once";
		public volatile String extension = ".bin";
		public volatile byte[] lastPayload = new byte[0];
		public volatile long updatedAt = 0L;
		public final CopyOnWriteArrayList<WebSocketSession> ingestSessions = new CopyOnWriteArrayList<>();
		public final CopyOnWriteArrayList<WebSocketSession> feedSessions = new CopyOnWriteArrayList<>();

		public ChannelState(String key) {
			this.key = key;
		}
	}

	private volatile String caCrt = "";
	private volatile String brokerCrt = "";
	private final Map<String, StreamNodeConfig> streamNodesByTopic = new ConcurrentHashMap<>();
	private final Map<String, DelegateAuthConfig> delegatesByUsername = new ConcurrentHashMap<>();
	private final Map<String, ChannelState> channels = new ConcurrentHashMap<>();

	public void saveCerts(String ca, String broker) {
		this.caCrt = ca == null ? "" : ca;
		this.brokerCrt = broker == null ? "" : broker;
		try {
			String confDirEnv = System.getenv("STREAMER_CONF_DIR");
			Path dir = Paths.get((confDirEnv != null && !confDirEnv.isBlank()) ? confDirEnv.trim() : "conf");
			Files.createDirectories(dir);
			if (!this.caCrt.isEmpty()) {
				Files.writeString(dir.resolve("ca.crt"), this.caCrt, StandardCharsets.UTF_8);
			}
			if (!this.brokerCrt.isEmpty()) {
				Files.writeString(dir.resolve("broker.crt"), this.brokerCrt, StandardCharsets.UTF_8);
			}
		} catch (Exception ignored) {
		}
	}

	public boolean hasCerts() {
		return !caCrt.isEmpty() && !brokerCrt.isEmpty();
	}

	public void attach(List<StreamNodeConfig> nodes, List<DelegateAuthConfig> delegates) {
		Set<String> nextTopics = new LinkedHashSet<>();
		streamNodesByTopic.clear();
		if (nodes != null) {
			for (StreamNodeConfig n : nodes) {
				if (n != null && n.topic != null && !n.topic.isBlank()) {
					String topic = n.topic.trim();
					nextTopics.add(topic);
					streamNodesByTopic.put(topic, n);
					for (ControlSpec c : n.controls) {
						String key = channelKey(topic, c.varName);
						ChannelState cs = channels.computeIfAbsent(key, ChannelState::new);
						cs.mode = normalizeMode(c.mode);
						cs.extension = c.extension == null ? ".bin" : c.extension;
					}
				}
			}
		}
		for (Map.Entry<String, ChannelState> entry : channels.entrySet()) {
			String key = entry.getKey();
			int slash = key.indexOf('/');
			String topic = slash >= 0 ? key.substring(0, slash) : key;
			if (!nextTopics.contains(topic)) {
				ChannelState cs = entry.getValue();
				cs.open = false;
				closeAllSessions(cs.ingestSessions);
				closeAllSessions(cs.feedSessions);
			}
		}
		delegatesByUsername.clear();
		if (delegates != null) {
			for (DelegateAuthConfig d : delegates) {
				if (d != null && d.username != null && !d.username.isBlank()) {
					delegatesByUsername.put(d.username.trim(), d);
				}
			}
		}
	}

	public StreamNodeConfig getStreamNode(String topic) {
		return topic == null ? null : streamNodesByTopic.get(topic.trim());
	}

	public boolean authenticateStreamNode(String topic, String user, String pass) {
		StreamNodeConfig cfg = getStreamNode(topic);
		if (cfg == null || cfg.user == null || cfg.user.isEmpty() || cfg.password == null || cfg.password.isEmpty()) {
			return false;
		}
		return cfg.user.equals(user) && verifySecret(pass, cfg.password);
	}

	public boolean authenticateDelegate(String topic, String varName, String username, String pass) {
		if (username == null || pass == null) {
			return false;
		}
		DelegateAuthConfig d = delegatesByUsername.get(username.trim());
		if (d == null || !verifySecret(pass, d.password)) {
			return false;
		}
		StreamNodeConfig cfg = getStreamNode(topic);
		if (cfg == null) {
			return false;
		}
		String cleanVar = cleanVarName(varName);
		String expectedRef = "$" + cfg.index + "$" + cleanVar;
		return d.allowedRefs.contains(expectedRef);
	}

	public ChannelState openChannel(String topic, String varName, String mode, String extension) {
		String key = channelKey(topic, varName);
		ChannelState cs = channels.computeIfAbsent(key, ChannelState::new);
		if (mode != null && !mode.isBlank()) {
			cs.mode = normalizeMode(mode);
		}
		if (extension != null && !extension.isBlank()) {
			cs.extension = extension.trim();
		}
		cs.open = true;
		return cs;
	}

	public ChannelState closeChannel(String topic, String varName) {
		String key = channelKey(topic, varName);
		ChannelState cs = channels.computeIfAbsent(key, ChannelState::new);
		cs.open = false;
		closeAllSessions(cs.ingestSessions);
		closeAllSessions(cs.feedSessions);
		return cs;
	}

	public ChannelState getChannel(String topic, String varName) {
		return channels.get(channelKey(topic, varName));
	}

	public boolean isChannelOpen(String topic, String varName) {
		ChannelState cs = getChannel(topic, varName);
		return cs != null && cs.open;
	}

	public List<Map<String, Object>> getChannelsForTopic(String topic) {
		String cleanTopic = topic == null ? "" : topic.trim();
		Map<String, Map<String, Object>> byVar = new LinkedHashMap<>();

		StreamNodeConfig cfg = getStreamNode(cleanTopic);
		if (cfg != null && cfg.controls != null) {
			for (ControlSpec spec : cfg.controls) {
				String cleanVar = cleanVarName(spec.varName);
				if (cleanVar.isEmpty()) continue;
				ChannelState cs = getChannel(cleanTopic, cleanVar);
				if (cs != null) {
					byVar.put(cleanVar, toChannelSnapshot(cleanVar, cs));
				} else {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("varName", cleanVar);
					m.put("open", false);
					m.put("mode", normalizeMode(spec.mode));
					m.put("extension", spec.extension == null || spec.extension.isBlank() ? ".bin" : spec.extension.trim());
					m.put("hasPayload", false);
					m.put("updatedAt", 0L);
					byVar.put(cleanVar, m);
				}
			}
		}

		String prefix = cleanTopic + "/";
		for (Map.Entry<String, ChannelState> entry : channels.entrySet()) {
			if (entry.getKey().startsWith(prefix)) {
				String varName = entry.getKey().substring(prefix.length());
				byVar.putIfAbsent(varName, toChannelSnapshot(varName, entry.getValue()));
			}
		}
		return new ArrayList<>(byVar.values());
	}

	public Map<String, Object> getChannelSnapshot(String topic, String varName) {
		String cleanTopic = topic == null ? "" : topic.trim();
		String cleanVar = cleanVarName(varName);
		ChannelState cs = getChannel(cleanTopic, cleanVar);
		if (cs != null) {
			return toChannelSnapshot(cleanVar, cs);
		}
		StreamNodeConfig cfg = getStreamNode(cleanTopic);
		if (cfg != null && cfg.controls != null) {
			for (ControlSpec spec : cfg.controls) {
				if (cleanVar.equals(cleanVarName(spec.varName))) {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("varName", cleanVar);
					m.put("open", false);
					m.put("mode", normalizeMode(spec.mode));
					m.put("extension", spec.extension == null || spec.extension.isBlank() ? ".bin" : spec.extension.trim());
					m.put("hasPayload", false);
					m.put("updatedAt", 0L);
					return m;
				}
			}
		}
		return null;
	}

	private Map<String, Object> toChannelSnapshot(String varName, ChannelState cs) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("varName", varName);
		m.put("open", cs.open);
		m.put("mode", cs.mode);
		m.put("extension", cs.extension);
		m.put("hasPayload", cs.lastPayload.length > 0);
		m.put("updatedAt", cs.updatedAt);
		return m;
	}

	public void broadcastBinary(String topic, String varName, byte[] payload) {
		ChannelState cs = getChannel(topic, varName);
		if (cs == null || !cs.open) {
			return;
		}
		BinaryMessage msg = new BinaryMessage(payload);
		for (WebSocketSession s : cs.feedSessions) {
			if (s.isOpen()) {
				try {
					synchronized (s) {
						s.sendMessage(msg);
					}
				} catch (Exception ignored) {
				}
			}
		}
	}

	public void broadcastText(String topic, String varName, String text) {
		ChannelState cs = getChannel(topic, varName);
		if (cs == null || !cs.open) {
			return;
		}
		TextMessage msg = new TextMessage(text);
		for (WebSocketSession s : cs.feedSessions) {
			if (s.isOpen()) {
				try {
					synchronized (s) {
						s.sendMessage(msg);
					}
				} catch (Exception ignored) {
				}
			}
		}
	}

	public Map<String, Object> getStatusSnapshot() {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("hasCerts", hasCerts());
		out.put("attachedStreamCount", streamNodesByTopic.size());
		out.put("authorizedDelegateCount", delegatesByUsername.size());
		List<Map<String, Object>> chList = new ArrayList<>();
		for (ChannelState cs : channels.values()) {
			chList.add(Map.of(
					"key", cs.key,
					"open", cs.open,
					"mode", cs.mode,
					"extension", cs.extension,
					"hasPayload", cs.lastPayload.length > 0
			));
		}
		out.put("channels", chList);
		return out;
	}

	public String channelKey(String topic, String varName) {
		return (topic == null ? "" : topic.trim()) + "/" + cleanVarName(varName);
	}

	public String cleanVarName(String varName) {
		if (varName == null) return "";
		String v = varName.trim();
		return v.startsWith("$") ? v.substring(1) : v;
	}

	private String normalizeMode(String mode) {
		if (mode != null && mode.trim().toLowerCase(Locale.ROOT).startsWith("continu")) {
			return "continuous";
		}
		return "once";
	}

	private void closeAllSessions(CopyOnWriteArrayList<WebSocketSession> list) {
		for (WebSocketSession s : list) {
			try {
				synchronized (s) {
					if (s.isOpen()) {
						s.close(new CloseStatus(1000, "Stream channel closed"));
					}
				}
			} catch (Exception ignored) {
			}
		}
		list.clear();
	}

	private boolean verifySecret(String raw, String stored) {
		if (raw == null || stored == null) return false;
		String s = stored.trim();
		if (s.matches("(?i)^[0-9a-f]{64}$")) {
			String hashed = sha256Hex(raw);
			return MessageDigest.isEqual(
					hashed.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
					s.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
			);
		}
		return MessageDigest.isEqual(
				raw.getBytes(StandardCharsets.UTF_8),
				s.getBytes(StandardCharsets.UTF_8)
		);
	}

	private String sha256Hex(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
		} catch (Exception e) {
			return "";
		}
	}
}
