package com.aleksandar_damnjanovic.fn_api_bridge;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "bridge.conf.dir=${java.io.tmpdir}/fn-api-bridge-test-conf-${random.uuid}")
@AutoConfigureMockMvc
class FnApiBridgeApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ApiBridgeStateService stateService;

	@Test
	void contextLoads() {
	}

	@Test
	void adminAuthBrokerConfigAndNodeSyncLifecycle() throws Exception {
		List<String> publishedMessages = new CopyOnWriteArrayList<>();
		AtomicReference<Consumer<String>> incomingHook = new AtomicReference<>();

		Path tmpDir = Files.createTempDirectory("fn-api-bridge-pem-test");
		Path p12 = tmpDir.resolve("ca.p12");
		Path pemFile = tmpDir.resolve("ca.crt");
		String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
		Process gp = new ProcessBuilder(
				keytool, "-genkeypair", "-alias", "ca",
				"-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
				"-dname", "CN=fn-mqtt-ca",
				"-storetype", "PKCS12", "-keystore", p12.toString(),
				"-storepass", "testpass", "-keypass", "testpass"
		).redirectErrorStream(true).start();
		assertEquals(0, gp.waitFor());
		Process ep = new ProcessBuilder(
				keytool, "-exportcert", "-rfc", "-alias", "ca",
				"-keystore", p12.toString(), "-storepass", "testpass",
				"-file", pemFile.toString()
		).redirectErrorStream(true).start();
		assertEquals(0, ep.waitFor());
		String validCaPem = Files.readString(pemFile, StandardCharsets.UTF_8);

		stateService.setMqttTransportFactory((host, port, topic, username, password, ssl, onMsg) -> {
			if (!"secret123".equals(password)) {
				throw new ApiBridgeStateService.UnauthorizedNodeException("Bad MQTT credentials");
			}
			incomingHook.set(onMsg);
			return new ApiBridgeStateService.MqttTransportClient() {
				@Override
				public void publish(String t, String payload) {
					publishedMessages.add(t + ":" + payload);
				}

				@Override
				public boolean isConnected() {
					return true;
				}

				@Override
				public void close() {
				}
			};
		});

		try {
			// Admin auth check
			mockMvc.perform(get("/api/admin/status"))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(post("/api/admin/connect")
							.header("X-Bridge-User", "bridge_admin")
							.header("X-Bridge-Pass", "bridge_pass"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.status").value("connected"));

			mockMvc.perform(post("/api/admin/broker")
							.header("X-Bridge-User", "bridge_admin")
							.header("X-Bridge-Pass", "bridge_pass")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"host\":\"192.168.0.35\",\"port\":8883}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.brokerConfigured").value(true))
					.andExpect(jsonPath("$.brokerHost").value("192.168.0.35"))
					.andExpect(jsonPath("$.brokerPort").value(8883));

			// Must refuse MQTT delegation before Forge Node pushes ca.crt/broker.crt
			mockMvc.perform(post("/api/node/publish/1f")
							.header("X-Node-User", "1f")
							.header("X-Node-Pass", "secret123")
							.contentType(MediaType.TEXT_PLAIN)
							.content("Cr_1_C_0_1"))
					.andExpect(status().isServiceUnavailable());

			String certsPayload = new tools.jackson.databind.ObjectMapper().writeValueAsString(
					java.util.Map.of("caCrt", validCaPem, "brokerCrt", validCaPem)
			);
			mockMvc.perform(post("/api/admin/certs")
							.header("X-Bridge-User", "bridge_admin")
							.header("X-Bridge-Pass", "bridge_pass")
							.contentType(MediaType.APPLICATION_JSON)
							.content(certsPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.hasCerts").value(true));

			// Wrong node password returns 401
			mockMvc.perform(post("/api/node/publish/1f")
							.header("X-Node-User", "1f")
							.header("X-Node-Pass", "wrong")
							.contentType(MediaType.TEXT_PLAIN)
							.content("Cr_1_C_0_1"))
					.andExpect(status().isUnauthorized());

			// Valid publish stores message on MQTT topic
			mockMvc.perform(post("/api/node/publish/1f")
							.header("X-Node-User", "1f")
							.header("X-Node-Pass", "secret123")
							.contentType(MediaType.TEXT_PLAIN)
							.content("Cr_1_C_0_1 Cr_1_R_0_24.5"))
					.andExpect(status().isOk())
					.andExpect(content().string("OK"));

			assertEquals(1, publishedMessages.size());
			assertEquals("1f:Cr_1_C_0_1 Cr_1_R_0_24.5", publishedMessages.get(0));

			// Incoming Cr / Ci echo is ignored while I_ instructions are queued for /sync
			incomingHook.get().accept("Cr_1_C_0_1 Ci_1_SI_0_ok");
			incomingHook.get().accept("Cr_1_C_0_1 I_1_C_0_1 I_1_T_0_hello");

			mockMvc.perform(post("/api/node/sync/1f")
							.header("X-Node-User", "1f")
							.header("X-Node-Pass", "secret123")
							.contentType(MediaType.TEXT_PLAIN)
							.content("Cr_1_R_0_25.0"))
					.andExpect(status().isOk())
					.andExpect(content().string("I_1_C_0_1 I_1_T_0_hello"));

			assertEquals("1f:Cr_1_R_0_25.0", publishedMessages.get(1));

			// Verify static echo filter helper directly
			assertEquals("", ApiBridgeStateService.filterOutEchoTokens("Cr_1_C_0_1 Ci_1_SI_0_ok"));
			assertEquals("I_1_C_0_1", ApiBridgeStateService.filterOutEchoTokens("Cr_1_C_0_1 I_1_C_0_1"));

			// SSE stream endpoint opens cleanly
			mockMvc.perform(get("/api/node/stream/1f")
							.header("X-Node-User", "1f")
							.header("X-Node-Pass", "secret123"))
					.andExpect(status().isOk());
		} finally {
			stateService.closeAllSessions();
			Files.deleteIfExists(pemFile);
			Files.deleteIfExists(p12);
			Files.deleteIfExists(tmpDir);
		}
	}
}
