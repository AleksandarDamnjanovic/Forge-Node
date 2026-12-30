package com.aleksandar_damnjanovic.fn_streamer;

import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StreamWebSocketIntegrationTest {

	@LocalServerPort
	private int port;

	@Autowired
	private StreamerStateService state;

	@Autowired
	private ServletContext servletContext;

	@Test
	void continuousBinaryPayloadsOver8KbAreAcceptedAndBroadcast() throws Exception {
		String rawPass = "stream_secret_123";
		String passHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(rawPass.getBytes(StandardCharsets.UTF_8)));
		String delPass = "del_secret_123";
		String delHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(delPass.getBytes(StandardCharsets.UTF_8)));

		StreamerStateService.ControlSpec ctrl = new StreamerStateService.ControlSpec();
		ctrl.varName = "$sc";
		ctrl.mode = "continuous";
		ctrl.extension = ".jpg";

		StreamerStateService.StreamNodeConfig nodeCfg = new StreamerStateService.StreamNodeConfig();
		nodeCfg.index = 1;
		nodeCfg.name = "Cam";
		nodeCfg.topic = "2f";
		nodeCfg.user = "u";
		nodeCfg.password = passHash;
		nodeCfg.controls = List.of(ctrl);

		StreamerStateService.DelegateAuthConfig delCfg = new StreamerStateService.DelegateAuthConfig();
		delCfg.index = 10;
		delCfg.username = "del";
		delCfg.password = delHash;
		delCfg.allowedRefs = Set.of("$1$sc");

		Object scAttr = servletContext.getAttribute("jakarta.websocket.server.ServerContainer");
		assertTrue(scAttr instanceof ServerContainer, "Expected ServerContainer on Tomcat ServletContext");
		assertEquals(StreamWebSocketConfig.MAX_BINARY_MESSAGE_BYTES,
				((ServerContainer) scAttr).getDefaultMaxBinaryMessageBufferSize());

		state.attach(List.of(nodeCfg), List.of(delCfg));
		state.openChannel("2f", "sc", "continuous", ".jpg");

		StandardWebSocketClient client = new StandardWebSocketClient();
		BlockingQueue<byte[]> feedPayloads = new LinkedBlockingQueue<>();
		BlockingQueue<CloseStatus> ingestCloses = new LinkedBlockingQueue<>();
		BlockingQueue<CloseStatus> feedCloses = new LinkedBlockingQueue<>();
		BlockingQueue<String> transportErrors = new LinkedBlockingQueue<>();

		WebSocketSession feedSession = client.execute(
				new BinaryWebSocketHandler() {
					@Override
					public void afterConnectionEstablished(WebSocketSession session) {
						session.setBinaryMessageSizeLimit(16 * 1024 * 1024);
					}

					@Override
					protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
						byte[] bytes = new byte[message.getPayloadLength()];
						message.getPayload().get(bytes);
						feedPayloads.add(bytes);
					}

					@Override
					public void handleTransportError(WebSocketSession session, Throwable exception) {
						transportErrors.add("feed:" + exception.getMessage());
					}

					@Override
					public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
						feedCloses.add(status);
					}
				},
				"ws://127.0.0.1:" + port + "/ws/feed/2f/sc?user=del&pass=" + delPass
		).get(5, TimeUnit.SECONDS);

		WebSocketSession ingestSession = client.execute(
				new BinaryWebSocketHandler() {
					@Override
					public void handleTransportError(WebSocketSession session, Throwable exception) {
						transportErrors.add("ingest:" + exception.getMessage());
					}

					@Override
					public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
						ingestCloses.add(status);
					}
				},
				"ws://127.0.0.1:" + port + "/ws/ingest/2f/sc?user=u&pass=" + rawPass
		).get(5, TimeUnit.SECONDS);

		byte[] largePayload = new byte[2_000_000];
		for (int i = 0; i < largePayload.length; i++) {
			largePayload[i] = (byte) (i & 0xFF);
		}
		ingestSession.sendMessage(new BinaryMessage(largePayload));

		byte[] received = feedPayloads.poll(5, TimeUnit.SECONDS);
		assertNotNull(received, "Expected 2 MB payload to reach feed session; ingestCloses=" + ingestCloses + ", feedCloses=" + feedCloses + ", errors=" + transportErrors);
		assertEquals(largePayload.length, received.length);
		assertTrue(ingestSession.isOpen(), "Ingest session should stay open after 2 MB message; closes=" + ingestCloses);

		ingestSession.close();
		feedSession.close();
	}

	@Test
	void viewerStateNotificationsAndImageMaxFpsThrottlingWork() throws Exception {
		String rawPass = "stream_secret_456";
		String passHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(rawPass.getBytes(StandardCharsets.UTF_8)));
		String delPass = "del_secret_456";
		String delHash = HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(delPass.getBytes(StandardCharsets.UTF_8)));

		StreamerStateService.ControlSpec ctrl = new StreamerStateService.ControlSpec();
		ctrl.varName = "$imgFeed";
		ctrl.mode = "continuous";
		ctrl.extension = ".jpg";

		StreamerStateService.StreamNodeConfig nodeCfg = new StreamerStateService.StreamNodeConfig();
		nodeCfg.index = 2;
		nodeCfg.name = "Cam2";
		nodeCfg.topic = "3f";
		nodeCfg.user = "u2";
		nodeCfg.password = passHash;
		nodeCfg.controls = List.of(ctrl);

		StreamerStateService.DelegateAuthConfig delCfg = new StreamerStateService.DelegateAuthConfig();
		delCfg.index = 11;
		delCfg.username = "del2";
		delCfg.password = delHash;
		delCfg.allowedRefs = Set.of("$2$imgFeed");

		state.attach(List.of(nodeCfg), List.of(delCfg));
		state.openChannel("3f", "imgFeed", "continuous", ".jpg");

		StandardWebSocketClient client = new StandardWebSocketClient();
		BlockingQueue<String> ingestTexts = new LinkedBlockingQueue<>();
		BlockingQueue<byte[]> feedPayloads = new LinkedBlockingQueue<>();

		WebSocketSession ingestSession = client.execute(
				new AbstractWebSocketHandler() {
					@Override
					protected void handleTextMessage(WebSocketSession session, TextMessage message) {
						ingestTexts.add(message.getPayload());
					}
				},
				"ws://127.0.0.1:" + port + "/ws/ingest/3f/imgFeed?user=u2&pass=" + rawPass + "&viewerEvents=1"
		).get(5, TimeUnit.SECONDS);

		String initialViewerMsg = ingestTexts.poll(5, TimeUnit.SECONDS);
		assertNotNull(initialViewerMsg);
		assertTrue(initialViewerMsg.contains("\"active\":false"));

		WebSocketSession throttledFeed = client.execute(
				new BinaryWebSocketHandler() {
					@Override
					protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
						byte[] bytes = new byte[message.getPayloadLength()];
						message.getPayload().get(bytes);
						feedPayloads.add(bytes);
					}
				},
				"ws://127.0.0.1:" + port + "/ws/feed/3f/imgFeed?user=del2&pass=" + delPass + "&maxFps=2"
		).get(5, TimeUnit.SECONDS);

		String activeViewerMsg = ingestTexts.poll(5, TimeUnit.SECONDS);
		assertNotNull(activeViewerMsg);
		assertTrue(activeViewerMsg.contains("\"active\":true"));

		// Burst 5 frames rapidly; maxFps=2 (500ms interval) should let only 1 frame through immediately
		for (int i = 0; i < 5; i++) {
			ingestSession.sendMessage(new BinaryMessage(new byte[]{(byte) i, 1, 2, 3}));
		}
		assertNotNull(feedPayloads.poll(5, TimeUnit.SECONDS));
		Thread.sleep(150);
		assertEquals(0, feedPayloads.size(), "Rapid excess frames should be throttled when maxFps=2");

		throttledFeed.close();
		String idleViewerMsg = ingestTexts.poll(5, TimeUnit.SECONDS);
		assertNotNull(idleViewerMsg);
		assertTrue(idleViewerMsg.contains("\"active\":false"));
		ingestSession.close();
	}
}
