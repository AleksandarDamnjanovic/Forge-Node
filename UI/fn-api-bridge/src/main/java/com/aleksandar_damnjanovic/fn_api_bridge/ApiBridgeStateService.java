package com.aleksandar_damnjanovic.fn_api_bridge;

import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import java.io.ByteArrayInputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@Service
public class ApiBridgeStateService {

	public interface MqttTransportClient {
		void publish(String topic, String payload) throws Exception;
		boolean isConnected();
		void close();
	}

	public interface MqttTransportFactory {
		MqttTransportClient connect(
				String brokerHost,
				int brokerPort,
				String topic,
				String username,
				String password,
				SSLSocketFactory sslSocketFactory,
				Consumer<String> onIncomingMessage
		) throws Exception;
	}

	public static final class UnauthorizedNodeException extends RuntimeException {
		public UnauthorizedNodeException(String message) {
			super(message);
		}
	}

	public static final class BridgeNotConfiguredException extends RuntimeException {
		public BridgeNotConfiguredException(String message) {
			super(message);
		}
	}

	public static final class NodeSession {
		public final String key;
		public final String topic;
		public final String username;
		private volatile String password;
		public volatile long lastActiveAt;
		public final MqttTransportClient client;
		public final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
		public final ConcurrentLinkedDeque<String> pendingInstructions = new ConcurrentLinkedDeque<>();

		public NodeSession(String key, String topic, String username, String password, MqttTransportClient client) {
			this.key = key;
			this.topic = topic;
			this.username = username;
			this.password = password;
			this.client = client;
			this.lastActiveAt = System.currentTimeMillis();
		}

		public boolean matchesPassword(String candidate) {
			if (candidate == null || password == null) return false;
			return MessageDigest.isEqual(
					password.getBytes(StandardCharsets.UTF_8),
					candidate.getBytes(StandardCharsets.UTF_8)
			);
		}
	}

	private static final int MAX_PENDING_QUEUE = 200;

	private final Path confDir;
	private final long idleTtlMillis;
	private final ConcurrentHashMap<String, NodeSession> sessions = new ConcurrentHashMap<>();
	private final ScheduledExecutorService reaper = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "fn-api-bridge-reaper");
		t.setDaemon(true);
		return t;
	});

	private volatile String caCrt = "";
	private volatile String brokerCrt = "";
	private volatile String brokerHost = "";
	private volatile int brokerPort = 8883;
	private volatile MqttTransportFactory mqttTransportFactory;

	public ApiBridgeStateService(
			@Value("${bridge.conf.dir:conf}") String confDirRaw,
			@Value("${bridge.mqtt.host:}") String envHost,
			@Value("${bridge.mqtt.port:8883}") int envPort,
			@Value("${bridge.session.idle-ttl-seconds:300}") long idleTtlSeconds
	) {
		this.confDir = Paths.get(confDirRaw == null || confDirRaw.isBlank() ? "conf" : confDirRaw.trim());
		this.brokerHost = envHost == null ? "" : envHost.trim();
		this.brokerPort = envPort > 0 && envPort <= 65535 ? envPort : 8883;
		this.idleTtlMillis = Math.max(30L, idleTtlSeconds) * 1000L;
		this.mqttTransportFactory = new PahoMqttTransportFactory();
		loadPersistedConfig();
		reaper.scheduleAtFixedRate(this::cleanupIdleSessions, 60, 60, TimeUnit.SECONDS);
	}

	public void setMqttTransportFactory(MqttTransportFactory factory) {
		this.mqttTransportFactory = factory != null ? factory : new PahoMqttTransportFactory();
	}

	@PreDestroy
	public void shutdown() {
		reaper.shutdownNow();
		closeAllSessions();
	}

	public synchronized void saveCerts(String ca, String broker) {
		this.caCrt = ca == null ? "" : ca;
		this.brokerCrt = broker == null ? "" : broker;
		try {
			Files.createDirectories(confDir);
			if (!this.caCrt.isEmpty()) {
				Files.writeString(confDir.resolve("ca.crt"), this.caCrt, StandardCharsets.UTF_8);
			}
			if (!this.brokerCrt.isEmpty()) {
				Files.writeString(confDir.resolve("broker.crt"), this.brokerCrt, StandardCharsets.UTF_8);
			}
		} catch (Exception ignored) {
		}
	}

	public synchronized void setBrokerConfig(String host, int port, boolean resetExistingSessions) {
		String cleanHost = host == null ? "" : host.trim();
		int validPort = (port > 0 && port <= 65535) ? port : 8883;
		boolean changed = !cleanHost.equals(this.brokerHost) || validPort != this.brokerPort;
		this.brokerHost = cleanHost;
		this.brokerPort = validPort;
		try {
			Files.createDirectories(confDir);
			Files.writeString(
					confDir.resolve("broker.conf"),
					"host=" + this.brokerHost + "\nport=" + this.brokerPort + "\n",
					StandardCharsets.UTF_8
			);
		} catch (Exception ignored) {
		}
		if (resetExistingSessions || changed) {
			closeAllSessions();
		}
	}

	public synchronized void closeAllSessions() {
		for (NodeSession s : sessions.values()) {
			closeSessionResources(s);
		}
		sessions.clear();
	}

	public boolean hasCerts() {
		return !caCrt.isEmpty() || !brokerCrt.isEmpty();
	}

	public boolean hasBrokerConfig() {
		return brokerHost != null && !brokerHost.isBlank() && brokerPort > 0;
	}

	public Map<String, Object> getStatusSnapshot() {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("hasCerts", hasCerts());
		out.put("hasCaCert", !caCrt.isEmpty());
		out.put("hasBrokerCert", !brokerCrt.isEmpty());
		out.put("brokerConfigured", hasBrokerConfig());
		out.put("brokerHost", brokerHost);
		out.put("brokerPort", brokerPort);
		out.put("activeNodeSessions", sessions.size());
		List<Map<String, Object>> sessionList = new ArrayList<>();
		for (NodeSession s : sessions.values()) {
			sessionList.add(Map.of(
					"topic", s.topic,
					"username", s.username,
					"connected", s.client.isConnected(),
					"sseSubscribers", s.emitters.size(),
					"queuedInstructions", s.pendingInstructions.size()
			));
		}
		out.put("sessions", sessionList);
		return out;
	}

	public NodeSession authenticateAndGetSession(String topic, String username, String password) throws Exception {
		String cleanTopic = topic == null ? "" : topic.trim();
		String cleanUser = username == null ? "" : username.trim();
		if (cleanTopic.isEmpty() || cleanUser.isEmpty() || password == null || password.isEmpty()) {
			throw new UnauthorizedNodeException("Node topic, username, and password are required");
		}
		if (!hasBrokerConfig()) {
			throw new BridgeNotConfiguredException("MQTT broker host/port is not configured on fn-api-bridge");
		}

		String key = cleanTopic + "|" + cleanUser;
		NodeSession existing = sessions.get(key);
		if (existing != null && existing.client.isConnected() && existing.matchesPassword(password)) {
			existing.lastActiveAt = System.currentTimeMillis();
			return existing;
		}

		synchronized (this) {
			existing = sessions.get(key);
			if (existing != null && existing.client.isConnected() && existing.matchesPassword(password)) {
				existing.lastActiveAt = System.currentTimeMillis();
				return existing;
			}

			final NodeSession[] holder = new NodeSession[1];
			SSLSocketFactory sslFactory = buildMqttSslSocketFactory();
			MqttTransportClient client = mqttTransportFactory.connect(
					brokerHost,
					brokerPort,
					cleanTopic,
					cleanUser,
					password,
					sslFactory,
					rawMsg -> {
						if (holder[0] != null) {
							handleIncomingMqttMessage(holder[0], rawMsg);
						}
					}
			);
			NodeSession created = new NodeSession(key, cleanTopic, cleanUser, password, client);
			holder[0] = created;

			if (existing != null) {
				closeSessionResources(existing);
			}
			sessions.put(key, created);
			return created;
		}
	}

	public void publishRaw(String topic, String username, String password, String payload) throws Exception {
		NodeSession session = authenticateAndGetSession(topic, username, password);
		session.lastActiveAt = System.currentTimeMillis();
		String cleanPayload = payload == null ? "" : payload.trim();
		if (!cleanPayload.isEmpty()) {
			session.client.publish(session.topic, cleanPayload);
		}
	}

	public List<String> drainInstructions(NodeSession session) {
		session.lastActiveAt = System.currentTimeMillis();
		List<String> out = new ArrayList<>();
		String next;
		while ((next = session.pendingInstructions.pollFirst()) != null) {
			out.add(next);
		}
		return out;
	}

	public SseEmitter registerSse(NodeSession session) {
		session.lastActiveAt = System.currentTimeMillis();
		SseEmitter emitter = new SseEmitter(0L);
		session.emitters.add(emitter);

		Runnable cleanup = () -> session.emitters.remove(emitter);
		emitter.onCompletion(cleanup);
		emitter.onTimeout(cleanup);
		emitter.onError(e -> cleanup.run());

		try {
			emitter.send(SseEmitter.event().name("ready").data("CONNECTED " + session.topic));
			for (String queued : drainInstructions(session)) {
				emitter.send(SseEmitter.event().name("instruction").data(queued));
			}
		} catch (Exception e) {
			session.emitters.remove(emitter);
		}
		return emitter;
	}

	void handleIncomingMqttMessage(NodeSession session, String rawMessage) {
		String filtered = filterOutEchoTokens(rawMessage);
		if (filtered.isEmpty()) {
			return;
		}
		session.lastActiveAt = System.currentTimeMillis();
		if (session.emitters.isEmpty()) {
			while (session.pendingInstructions.size() >= MAX_PENDING_QUEUE) {
				session.pendingInstructions.pollFirst();
			}
			session.pendingInstructions.offerLast(filtered);
			return;
		}

		List<SseEmitter> dead = new ArrayList<>();
		for (SseEmitter emitter : session.emitters) {
			try {
				emitter.send(SseEmitter.event().name("instruction").data(filtered));
			} catch (Exception e) {
				dead.add(emitter);
			}
		}
		if (!dead.isEmpty()) {
			session.emitters.removeAll(dead);
		}
		if (session.emitters.isEmpty()) {
			while (session.pendingInstructions.size() >= MAX_PENDING_QUEUE) {
				session.pendingInstructions.pollFirst();
			}
			session.pendingInstructions.offerLast(filtered);
		}
	}

	static String filterOutEchoTokens(String rawMessage) {
		if (rawMessage == null) return "";
		String trimmed = rawMessage.trim();
		if (trimmed.isEmpty()) return "";
		String[] tokens = trimmed.split("\\s+");
		StringBuilder out = new StringBuilder();
		for (String tok : tokens) {
			if (tok.isEmpty()) continue;
			if (tok.startsWith("Cr") || tok.startsWith("Ci")) {
				continue;
			}
			if (out.length() > 0) out.append(' ');
			out.append(tok);
		}
		return out.toString();
	}

	private void cleanupIdleSessions() {
		long cutoff = System.currentTimeMillis() - idleTtlMillis;
		for (Map.Entry<String, NodeSession> entry : sessions.entrySet()) {
			NodeSession s = entry.getValue();
			if (s.emitters.isEmpty() && s.lastActiveAt < cutoff) {
				if (sessions.remove(entry.getKey(), s)) {
					closeSessionResources(s);
				}
			}
		}
	}

	private void closeSessionResources(NodeSession s) {
		for (SseEmitter emitter : s.emitters) {
			try {
				emitter.complete();
			} catch (Exception ignored) {
			}
		}
		s.emitters.clear();
		try {
			s.client.close();
		} catch (Exception ignored) {
		}
	}

	private void loadPersistedConfig() {
		try {
			Path caPath = confDir.resolve("ca.crt");
			if (Files.isRegularFile(caPath)) {
				this.caCrt = Files.readString(caPath, StandardCharsets.UTF_8);
			}
			Path brokerCrtPath = confDir.resolve("broker.crt");
			if (Files.isRegularFile(brokerCrtPath)) {
				this.brokerCrt = Files.readString(brokerCrtPath, StandardCharsets.UTF_8);
			}
			Path brokerConf = confDir.resolve("broker.conf");
			if (Files.isRegularFile(brokerConf)) {
				for (String raw : Files.readAllLines(brokerConf, StandardCharsets.UTF_8)) {
					String line = raw.trim();
					if (line.startsWith("host=")) {
						String h = line.substring("host=".length()).trim();
						if (!h.isEmpty()) this.brokerHost = h;
					} else if (line.startsWith("port=")) {
						try {
							int p = Integer.parseInt(line.substring("port=".length()).trim());
							if (p > 0 && p <= 65535) this.brokerPort = p;
						} catch (NumberFormatException ignored) {
						}
					}
				}
			}
		} catch (Exception ignored) {
		}
	}

	private SSLSocketFactory buildMqttSslSocketFactory() throws Exception {
		String pem = !caCrt.isEmpty() ? caCrt : brokerCrt;
		if (pem.isEmpty()) {
			SSLContext sc = SSLContext.getInstance("TLS");
			TrustManager[] trustAll = new TrustManager[]{
					new X509ExtendedTrustManager() {
						public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
						public void checkClientTrusted(X509Certificate[] c, String a) {}
						public void checkServerTrusted(X509Certificate[] c, String a) {}
						public void checkClientTrusted(X509Certificate[] c, String a, Socket s) {}
						public void checkServerTrusted(X509Certificate[] c, String a, Socket s) {}
						public void checkClientTrusted(X509Certificate[] c, String a, javax.net.ssl.SSLEngine e) {}
						public void checkServerTrusted(X509Certificate[] c, String a, javax.net.ssl.SSLEngine e) {}
					}
			};
			sc.init(null, trustAll, new SecureRandom());
			return sc.getSocketFactory();
		}

		KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
		ks.load(null, null);
		CertificateFactory cf = CertificateFactory.getInstance("X.509");
		Collection<? extends Certificate> certs = cf.generateCertificates(
				new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8))
		);
		int idx = 0;
		for (Certificate cert : certs) {
			ks.setCertificateEntry("ca_" + (idx++), cert);
		}
		if (!brokerCrt.isEmpty() && !brokerCrt.equals(pem)) {
			Collection<? extends Certificate> bCerts = cf.generateCertificates(
					new ByteArrayInputStream(brokerCrt.getBytes(StandardCharsets.UTF_8))
			);
			for (Certificate cert : bCerts) {
				ks.setCertificateEntry("broker_" + (idx++), cert);
			}
		}
		TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
		tmf.init(ks);
		SSLContext sc = SSLContext.getInstance("TLS");
		sc.init(null, tmf.getTrustManagers(), new SecureRandom());
		return sc.getSocketFactory();
	}

	private static final class PahoMqttTransportFactory implements MqttTransportFactory {
		@Override
		public MqttTransportClient connect(
				String brokerHost,
				int brokerPort,
				String topic,
				String username,
				String password,
				SSLSocketFactory sslSocketFactory,
				Consumer<String> onIncomingMessage
		) throws Exception {
			String uri = "ssl://" + brokerHost + ":" + brokerPort;
			String clientId = "fn-bridge-" + topic + "-" + UUID.randomUUID().toString().substring(0, 8);
			MqttClient client = new MqttClient(uri, clientId, new MemoryPersistence());

			MqttConnectOptions opts = new MqttConnectOptions();
			opts.setUserName(username);
			opts.setPassword(password.toCharArray());
			opts.setCleanSession(true);
			opts.setAutomaticReconnect(true);
			opts.setConnectionTimeout(8);
			opts.setKeepAliveInterval(30);
			opts.setSocketFactory(sslSocketFactory);
			opts.setHttpsHostnameVerificationEnabled(false);

			client.setCallback(new MqttCallbackExtended() {
				@Override
				public void connectComplete(boolean reconnect, String serverURI) {
					try {
						client.subscribe(topic, 1);
					} catch (Exception ignored) {
					}
				}

				@Override
				public void connectionLost(Throwable cause) {
				}

				@Override
				public void messageArrived(String arrivedTopic, MqttMessage message) {
					if (message == null || message.getPayload() == null) return;
					String text = new String(message.getPayload(), StandardCharsets.UTF_8);
					onIncomingMessage.accept(text);
				}

				@Override
				public void deliveryComplete(IMqttDeliveryToken token) {
				}
			});

			try {
				client.connect(opts);
				client.subscribe(topic, 1);
			} catch (MqttException me) {
				try {
					client.close();
				} catch (Exception ignored) {
				}
				int rc = me.getReasonCode();
				if (rc == MqttException.REASON_CODE_FAILED_AUTHENTICATION
						|| rc == MqttException.REASON_CODE_NOT_AUTHORIZED) {
					throw new UnauthorizedNodeException("MQTT broker rejected node credentials");
				}
				throw me;
			}

			return new MqttTransportClient() {
				@Override
				public void publish(String targetTopic, String payload) throws Exception {
					MqttMessage msg = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
					msg.setQos(1);
					client.publish(targetTopic, msg);
				}

				@Override
				public boolean isConnected() {
					return client.isConnected();
				}

				@Override
				public void close() {
					try {
						if (client.isConnected()) {
							client.disconnectForcibly(500, 500);
						}
					} catch (Exception ignored) {
					}
					try {
						client.close();
					} catch (Exception ignored) {
					}
				}
			};
		}
	}
}
