package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"admin.username=testadmin",
		"admin.password=testpass123",
		"expose-mqtt=true",
		"expose-au=false",
		"run-on-preconfigured=false"
})
@AutoConfigureMockMvc
class ForgeNodeApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserDashboardController userDashboardController;

	@Autowired
	private MonitorService monitorService;

	@Autowired
	private NetworkTrafficTracker networkTrafficTracker;

	@Test
	void unauthenticatedPageRequestsRedirectToLogin() throws Exception {
		mockMvc.perform(get("/"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/login.html"));

		mockMvc.perform(get("/script-editor/index.html"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/login.html"));

		mockMvc.perform(get("/mqtt-monitor/index.html"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/login.html"));
	}

	@Test
	void unauthenticatedApiReturns401() throws Exception {
		mockMvc.perform(get("/api/working-fn"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok").value(false));
	}

	@Test
	void loginPageAndPublicStylesAreAccessibleWithoutAuth() throws Exception {
		mockMvc.perform(get("/login.html"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Forge Node Web Interface")))
				.andExpect(content().string(containsString("Administrator Sign In")));

		mockMvc.perform(get("/script-editor/styles.css"))
				.andExpect(status().isOk());
	}

	@Test
	void wrongCredentialsReturn401() throws Exception {
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"wrong\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok").value(false));
	}

	@Test
	void validLoginGrantsTokenAndAccessToAllPages() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(cookie().exists(AuthController.TOKEN_COOKIE_NAME))
				.andReturn();

		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		mockMvc.perform(get("/index.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"fullConfigStatusPill\"")))
				.andExpect(content().string(containsString("id=\"fullConfigStatusLabel\"")))
				.andExpect(content().string(containsString("id=\"btnSaveFullConfig\"")))
				.andExpect(content().string(containsString("id=\"btnOpenNotes\"")))
				.andExpect(content().string(containsString("id=\"notesModal\"")))
				.andExpect(content().string(containsString("id=\"btnBasicInstructions\"")))
				.andExpect(content().string(containsString("id=\"basicInstructionsModal\"")))
				.andExpect(content().string(containsString("btn-basic-guide-pulse")))
				.andExpect(content().string(containsString("Save Present Forge Node Instance Configuration")))
				.andExpect(content().string(containsString("id=\"visualizationSectionCard\"")))
				.andExpect(content().string(containsString("id=\"telemetryAnalyticsCard\"")))
				.andExpect(content().string(containsString("Telemetry and Analytics")))
				.andExpect(content().string(containsString("id=\"btnOpenUserDashboards\"")))
				.andExpect(content().string(containsString("user-dashboards.html")))
				.andExpect(content().string(containsString("id=\"chkAauLogs\"")))
				.andExpect(content().string(containsString("id=\"aauLogsModal\"")))
				.andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"aauLogsSegment\""))))
				.andExpect(content().string(containsString("id=\"selNodeMapWidgetSize\"")))
				.andExpect(content().string(containsString("id=\"btnAddNodeMapWidget\"")))
				.andExpect(content().string(containsString("Add Node Map")))
				.andExpect(content().string(containsString("id=\"dashboardWidgetsGrid\"")))
				.andExpect(content().string(containsString("id=\"nodeMapWidgetCard\"")))
				.andExpect(content().string(containsString("id=\"btnToggleNodeMapSize\"")))
				.andExpect(content().string(containsString("id=\"nodeMapWidgetLink\"")))
				.andExpect(content().string(containsString("id=\"widgetMapSvg\"")))
				.andExpect(content().string(containsString("script-editor/node-map-core.js")));

		mockMvc.perform(get("/telemetry.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Telemetry and Analytics")))
				.andExpect(content().string(containsString("id=\"eventTypesGrid\"")))
				.andExpect(content().string(containsString("id=\"tabBtnAnalytics\"")))
				.andExpect(content().string(containsString("id=\"chartTimeline\"")))
				.andExpect(content().string(containsString("id=\"selAnalyticsTheme\"")))
				.andExpect(content().string(containsString("id=\"btnSaveParameters\"")));

		mockMvc.perform(get("/vendor/vega/vega-lite.min.js").cookie(tokenCookie))
				.andExpect(status().isOk());
		mockMvc.perform(get("/vendor/vega/vega-themes.min.js").cookie(tokenCookie))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/monitor/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true));

		mockMvc.perform(get("/api/monitor/config").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.types").isArray());

		mockMvc.perform(get("/script-editor/node-map.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("node-map-core.js")));

		mockMvc.perform(get("/script-editor/node-map-core.js").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("ForgeNodeMap")));

		mockMvc.perform(get("/script-editor/index.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"btnAutoCorrectDiag\"")));

		mockMvc.perform(get("/script-editor/code-editor.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"btnAutoCorrectCodeDiag\"")))
				.andExpect(content().string(containsString("id=\"btnAutoCorrectDiag\"")));

		mockMvc.perform(get("/script-editor/parser.js").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("autoCorrectFnModel")));

		mockMvc.perform(get("/visualization-2d.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("2D Visualization Studio")))
				.andExpect(content().string(containsString("id=\"leftWidgetsList\"")))
				.andExpect(content().string(containsString("id=\"widgetSetsList\"")))
				.andExpect(content().string(containsString("id=\"btnGroupWidget\"")))
				.andExpect(content().string(containsString("id=\"selWidgetDisplaySize\"")))
				.andExpect(content().string(containsString("id=\"insShowNodeMeta\"")))
				.andExpect(content().string(containsString("Show index and type")))
				.andExpect(content().string(containsString("id=\"insDescription\"")))
				.andExpect(content().string(containsString("viz-2d-live.js")));

		mockMvc.perform(get("/viz-2d-live.js").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("ForgeNodeViz2d")))
				.andExpect(content().string(containsString("getWidgetPages")));

		mockMvc.perform(get("/viz-2d.css").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString(".viz2d-pin")))
				.andExpect(content().string(containsString(".viz2d-pages-bar")));

		mockMvc.perform(get("/script-editor/index.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"btnSetDefaultScript\"")))
				.andExpect(content().string(containsString("id=\"chkSaveScriptDefault\"")));

		mockMvc.perform(get("/mqtt-monitor/index.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("id=\"pageBridgeBanner\"")))
				.andExpect(content().string(containsString("id=\"btnPageStartBridge\"")))
				.andExpect(content().string(containsString("id=\"modalBridgeAlert\"")))
				.andExpect(content().string(containsString("id=\"btnModalStartBridge\"")));

		mockMvc.perform(get("/api/bridge/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.running").isBoolean())
				.andExpect(jsonPath("$.port").value(8765));

		mockMvc.perform(get("/api/working-fn").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true));

		// Sensitive files must remain forbidden even when authenticated
		mockMvc.perform(get("/mqtt-monitor/mqtt.conf").cookie(tokenCookie))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/mqtt-monitor/server.py").cookie(tokenCookie))
				.andExpect(status().isForbidden());

		// AAU setup page and status/config APIs require auth and reject absolute paths
		mockMvc.perform(get("/aau-setup.html").cookie(tokenCookie))
				.andExpect(status().isOk());
		mockMvc.perform(get("/au-setup.html").cookie(tokenCookie))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/aau/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.remoteAau").isBoolean())
				.andExpect(jsonPath("$.localAauRunning").value(false));

		mockMvc.perform(get("/api/au/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.exposeAu").value(false))
				.andExpect(jsonPath("$.auRunning").value(false))
				.andExpect(jsonPath("$.auConfigured").isBoolean());

		// AU configuration & start guard tests (independent of AAU)
		java.nio.file.Path auRoot = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && auRoot != null; i++) {
			if (java.nio.file.Files.isDirectory(auRoot.resolve("AAU"))) break;
			auRoot = auRoot.getParent();
		}
		java.nio.file.Path auCfgDir = auRoot.resolve("AAU/script/au configuration");
		java.nio.file.Path auCfgFile = auCfgDir.resolve("au-configuration.conf");
		String origAuCfg = java.nio.file.Files.exists(auCfgFile)
				? java.nio.file.Files.readString(auCfgFile) : null;
		java.nio.file.Path appPropsForAu = auRoot.resolve("UI/forge-node/src/main/resources/application.properties");
		String origAppPropsForAu = java.nio.file.Files.exists(appPropsForAu)
				? java.nio.file.Files.readString(appPropsForAu) : null;
		java.nio.file.Path sharedDir = auRoot.resolve("SHARED");
		boolean createdTempSharedCerts = false;
		if (!java.nio.file.Files.isRegularFile(sharedDir.resolve("ca.crt"))) {
			mockMvc.perform(post("/api/certs/create")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"commonName\":\"127.0.0.1\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));
			createdTempSharedCerts = true;
		}
		try {
			java.nio.file.Files.deleteIfExists(auCfgFile);
			mockMvc.perform(post("/api/au/start")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"port\":10010}"))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.ok").value(false));

			mockMvc.perform(post("/api/au/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"exposeAu\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.exposeAu").value(true));

			mockMvc.perform(post("/api/au/start")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"port\":10010}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.auConfigured").value(false));

			mockMvc.perform(post("/api/au/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"exposeAu\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.exposeAu").value(false));

			String absCaAu = auRoot.resolve("SHARED/ca.crt").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absKeyAu = auRoot.resolve("SHARED/broker.key").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absCertAu = auRoot.resolve("SHARED/broker.crt").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			mockMvc.perform(post("/api/au/config")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"ca\":\"" + absCaAu + "\",\"serverKey\":\"" + absKeyAu + "\",\"serverCertificate\":\"" + absCertAu + "\",\"address\":\"127.0.0.1\",\"port\":8883,\"user\":\"admin\",\"password\":\"00004444\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.configured").value(true));

			mockMvc.perform(get("/api/au/config").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.configured").value(true))
					.andExpect(jsonPath("$.config.address").value("127.0.0.1"));
		} finally {
			if (origAppPropsForAu != null) {
				java.nio.file.Files.writeString(appPropsForAu, origAppPropsForAu);
			}
			if (origAuCfg != null) {
				java.nio.file.Files.createDirectories(auCfgDir);
				java.nio.file.Files.writeString(auCfgFile, origAuCfg);
			} else {
				java.nio.file.Files.deleteIfExists(auCfgFile);
				if (java.nio.file.Files.isDirectory(auCfgDir)) {
					try (var s = java.nio.file.Files.list(auCfgDir)) {
						if (s.findAny().isEmpty()) {
							java.nio.file.Files.deleteIfExists(auCfgDir);
						}
					}
				}
			}
		}
		mockMvc.perform(get("/api/aau/files").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.containerRoot").isNotEmpty())
				.andExpect(jsonPath("$.files").isArray());
		mockMvc.perform(get("/api/aau/config").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.config.scriptFile").value("script/script.fn"));
		mockMvc.perform(post("/api/aau/config")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"scriptFile\":\"/abs/path.fn\",\"backupScriptFile\":\"script/backup-script.fn\",\"logFile\":\"script/log.txt\",\"certificate\":\"certs/ca.crt\",\"serverKey\":\"certs/broker.key\",\"serverCertificate\":\"certs/broker.crt\",\"address\":\"192.168.0.24\",\"port\":8883,\"user\":\"admin\",\"password\":\"00004444\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.ok").value(false));
		mockMvc.perform(post("/api/aau/config")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"scriptFile\":\"\",\"backupScriptFile\":\"\",\"logFile\":\"script/log.txt\",\"certificate\":\"certs/ca.crt\",\"serverKey\":\"certs/broker.key\",\"serverCertificate\":\"certs/broker.crt\",\"address\":\"192.168.0.24\",\"port\":8883,\"user\":\"admin\",\"password\":\"00004444\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.ok").value(false));

		// MQTT status and config endpoints
		mockMvc.perform(get("/api/mqtt/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.remoteMqtt").isBoolean())
				.andExpect(jsonPath("$.exposeMqtt").value(true))
				.andExpect(jsonPath("$.localConfigExists").isBoolean())
				.andExpect(jsonPath("$.config.ip").isNotEmpty());

		// Toggle remoteMqtt in MQTT config without touching application.properties
		java.nio.file.Path rootForProps = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && rootForProps != null; i++) {
			if (java.nio.file.Files.isDirectory(rootForProps.resolve("AAU"))) break;
			rootForProps = rootForProps.getParent();
		}
		java.nio.file.Path mqttConfForSettings = rootForProps.resolve("UI/forge-node/src/main/resources/static/mqtt-monitor/mqtt.conf");
		String origMqttConfForSettings = java.nio.file.Files.exists(mqttConfForSettings)
				? java.nio.file.Files.readString(mqttConfForSettings) : null;
		java.nio.file.Path appPropsPath = rootForProps.resolve("UI/forge-node/src/main/resources/application.properties");
		String origAppProps = java.nio.file.Files.exists(appPropsPath)
				? java.nio.file.Files.readString(appPropsPath) : "";
		try {
			mockMvc.perform(post("/api/mqtt/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteMqtt\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.remoteMqtt").value(false));

			mockMvc.perform(post("/api/mqtt/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteMqtt\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.remoteMqtt").value(true));

			String afterAppProps = java.nio.file.Files.exists(appPropsPath)
					? java.nio.file.Files.readString(appPropsPath) : "";
			org.junit.jupiter.api.Assertions.assertEquals(origAppProps, afterAppProps);
		} finally {
			if (origMqttConfForSettings != null) {
				java.nio.file.Files.writeString(mqttConfForSettings, origMqttConfForSettings);
			}
		}

		// Toggle remoteAau in AAU config without writing remote-aau to application.properties
		java.nio.file.Path aauModeFile = rootForProps.resolve("AAU/script/localAAUconfigurations/aau-mode");
		String origAauMode = java.nio.file.Files.exists(aauModeFile)
				? java.nio.file.Files.readString(aauModeFile) : null;
		try {
			mockMvc.perform(post("/api/aau/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteAau\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.remoteAau").value(false));

			mockMvc.perform(post("/api/aau/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteAau\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.remoteAau").value(true));

			String afterAppProps = java.nio.file.Files.exists(appPropsPath)
					? java.nio.file.Files.readString(appPropsPath) : "";
			org.junit.jupiter.api.Assertions.assertFalse(afterAppProps.contains("remote-aau="));
		} finally {
			if (origAauMode != null) {
				java.nio.file.Files.writeString(aauModeFile, origAauMode);
			} else {
				java.nio.file.Files.deleteIfExists(aauModeFile);
			}
			java.nio.file.Path localAauDirCleanup = rootForProps.resolve("AAU/script/localAAUconfigurations");
			if (java.nio.file.Files.isDirectory(localAauDirCleanup)) {
				try (var s = java.nio.file.Files.list(localAauDirCleanup)) {
					if (s.findAny().isEmpty()) {
						java.nio.file.Files.deleteIfExists(localAauDirCleanup);
					}
				}
			}
		}

		// Save and inspect full Forge Node instance configuration in AAU/script/full-configuration/
		java.nio.file.Path fullCfgDir = rootForProps.resolve("AAU/script/full-configuration");
		java.nio.file.Path fullCfgFile = fullCfgDir.resolve("full-configuration.conf");
		String origFullCfg = java.nio.file.Files.exists(fullCfgFile)
				? java.nio.file.Files.readString(fullCfgFile) : null;
		java.nio.file.Path skillMdFile = rootForProps.resolve("forge-node-skill/SKILL.md");
		String origSkillMd = java.nio.file.Files.exists(skillMdFile)
				? java.nio.file.Files.readString(skillMdFile) : null;
		java.nio.file.Path skillClientFile = rootForProps.resolve("forge-node-skill/scripts/client.py");
		String origSkillClient = java.nio.file.Files.exists(skillClientFile)
				? java.nio.file.Files.readString(skillClientFile) : null;
		try {
			mockMvc.perform(post("/api/instance/full-config/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"bridgePort\":8765,\"auPort\":10015,\"exposeAu\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.path").value("AAU/script/full-configuration/full-configuration.conf"))
					.andExpect(jsonPath("$.bridgePort").value(8765))
					.andExpect(jsonPath("$.auExposed").value(true))
					.andExpect(jsonPath("$.auPort").value(10015));

			mockMvc.perform(get("/api/instance/full-config").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(true))
					.andExpect(jsonPath("$.runOnPreconfigured").value(false))
					.andExpect(jsonPath("$.bridgePort").value(8765))
					.andExpect(jsonPath("$.auExposed").value(true))
					.andExpect(jsonPath("$.auPort").value(10015));

			String savedContent = java.nio.file.Files.readString(fullCfgFile);
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("mqtt.remoteMqtt="));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("mqtt.exposeMqtt=true"));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("aau.remoteAau="));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("bridge.port=8765"));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("# AU Settings"));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("au.exposed=true"));
			org.junit.jupiter.api.Assertions.assertTrue(savedContent.contains("au.port=10015"));
		} finally {
			if (origFullCfg != null) {
				java.nio.file.Files.writeString(fullCfgFile, origFullCfg);
			} else {
				java.nio.file.Files.deleteIfExists(fullCfgFile);
			}
			if (origSkillMd != null) {
				java.nio.file.Files.writeString(skillMdFile, origSkillMd);
			}
			if (origSkillClient != null) {
				java.nio.file.Files.writeString(skillClientFile, origSkillClient);
			}
		}

		// Theme / UI Style / Icon Pack persistence endpoint (/api/theme)
		java.nio.file.Path testRoot = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && testRoot != null; i++) {
			if (java.nio.file.Files.isDirectory(testRoot.resolve("AAU"))) break;
			testRoot = testRoot.getParent();
		}
		java.nio.file.Path themesDir = testRoot != null ? testRoot.resolve("AAU/script/themes") : null;
		java.nio.file.Path themeConf = themesDir != null ? themesDir.resolve("theme-config.conf") : null;
		String origThemeConf = (themeConf != null && java.nio.file.Files.exists(themeConf)) ? java.nio.file.Files.readString(themeConf) : null;
		try {
			mockMvc.perform(post("/api/theme")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"colorTheme\":\"rose-pine\",\"uiStyle\":\"android\",\"iconPack\":\"android\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.colorTheme").value("rose-pine"))
					.andExpect(jsonPath("$.uiStyle").value("android"))
					.andExpect(jsonPath("$.iconPack").value("android"))
					.andExpect(jsonPath("$.path").value("AAU/script/themes/theme-config.conf"));

			mockMvc.perform(get("/api/theme").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.colorTheme").value("rose-pine"))
					.andExpect(jsonPath("$.uiStyle").value("android"))
					.andExpect(jsonPath("$.iconPack").value("android"))
					.andExpect(jsonPath("$.path").value("AAU/script/themes/theme-config.conf"));
		} finally {
			if (themeConf != null) {
				if (origThemeConf != null) java.nio.file.Files.writeString(themeConf, origThemeConf);
				else java.nio.file.Files.deleteIfExists(themeConf);
			}
			if (themesDir != null && java.nio.file.Files.isDirectory(themesDir)) {
				try (var s = java.nio.file.Files.list(themesDir)) {
					if (s.findAny().isEmpty()) {
						java.nio.file.Files.deleteIfExists(themesDir);
					}
				}
			}
		}
		mockMvc.perform(get("/mqtt-local-setup.html").cookie(tokenCookie))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/certs/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.present").isBoolean());
		mockMvc.perform(get("/api/certs/details").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.certificates").isArray())
				.andExpect(jsonPath("$.certificates[0].sha1Fingerprint").isNotEmpty())
				.andExpect(jsonPath("$.certificates[0].sha256Fingerprint").isNotEmpty())
				.andExpect(jsonPath("$.certificates[0].subject").isNotEmpty());

		// Script save, list, download, and default-script.conf endpoints for AAU/script/
		String tempScriptName = "test_save_check.fn";
		java.nio.file.Path defaultScriptConf = testRoot != null ? testRoot.resolve("AAU/script/default-script.conf") : null;
		String origDefaultScriptConf = (defaultScriptConf != null && java.nio.file.Files.exists(defaultScriptConf))
				? java.nio.file.Files.readString(defaultScriptConf)
				: null;
		String validScript = "1(\"Test Node\", \"1f\", [MASTER]){\n\n"
				+ "    <variables>\n"
				+ "        global int $c1 = 0\n"
				+ "    </variables>\n\n"
				+ "    <sensors>\n"
				+ "    </sensors>\n\n"
				+ "    <elements>\n"
				+ "    </elements>\n\n"
				+ "    <programs>\n"
				+ "    </programs>\n\n"
				+ "}\n\n"
				+ "12(\"Temperature control\", \"tempControl\", [DELEGATE]){\n"
				+ "    <meta>\n"
				+ "        epoh=3\n"
				+ "    </meta>\n"
				+ "    <reading>\n"
				+ "        $1$c1\n"
				+ "    </reading>\n"
				+ "    <writing>\n"
				+ "        int $1$c1\n"
				+ "    </writing>\n"
				+ "}";
		String validScriptJson = validScript
				.replace("\\", "\\\\")
				.replace("\"", "\\\"")
				.replace("\n", "\\n");
		try {
			// Invalid filename (.txt) must be rejected
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"invalid_name.txt\",\"content\":\"" + validScriptJson + "\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			// Invalid .fn script content must be rejected
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"" + tempScriptName + "\",\"content\":\"// test script\\n\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			// Valid .fn script succeeds
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"" + tempScriptName + "\",\"content\":\"" + validScriptJson + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.fileName").value(tempScriptName));

			mockMvc.perform(get("/api/files/scripts/list").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(content().string(containsString(tempScriptName)));

			mockMvc.perform(get("/api/files/scripts/download")
							.param("name", tempScriptName)
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(validScript));

			// Set default script -> stored in AAU/script/default-script.conf and returned by /api/working-fn
			mockMvc.perform(post("/api/working-fn/default")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"" + tempScriptName + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.defaultScript").value(tempScriptName))
					.andExpect(jsonPath("$.path").value("AAU/script/default-script.conf"));

			mockMvc.perform(get("/api/working-fn/default").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.defaultScript").value(tempScriptName));

			mockMvc.perform(get("/api/working-fn").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.defaultScript").value(tempScriptName))
					.andExpect(jsonPath("$.path").value("AAU/script/" + tempScriptName));
		} finally {
			java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
			for (int i = 0; i < 6 && root != null; i++) {
				if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) {
					java.nio.file.Files.deleteIfExists(root.resolve("AAU/script").resolve(tempScriptName));
					break;
				}
				root = root.getParent();
			}
			if (defaultScriptConf != null) {
				if (origDefaultScriptConf != null) {
					java.nio.file.Files.writeString(defaultScriptConf, origDefaultScriptConf);
				} else {
					java.nio.file.Files.deleteIfExists(defaultScriptConf);
				}
			}
		}

		// Sync AAU configuration from local MQTT server configuration
		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) {
				break;
			}
			root = root.getParent();
		}
		java.nio.file.Path aauConf = root.resolve("AAU/configuration.conf");
		String originalAauConf = java.nio.file.Files.exists(aauConf)
				? java.nio.file.Files.readString(aauConf)
				: null;
		try {
			mockMvc.perform(post("/api/aau/sync-local-mqtt").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.config.logFile").value("script/log.txt"))
					.andExpect(jsonPath("$.config.backupScriptFile").value(""))
					.andExpect(jsonPath("$.config.address").value("127.0.0.1"))
					.andExpect(jsonPath("$.config.port").value(8883))
					.andExpect(jsonPath("$.config.user").value("admin"))
					.andExpect(jsonPath("$.config.certificate").value("../SHARED/ca.crt"))
					.andExpect(jsonPath("$.config.serverKey").value("../SHARED/broker.key"))
					.andExpect(jsonPath("$.config.serverCertificate").value("../SHARED/broker.crt"));

			// Absolute paths inside container/project root are accepted in POST /api/aau/config
			String absScript = root.resolve("AAU/script/script.fn").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absLog = root.resolve("AAU/script/log.txt").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absCa = root.resolve("SHARED/ca.crt").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absKey = root.resolve("SHARED/broker.key").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			String absBroker = root.resolve("SHARED/broker.crt").toAbsolutePath().normalize().toString().replace("\\", "\\\\");
			mockMvc.perform(post("/api/aau/config")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"scriptFile\":\"" + absScript + "\",\"backupScriptFile\":\"\",\"logFile\":\"" + absLog + "\",\"certificate\":\"" + absCa + "\",\"serverKey\":\"" + absKey + "\",\"serverCertificate\":\"" + absBroker + "\",\"address\":\"127.0.0.1\",\"port\":8883,\"user\":\"admin\",\"password\":\"00004444\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			// Save, list, load, and set default in AAU/script/localAAUconfigurations/
			java.nio.file.Path localAauDir = root.resolve("AAU/script/localAAUconfigurations");
			try {
				mockMvc.perform(post("/api/aau/configs/save")
								.cookie(tokenCookie)
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"fileName\":\"test-aau.conf\",\"setAsDefault\":true,\"scriptFile\":\"" + absScript + "\",\"backupScriptFile\":\"\",\"logFile\":\"" + absLog + "\",\"certificate\":\"" + absCa + "\",\"serverKey\":\"" + absKey + "\",\"serverCertificate\":\"" + absBroker + "\",\"address\":\"127.0.0.1\",\"port\":8883,\"user\":\"admin\",\"password\":\"00004444\"}"))
						.andExpect(status().isOk())
						.andExpect(jsonPath("$.ok").value(true))
						.andExpect(jsonPath("$.fileName").value("test-aau.conf"))
						.andExpect(jsonPath("$.isDefault").value(true));

				mockMvc.perform(get("/api/aau/configs/list").cookie(tokenCookie))
						.andExpect(status().isOk())
						.andExpect(jsonPath("$.defaultConfig").value("test-aau.conf"))
						.andExpect(content().string(containsString("test-aau.conf")));

				mockMvc.perform(post("/api/aau/configs/load")
								.cookie(tokenCookie)
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"fileName\":\"test-aau.conf\",\"setAsDefault\":false}"))
						.andExpect(status().isOk())
						.andExpect(jsonPath("$.ok").value(true))
						.andExpect(jsonPath("$.config.address").value("127.0.0.1"));
			} finally {
				java.nio.file.Files.deleteIfExists(localAauDir.resolve("test-aau.conf"));
				java.nio.file.Files.deleteIfExists(localAauDir.resolve("default-configuration"));
				if (java.nio.file.Files.isDirectory(localAauDir)) {
					try (var s = java.nio.file.Files.list(localAauDir)) {
						if (s.findAny().isEmpty()) {
							java.nio.file.Files.deleteIfExists(localAauDir);
						}
					}
				}
			}
		} finally {
			if (originalAauConf != null) {
				java.nio.file.Files.writeString(aauConf, originalAauConf);
			}
		}

		// Save (download) and load (upload) for both Remote and Local MQTT configurations
		java.nio.file.Path remoteMqttConf = root.resolve("UI/forge-node/src/main/resources/static/mqtt-monitor/mqtt.conf");
		java.nio.file.Path localMqttConf = root.resolve("heplers/mqtt-configuration.conf");
		java.nio.file.Path localUsersSh = root.resolve("heplers/setupMosquitto_users.sh");
		String origRemote = java.nio.file.Files.exists(remoteMqttConf) ? java.nio.file.Files.readString(remoteMqttConf) : null;
		String origLocal = java.nio.file.Files.exists(localMqttConf) ? java.nio.file.Files.readString(localMqttConf) : null;
		String origUsers = java.nio.file.Files.exists(localUsersSh) ? java.nio.file.Files.readString(localUsersSh) : null;
		try {
			MvcResult remoteDl = mockMvc.perform(get("/api/mqtt/remote-config/download").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("config_type = remote")))
					.andReturn();

			MvcResult localDl = mockMvc.perform(get("/api/mqtt/local-config/download").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("config_type=local")))
					.andReturn();

			// Uploading local config to remote endpoint must be rejected, and vice versa
			MockMultipartFile localAsRemote = new MockMultipartFile(
					"file", "local.conf", "text/plain", localDl.getResponse().getContentAsByteArray());
			mockMvc.perform(multipart("/api/mqtt/remote-config/upload").file(localAsRemote).cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			MockMultipartFile remoteAsLocal = new MockMultipartFile(
					"file", "remote.conf", "text/plain", remoteDl.getResponse().getContentAsByteArray());
			mockMvc.perform(multipart("/api/mqtt/local-config/upload").file(remoteAsLocal).cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			// Valid remote and local uploads succeed
			MockMultipartFile validRemote = new MockMultipartFile(
					"file", "forge-node-remote-mqtt.conf", "text/plain", remoteDl.getResponse().getContentAsByteArray());
			mockMvc.perform(multipart("/api/mqtt/remote-config/upload").file(validRemote).cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			MockMultipartFile validLocal = new MockMultipartFile(
					"file", "forge-node-local-mqtt.conf", "text/plain", localDl.getResponse().getContentAsByteArray());
			mockMvc.perform(multipart("/api/mqtt/local-config/upload").file(validLocal).cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.localConfigExists").value(true));

			// Save and load named MQTT configs in AAU/script/
			mockMvc.perform(post("/api/mqtt/configs/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"type\":\"remote\",\"fileName\":\"test-remote.conf\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.fileName").value("test-remote.conf"));

			mockMvc.perform(post("/api/mqtt/configs/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"type\":\"local\",\"fileName\":\"test-local.conf\",\"setAsDefault\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.fileName").value("test-local.conf"))
					.andExpect(jsonPath("$.isDefault").value(true))
					.andExpect(jsonPath("$.defaultConfig").value("test-local.conf"));

			mockMvc.perform(get("/api/mqtt/configs/list").param("type", "local").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.defaultConfig").value("test-local.conf"))
					.andExpect(content().string(containsString("test-local.conf")));

			mockMvc.perform(post("/api/mqtt/configs/load")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"type\":\"remote\",\"fileName\":\"test-remote.conf\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			mockMvc.perform(post("/api/mqtt/configs/load")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"type\":\"local\",\"fileName\":\"test-local.conf\",\"setAsDefault\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.isDefault").value(true))
					.andExpect(jsonPath("$.defaultConfig").value("test-local.conf"));

			// Save/list/load/default-configuration for MQTT Monitor Connection Setup
			mockMvc.perform(post("/api/monitor/configs/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"test-monitor.conf\",\"setAsDefault\":true,\"ip\":\"127.0.0.1\",\"port\":8883,\"username\":\"admin\",\"password\":\"pass\",\"subscribeAdmin\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.fileName").value("test-monitor.conf"))
					.andExpect(jsonPath("$.isDefault").value(true));

			mockMvc.perform(get("/api/monitor/configs/list").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.defaultConfig").value("test-monitor.conf"))
					.andExpect(content().string(containsString("test-monitor.conf")));

			mockMvc.perform(post("/api/monitor/configs/load")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"test-monitor.conf\",\"setAsDefault\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.config.ip").value("127.0.0.1"));

			// Stopping local MQTT server removes applied configuration so start is rejected until configuration is applied again
			mockMvc.perform(post("/api/mqtt/local-stop").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.localMqttRunning").value(false))
					.andExpect(jsonPath("$.localConfigApplied").value(false));

			mockMvc.perform(post("/api/mqtt/local-start").cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.localConfigApplied").value(false));
		} finally {
			if (origRemote != null) java.nio.file.Files.writeString(remoteMqttConf, origRemote);
			if (origLocal != null) java.nio.file.Files.writeString(localMqttConf, origLocal);
			if (origUsers != null) java.nio.file.Files.writeString(localUsersSh, origUsers);
			java.nio.file.Files.deleteIfExists(root.resolve("helpers/mqtt-configuration.conf"));
			java.nio.file.Files.deleteIfExists(root.resolve("helpers/setupMosquitto_users.sh"));
			java.nio.file.Files.deleteIfExists(root.resolve("AAU/script/test-remote.conf"));
			java.nio.file.Path localMqttDir = root.resolve("AAU/script/local-mqtt-server");
			java.nio.file.Files.deleteIfExists(localMqttDir.resolve("test-local.conf"));
			java.nio.file.Files.deleteIfExists(localMqttDir.resolve("default-configuration"));
			if (java.nio.file.Files.isDirectory(localMqttDir)) {
				try (var s = java.nio.file.Files.list(localMqttDir)) {
					if (s.findAny().isEmpty()) {
						java.nio.file.Files.deleteIfExists(localMqttDir);
					}
				}
			}
			java.nio.file.Path monDir = root.resolve("AAU/script/mqtt-monitor-configurations");
			java.nio.file.Files.deleteIfExists(monDir.resolve("test-monitor.conf"));
			java.nio.file.Files.deleteIfExists(monDir.resolve("default-configuration"));
			if (java.nio.file.Files.isDirectory(monDir)) {
				try (var s = java.nio.file.Files.list(monDir)) {
					if (s.findAny().isEmpty()) {
						java.nio.file.Files.deleteIfExists(monDir);
					}
				}
			}
			if (createdTempSharedCerts) {
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("ca.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.key"));
			}
		}
	}

	@Test
	void startupStartsAuAfterOtherServicesWhenPreconfiguredExposeAuAndConfigReady() throws Exception {
		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path fullCfgFile = root.resolve("AAU/script/full-configuration/full-configuration.conf");
		String origFullCfg = java.nio.file.Files.exists(fullCfgFile)
				? java.nio.file.Files.readString(fullCfgFile) : null;
		java.nio.file.Path auCfgFile = root.resolve("AAU/script/au configuration/au-configuration.conf");
		String origAuCfg = java.nio.file.Files.exists(auCfgFile)
				? java.nio.file.Files.readString(auCfgFile) : null;

		try {
			// Full config has au.exposed=false, but expose-au=true env/property must still enable AU startup
			java.nio.file.Files.createDirectories(fullCfgFile.getParent());
			java.nio.file.Files.writeString(fullCfgFile,
					"mqtt.remoteMqtt=true\n"
							+ "aau.remoteAau=true\n"
							+ "bridge.port=8765\n"
							+ "au.exposed=false\n"
							+ "au.port=10018\n");

			MqttBridgeController mockBridge = org.mockito.Mockito.mock(MqttBridgeController.class);
			org.mockito.Mockito.when(mockBridge.resolveFullConfigDir()).thenReturn(fullCfgFile.getParent());
			org.mockito.Mockito.when(mockBridge.getDefaultScriptName()).thenReturn("");
			org.mockito.Mockito.when(mockBridge.applyDefaultScriptAsOperational()).thenReturn("");
			org.mockito.Mockito.when(mockBridge.isRemoteMqtt()).thenReturn(true);
			org.mockito.Mockito.when(mockBridge.getActiveBridgePort()).thenReturn(8765);
			org.mockito.Mockito.when(mockBridge.areSharedCertificatesPresent()).thenReturn(true);

			AauConfigController mockAau = org.mockito.Mockito.mock(AauConfigController.class);
			org.mockito.Mockito.when(mockAau.isRemoteAau()).thenReturn(true);
			org.mockito.Mockito.when(mockAau.getDefaultAauConfigName()).thenReturn("");

			AuConfigController mockAu = org.mockito.Mockito.mock(AuConfigController.class);
			org.mockito.Mockito.when(mockAu.isExposeAu()).thenReturn(true);
			org.mockito.Mockito.when(mockAu.getAuPort()).thenReturn(10010);
			org.mockito.Mockito.when(mockAu.isAuConfigReady()).thenReturn(true);
			org.mockito.Mockito.when(mockAu.startAuForStartup(10018))
					.thenReturn(org.springframework.http.ResponseEntity.ok(java.util.Map.of("ok", true, "auRunning", true, "auPort", 10018)));

			InstanceConfigController controller = new InstanceConfigController(mockBridge, mockAau, mockAu, "true");
			controller.onApplicationReady();

			org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(mockBridge, mockAu);
			inOrder.verify(mockBridge).startBridgeOnPort(8765);
			inOrder.verify(mockAu).setAuSettingsInMemory(true, 10018);
			inOrder.verify(mockAu).startAuForStartup(10018);

			// When AU configuration is not saved/ready, AU must NOT start
			AuConfigController mockAuNotReady = org.mockito.Mockito.mock(AuConfigController.class);
			org.mockito.Mockito.when(mockAuNotReady.isExposeAu()).thenReturn(true);
			org.mockito.Mockito.when(mockAuNotReady.getAuPort()).thenReturn(10010);
			org.mockito.Mockito.when(mockAuNotReady.isAuConfigReady()).thenReturn(false);

			InstanceConfigController controllerNotReady = new InstanceConfigController(mockBridge, mockAau, mockAuNotReady, "true");
			controllerNotReady.onApplicationReady();
			org.mockito.Mockito.verify(mockAuNotReady, org.mockito.Mockito.never()).startAuForStartup(org.mockito.ArgumentMatchers.anyInt());

			// When run-on-preconfigured=false, AU must NOT start on startup
			AuConfigController mockAuDisabled = org.mockito.Mockito.mock(AuConfigController.class);
			InstanceConfigController controllerDisabled = new InstanceConfigController(mockBridge, mockAau, mockAuDisabled, "false");
			controllerDisabled.onApplicationReady();
			org.mockito.Mockito.verifyNoInteractions(mockAuDisabled);

			// When FN_RUN_ON_PRECONFIGURED=true and local MQTT is used, default local config is applied and server starts
			java.nio.file.Files.writeString(fullCfgFile,
					"mqtt.remoteMqtt=false\n"
							+ "aau.remoteAau=true\n"
							+ "bridge.port=8765\n");
			MqttBridgeController mockBridgeLocal = org.mockito.Mockito.mock(MqttBridgeController.class);
			org.mockito.Mockito.when(mockBridgeLocal.resolveFullConfigDir()).thenReturn(fullCfgFile.getParent());
			org.mockito.Mockito.when(mockBridgeLocal.getDefaultScriptName()).thenReturn("");
			org.mockito.Mockito.when(mockBridgeLocal.applyDefaultScriptAsOperational()).thenReturn("");
			org.mockito.Mockito.when(mockBridgeLocal.isRemoteMqtt()).thenReturn(false);
			org.mockito.Mockito.when(mockBridgeLocal.getDefaultLocalMqttConfigName()).thenReturn("default-local.conf");
			org.mockito.Mockito.when(mockBridgeLocal.getActiveBridgePort()).thenReturn(8765);
			org.mockito.Mockito.when(mockBridgeLocal.areSharedCertificatesPresent()).thenReturn(true);

			InstanceConfigController controllerLocalMqtt = new InstanceConfigController(mockBridgeLocal, mockAau, mockAuDisabled, "true");
			controllerLocalMqtt.onApplicationReady();
			org.mockito.Mockito.verify(mockBridgeLocal).restoreAndStartLocalMqtt(
					org.mockito.Mockito.eq("default-local.conf"),
					org.mockito.Mockito.anyMap()
			);

			// When certificates are NOT present, FN_RUN_ON_PRECONFIGURED=true must NOT start any service
			MqttBridgeController mockBridgeNoCerts = org.mockito.Mockito.mock(MqttBridgeController.class);
			org.mockito.Mockito.when(mockBridgeNoCerts.resolveFullConfigDir()).thenReturn(fullCfgFile.getParent());
			org.mockito.Mockito.when(mockBridgeNoCerts.getDefaultScriptName()).thenReturn("");
			org.mockito.Mockito.when(mockBridgeNoCerts.applyDefaultScriptAsOperational()).thenReturn("");
			org.mockito.Mockito.when(mockBridgeNoCerts.areSharedCertificatesPresent()).thenReturn(false);
			org.mockito.Mockito.when(mockBridgeNoCerts.missingSharedCertificatesMessage())
					.thenReturn("Certificates are not present in SHARED/");
			AauConfigController mockAauNoCerts = org.mockito.Mockito.mock(AauConfigController.class);
			AuConfigController mockAuNoCerts = org.mockito.Mockito.mock(AuConfigController.class);

			InstanceConfigController controllerNoCerts = new InstanceConfigController(mockBridgeNoCerts, mockAauNoCerts, mockAuNoCerts, "true");
			controllerNoCerts.onApplicationReady();
			org.mockito.Mockito.verify(mockBridgeNoCerts, org.mockito.Mockito.never()).restoreAndStartLocalMqtt(
					org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyMap());
			org.mockito.Mockito.verify(mockBridgeNoCerts, org.mockito.Mockito.never()).startBridgeOnPort(org.mockito.ArgumentMatchers.anyInt());
			org.mockito.Mockito.verify(mockAauNoCerts, org.mockito.Mockito.never()).startLocalAauForStartup();
			org.mockito.Mockito.verify(mockAuNoCerts, org.mockito.Mockito.never()).startAuForStartup(org.mockito.ArgumentMatchers.anyInt());
		} finally {
			if (origFullCfg != null) {
				java.nio.file.Files.writeString(fullCfgFile, origFullCfg);
			} else {
				java.nio.file.Files.deleteIfExists(fullCfgFile);
			}
			if (origAuCfg != null) {
				java.nio.file.Files.writeString(auCfgFile, origAuCfg);
			}
		}
	}

	@Test
	void instanceNotesAreSavedInScriptsNotesForAuthenticatedAdmin() throws Exception {
		// Unauthenticated access must be rejected
		mockMvc.perform(get("/api/notes"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok").value(false));

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path notesDir = root.resolve("AAU/script/notes");
		java.nio.file.Path notesFile = notesDir.resolve("notes.txt");
		String origNotes = java.nio.file.Files.exists(notesFile) ? java.nio.file.Files.readString(notesFile) : null;

		String noteText = "Node 1 IP=192.168.0.55\nRelay pin=GPIO14";
		String noteJson = noteText.replace("\n", "\\n");
		try {
			mockMvc.perform(post("/api/notes")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"content\":\"" + noteJson + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(true))
					.andExpect(jsonPath("$.path").value("AAU/script/notes/notes.txt"));

			org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.isRegularFile(notesFile));
			org.junit.jupiter.api.Assertions.assertEquals(noteText, java.nio.file.Files.readString(notesFile));

			mockMvc.perform(get("/api/notes").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(true))
					.andExpect(jsonPath("$.content").value(noteText));

			mockMvc.perform(delete("/api/notes").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(false));
		} finally {
			if (origNotes != null) {
				java.nio.file.Files.createDirectories(notesDir);
				java.nio.file.Files.writeString(notesFile, origNotes);
			} else {
				java.nio.file.Files.deleteIfExists(notesFile);
				if (java.nio.file.Files.isDirectory(notesDir)) {
					try (var s = java.nio.file.Files.list(notesDir)) {
						if (s.findAny().isEmpty()) {
							java.nio.file.Files.deleteIfExists(notesDir);
						}
					}
				}
			}
		}
	}

	@Test
	void serialAndCounterTimestampMustBeZero() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		String tempFileName = "test-timestamp-zero.fn";
		java.nio.file.Path savedPath = root.resolve("AAU/script").resolve(tempFileName);

		String validScript = """
				0("Test", "test_topic", [MASTER])
				{
				<variables>
				array $sw = [$s1]
				int $s1 = 0
				int $serTime = 0
				int $serIdx = 0
				int $cntTarget = 0
				global int $cntTick = 0
				</variables>
				<sensors>
				</sensors>
				<elements>
				</elements>
				<programs>
				serial("ser", $sw, 1000, $serTime, $serIdx);
				counter("cnt", 1, 1000, $cntTarget, $cntTick);
				</programs>
				}
				""";

		String nonZeroSerialScript = validScript.replace("int $serTime = 0", "int $serTime = 5");
		String nonZeroCounterScript = validScript.replace("global int $cntTick = 0", "global int $cntTick = 100");
		String floatSerialScript = validScript.replace("int $serTime = 0", "float $serTime = 0");

		java.util.function.Function<String, String> toPayload = script -> "{\"fileName\":\"" + tempFileName
				+ "\",\"content\":\"" + script.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"}";

		try {
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(toPayload.apply(validScript)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			String[][] invalidCases = {
					{nonZeroSerialScript, "initial value 0"},
					{nonZeroCounterScript, "initial value 0"},
					{floatSerialScript, "type int"}
			};
			for (String[] invalidCase : invalidCases) {
				mockMvc.perform(post("/api/files/scripts/save")
								.cookie(tokenCookie)
								.contentType(MediaType.APPLICATION_JSON)
								.content(toPayload.apply(invalidCase[0])))
						.andExpect(status().isBadRequest())
						.andExpect(jsonPath("$.ok").value(false))
						.andExpect(jsonPath("$.error", containsString(invalidCase[1])));
			}
		} finally {
			java.nio.file.Files.deleteIfExists(savedPath);
		}
	}

	@Test
	void masterMetaMainEpochValidation() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		String tempFileName = "test-main-epoch.fn";
		java.nio.file.Path savedPath = root.resolve("AAU/script").resolve(tempFileName);

		String template = """
				0("Fast Node", "fast_node", [MASTER])
				{
				<meta>
				main_epoch = %s
				</meta>
				<variables>
				</variables>
				<sensors>
				</sensors>
				<elements>
				</elements>
				<programs>
				</programs>
				}
				""";

		java.util.function.Function<String, String> toPayload = script -> "{\"fileName\":\"" + tempFileName
				+ "\",\"content\":\"" + script.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"}";

		try {
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(toPayload.apply(template.formatted("0.02"))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			for (String badVal : new String[]{"0", "-0.02", "abc"}) {
				mockMvc.perform(post("/api/files/scripts/save")
								.cookie(tokenCookie)
								.contentType(MediaType.APPLICATION_JSON)
								.content(toPayload.apply(template.formatted(badVal))))
						.andExpect(status().isBadRequest())
						.andExpect(jsonPath("$.ok").value(false))
						.andExpect(jsonPath("$.error", containsString("main_epoch")));
			}
		} finally {
			java.nio.file.Files.deleteIfExists(savedPath);
		}
	}

	@Test
	void basicInstructionsCheckPersistsConfFile() throws Exception {
		mockMvc.perform(get("/api/basic-instructions"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok").value(false));

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dir = root.resolve("AAU/script/basic-instructions");
		java.nio.file.Path confFile = dir.resolve("basic_instruction_checked.conf");
		String origContent = java.nio.file.Files.exists(confFile) ? java.nio.file.Files.readString(confFile) : null;

		try {
			java.nio.file.Files.deleteIfExists(confFile);

			mockMvc.perform(get("/api/basic-instructions").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(false))
					.andExpect(jsonPath("$.checked").value(false))
					.andExpect(jsonPath("$.path").value("AAU/script/basic-instructions/basic_instruction_checked.conf"));

			mockMvc.perform(post("/api/basic-instructions/check")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"checked\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(true))
					.andExpect(jsonPath("$.checked").value(true))
					.andExpect(jsonPath("$.checkedAt").isNotEmpty());

			org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.isRegularFile(confFile));
			String written = java.nio.file.Files.readString(confFile);
			org.junit.jupiter.api.Assertions.assertTrue(written.contains("checked=true"));

			mockMvc.perform(get("/api/basic-instructions").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.exists").value(true))
					.andExpect(jsonPath("$.checked").value(true));
		} finally {
			if (origContent != null) {
				java.nio.file.Files.createDirectories(dir);
				java.nio.file.Files.writeString(confFile, origContent);
			} else {
				java.nio.file.Files.deleteIfExists(confFile);
				if (java.nio.file.Files.isDirectory(dir)) {
					try (var s = java.nio.file.Files.list(dir)) {
						if (s.findAny().isEmpty()) {
							java.nio.file.Files.deleteIfExists(dir);
						}
					}
				}
			}
		}
	}

	@Test
	void createdCertificatesHaveFiveYearLifespan() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("SHARED"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path sharedDir = root.resolve("SHARED");
		String[] certFiles = {"ca.key", "ca.crt", "broker.key", "broker.crt"};
		java.util.Map<String, byte[]> backups = new java.util.LinkedHashMap<>();
		for (String name : certFiles) {
			java.nio.file.Path p = sharedDir.resolve(name);
			if (java.nio.file.Files.isRegularFile(p)) {
				backups.put(name, java.nio.file.Files.readAllBytes(p));
			}
		}

		try {
			mockMvc.perform(post("/api/certs/create")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"commonName\":\"127.0.0.1\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.present").value(true));

			java.security.cert.CertificateFactory cf = java.security.cert.CertificateFactory.getInstance("X.509");
			for (String certName : new String[]{"ca.crt", "broker.crt"}) {
				java.nio.file.Path certPath = sharedDir.resolve(certName);
				org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.isRegularFile(certPath));
				try (java.io.InputStream in = java.nio.file.Files.newInputStream(certPath)) {
					java.security.cert.X509Certificate x509 =
							(java.security.cert.X509Certificate) cf.generateCertificate(in);
					java.time.ZonedDateTime from = java.time.ZonedDateTime.ofInstant(
							x509.getNotBefore().toInstant(), java.time.ZoneOffset.UTC);
					java.time.ZonedDateTime until = java.time.ZonedDateTime.ofInstant(
							x509.getNotAfter().toInstant(), java.time.ZoneOffset.UTC);
					org.junit.jupiter.api.Assertions.assertEquals(from.plusDays(1825), until,
							certName + " should be valid for 1825 days (5 years)");
				}
			}

			mockMvc.perform(get("/api/certs/details").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.certificates[0].validityStatus").value("Valid"))
					.andExpect(jsonPath("$.certificates[1].validityStatus").value("Valid"));
		} finally {
			for (String name : certFiles) {
				java.nio.file.Path p = sharedDir.resolve(name);
				if (backups.containsKey(name)) {
					java.nio.file.Files.write(p, backups.get(name));
				} else {
					java.nio.file.Files.deleteIfExists(p);
				}
			}
		}
	}

	@Test
	void delegateLoginIncludesStreamNodeMetadata() throws Exception {
		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;

		String delHash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("phonepass".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		String camHash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("campass".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String script = """
				43("Camera Stream", "first_stream", [STREAM])
				{
				<meta>
				user="cam_user"
				password="%s"
				$snapOnce once .jpg
				$liveFeed continuous .mp4
				</meta>
				}
				44("Phone", "phone_del", [DELEGATE])
				{
				<meta>
				epoh = 1
				username="phone_user"
				password="%s"
				</meta>
				<reading>
				</reading>
				<writing>
				int $43$snapOnce "" "Snapshot"
				int $43$liveFeed "" "Live Feed"
				</writing>
				}
				""".formatted(camHash, delHash);

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, script);

			mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"phone_user\",\"password\":\"phonepass\",\"topic\":\"phone_del\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.delegate.items[0].kind").value("stream"))
					.andExpect(jsonPath("$.delegate.items[0].role").value("stream"))
					.andExpect(jsonPath("$.delegate.items[0].streamTopic").value("first_stream"))
					.andExpect(jsonPath("$.delegate.items[0].streamMode").value("once"))
					.andExpect(jsonPath("$.delegate.items[0].streamExtension").value(".jpg"))
					.andExpect(jsonPath("$.delegate.items[1].kind").value("stream"))
					.andExpect(jsonPath("$.delegate.items[1].streamMode").value("continuous"))
					.andExpect(jsonPath("$.delegate.items[1].streamExtension").value(".mp4"));
		} finally {
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
		}
	}

	@Test
	void streamerConnectAcceptsSelfSignedCnWithoutSanOverIp() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("SHARED"))) break;
			root = root.getParent();
		}
		java.nio.file.Path sharedDir = root.resolve("SHARED");
		boolean createdTempSharedCerts = false;
		if (!java.nio.file.Files.isRegularFile(sharedDir.resolve("ca.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.key"))) {
			mockMvc.perform(post("/api/certs/create")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"commonName\":\"127.0.0.1\"}"))
					.andExpect(status().isOk());
			createdTempSharedCerts = true;
		}

		java.nio.file.Path tmpDir = java.nio.file.Files.createTempDirectory("fn-streamer-tls-test");
		java.nio.file.Path p12 = tmpDir.resolve("streamer.p12");
		com.sun.net.httpserver.HttpsServer httpsServer = null;
		try {
			String keytool = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
			Process kp = new ProcessBuilder(
					keytool, "-genkeypair", "-alias", "streamer",
					"-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
					"-dname", "CN=fn-streamer",
					"-storetype", "PKCS12", "-keystore", p12.toString(),
					"-storepass", "testpass", "-keypass", "testpass"
			).redirectErrorStream(true).start();
			org.junit.jupiter.api.Assertions.assertEquals(0, kp.waitFor());

			java.security.KeyStore ks = java.security.KeyStore.getInstance("PKCS12");
			try (java.io.InputStream is = java.nio.file.Files.newInputStream(p12)) {
				ks.load(is, "testpass".toCharArray());
			}
			javax.net.ssl.KeyManagerFactory kmf = javax.net.ssl.KeyManagerFactory.getInstance(
					javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
			kmf.init(ks, "testpass".toCharArray());
			javax.net.ssl.SSLContext serverCtx = javax.net.ssl.SSLContext.getInstance("TLS");
			serverCtx.init(kmf.getKeyManagers(), null, null);

			httpsServer = com.sun.net.httpserver.HttpsServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
			httpsServer.setHttpsConfigurator(new com.sun.net.httpserver.HttpsConfigurator(serverCtx));
			httpsServer.createContext("/api/admin/connect", ex -> {
				byte[] resp = "{\"ok\":true,\"status\":\"connected\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) {
					os.write(resp);
				}
			});
			httpsServer.createContext("/api/admin/certs", ex -> {
				byte[] resp = "{\"ok\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) {
					os.write(resp);
				}
			});
			httpsServer.start();
			int port = httpsServer.getAddress().getPort();

			mockMvc.perform(post("/api/streamer/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"https://127.0.0.1:" + port + "\",\"username\":\"streamer_admin\",\"password\":\"secret\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.connected").value(true));

			mockMvc.perform(post("/api/streamer/disconnect").cookie(tokenCookie))
					.andExpect(status().isOk());
		} finally {
			if (httpsServer != null) {
				httpsServer.stop(0);
			}
			java.nio.file.Files.deleteIfExists(p12);
			java.nio.file.Files.deleteIfExists(tmpDir);
			if (createdTempSharedCerts) {
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("ca.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.key"));
			}
		}
	}

	@Test
	void streamerConnectAutoAttachesAllStreamsAndDisconnectDetachesAll() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		java.nio.file.Path sharedDir = root.resolve("SHARED");
		boolean createdTempSharedCerts = false;
		if (!java.nio.file.Files.isRegularFile(sharedDir.resolve("ca.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.key"))) {
			mockMvc.perform(post("/api/certs/create")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"commonName\":\"127.0.0.1\"}"))
					.andExpect(status().isOk());
			createdTempSharedCerts = true;
		}

		String hash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("secret".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String twoStreamsScript = """
				43("Cam One", "cam_one", [STREAM])
				{
				<meta>
				user="u1"
				password="%s"
				$sc1 once .jpg
				</meta>
				}
				44("Cam Two", "cam_two", [STREAM])
				{
				<meta>
				user="u2"
				password="%s"
				$sc2 continuous .mp4
				</meta>
				}
				45("Phone", "phone_del", [DELEGATE])
				{
				<meta>
				epoh = 1
				username="phone"
				password="%s"
				</meta>
				<reading>
				</reading>
				<writing>
				int $43$sc1 "" "Cam 1"
				int $44$sc2 "" "Cam 2"
				</writing>
				}
				""".formatted(hash, hash, hash);

		java.nio.file.Path tmpDir = java.nio.file.Files.createTempDirectory("fn-streamer-autoattach-test");
		java.nio.file.Path p12 = tmpDir.resolve("streamer.p12");
		com.sun.net.httpserver.HttpsServer httpsServer = null;
		java.util.List<String> attachPayloads = new java.util.concurrent.CopyOnWriteArrayList<>();
		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, twoStreamsScript);

			String keytool = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
			Process kp = new ProcessBuilder(
					keytool, "-genkeypair", "-alias", "streamer",
					"-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
					"-dname", "CN=fn-streamer",
					"-storetype", "PKCS12", "-keystore", p12.toString(),
					"-storepass", "testpass", "-keypass", "testpass"
			).redirectErrorStream(true).start();
			org.junit.jupiter.api.Assertions.assertEquals(0, kp.waitFor());

			java.security.KeyStore ks = java.security.KeyStore.getInstance("PKCS12");
			try (java.io.InputStream is = java.nio.file.Files.newInputStream(p12)) {
				ks.load(is, "testpass".toCharArray());
			}
			javax.net.ssl.KeyManagerFactory kmf = javax.net.ssl.KeyManagerFactory.getInstance(
					javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
			kmf.init(ks, "testpass".toCharArray());
			javax.net.ssl.SSLContext serverCtx = javax.net.ssl.SSLContext.getInstance("TLS");
			serverCtx.init(kmf.getKeyManagers(), null, null);

			httpsServer = com.sun.net.httpserver.HttpsServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
			httpsServer.setHttpsConfigurator(new com.sun.net.httpserver.HttpsConfigurator(serverCtx));
			httpsServer.createContext("/api/admin/connect", ex -> {
				byte[] resp = "{\"ok\":true,\"status\":\"connected\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.createContext("/api/admin/certs", ex -> {
				byte[] resp = "{\"ok\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.createContext("/api/admin/attach", ex -> {
				String body = new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
				attachPayloads.add(body);
				byte[] resp = "{\"ok\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.start();
			int port = httpsServer.getAddress().getPort();

			mockMvc.perform(post("/api/streamer/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"https://127.0.0.1:" + port + "\",\"username\":\"streamer_admin\",\"password\":\"secret\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.connected").value(true))
					.andExpect(jsonPath("$.streamCount").value(2))
					.andExpect(jsonPath("$.attachedIndices.length()").value(2));

			org.junit.jupiter.api.Assertions.assertEquals(1, attachPayloads.size());
			org.junit.jupiter.api.Assertions.assertTrue(attachPayloads.get(0).contains("cam_one"));
			org.junit.jupiter.api.Assertions.assertTrue(attachPayloads.get(0).contains("cam_two"));

			mockMvc.perform(get("/api/streamer/status").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.connected").value(true))
					.andExpect(jsonPath("$.allStreamsConnected").value(true))
					.andExpect(jsonPath("$.attachedCount").value(2))
					.andExpect(jsonPath("$.totalStreamCount").value(2))
					.andExpect(jsonPath("$.streamNodes[0].connected").value(true))
					.andExpect(jsonPath("$.streamNodes[1].connected").value(true));

			mockMvc.perform(post("/api/streamer/disconnect").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.connected").value(false))
					.andExpect(jsonPath("$.attachedIndices.length()").value(0));

			org.junit.jupiter.api.Assertions.assertEquals(2, attachPayloads.size());
			org.junit.jupiter.api.Assertions.assertTrue(attachPayloads.get(1).contains("\"streamNodes\":[]"));

			mockMvc.perform(get("/api/streamer/status").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.connected").value(false))
					.andExpect(jsonPath("$.allStreamsConnected").value(false))
					.andExpect(jsonPath("$.attachedCount").value(0))
					.andExpect(jsonPath("$.streamNodes[0].connected").value(false));
		} finally {
			if (httpsServer != null) {
				httpsServer.stop(0);
			}
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
			java.nio.file.Files.deleteIfExists(p12);
			java.nio.file.Files.deleteIfExists(tmpDir);
			if (createdTempSharedCerts) {
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("ca.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.key"));
			}
		}
	}

	@Test
	void delegateSyncGroupValidationAndLoginExpansion() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		java.nio.file.Path testSaveFile = root.resolve("AAU/script/sync_group_test.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;

		String delHash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("stripPass".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String validScript = """
				1("Strip One", "strip1", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $t = 0.0
				array $idx = [0-255]
				array $nms = [0-255]
				int $r = 0
				global string $rf = ""
				int $g = 0
				global string $gf = ""
				int $b = 0
				global string $bf = ""
				</variables>
				<sensors>
				sensor("tick", 0, $e1, $t)
				</sensors>
				<elements>
				list("Red1", 0, $idx, $nms, $r, $rf)
				list("Green1", 1, $idx, $nms, $g, $gf)
				list("Blue1", 2, $idx, $nms, $b, $bf)
				</elements>
				<programs>
				</programs>
				}
				2("Strip Two", "strip2", [MASTER])
				{
				<variables>
				float $t2 = 0.0
				array $idx = [0-255]
				array $nms = [0-255]
				int $r = 0
				global string $rf = ""
				int $g = 0
				global string $gf = ""
				int $b = 0
				global string $bf = ""
				</variables>
				<sensors>
				sensor("s2", 0, $idx, $t2)
				</sensors>
				<elements>
				list("Red2", 0, $idx, $nms, $r, $rf)
				list("Green2", 1, $idx, $nms, $g, $gf)
				list("Blue2", 2, $idx, $nms, $b, $bf)
				</elements>
				<programs>
				</programs>
				}
				3("Phone Control", "ledLights", [DELEGATE])
				{
				<meta>
				epoh=3
				username="ledStripLights"
				password="%s"
				array $group_r = [$1$rf, $2$rf] "Прва група"
				array $group_g = [$1$gf, $2$gf] "Друга група"
				array $group_b = [$1$bf, $2$bf]
				</meta>
				<reading>
				array [$1$t, $2$t2] "°C" "Temperatures"
				</reading>
				<writing>
				array [$group_r, $group_g, $group_b] "" "Color light"
				</writing>
				}
				""".formatted(delHash);

		String mismatchedSpanScript = validScript.replace("float $t2 = 0.0\narray $idx = [0-255]\narray $nms = [0-255]\nint $r = 0\nglobal string $rf = \"\"\nint $g = 0\nglobal string $gf = \"\"\nint $b = 0\nglobal string $bf = \"\"\n</variables>\n<sensors>\nsensor(\"s2\", 0, $idx, $t2)\n</sensors>\n<elements>\nlist(\"Red2\"",
				"float $t2 = 0.0\narray $idx = [0-10]\narray $nms = [0-10]\nint $r = 0\nglobal string $rf = \"\"\nint $g = 0\nglobal string $gf = \"\"\nint $b = 0\nglobal string $bf = \"\"\n</variables>\n<sensors>\nsensor(\"s2\", 0, $idx, $t2)\n</sensors>\n<elements>\nlist(\"Red2\"");

		try {
			// Mismatched list spans in sync group are rejected on save
			String badBody = new tools.jackson.databind.ObjectMapper().writeValueAsString(
					java.util.Map.of("fileName", "sync_group_test.fn", "content", mismatchedSpanScript));
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(badBody))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			// Valid sync group script passes save validation
			String okBody = new tools.jackson.databind.ObjectMapper().writeValueAsString(
					java.util.Map.of("fileName", "sync_group_test.fn", "content", validScript));
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(okBody))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			// Delegate login resolves 1 UI group item containing 3 synced RGB subItems with 256 options each
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, validScript);

			mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"ledStripLights\",\"password\":\"stripPass\",\"topic\":\"ledLights\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.delegate.items.length()").value(2))
					.andExpect(jsonPath("$.delegate.items[0].kind").value("group"))
					.andExpect(jsonPath("$.delegate.items[0].writable").value(false))
					.andExpect(jsonPath("$.delegate.items[0].label").value("Temperatures"))
					.andExpect(jsonPath("$.delegate.items[0].subItems.length()").value(2))
					.andExpect(jsonPath("$.delegate.items[0].subItems[0].unit").value("°C"))
					.andExpect(jsonPath("$.delegate.items[1].kind").value("group"))
					.andExpect(jsonPath("$.delegate.items[1].label").value("Color light"))
					.andExpect(jsonPath("$.delegate.items[1].subItems.length()").value(3))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].ref").value("$group_r"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].label").value("Прва група"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[1].label").value("Друга група"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].syncGroup").value(true))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].role").value("list_force"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].memberRefs[0]").value("$1$rf"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].memberRefs[1]").value("$2$rf"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].companionRefs[0]").value("$1$r"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].companionRefs[1]").value("$2$r"))
					.andExpect(jsonPath("$.delegate.items[1].subItems[0].options.length()").value(256));
		} finally {
			java.nio.file.Files.deleteIfExists(testSaveFile);
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
		}
	}

	@Test
	void apiBridgeConnectPushesCertsAndBrokerOverSelfSignedTls() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("SHARED"))) break;
			root = root.getParent();
		}
		java.nio.file.Path sharedDir = root.resolve("SHARED");
		boolean createdTempSharedCerts = false;
		if (!java.nio.file.Files.isRegularFile(sharedDir.resolve("ca.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.crt"))
				|| !java.nio.file.Files.isRegularFile(sharedDir.resolve("broker.key"))) {
			mockMvc.perform(post("/api/certs/create")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"commonName\":\"127.0.0.1\"}"))
					.andExpect(status().isOk());
			createdTempSharedCerts = true;
		}

		java.nio.file.Path tmpDir = java.nio.file.Files.createTempDirectory("fn-api-bridge-tls-test");
		java.nio.file.Path p12 = tmpDir.resolve("bridge.p12");
		com.sun.net.httpserver.HttpsServer httpsServer = null;
		java.util.List<String> brokerPayloads = new java.util.concurrent.CopyOnWriteArrayList<>();
		try {
			String keytool = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
			Process kp = new ProcessBuilder(
					keytool, "-genkeypair", "-alias", "bridge",
					"-keyalg", "RSA", "-keysize", "2048", "-validity", "30",
					"-dname", "CN=fn-api-bridge",
					"-storetype", "PKCS12", "-keystore", p12.toString(),
					"-storepass", "testpass", "-keypass", "testpass"
			).redirectErrorStream(true).start();
			org.junit.jupiter.api.Assertions.assertEquals(0, kp.waitFor());

			java.security.KeyStore ks = java.security.KeyStore.getInstance("PKCS12");
			try (java.io.InputStream is = java.nio.file.Files.newInputStream(p12)) {
				ks.load(is, "testpass".toCharArray());
			}
			javax.net.ssl.KeyManagerFactory kmf = javax.net.ssl.KeyManagerFactory.getInstance(
					javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm());
			kmf.init(ks, "testpass".toCharArray());
			javax.net.ssl.SSLContext serverCtx = javax.net.ssl.SSLContext.getInstance("TLS");
			serverCtx.init(kmf.getKeyManagers(), null, null);

			httpsServer = com.sun.net.httpserver.HttpsServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
			httpsServer.setHttpsConfigurator(new com.sun.net.httpserver.HttpsConfigurator(serverCtx));
			httpsServer.createContext("/api/admin/connect", ex -> {
				byte[] resp = "{\"ok\":true,\"status\":\"connected\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.createContext("/api/admin/certs", ex -> {
				byte[] resp = "{\"ok\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.createContext("/api/admin/broker", ex -> {
				brokerPayloads.add(new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
				byte[] resp = "{\"ok\":true,\"brokerConfigured\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.createContext("/api/admin/disconnect", ex -> {
				byte[] resp = "{\"ok\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
				ex.getResponseHeaders().add("Content-Type", "application/json");
				ex.sendResponseHeaders(200, resp.length);
				try (java.io.OutputStream os = ex.getResponseBody()) { os.write(resp); }
			});
			httpsServer.start();
			int port = httpsServer.getAddress().getPort();

			mockMvc.perform(post("/api/api-bridge/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"https://127.0.0.1:" + port + "\",\"username\":\"bridge_admin\",\"password\":\"secret\",\"brokerHost\":\"192.168.0.35\",\"brokerPort\":8883}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.connected").value(true))
					.andExpect(jsonPath("$.brokerHost").value("192.168.0.35"))
					.andExpect(jsonPath("$.brokerPort").value(8883));

			org.junit.jupiter.api.Assertions.assertEquals(1, brokerPayloads.size());
			org.junit.jupiter.api.Assertions.assertTrue(brokerPayloads.get(0).contains("192.168.0.35"));

			mockMvc.perform(get("/api/api-bridge/status").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.connected").value(true))
					.andExpect(jsonPath("$.brokerHost").value("192.168.0.35"));

			mockMvc.perform(post("/api/api-bridge/disconnect").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.connected").value(false));
		} finally {
			if (httpsServer != null) {
				httpsServer.stop(0);
			}
			java.nio.file.Files.deleteIfExists(p12);
			java.nio.file.Files.deleteIfExists(tmpDir);
			if (createdTempSharedCerts) {
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("ca.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.crt"));
				java.nio.file.Files.deleteIfExists(sharedDir.resolve("broker.key"));
			}
		}
	}

	@Test
	void saveScriptReportsRemoteAauRestartRequirementAndSkipsNonOperationalScripts() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);
		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize().getParent().getParent();
		java.nio.file.Path scriptsDir = root.resolve("AAU/script");
		java.nio.file.Path workingFn = scriptsDir.resolve("working.fn");
		java.nio.file.Path scriptFn = scriptsDir.resolve("script.fn");
		java.nio.file.Path aauModeFile = scriptsDir.resolve("localAAUconfigurations/aau-mode");
		java.nio.file.Path scratchFn = scriptsDir.resolve("scratch_aau_test.fn");

		String origWorking = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		String origScript = java.nio.file.Files.exists(scriptFn) ? java.nio.file.Files.readString(scriptFn) : null;
		String origMode = java.nio.file.Files.exists(aauModeFile) ? java.nio.file.Files.readString(aauModeFile) : null;

		MvcResult statusBefore = mockMvc.perform(get("/api/aau/status").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andReturn();
		boolean origRemote = statusBefore.getResponse().getContentAsString().contains("\"remoteAau\":true");

		String minimalScript = """
				1("Lamp","lamp",[MASTER]) {
				<variables>
				int $s0 = 0
				</variables>
				<sensors>
				</sensors>
				<elements>
				</elements>
				<programs>
				</programs>
				}
				""";

		try {
			mockMvc.perform(post("/api/aau/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteAau\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.remoteAau").value(true));

			// Operational script (working.fn) with remote AAU active must flag remoteAauRestartRequired=true
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(new tools.jackson.databind.ObjectMapper().writeValueAsString(
									java.util.Map.of("fileName", "working.fn", "content", minimalScript))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.operationalScript").value(true))
					.andExpect(jsonPath("$.remoteAau").value(true))
					.andExpect(jsonPath("$.localAauRestarted").value(false))
					.andExpect(jsonPath("$.remoteAauRestartRequired").value(true));

			// Non-operational scratch file must not require restarting remote AAU
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(new tools.jackson.databind.ObjectMapper().writeValueAsString(
									java.util.Map.of("fileName", "scratch_aau_test.fn", "content", minimalScript))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.operationalScript").value(false))
					.andExpect(jsonPath("$.remoteAauRestartRequired").value(false));
		} finally {
			java.nio.file.Files.deleteIfExists(scratchFn);
			if (origWorking != null) java.nio.file.Files.writeString(workingFn, origWorking);
			if (origScript != null) java.nio.file.Files.writeString(scriptFn, origScript);
			if (origMode != null) java.nio.file.Files.writeString(aauModeFile, origMode);
			mockMvc.perform(post("/api/aau/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteAau\":" + origRemote + "}"));
		}
	}

	@Test
	void visualization2dWidgetsLifecycleAndImageUpload() throws Exception {
		mockMvc.perform(get("/api/visualizations/2d"))
				.andExpect(status().isUnauthorized());

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize().getParent().getParent();
		java.nio.file.Path vizDir = root.resolve("AAU/script/visualizations");
		java.nio.file.Path widgetsFile = vizDir.resolve("widgets.json");
		String origWidgetsJson = java.nio.file.Files.exists(widgetsFile) ? java.nio.file.Files.readString(widgetsFile) : null;
		java.util.List<String> createdWidgetIds = new java.util.ArrayList<>();
		String uploadedFilename = null;

		try {
			// Reject unsupported file extensions
			MockMultipartFile badFile = new MockMultipartFile(
					"file", "bad.html", "text/html", "<script>alert(1)</script>".getBytes());
			mockMvc.perform(multipart("/api/visualizations/2d/upload-image").file(badFile).cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			// Upload valid PNG blueprint image
			MockMultipartFile pngFile = new MockMultipartFile(
					"file", "apartment-blueprint.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
			MvcResult uploadRes = mockMvc.perform(multipart("/api/visualizations/2d/upload-image").file(pngFile).cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.imageUrl").isNotEmpty())
					.andReturn();

			tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.ObjectMapper();
			java.util.Map<?, ?> uploadMap = mapper.readValue(uploadRes.getResponse().getContentAsString(), java.util.Map.class);
			String imageUrl = String.valueOf(uploadMap.get("imageUrl"));
			uploadedFilename = String.valueOf(uploadMap.get("filename"));

			// Fetch uploaded image back
			mockMvc.perform(get(imageUrl).cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Content-Type", "image/png"));

			// Create multiple 2D widgets (apartment blueprint + regional map)
			java.util.Map<String, Object> blueprintWidget = new java.util.LinkedHashMap<>();
			blueprintWidget.put("name", "Apartment Blueprint");
			blueprintWidget.put("description", "Living room temp + kitchen light");
			blueprintWidget.put("imageUrl", imageUrl);
			blueprintWidget.put("pinnedToDashboard", true);
			blueprintWidget.put("displaySize", "half");
			blueprintWidget.put("items", java.util.List.of(
					java.util.Map.of(
							"kind", "sensor",
							"label", "Living Room Temp",
							"nodeIndex", 1,
							"readingVar", "$res01",
							"unit", "°C",
							"x", 50.0,
							"y", 50.0
					),
					java.util.Map.of(
							"kind", "switch",
							"label", "Kitchen Light",
							"nodeIndex", 1,
							"readingVar", "$c1",
							"forceVar", "$f2",
							"onValue", "1",
							"offValue", "0",
							"x", 32.5,
							"y", 64.0
					)
			));

			MvcResult saveRes1 = mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(blueprintWidget)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.widget.name").value("Apartment Blueprint"))
					.andExpect(jsonPath("$.widget.pinnedToDashboard").value(true))
					.andExpect(jsonPath("$.widget.displaySize").value("half"))
					.andExpect(jsonPath("$.widget.items[0].readingVar").value("$res01"))
					.andExpect(jsonPath("$.widget.items[1].forceVar").value("$f2"))
					.andReturn();
			String id1 = String.valueOf(((java.util.Map<?, ?>) mapper.readValue(saveRes1.getResponse().getContentAsString(), java.util.Map.class).get("widget")).get("id"));
			createdWidgetIds.add(id1);

			java.util.Map<String, Object> regionWidget = new java.util.LinkedHashMap<>();
			regionWidget.put("name", "Building Floors");
			regionWidget.put("pinnedToDashboard", true);
			regionWidget.put("pages", java.util.List.of(
					java.util.Map.of(
							"name", "Penthouse",
							"imageUrl", imageUrl,
							"items", java.util.List.of(
									java.util.Map.of("kind", "node", "label", "Main Controller", "description", "Hallway box", "showNodeMeta", false, "nodeIndex", 1, "x", 20.0, "y", 30.0)
							)
					),
					java.util.Map.of(
							"name", "5th Floor",
							"imageUrl", imageUrl,
							"items", java.util.List.of(
									java.util.Map.of("kind", "sensor", "label", "", "nodeIndex", 2, "readingVar", "$res01", "x", 55.0, "y", 45.0)
							)
					)
			));

			MvcResult saveRes2 = mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(regionWidget)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.widget.name").value("Building Floors"))
					.andExpect(jsonPath("$.widget.pages[0].name").value("Penthouse"))
					.andExpect(jsonPath("$.widget.pages[0].items[0].label").value("Main Controller"))
					.andExpect(jsonPath("$.widget.pages[0].items[0].description").value("Hallway box"))
					.andExpect(jsonPath("$.widget.pages[0].items[0].showNodeMeta").value(false))
					.andExpect(jsonPath("$.widget.pages[1].name").value("5th Floor"))
					.andExpect(jsonPath("$.widget.pages[1].items[0].label").value(""))
					.andReturn();
			String id2 = String.valueOf(((java.util.Map<?, ?>) mapper.readValue(saveRes2.getResponse().getContentAsString(), java.util.Map.class).get("widget")).get("id"));
			createdWidgetIds.add(id2);

			// Pin toggle off and update displaySize to full
			mockMvc.perform(post("/api/visualizations/2d/" + id1 + "/pin")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pinned\":false,\"displaySize\":\"full\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widget.pinnedToDashboard").value(false))
					.andExpect(jsonPath("$.widget.displaySize").value("full"));

			mockMvc.perform(get("/api/visualizations/2d").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(content().string(containsString("Apartment Blueprint")))
					.andExpect(content().string(containsString("Building Floors")));
		} finally {
			for (String cid : createdWidgetIds) {
				mockMvc.perform(delete("/api/visualizations/2d/" + cid).cookie(tokenCookie));
			}
			if (uploadedFilename != null) {
				java.nio.file.Files.deleteIfExists(vizDir.resolve("images").resolve(uploadedFilename));
			}
			if (origWidgetsJson != null) {
				java.nio.file.Files.writeString(widgetsFile, origWidgetsJson);
			} else {
				java.nio.file.Files.deleteIfExists(widgetsFile);
			}
		}
	}

	@Test
	void delegateVisualLoginImagesAndForceVarOnlyWrite() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize().getParent().getParent();
		java.nio.file.Path vizDir = root.resolve("AAU/script/visualizations");
		java.nio.file.Path widgetsFile = vizDir.resolve("widgets.json");
		String origWidgetsJson = java.nio.file.Files.exists(widgetsFile) ? java.nio.file.Files.readString(widgetsFile) : null;
		java.util.List<String> createdWidgetIds = new java.util.ArrayList<>();
		String uploadedFilename = null;

		try {
			MockMultipartFile pngFile = new MockMultipartFile(
					"file", "penthouse.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
			MvcResult uploadRes = mockMvc.perform(multipart("/api/visualizations/2d/upload-image").file(pngFile).cookie(tokenCookie))
					.andExpect(status().isOk())
					.andReturn();

			tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.ObjectMapper();
			java.util.Map<?, ?> uploadMap = mapper.readValue(uploadRes.getResponse().getContentAsString(), java.util.Map.class);
			String imageUrl = String.valueOf(uploadMap.get("imageUrl"));
			uploadedFilename = String.valueOf(uploadMap.get("filename"));

			// 1. Widget with blank username/password -> nobody can log in
			java.util.Map<String, Object> lockedWidget = new java.util.LinkedHashMap<>();
			lockedWidget.put("name", "Locked Visual");
			lockedWidget.put("username", "");
			lockedWidget.put("password", "");
			lockedWidget.put("pages", java.util.List.of(
					java.util.Map.of("name", "Floor 1", "imageUrl", imageUrl, "items", java.util.List.of())
			));
			MvcResult lockedRes = mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(lockedWidget)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widget.hasPassword").value(false))
					.andReturn();
			String lockedId = String.valueOf(((java.util.Map<?, ?>) mapper.readValue(lockedRes.getResponse().getContentAsString(), java.util.Map.class).get("widget")).get("id"));
			createdWidgetIds.add(lockedId);

			mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Locked Visual\",\"username\":\"anyone\",\"password\":\"anything\"}"))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.ok").value(false));

			// 2. Multi-set widget with SHA-256 hashed credentials only
			String secretHash = java.util.HexFormat.of().formatHex(
					java.security.MessageDigest.getInstance("SHA-256")
							.digest("secret123".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
			String wrongHash = java.util.HexFormat.of().formatHex(
					java.security.MessageDigest.getInstance("SHA-256")
							.digest("wrong".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

			java.util.Map<String, Object> authWidget = new java.util.LinkedHashMap<>();
			authWidget.put("name", "Penthouse Suite");
			authWidget.put("username", "alice");
			authWidget.put("password", "secret123");
			authWidget.put("pages", java.util.List.of(
					java.util.Map.of(
							"name", "Penthouse",
							"imageUrl", imageUrl,
							"items", java.util.List.of(
									java.util.Map.of("kind", "sensor", "label", "Room Temp", "nodeIndex", 3, "readingVar", "$res01", "forceVar", "$e1", "x", 25.0, "y", 30.0),
									java.util.Map.of("kind", "signal", "label", "Hall Motion", "nodeIndex", 3, "readingVar", "$sig1", "forceVar", "$sigForce", "x", 35.0, "y", 30.0),
									java.util.Map.of("kind", "switch", "label", "Chandelier", "nodeIndex", 3, "readingVar", "$c2", "forceVar", "$f2", "onValue", "1", "offValue", "0", "x", 60.0, "y", 45.0)
							)
					),
					java.util.Map.of(
							"name", "5th Floor",
							"imageUrl", imageUrl,
							"items", java.util.List.of(
									java.util.Map.of("kind", "list", "elementType", "list", "label", "HVAC Mode", "nodeIndex", 3, "readingVar", "$l1", "forceVar", "$lf1", "x", 50.0, "y", 50.0),
									java.util.Map.of("kind", "trigger", "elementType", "trigger", "label", "Custom Text", "nodeIndex", 3, "readingVar", "$t1", "forceVar", "$ft1", "x", 70.0, "y", 50.0),
									java.util.Map.of(
											"kind", "group",
											"memberKind", "switch",
											"label", "All Hall Lights",
											"x", 20.0,
											"y", 75.0,
											"members", java.util.List.of(
													java.util.Map.of("kind", "switch", "label", "Hall 1", "nodeIndex", 4, "readingVar", "$c8", "forceVar", "$f8"),
													java.util.Map.of("kind", "switch", "label", "Hall 2", "nodeIndex", 5, "readingVar", "$c9", "forceVar", "$f9")
											)
									),
									java.util.Map.of(
											"kind", "array",
											"label", "Zone Controls",
											"x", 80.0,
											"y", 75.0,
											"members", java.util.List.of(
													java.util.Map.of(
															"kind", "group",
															"memberKind", "switch",
															"label", "Living Zone",
															"members", java.util.List.of(
																	java.util.Map.of("kind", "switch", "label", "Spot A", "nodeIndex", 6, "readingVar", "$c10", "forceVar", "$f10"),
																	java.util.Map.of("kind", "switch", "label", "Spot B", "nodeIndex", 7, "readingVar", "$c11", "forceVar", "$f11")
															)
													),
													java.util.Map.of("kind", "trigger", "elementType", "trigger", "label", "Scene Text", "nodeIndex", 6, "readingVar", "$t9", "forceVar", "$ft9"),
													java.util.Map.of("kind", "list", "elementType", "list", "label", "Zone Mode", "nodeIndex", 6, "readingVar", "$l9", "forceVar", "$lf9"),
													java.util.Map.of("kind", "sensor", "label", "Zone Temp", "nodeIndex", 6, "readingVar", "$res09", "forceVar", "$senF9"),
													java.util.Map.of("kind", "signal", "label", "Zone Motion", "nodeIndex", 6, "readingVar", "$sig9", "forceVar", "$sigF9")
											)
									)
							)
					)
			));

			// Submitting plain-text password must be rejected
			mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(authWidget)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false));

			authWidget.remove("password");
			authWidget.put("passwordHash", secretHash);

			MvcResult savedRes = mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(authWidget)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widget.username").value("alice"))
					.andExpect(jsonPath("$.widget.hasPassword").value(true))
					.andExpect(jsonPath("$.widget.passwordHashMasked").isNotEmpty())
					.andReturn();
			String savedBody = savedRes.getResponse().getContentAsString();
			org.junit.jupiter.api.Assertions.assertFalse(savedBody.contains("secret123"));
			org.junit.jupiter.api.Assertions.assertFalse(savedBody.contains(secretHash));

			@SuppressWarnings("unchecked")
			java.util.Map<String, Object> savedWidgetMap = (java.util.Map<String, Object>) mapper.readValue(savedBody, java.util.Map.class).get("widget");
			String authId = String.valueOf(savedWidgetMap.get("id"));
			createdWidgetIds.add(authId);

			// ForceVar policy unit checks: sensor/signal forceVar and control/readingVar must be denied; switch/trigger/list forceVar allowed
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$f2"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$lf1"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$ft1"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$c2"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$l1"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$t1"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$res01"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$e1"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$sig1"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 3, "$sigForce"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 2, "$f2"));
			// Nested Group & Array members forceVar policy checks
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 4, "$f8"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 5, "$f9"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$f10"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 7, "$f11"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$ft9"));
			org.junit.jupiter.api.Assertions.assertTrue(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$lf9"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 4, "$c8"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$t9"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$l9"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$senF9"));
			org.junit.jupiter.api.Assertions.assertFalse(DelegateVisualController.isForceVarAllowedInWidget(savedWidgetMap, 6, "$sigF9"));

			// Numeric range expansion & slider vs named-list classification checks
			java.util.List<String> range256 = DelegateVisualController.parseArrayTokens("[0-255]");
			org.junit.jupiter.api.Assertions.assertEquals(256, range256.size());
			org.junit.jupiter.api.Assertions.assertEquals("0", range256.get(0));
			org.junit.jupiter.api.Assertions.assertEquals("255", range256.get(255));

			java.util.Map<String, Object> sliderMeta = DelegateVisualController.buildListMetaEntry("$l1", "$lf1", "[0-255]", "[0-255]");
			org.junit.jupiter.api.Assertions.assertEquals(Boolean.TRUE, sliderMeta.get("isRangeList"));
			@SuppressWarnings("unchecked")
			java.util.List<java.util.Map<String, String>> sliderOpts = (java.util.List<java.util.Map<String, String>>) sliderMeta.get("options");
			org.junit.jupiter.api.Assertions.assertEquals(256, sliderOpts.size());

			java.util.Map<String, Object> namedMeta = DelegateVisualController.buildListMetaEntry("$l2", "$lf2", "[0, 1, 2]", "[\"off\", \"cooling\", \"heating\"]");
			org.junit.jupiter.api.Assertions.assertEquals(Boolean.FALSE, namedMeta.get("isRangeList"));
			@SuppressWarnings("unchecked")
			java.util.List<java.util.Map<String, String>> namedOpts = (java.util.List<java.util.Map<String, String>>) namedMeta.get("options");
			org.junit.jupiter.api.Assertions.assertEquals(3, namedOpts.size());
			org.junit.jupiter.api.Assertions.assertEquals("cooling", namedOpts.get(1).get("label"));
			org.junit.jupiter.api.Assertions.assertEquals("1", namedOpts.get(1).get("value"));

			// Plain-text login rejected; wrong hash rejected
			mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Penthouse Suite\",\"username\":\"alice\",\"password\":\"secret123\"}"))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Penthouse Suite\",\"username\":\"alice\",\"passwordHash\":\"" + wrongHash + "\"}"))
					.andExpect(status().isUnauthorized());

			// Valid delegate visual login with SHA-256 hash and no web cookie
			MvcResult vLoginRes = mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Penthouse Suite\",\"username\":\"alice\",\"passwordHash\":\"" + secretHash + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.visual.name").value("Penthouse Suite"))
					.andExpect(jsonPath("$.visual.pages.length()").value(2))
					.andReturn();
			String visualToken = String.valueOf(mapper.readValue(vLoginRes.getResponse().getContentAsString(), java.util.Map.class).get("token"));

			// Config & image access via bearer token (no web session cookie)
			mockMvc.perform(get("/api/delegate/visual/config")
							.header("Authorization", "Bearer " + visualToken))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.visual.pages[1].name").value("5th Floor"))
					.andExpect(jsonPath("$.visual.pages[1].items[2].kind").value("group"))
					.andExpect(jsonPath("$.visual.pages[1].items[2].members.length()").value(2))
					.andExpect(jsonPath("$.visual.pages[1].items[3].kind").value("array"))
					.andExpect(jsonPath("$.visual.pages[1].items[3].members[0].kind").value("group"))
					.andExpect(jsonPath("$.visual.pages[1].items[3].members[0].members.length()").value(2));

			mockMvc.perform(get("/api/delegate/visual/images/" + uploadedFilename)
							.header("Authorization", "Bearer " + visualToken))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Content-Type", "image/png"));

			// Attempting to write readingVar or sensor var must return 403 Forbidden
			mockMvc.perform(post("/api/delegate/visual/write")
							.header("Authorization", "Bearer " + visualToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"nodeIndex\":3,\"varName\":\"$c2\",\"value\":\"1\"}"))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.ok").value(false));

			mockMvc.perform(post("/api/delegate/visual/write")
							.header("Authorization", "Bearer " + visualToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"nodeIndex\":3,\"varName\":\"$res01\",\"value\":\"25\"}"))
					.andExpect(status().isForbidden());

			// Clearing credentials disables existing visual token immediately
			authWidget.put("id", authId);
			authWidget.put("username", "");
			authWidget.remove("passwordHash");
			authWidget.put("clearPassword", true);
			mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(authWidget)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widget.hasPassword").value(false));

			mockMvc.perform(get("/api/delegate/visual/config")
							.header("Authorization", "Bearer " + visualToken))
					.andExpect(status().isUnauthorized());
		} finally {
			for (String cid : createdWidgetIds) {
				mockMvc.perform(delete("/api/visualizations/2d/" + cid).cookie(tokenCookie));
			}
			if (uploadedFilename != null) {
				java.nio.file.Files.deleteIfExists(vizDir.resolve("images").resolve(uploadedFilename));
			}
			if (origWidgetsJson != null) {
				java.nio.file.Files.writeString(widgetsFile, origWidgetsJson);
			} else {
				java.nio.file.Files.deleteIfExists(widgetsFile);
			}
		}
	}

	@Test
	void telemetryIpTrackingDelegateFilterAndElementChangeEvents() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.header("X-Forwarded-For", "203.0.113.42, 10.0.0.1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		try {
			// Verify admin login IP address was captured
			mockMvc.perform(get("/api/monitor/records?search=203.0.113.42").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.records[0].typeName").value("Admin Logged In"))
					.andExpect(jsonPath("$.records[0].ipAddress").value("203.0.113.42"))
					.andExpect(jsonPath("$.records[0].subject").value("testadmin"));

			// Verify targets endpoint returns delegates and elements structure
			mockMvc.perform(get("/api/monitor/targets").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.trackAllDelegates").isBoolean())
					.andExpect(jsonPath("$.delegates").isArray())
					.andExpect(jsonPath("$.elements").isArray());

			// Save an element tracking rule and verify persistence
			mockMvc.perform(post("/api/monitor/targets")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"trackAllDelegates\":false,\"delegates\":[{\"targetKey\":\"delegate:12\",\"kind\":\"DELEGATE\",\"displayName\":\"Temperature control\",\"username\":\"\",\"enabled\":true}],\"elements\":[{\"elementKey\":\"node:1:switch:Pump\",\"nodeIndex\":1,\"nodeName\":\"Test Node\",\"elementKind\":\"switch\",\"elementName\":\"Pump\",\"hwIndex\":0,\"enabled\":true}]}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.trackAllDelegates").value(false));

			// Internal AAU element change event from localhost succeeds; non-localhost is blocked
			mockMvc.perform(post("/api/monitor/internal/event")
							.with(req -> { req.setRemoteAddr("198.51.100.7"); return req; })
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"typeName\":\"Element State Changed\",\"subject\":\"node:1 switch \\\"Pump\\\"\",\"value\":\"0 -> 1\",\"source\":\"AAU\"}"))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(post("/api/monitor/internal/event")
							.with(req -> { req.setRemoteAddr("127.0.0.1"); return req; })
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"typeName\":\"Element State Changed\",\"subject\":\"node:1 switch \\\"Pump\\\"\",\"value\":\"0 -> 1\",\"source\":\"AAU\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			mockMvc.perform(get("/api/monitor/records?search=Pump").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records[0].typeName").value("Element State Changed"))
					.andExpect(jsonPath("$.records[0].value").value("0 -> 1"));

			mockMvc.perform(get("/api/monitor/analytics?window=24h&bucket=auto").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.summary.totalMatching").isNumber())
					.andExpect(jsonPath("$.timeline").isArray())
					.andExpect(jsonPath("$.byEventType").isArray())
					.andExpect(jsonPath("$.byCategory").isArray())
					.andExpect(jsonPath("$.bySeverity").isArray())
					.andExpect(jsonPath("$.byActorIp").isArray())
					.andExpect(jsonPath("$.elementTransitions[0].numericValue").value(1.0));
		} finally {
			mockMvc.perform(post("/api/monitor/targets")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"trackAllDelegates\":true,\"delegates\":[],\"elements\":[{\"elementKey\":\"node:1:switch:Pump\",\"nodeIndex\":1,\"nodeName\":\"Test Node\",\"elementKind\":\"switch\",\"elementName\":\"Pump\",\"hwIndex\":0,\"enabled\":false}]}"))
					.andExpect(status().isOk());
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie))
					.andExpect(status().isOk());
		}
	}

	@Test
	void delegateWritingArraySensorIsReadOnlyAndRejectsWrites() throws Exception {
		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;

		String delHash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("panelPass".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String scriptWithArraySensor = """
				1("Kitchen", "kitchenNode", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $temp = 21.5
				float $standaloneSen = 40.0
				string $sig = ""
				int $c1 = 0
				string $f1 = ""
				int $c2 = 0
				string $f2 = ""
				</variables>
				<sensors>
				sensor("Kitchen Temp", 0, $e1, $temp)
				sensor("Outdoor Humidity", 1, $e1, $standaloneSen)
				signal("Door Signal", 2, $sig)
				</sensors>
				<elements>
				switch("Ceiling Light", 0, $c1, $f1)
				switch("Counter Light", 1, $c2, $f2)
				</elements>
				<programs>
				</programs>
				}
				2("Kitchen Panel", "kitchenPanel", [DELEGATE])
				{
				<meta>
				epoh=3
				username="kitchenUser"
				password="%s"
				</meta>
				<reading>
				$1$temp "°C" "Kitchen Temp"
				</reading>
				<writing>
				array [$1$f1, $1$f2, $1$temp, $1$sig] "" "Kitchen Panel"
				float $1$standaloneSen
				</writing>
				}
				""".formatted(delHash);

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, scriptWithArraySensor);

			MvcResult loginRes = mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"kitchenUser\",\"password\":\"panelPass\",\"topic\":\"kitchenPanel\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.delegate.items.length()").value(2))
					.andExpect(jsonPath("$.delegate.items[0].kind").value("group"))
					.andExpect(jsonPath("$.delegate.items[0].writable").value(true))
					.andExpect(jsonPath("$.delegate.items[0].subItems.length()").value(4))
					.andExpect(jsonPath("$.delegate.items[0].subItems[0].role").value("switch_force"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[0].writable").value(true))
					.andExpect(jsonPath("$.delegate.items[0].subItems[1].role").value("switch_force"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[1].writable").value(true))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].ref").value("$1$temp"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].kind").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].role").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].writable").value(false))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].unit").value("°C"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[2].label").value("Kitchen Temp"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[3].ref").value("$1$sig"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[3].kind").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[3].role").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[0].subItems[3].writable").value(false))
					.andExpect(jsonPath("$.delegate.items[0].subItems[3].label").value("Door Signal"))
					.andExpect(jsonPath("$.delegate.items[1].ref").value("$1$standaloneSen"))
					.andExpect(jsonPath("$.delegate.items[1].kind").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[1].role").value("sensor"))
					.andExpect(jsonPath("$.delegate.items[1].writable").value(false))
					.andExpect(jsonPath("$.delegate.items[1].label").value("Outdoor Humidity"))
					.andReturn();

			String delToken = tools.jackson.databind.json.JsonMapper.builder().build()
					.readTree(loginRes.getResponse().getContentAsString())
					.get("token").asText();

			mockMvc.perform(post("/api/delegate/write")
							.header("Authorization", "Bearer " + delToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"ref\":\"$1$temp\",\"value\":\"99.9\"}"))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.ok").value(false));

			mockMvc.perform(post("/api/delegate/write")
							.header("Authorization", "Bearer " + delToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"ref\":\"$1$sig\",\"value\":\"test\"}"))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.ok").value(false));

			mockMvc.perform(post("/api/delegate/write")
							.header("Authorization", "Bearer " + delToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"ref\":\"$1$standaloneSen\",\"value\":\"55.0\"}"))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.ok").value(false));
		} finally {
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
		}
	}

	@Test
	void userDashboardsStudioScopedAuthAnonymousAndWidgetsWorkEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashboardsJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		String delHash = java.util.HexFormat.of().formatHex(
				java.security.MessageDigest.getInstance("SHA-256")
						.digest("dpass".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		String testFn = """
				1("Room", "room1", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $temp = 22.0
				int $c1 = 0
				string $f1 = ""
				</variables>
				<sensors>
				sensor("Room Temp", 0, $e1, $temp)
				</sensors>
				<elements>
				switch("Fan", 0, $c1, $f1)
				</elements>
				<programs>
				</programs>
				}
				2("Room Panel", "roomDel", [DELEGATE])
				{
				<meta>
				epoh=3
				username="duser"
				password="%s"
				</meta>
				<reading>
				$1$temp "°C" "Room Temp"
				</reading>
				<writing>
				array [$1$f1, $1$temp] "" "Panel"
				</writing>
				}
				""".formatted(delHash);

		String uploadedImgFilename = null;
		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, testFn);

			// Studio requires admin auth
			mockMvc.perform(get("/api/user-dashboards"))
					.andExpect(status().isUnauthorized());
			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("User Dashboard Studio")));
			mockMvc.perform(get("/api/user-dashboards").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.delegates.length()").value(1));

			// Upload image in Studio
			byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
			MvcResult imgRes = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/user-dashboards/images/upload")
							.file(new org.springframework.mock.web.MockMultipartFile("file", "banner.png", "image/png", pngBytes))
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andReturn();
			uploadedImgFilename = tools.jackson.databind.json.JsonMapper.builder().build()
					.readTree(imgRes.getResponse().getContentAsString())
					.get("filename").asText();

			// Create protected dashboard /u/marko
			var mapper = new tools.jackson.databind.ObjectMapper();
			String protectedPayload = mapper.writeValueAsString(java.util.Map.of(
					"id", "ud_test_marko",
					"slug", "marko",
					"title", "Marko Ops",
					"username", "marko",
					"password", "markoPass123",
					"theme", java.util.Map.of("mode", "dark", "bgType", "gradient", "bannerImage", uploadedImgFilename),
					"widgets", java.util.List.of(
							java.util.Map.of("id", "w_del", "type", "delegate", "title", "Panel", "colSpan", 6, "config", java.util.Map.of("delegateIndex", 2)),
							java.util.Map.of("id", "w_ana", "type", "analytics", "title", "Plot", "colSpan", 6, "config", java.util.Map.of("chartRole", "timeline", "chartType", "bar", "theme", "ggplot2")),
							java.util.Map.of("id", "w_map", "type", "nodemap", "title", "Map", "colSpan", 12, "newRow", true, "config", java.util.Map.of("interactive", true)),
							java.util.Map.of("id", "w_clk", "type", "clock", "title", "Clock", "colSpan", 4, "newRow", true, "config", java.util.Map.of("format24h", true)),
							java.util.Map.of("id", "w_img", "type", "image", "title", "Banner", "colSpan", 8, "config", java.util.Map.of("imageSource", "ud", "filename", uploadedImgFilename))
					)
			));

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(protectedPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.dashboard.url").value("/u/marko"))
					.andExpect(jsonPath("$.dashboard.requiresAuth").value(true))
					.andExpect(jsonPath("$.dashboard.passwordHash").doesNotExist());

			// Public page /u/marko renders without admin auth
			mockMvc.perform(get("/u/marko"))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("udLoginForm")))
					.andExpect(content().string(containsString("/analytics-charts.js")));

			// Unauthenticated config hides widgets; scoped data endpoints return 401
			mockMvc.perform(get("/api/u/marko/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.requiresAuth").value(true))
					.andExpect(jsonPath("$.authenticated").value(false))
					.andExpect(jsonPath("$.widgets").doesNotExist());

			mockMvc.perform(get("/api/u/marko/analytics")).andExpect(status().isUnauthorized());
			mockMvc.perform(get("/api/u/marko/nodemap")).andExpect(status().isUnauthorized());
			mockMvc.perform(post("/api/u/marko/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_del\",\"ref\":\"$1$f1\",\"value\":\"1\"}"))
					.andExpect(status().isUnauthorized());

			// Wrong login rejected; valid login returns scoped token + widgets (sensor remains read-only)
			mockMvc.perform(post("/api/u/marko/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"marko\",\"password\":\"wrong\"}"))
					.andExpect(status().isUnauthorized());

			MvcResult uLoginRes = mockMvc.perform(post("/api/u/marko/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"marko\",\"password\":\"markoPass123\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.dashboard.widgets.length()").value(5))
					.andExpect(jsonPath("$.dashboard.widgets[0].delegate.items[0].subItems[1].writable").value(false))
					.andReturn();

			String uToken = tools.jackson.databind.json.JsonMapper.builder().build()
					.readTree(uLoginRes.getResponse().getContentAsString())
					.get("token").asText();

			mockMvc.perform(get("/api/u/marko/analytics").header("Authorization", "Bearer " + uToken))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			mockMvc.perform(get("/api/u/marko/nodemap").header("Authorization", "Bearer " + uToken))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.nodes.length()").value(2));

			mockMvc.perform(get("/api/u/marko/images/ud/" + uploadedImgFilename).header("Authorization", "Bearer " + uToken))
					.andExpect(status().isOk());

			// Attempting to write read-only sensor through user dashboard returns 403
			mockMvc.perform(post("/api/u/marko/write")
							.header("Authorization", "Bearer " + uToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_del\",\"ref\":\"$1$temp\",\"value\":\"99\"}"))
					.andExpect(status().isForbidden());

			// Create anonymous dashboard /u/publicwall (no credentials)
			String anonPayload = mapper.writeValueAsString(java.util.Map.of(
					"id", "ud_test_public",
					"slug", "publicwall",
					"title", "Public Wall",
					"username", "",
					"password", "",
					"widgets", java.util.List.of(
							java.util.Map.of("id", "w_pub_ana", "type", "analytics", "title", "Live Plot", "colSpan", 12, "config", java.util.Map.of("chartRole", "distribution"))
					)
			));

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(anonPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.requiresAuth").value(false));

			mockMvc.perform(get("/api/u/publicwall/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.requiresAuth").value(false))
					.andExpect(jsonPath("$.authenticated").value(true))
					.andExpect(jsonPath("$.widgets.length()").value(1));

			// Public wall has analytics but NOT nodemap
			mockMvc.perform(get("/api/u/publicwall/analytics"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));
			mockMvc.perform(get("/api/u/publicwall/nodemap"))
					.andExpect(status().isForbidden());
		} finally {
			if (uploadedImgFilename != null) {
				mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/user-dashboards/images/" + uploadedImgFilename)
						.cookie(tokenCookie));
			}
			if (origDashboardsJson != null) {
				java.nio.file.Files.writeString(dashFile, origDashboardsJson);
			} else {
				java.nio.file.Files.deleteIfExists(dashFile);
			}
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void multiUserDelegateVisualDashboardMonitoringAndOverride() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		java.nio.file.Path vizFile = root.resolve("AAU/script/visualizations/widgets.json");
		String origVizJson = java.nio.file.Files.exists(vizFile) ? java.nio.file.Files.readString(vizFile) : null;
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		var sha = java.security.MessageDigest.getInstance("SHA-256");
		String hDel1 = java.util.HexFormat.of().formatHex(sha.digest("pDel1".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		sha.reset();
		String hAliceDel = java.util.HexFormat.of().formatHex(sha.digest("pAliceDel".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		sha.reset();
		String hBobDel = java.util.HexFormat.of().formatHex(sha.digest("pBobDel".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		sha.reset();
		String hViz1 = java.util.HexFormat.of().formatHex(sha.digest("pViz1".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		sha.reset();
		String hAliceViz = java.util.HexFormat.of().formatHex(sha.digest("pAliceViz".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String script = """
				1("Room", "roomTopic", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $temp = 21.0
				int $c1 = 0
				global string $f1 = ""
				</variables>
				<sensors>
				sensor("Temp", 0, $e1, $temp)
				</sensors>
				<elements>
				switch("Light", 0, $c1, $f1)
				</elements>
				<programs>
				</programs>
				}
				2("Multi Delegate", "multiDel", [DELEGATE])
				{
				<meta>
				epoh=3
				user "delPrimary" "%s"
				user "aliceDel" "%s"
				user "bobDel" "%s"
				</meta>
				<reading>
				$1$temp "°C" "Temp"
				</reading>
				<writing>
				string $1$f1
				</writing>
				}
				""".formatted(hDel1, hAliceDel, hBobDel);

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, script);

			// Create multi-user 2D visual
			var mapper = new tools.jackson.databind.ObjectMapper();
			String vizBody = mapper.writeValueAsString(java.util.Map.of(
					"id", "viz_multi_1",
					"name", "Multi Floorplan",
					"username", "vizPrimary",
					"passwordHash", hViz1,
					"users", java.util.List.of(
							java.util.Map.of("username", "aliceViz", "passwordHash", hAliceViz)
					),
					"items", java.util.List.of(
							java.util.Map.of("id", "it1", "kind", "switch", "label", "Light", "nodeIndex", 1, "readingVar", "$c1", "forceVar", "$f1", "x", 20, "y", 20)
					)
			));
			mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(vizBody))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widget.users[0].username").value("aliceViz"))
					.andExpect(jsonPath("$.widget.users[0].hasPassword").value(true));

			// Create multi-user User Dashboard embedding both the credential-protected Delegate and 2D Visual
			String dashBody = mapper.writeValueAsString(java.util.Map.of(
					"id", "ud_multi_ops",
					"slug", "ops",
					"title", "Multi Ops",
					"username", "dashPrimary",
					"password", "pDash1",
					"users", java.util.List.of(
							java.util.Map.of("username", "aliceDash", "password", "pAliceDash")
					),
					"widgets", java.util.List.of(
							java.util.Map.of("id", "wd1", "type", "delegate", "title", "Del", "colSpan", 6, "config", java.util.Map.of("delegateIndex", 2)),
							java.util.Map.of("id", "wv1", "type", "viz2d", "title", "Viz", "colSpan", 6, "config", java.util.Map.of("vizWidgetId", "viz_multi_1"))
					)
			));
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(dashBody))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.users[0].username").value("aliceDash"));

			// Verify Telemetry targets list all users for DELEGATE, VISUAL_2D, and USER_DASHBOARD
			mockMvc.perform(get("/api/monitor/targets").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.delegates[?(@.targetKey=='delegate:2')].users[0]").value("delPrimary"))
					.andExpect(jsonPath("$.delegates[?(@.targetKey=='delegate:2')].users[1]").value("aliceDel"))
					.andExpect(jsonPath("$.delegates[?(@.targetKey=='delegate:2')].users[2]").value("bobDel"))
					.andExpect(jsonPath("$.delegates[?(@.targetKey=='visual:viz_multi_1')].users[1]").value("aliceViz"))
					.andExpect(jsonPath("$.delegates[?(@.targetKey=='dashboard:ud_multi_ops')].users[1]").value("aliceDash"));

			// 1. Multiple users log into same Delegate & are strictly tracked separately
			MvcResult delAlice = mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"aliceDel\",\"password\":\"pAliceDel\",\"topic\":\"multiDel\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.username").value("aliceDel"))
					.andReturn();
			String aliceDelTok = tools.jackson.databind.json.JsonMapper.builder().build()
					.readTree(delAlice.getResponse().getContentAsString()).get("token").asText();

			mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"bobDel\",\"password\":\"pBobDel\",\"topic\":\"multiDel\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.username").value("bobDel"));

			// Delegate token & user credentials cannot access admin UI/APIs
			mockMvc.perform(get("/api/user-dashboards").header("Authorization", "Bearer " + aliceDelTok))
					.andExpect(status().isUnauthorized());
			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"aliceDel\",\"password\":\"pAliceDel\"}"))
					.andExpect(status().isUnauthorized());

			// 2. Multiple users log into same 2D Visual
			mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Multi Floorplan\",\"username\":\"aliceViz\",\"passwordHash\":\"" + hAliceViz + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.token").isNotEmpty());

			// 3. Dashboard user overrides embedded Delegate and 2D Visual credentials in a single login
			MvcResult dashAliceRes = mockMvc.perform(post("/api/u/ops/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"aliceDash\",\"password\":\"pAliceDash\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.username").value("aliceDash"))
					.andExpect(jsonPath("$.dashboard.widgets[0].delegate.index").value(2))
					.andExpect(jsonPath("$.dashboard.widgets[1].viz2d.id").value("viz_multi_1"))
					.andReturn();
			String dashTok = tools.jackson.databind.json.JsonMapper.builder().build()
					.readTree(dashAliceRes.getResponse().getContentAsString()).get("token").asText();

			// Dashboard user token cannot touch admin endpoints
			mockMvc.perform(get("/api/user-dashboards").header("Authorization", "Bearer " + dashTok))
					.andExpect(status().isUnauthorized());

			// Confirm monitor recorded distinct subjects for aliceDel, bobDel, aliceViz, and aliceDash
			mockMvc.perform(get("/api/monitor/records?search=aliceDel").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records[0].subject").value("aliceDel"));
			mockMvc.perform(get("/api/monitor/records?search=bobDel").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records[0].subject").value("bobDel"));
			mockMvc.perform(get("/api/monitor/records?search=aliceViz").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records[0].subject").value("aliceViz"));
			mockMvc.perform(get("/api/monitor/records?search=aliceDash").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records[0].subject").value("aliceDash"));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			if (origVizJson != null) java.nio.file.Files.writeString(vizFile, origVizJson);
			else java.nio.file.Files.deleteIfExists(vizFile);
			if (origWorkingFn != null) java.nio.file.Files.writeString(workingFn, origWorkingFn);
			else java.nio.file.Files.deleteIfExists(workingFn);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void numpadsPhaseDelegateVisualAndDashboardOverrideEndToEnd() throws Exception {
		// Unauthenticated access to admin numpad studio is blocked
		mockMvc.perform(get("/api/numpads")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/numpads.html")).andExpect(status().is3xxRedirection());

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		java.nio.file.Path vizFile = root.resolve("AAU/script/visualizations/widgets.json");
		String origVizJson = java.nio.file.Files.exists(vizFile) ? java.nio.file.Files.readString(vizFile) : null;
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;
		java.nio.file.Path numpadFile = root.resolve("AAU/script/numpads/numpads.json");
		String origNumpadJson = java.nio.file.Files.exists(numpadFile) ? java.nio.file.Files.readString(numpadFile) : null;

		var sha = java.security.MessageDigest.getInstance("SHA-256");
		String hDel = java.util.HexFormat.of().formatHex(sha.digest("delSecret".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		sha.reset();
		String hViz = java.util.HexFormat.of().formatHex(sha.digest("vizSecret".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String script = """
				1("Hallway", "hallTopic", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $temp = 22.0
				int $c1 = 0
				global string $f1 = ""
				int $nightPhase = 0
				</variables>
				<sensors>
				sensor("Temp", 0, $e1, $temp)
				</sensors>
				<elements>
				switch("Gate", 0, $c1, $f1)
				</elements>
				<programs>
				$nightPhase = phase(
				    $f1 = "0"
				)
				</programs>
				}
				2("Gate Delegate", "gateDel", [DELEGATE])
				{
				<meta>
				epoh=3
				user "gateUser" "%s"
				</meta>
				<reading>
				$1$temp "°C" "Temp"
				</reading>
				<writing>
				string $1$f1
				</writing>
				}
				""".formatted(hDel);

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, script);

			var mapper = new tools.jackson.databind.ObjectMapper();

			// Create credential-protected 2D visual and User Dashboard
			mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "viz_np_1",
									"name", "Numpad Viz",
									"username", "vizUser",
									"passwordHash", hViz,
									"items", java.util.List.of(
											java.util.Map.of("id", "i1", "kind", "switch", "label", "Gate", "nodeIndex", 1, "readingVar", "$c1", "forceVar", "$f1", "x", 15, "y", 15)
									)
							))))
					.andExpect(status().isOk());

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "ud_np_1",
									"slug", "npdash",
									"title", "Numpad Protected Ops",
									"username", "dashUser",
									"password", "dashSecret",
									"widgets", java.util.List.of(
											java.util.Map.of("id", "w1", "type", "delegate", "title", "Gate Del", "colSpan", 6, "config", java.util.Map.of("delegateIndex", 2))
									)
							))))
					.andExpect(status().isOk());

			// 1. Create Phase Numpad
			mockMvc.perform(post("/api/numpads")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "np_phase_1",
									"name", "Night Phase Keypad",
									"pin", "1111",
									"errorMessage", "Bad phase PIN!",
									"successMessage", "Night routine running",
									"targetType", "phase",
									"phaseNodeIndex", 1,
									"phaseVar", "$nightPhase"
							))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.numpad.hasPin").value(true));

			// 2. Create Delegate Numpad (overrides gateUser credentials)
			mockMvc.perform(post("/api/numpads")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "np_del_1",
									"name", "Gate Delegate Keypad",
									"pin", "2222",
									"errorMessage", "Wrong gate code",
									"targetType", "delegate",
									"delegateIndex", 2
							))))
					.andExpect(status().isOk());

			// 3. Create 2D Visual Numpad (overrides vizUser credentials)
			mockMvc.perform(post("/api/numpads")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "np_viz_1",
									"name", "Floorplan Keypad",
									"pin", "3333",
									"errorMessage", "Wrong floorplan code",
									"targetType", "viz2d",
									"vizWidgetId", "viz_np_1"
							))))
					.andExpect(status().isOk());

			// 4. Create User Dashboard Numpad (overrides dashUser credentials)
			mockMvc.perform(post("/api/numpads")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(java.util.Map.of(
									"id", "np_dash_1",
									"name", "Dashboard Keypad",
									"pin", "4444",
									"errorMessage", "Wrong dashboard PIN!",
									"targetType", "dashboard",
									"dashboardId", "ud_np_1"
							))))
					.andExpect(status().isOk());

			// Studio lists detected phase + all 4 numpads without leaking pinHash
			mockMvc.perform(get("/api/numpads").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.phases[0].varName").value("$nightPhase"))
					.andExpect(jsonPath("$.numpads[?(@.id=='np_phase_1')].pinHash").isEmpty());

			// Wrong PIN returns custom error message (401)
			mockMvc.perform(post("/api/numpads/public/np_phase_1/unlock")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pin\":\"9999\"}"))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.error").value("Bad phase PIN!"));

			// Correct Phase PIN executes writeVar(1, $nightPhase, 1)
			mockMvc.perform(post("/api/numpads/public/np_phase_1/unlock")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pin\":\"1111\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.targetType").value("phase"))
					.andExpect(jsonPath("$.command").value("writeVar(1, $nightPhase, 1)"))
					.andExpect(jsonPath("$.message").value("Night routine running"));

			// Public resolve by name works for DelegateAndroid
			mockMvc.perform(get("/api/numpads/public/resolve").param("query", "Gate Delegate Keypad"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.numpad.id").value("np_del_1"))
					.andExpect(jsonPath("$.numpad.targetType").value("delegate"));

			// Delegate Numpad unlocks credential-protected delegate without delegate password
			MvcResult delUnlock = mockMvc.perform(post("/api/numpads/public/np_del_1/unlock")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pin\":\"2222\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.delegate.index").value(2))
					.andReturn();
			String delTok = mapper.readTree(delUnlock.getResponse().getContentAsString()).get("token").asText();
			mockMvc.perform(get("/api/delegate/config").header("Authorization", "Bearer " + delTok))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.delegate.topic").value("gateDel"));

			// 2D Visual Numpad unlocks credential-protected visual without visual password
			MvcResult vizUnlock = mockMvc.perform(post("/api/numpads/public/np_viz_1/unlock")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pin\":\"3333\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.visual.id").value("viz_np_1"))
					.andReturn();
			String vizTok = mapper.readTree(vizUnlock.getResponse().getContentAsString()).get("token").asText();
			mockMvc.perform(get("/api/delegate/visual/config").header("Authorization", "Bearer " + vizTok))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.visual.name").value("Numpad Viz"));

			// Web /u/npdash exposes numpad authMode and rejects username/password login (Numpad override!)
			mockMvc.perform(get("/api/u/npdash/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.requiresAuth").value(true))
					.andExpect(jsonPath("$.authenticated").value(false))
					.andExpect(jsonPath("$.authMode").value("numpad"))
					.andExpect(jsonPath("$.numpadId").value("np_dash_1"));
			mockMvc.perform(post("/api/u/npdash/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"dashUser\",\"password\":\"dashSecret\"}"))
					.andExpect(status().isForbidden());

			// Correct Dashboard Numpad PIN unlocks /u/npdash & embedded Delegate without dashboard credentials
			MvcResult dashUnlock = mockMvc.perform(post("/api/numpads/public/np_dash_1/unlock")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"pin\":\"4444\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.slug").value("npdash"))
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.dashboard.widgets[0].delegate.index").value(2))
					.andReturn();
			String dashTok = mapper.readTree(dashUnlock.getResponse().getContentAsString()).get("token").asText();
			mockMvc.perform(get("/api/u/npdash/config").header("Authorization", "Bearer " + dashTok))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.authenticated").value(true));

			// Numpad token cannot access admin APIs
			mockMvc.perform(get("/api/numpads").header("Authorization", "Bearer " + dashTok))
					.andExpect(status().isUnauthorized());

			// Telemetry recorded numpad unlock events
			mockMvc.perform(get("/api/monitor/records?search=Numpad").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.records").isNotEmpty());
		} finally {
			if (origNumpadJson != null) java.nio.file.Files.writeString(numpadFile, origNumpadJson);
			else java.nio.file.Files.deleteIfExists(numpadFile);
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			if (origVizJson != null) java.nio.file.Files.writeString(vizFile, origVizJson);
			else java.nio.file.Files.deleteIfExists(vizFile);
			if (origWorkingFn != null) java.nio.file.Files.writeString(workingFn, origWorkingFn);
			else java.nio.file.Files.deleteIfExists(workingFn);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void simplifiedAnalyticsCatalogElementAndAdminIpFilteringEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}")
						.header("X-Forwarded-For", "10.0.0.55"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		var sha = java.security.MessageDigest.getInstance("SHA-256");
		String hDel = java.util.HexFormat.of().formatHex(sha.digest("pDel".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

		String script = """
				1("Garden", "gardenTopic", [MASTER])
				{
				<variables>
				int $e1 = 5
				float $hum = 50.0
				int $c1 = 0
				global string $f1 = ""
				</variables>
				<sensors>
				sensor("Humidity", 0, $e1, $hum)
				</sensors>
				<elements>
				switch("Sprinkler", 0, $c1, $f1)
				</elements>
				<programs>
				</programs>
				}
				2("Garden Delegate", "gardenDel", [DELEGATE])
				{
				<meta>
				epoh=3
				user "gardener" "%s"
				</meta>
				<reading>
				$1$hum "%%" "Humidity"
				</reading>
				<writing>
				string $1$f1
				</writing>
				}
				""".formatted(hDel);

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, script);

			var mapper = new tools.jackson.databind.ObjectMapper();
			String dashBody = mapper.writeValueAsString(java.util.Map.of(
					"id", "ud_cat_1",
					"slug", "gardenops",
					"title", "Garden Ops",
					"widgets", java.util.List.of(
							java.util.Map.of(
									"id", "wa1",
									"type", "analytics",
									"title", "Non-Admin IP Stripped",
									"colSpan", 6,
									"config", java.util.Map.of(
											"trackMode", "user",
											"subject", "gardener",
											"isAdminFilter", false,
											"ipAddress", "10.0.0.99",
											"chartType", "bar",
											"window", "24h"
									)
							),
							java.util.Map.of(
									"id", "wa2",
									"type", "analytics",
									"title", "Admin IP Kept",
									"colSpan", 6,
									"config", java.util.Map.of(
											"trackMode", "user",
											"subject", "testadmin",
											"isAdminFilter", true,
											"ipAddress", "10.0.0.55",
											"chartType", "bar",
											"window", "24h"
									)
							)
					)
			));

			// Save verifies IP filter is stripped when isAdminFilter=false and kept when isAdminFilter=true
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(dashBody))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.widgets[0].config.ipAddress").value(""))
					.andExpect(jsonPath("$.dashboard.widgets[1].config.ipAddress").value("10.0.0.55"));

			// Studio response includes structured catalog: Main Administrator, gardener delegate user, switches & sensors
			mockMvc.perform(get("/api/user-dashboards").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.analyticsCatalog.adminUsername").value("testadmin"))
					.andExpect(jsonPath("$.analyticsCatalog.users[?(@.value=='testadmin')].isAdmin").value(true))
					.andExpect(jsonPath("$.analyticsCatalog.users[?(@.value=='gardener')].role").value("delegate"))
					.andExpect(jsonPath("$.analyticsCatalog.elements[?(@.elementName=='Sprinkler')].value").value("node:1 switch \"Sprinkler\""))
					.andExpect(jsonPath("$.analyticsCatalog.elements[?(@.elementName=='Humidity')].value").value("node:1 sensor \"Humidity\""));

			// Emit element transition and delegate login events
			mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"gardener\",\"password\":\"pDel\",\"topic\":\"gardenDel\"}"))
					.andExpect(status().isOk());

			mockMvc.perform(post("/api/monitor/internal/event")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"typeName\":\"Element State Changed\",\"subject\":\"node:1 switch \\\"Sprinkler\\\"\",\"value\":\"0 -> 1\"}"))
					.andExpect(status().isOk());

			// Filter analytics strictly by element
			mockMvc.perform(get("/api/monitor/analytics")
							.param("elementFilter", "node:1 switch \"Sprinkler\"")
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.elementTransitions[0].element").value("node:1 switch \"Sprinkler\""))
					.andExpect(jsonPath("$.elementTransitions[0].newValue").value("1"));

			// Filter analytics strictly by delegate target
			mockMvc.perform(get("/api/monitor/analytics")
							.param("targetFilter", "delegate:2")
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.byActorIp[0].subject").value("gardener"));

			// Filter analytics strictly by Main Administrator + IP
			mockMvc.perform(get("/api/monitor/analytics")
							.param("subject", "testadmin")
							.param("ipAddress", "10.0.0.55")
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.byEventType[?(@.typeName=='Admin Logged In')]").isNotEmpty());
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			if (origWorkingFn != null) java.nio.file.Files.writeString(workingFn, origWorkingFn);
			else java.nio.file.Files.deleteIfExists(workingFn);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardBannerDimensionsLightThemeAndBrightGgplotThemePersist() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		try {
			// 1. Minimal save verifies Clean Frost Light default, banner removal, and typography defaults
			String minimalPayload = """
					{
					  "name": "Minimal Light Dash",
					  "slug": "minimal-light-test",
					  "widgets": [
					    {
					      "type": "image",
					      "title": "Sample Image Widget",
					      "config": {
					        "imageRole": "banner",
					        "filename": "photo.png"
					      }
					    }
					  ]
					}
					""";

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(minimalPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.theme.mode").value("light"))
					.andExpect(jsonPath("$.dashboard.theme.bgType").value("gradient"))
					.andExpect(jsonPath("$.dashboard.theme.bgColor").value("#f1f5f9"))
					.andExpect(jsonPath("$.dashboard.theme.bgOverlayOpacity").value(0.0))
					.andExpect(jsonPath("$.dashboard.theme.bannerImage").doesNotExist())
					.andExpect(jsonPath("$.dashboard.theme.bannerHeightPx").doesNotExist())
					.andExpect(jsonPath("$.dashboard.theme.fontFamily").value("system"))
					.andExpect(jsonPath("$.dashboard.theme.fontSizePx").value(14))
					.andExpect(jsonPath("$.dashboard.theme.fontColor").value(""))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.imageRole").value("custom"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.imageHeightPx").value(180));

			// 2. Explicit Cyber Dark Glass style, typography, clock, AI toggle & photo dimensions persist
			String customPayload = """
					{
					  "name": "Cyber Glass Ops Dash",
					  "title": "Greenhouse Ops",
					  "slug": "custom-cyber-test",
					  "theme": {
					    "mode": "cyber_dark",
					    "bgType": "gradient",
					    "fontFamily": "serif",
					    "fontSizePx": 18,
					    "fontColor": "#38bdf8",
					    "showBannerClock": true,
					    "bannerClockStyle": "pill",
					    "bannerClock24h": false,
					    "bannerClockSeconds": false,
					    "bannerClockDate": true,
					    "bannerClockTz": "Europe/Belgrade",
					    "showAiAssistant": true
					  },
					  "widgets": [
					    {
					      "type": "image",
					      "title": "Hero Logo",
					      "config": {
					        "imageRole": "photo",
					        "filename": "logo.png",
					        "imageWidthPx": 240,
					        "imageHeightPx": 110
					      }
					    },
					    {
					      "type": "analytics",
					      "title": "Multi-Plot Telemetry",
					      "config": {
					        "plotsLayout": "grid",
					        "plots": [
					          {
					            "dataset": "element_values",
					            "chartType": "line",
					            "theme": "ggplot2",
					            "range": "24h"
					          },
					          {
					            "dataset": "events",
					            "chartType": "bar",
					            "theme": "quartz",
					            "range": "24h"
					          }
					        ]
					      }
					    }
					  ]
					}
					""";

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(customPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.title").value("Greenhouse Ops"))
					.andExpect(jsonPath("$.dashboard.theme.mode").value("cyber_dark"))
					.andExpect(jsonPath("$.dashboard.theme.fontFamily").value("serif"))
					.andExpect(jsonPath("$.dashboard.theme.fontSizePx").value(18))
					.andExpect(jsonPath("$.dashboard.theme.fontColor").value("#38bdf8"))
					.andExpect(jsonPath("$.dashboard.theme.showBannerClock").value(true))
					.andExpect(jsonPath("$.dashboard.theme.bannerClockStyle").value("pill"))
					.andExpect(jsonPath("$.dashboard.theme.bannerClock24h").value(false))
					.andExpect(jsonPath("$.dashboard.theme.bannerClockSeconds").value(false))
					.andExpect(jsonPath("$.dashboard.theme.bannerClockDate").value(true))
					.andExpect(jsonPath("$.dashboard.theme.bannerClockTz").value("Europe/Belgrade"))
					.andExpect(jsonPath("$.dashboard.theme.showAiAssistant").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.imageWidthPx").value(240))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.imageHeightPx").value(110))
					.andExpect(jsonPath("$.dashboard.widgets[1].config.plotsLayout").value("grid"))
					.andExpect(jsonPath("$.dashboard.widgets[1].config.plots.length()").value(2));

			mockMvc.perform(get("/api/u/minimal-light-test/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.theme.mode").value("light"))
					.andExpect(jsonPath("$.activeNodeCount").isNumber())
					.andExpect(jsonPath("$.theme.fontFamily").value("system"))
					.andExpect(jsonPath("$.theme.fontSizePx").value(14))
					.andExpect(jsonPath("$.theme.showBannerClock").value(false))
					.andExpect(jsonPath("$.theme.showAiAssistant").value(false))
					.andExpect(jsonPath("$.widgets[0].config.imageHeightPx").value(180));

			mockMvc.perform(get("/api/u/custom-cyber-test/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.title").value("Greenhouse Ops"))
					.andExpect(jsonPath("$.theme.mode").value("cyber_dark"))
					.andExpect(jsonPath("$.theme.fontFamily").value("serif"))
					.andExpect(jsonPath("$.theme.fontSizePx").value(18))
					.andExpect(jsonPath("$.theme.fontColor").value("#38bdf8"))
					.andExpect(jsonPath("$.theme.showBannerClock").value(true))
					.andExpect(jsonPath("$.theme.bannerClockStyle").value("pill"))
					.andExpect(jsonPath("$.theme.showAiAssistant").value(true))
					.andExpect(jsonPath("$.widgets[1].config.plotsLayout").value("grid"))
					.andExpect(jsonPath("$.widgets[1].config.plots.length()").value(2));

			// 3. Static JS/HTML assets ship full-width header, side-padded central shell, multiple styles, centered plots, no banner images, and both light/dark chart themes
			mockMvc.perform(get("/analytics-charts.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("#2f81f7")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("#f2f6fc")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("cyber_glass")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("isDarkDash || key === \"dark\"")));

			mockMvc.perform(get("/user-dashboard-view.html"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"udTopHeader\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-dark-glass")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("--ud-font-family")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("--ud-font-color")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("justify-content: center")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-top-header::after")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-panel-card::before")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-toggle-switch")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-charts-wrap")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("window.__fnDisableWebAi = true")))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("ud-top-banner-item"))))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("udLivePill"))))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("udHeaderCard"))));

			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"stylePresetGrid\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"btnQuickBgPicker\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"bgImageThumbGrid\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"selFontFamily\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"rngFontSizePx\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"inpFontColor\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"chkShowBannerClock\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"chkShowAiAssistant\"")))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("data-wtype=\"image\""))))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("selBannerImage"))))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("inpBannerHeightPx"))))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("data-wtype=\"clock\""))));

			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("STYLE_PRESETS")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("btnAddPlotToCard")));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardAnalyticTableModesAndScopedQueriesWorkEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		try {
			// Seed telemetry records: delegate login, user command, switch ON/OFF transitions, and signal value change
			String[] events = new String[] {
					"{\"typeName\":\"User Access Delegate\",\"subject\":\"alice\",\"value\":\"delegate=\\\"Greenhouse\\\" (node=4, topic=\\\"gh\\\"), user=\\\"alice\\\"\",\"source\":\"DELEGATE_ANDROID\",\"ipAddress\":\"10.0.0.14\"}",
					"{\"typeName\":\"Delegate Command Executed\",\"subject\":\"alice\",\"value\":\"delegate=\\\"Greenhouse\\\" (node=4), user=\\\"alice\\\", cmd=#4.$valve=1\",\"source\":\"DELEGATE_ANDROID\",\"ipAddress\":\"10.0.0.14\"}",
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:4 switch \\\"Pump\\\"\",\"value\":\"0 -> 1\",\"source\":\"AAU\"}",
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:4 switch \\\"Pump\\\"\",\"value\":\"1 -> 0\",\"source\":\"AAU\"}",
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:4 signal \\\"LineVoltage\\\"\",\"value\":\"228.5 -> 231.2\",\"source\":\"AAU\"}"
			};
			for (String ev : events) {
				mockMvc.perform(post("/api/monitor/internal/event")
								.with(req -> { req.setRemoteAddr("127.0.0.1"); return req; })
								.contentType(MediaType.APPLICATION_JSON)
								.content(ev))
						.andExpect(status().isOk())
						.andExpect(jsonPath("$.ok").value(true));
			}

			// Create a dashboard WITHOUT analytics_table to verify 403 scoping guard
			String noTableDash = """
					{
					  "name": "No Table Guard",
					  "slug": "no-table-guard",
					  "widgets": [{ "type": "nodemap", "title": "Map", "config": {} }]
					}
					""";
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(noTableDash))
					.andExpect(status().isOk());

			mockMvc.perform(get("/api/u/no-table-guard/analytics-table?tableMode=user_activity"))
					.andExpect(status().isForbidden());

			// Create a dashboard WITH analytics_table widget
			String tableDash = """
					{
					  "name": "Audit & Sensor Log",
					  "slug": "audit-table-test",
					  "widgets": [
					    {
					      "type": "analytics_table",
					      "title": "Live Activity Table",
					      "colSpan": 12,
					      "config": {
					        "tableMode": "user_activity",
					        "window": "24h",
					        "userFilter": "alice",
					        "targetFilter": "delegate:4",
					        "rowLimit": 25,
					        "showIpColumn": true,
					        "showSearch": true
					      }
					    }
					  ]
					}
					""";
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(tableDash))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.widgets[0].type").value("analytics_table"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.tableMode").value("user_activity"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.rowLimit").value(25))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showIpColumn").value(true));

			// Verify /api/monitor/table requires admin auth
			mockMvc.perform(get("/api/monitor/table"))
					.andExpect(status().isUnauthorized());
			mockMvc.perform(get("/api/monitor/table?tableMode=user_activity").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			// 1. Delegate Logins mode shows delegate activated, username, and timestamp
			mockMvc.perform(get("/api/u/audit-table-test/analytics-table?tableMode=delegate_logins&targetFilter=delegate:4&window=24h"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.rows[0].user").value("alice"))
					.andExpect(jsonPath("$.rows[0].target").value("Delegate: Greenhouse (Node #4)"))
					.andExpect(jsonPath("$.rows[0].action").value("Delegate Activated (Login)"))
					.andExpect(jsonPath("$.rows[0].time").isNotEmpty());

			// 2. User Activity mode shows commands + logins for user alice on delegate 4
			mockMvc.perform(get("/api/u/audit-table-test/analytics-table?tableMode=user_activity&userFilter=alice&targetFilter=delegate:4&window=24h"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.rows[0].user").value("alice"))
					.andExpect(jsonPath("$.rows[0].action").value("Command Executed"))
					.andExpect(jsonPath("$.rows[0].details").value("#4.$valve=1"));

			// 3. Element Changes mode for switch shows ON / OFF transitions
			mockMvc.perform(get("/api/u/audit-table-test/analytics-table?tableMode=element_changes&elementKind=switch&window=24h"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.rows[0].elementKind").value("switch"))
					.andExpect(jsonPath("$.rows[0].elementName").value("Pump"))
					.andExpect(jsonPath("$.rows[0].oldValue").value("1"))
					.andExpect(jsonPath("$.rows[0].newValue").value("0"))
					.andExpect(jsonPath("$.rows[0].action").value("Turned OFF"))
					.andExpect(jsonPath("$.rows[1].action").value("Turned ON"));

			// 4. Element Changes mode for signal shows previous and new signal values
			mockMvc.perform(get("/api/u/audit-table-test/analytics-table?tableMode=element_changes&elementKind=signal&window=24h"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.rows[0].elementKind").value("signal"))
					.andExpect(jsonPath("$.rows[0].elementName").value("LineVoltage"))
					.andExpect(jsonPath("$.rows[0].oldValue").value("228.5"))
					.andExpect(jsonPath("$.rows[0].newValue").value("231.2"));

			// 5. Verify Studio and Viewer static assets expose the Analytic Table widget, doubled shell side padding, and Studio drag-and-drop swap
			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("data-wtype=\"analytics_table\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-widget-tile.is-drag-over")));

			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wcTblMode")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("draggable=\"true\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("dragstart")));

			mockMvc.perform(get("/user-dashboard-view.html"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-analytics-table")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("clamp(48px, 9vw, 144px)")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("body.ud-android .ud-grid")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-row-has-viz2d")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("aspect-ratio: 16 / 9")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString(".ud-card-viz2d")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("aspect-ratio: auto !important")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("@media (orientation: landscape)")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("@media (orientation: portrait)")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"udAndroidFocusOverlay\"")));

			mockMvc.perform(get("/user-dashboard-view.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("mountAnalyticsTableWidget")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-card-viz2d")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-row-has-viz2d")))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("ud-switch-state-pill"))))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("launchDashboardWidget")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("openAndroidCardFocus")));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardScopedAiStrictlyIsolatedFromSparkAdminAndMissingWidgets() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		java.nio.file.Path aiFile = root.resolve("AAU/script/ai-assistant/ai-config.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;
		String origAiJson = java.nio.file.Files.exists(aiFile) ? java.nio.file.Files.readString(aiFile) : null;

		try {
			// Ensure Spark global AI config is FULL_ADMIN to verify User Dashboard AI STILL refuses Spark admin tools
			mockMvc.perform(post("/api/ai/config")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"accessMode\":\"FULL_ADMIN\",\"saveProfile\":{\"provider\":\"LM_STUDIO\",\"name\":\"Test Local\",\"baseUrl\":\"http://127.0.0.1:1234/v1\",\"model\":\"local-test\"}}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.accessMode").value("FULL_ADMIN"));

			// 1. Dashboard with AI disabled -> 403 on status and chat
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "name": "AI Disabled Dash",
									  "slug": "ai-disabled-dash",
									  "theme": { "showAiAssistant": false },
									  "widgets": [{ "type": "nodemap", "title": "Map", "config": {} }]
									}
									"""))
					.andExpect(status().isOk());

			mockMvc.perform(get("/api/u/ai-disabled-dash/ai/status"))
					.andExpect(status().isForbidden());
			mockMvc.perform(post("/api/u/ai-disabled-dash/ai/chat")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"message\":\"hello\"}"))
					.andExpect(status().isForbidden());

			// 2. Protected dashboard with ONLY Delegate + Analytic Table (showIpColumn=false) + aiAllowControl=true
			mockMvc.perform(post("/api/monitor/internal/event")
							.with(req -> { req.setRemoteAddr("127.0.0.1"); return req; })
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"typeName\":\"User Access Delegate\",\"subject\":\"op1\",\"value\":\"delegate=\\\"Pump\\\" (node=4, topic=\\\"p\\\"), user=\\\"op1\\\"\",\"source\":\"DELEGATE\",\"ipAddress\":\"10.9.9.9\"}"))
					.andExpect(status().isOk());

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "name": "Operator Scoped AI",
									  "slug": "op-scoped-ai",
									  "username": "op1",
									  "password": "secret123",
									  "theme": { "showAiAssistant": true, "aiAllowControl": false },
									  "widgets": [
									    { "id": "w_tbl1", "type": "analytics_table", "title": "Logins", "config": { "tableMode": "delegate_logins", "window": "24h", "showIpColumn": false } }
									  ]
									}
									"""))
					.andExpect(status().isOk());

			// Unauthenticated access to scoped AI is rejected with 401
			mockMvc.perform(get("/api/u/op-scoped-ai/ai/status"))
					.andExpect(status().isUnauthorized());

			// Dashboard user logs in (not Spark admin!)
			MvcResult uLogin = mockMvc.perform(post("/api/u/op-scoped-ai/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"op1\",\"password\":\"secret123\"}"))
					.andExpect(status().isOk())
					.andReturn();
			String udToken = new tools.jackson.databind.ObjectMapper().readTree(uLogin.getResponse().getContentAsString()).get("token").asText();

			// Scoped status exposes ONLY scoped tools matching widgets present on op-scoped-ai, NEVER API keys or admin tools
			mockMvc.perform(get("/api/u/op-scoped-ai/ai/status")
							.header("Authorization", "Bearer " + udToken))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.scoped").value(true))
					.andExpect(jsonPath("$.accessMode").value("READ_ONLY"))
					.andExpect(jsonPath("$.allowControl").value(false))
					.andExpect(jsonPath("$.apiKey").doesNotExist())
					.andExpect(jsonPath("$.profiles").doesNotExist())
					.andExpect(jsonPath("$.availableTools.length()").value(2))
					.andExpect(jsonPath("$.availableTools[0]").value("ud_get_dashboard_overview"))
					.andExpect(jsonPath("$.availableTools[1]").value("ud_read_analytics_table"));

			// Direct verification of ScopedAiRuntime enforcement even under FULL_ADMIN
			java.util.Map<String, Object> runtimeDash = new java.util.LinkedHashMap<>();
			runtimeDash.put("id", "dash_test_scope");
			runtimeDash.put("slug", "op-scoped-ai");
			runtimeDash.put("title", "Operator Scoped AI");
			runtimeDash.put("widgets", java.util.List.of(
					java.util.Map.of("id", "w_tbl1", "type", "analytics_table", "title", "Logins",
							"config", java.util.Map.of("tableMode", "delegate_logins", "window", "24h", "showIpColumn", false)),
					java.util.Map.of("id", "w_del1", "type", "delegate", "title", "Pump",
							"config", java.util.Map.of("delegateIndex", 4))
			));

			AiAssistantController.ScopedAiRuntime rt = userDashboardController.buildDashboardAiRuntime(runtimeDash, null, null);
			java.util.List<String> toolNames = rt.buildToolSpecs(AiAssistantController.AccessMode.FULL_ADMIN).stream()
					.map(m -> String.valueOf(m.get("name")))
					.toList();
			org.junit.jupiter.api.Assertions.assertTrue(toolNames.contains("ud_get_dashboard_overview"));
			org.junit.jupiter.api.Assertions.assertTrue(toolNames.contains("ud_read_delegate_widgets"));
			org.junit.jupiter.api.Assertions.assertTrue(toolNames.contains("ud_read_analytics_table"));
			org.junit.jupiter.api.Assertions.assertTrue(toolNames.contains("ud_control_widget_item"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("ud_read_nodemap"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("ud_read_viz2d_widgets"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("ud_read_analytics"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("save_script"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("control_service"));
			org.junit.jupiter.api.Assertions.assertFalse(toolNames.contains("run_au_command"));

			// Prompt injection / disallowed tool calls are strictly blocked even if userApproved=true
			String blockSave = rt.executeTool("save_script", java.util.Map.of("fileName", "x.fn", "content", "hack"), AiAssistantController.AccessMode.FULL_ADMIN, true);
			org.junit.jupiter.api.Assertions.assertTrue(blockSave.contains("\"ok\":false"));

			String blockAu = rt.executeTool("run_au_command", java.util.Map.of("command", "read-header 1"), AiAssistantController.AccessMode.FULL_ADMIN, true);
			org.junit.jupiter.api.Assertions.assertTrue(blockAu.contains("\"ok\":false"));

			String blockMap = rt.executeTool("ud_read_nodemap", java.util.Map.of(), AiAssistantController.AccessMode.FULL_ADMIN, true);
			org.junit.jupiter.api.Assertions.assertTrue(blockMap.contains("\"ok\":false"));

			String blockWrongWidget = rt.executeTool("ud_control_widget_item",
					java.util.Map.of("widgetId", "w_other_dash_99", "ref", "#9.$f1", "value", "1"),
					AiAssistantController.AccessMode.FULL_ADMIN, true);
			org.junit.jupiter.api.Assertions.assertTrue(blockWrongWidget.contains("\"ok\":false"));

			// Analytic table AI tool strips ipAddress when showIpColumn is false
			String tblOut = rt.executeTool("ud_read_analytics_table", java.util.Map.of("widgetId", "w_tbl1", "limit", 10),
					AiAssistantController.AccessMode.FULL_ADMIN, true);
			org.junit.jupiter.api.Assertions.assertTrue(tblOut.contains("\"op1\""));
			org.junit.jupiter.api.Assertions.assertFalse(tblOut.contains("10.9.9.9"));

			// Widget launch endpoint enforces auth and dashboard widget membership
			mockMvc.perform(post("/api/u/op-scoped-ai/launch-widget")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_tbl1\"}"))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(post("/api/u/op-scoped-ai/launch-widget")
							.header("Authorization", "Bearer " + udToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"nonexistent_wid\"}"))
					.andExpect(status().isForbidden());

			mockMvc.perform(post("/api/u/op-scoped-ai/launch-widget")
							.header("Authorization", "Bearer " + udToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_tbl1\"}"))
					.andExpect(status().isBadRequest());

			// Unauthenticated /ai-assistant.js loads cleanly for scoped viewers and ships scoped badge + Studio permission toggle
			mockMvc.perform(get("/ai-assistant.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("fnAiScopedBadge")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("__fnScopedAiConfig")));

			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"chkAiAllowControl\"")));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			if (origAiJson != null) java.nio.file.Files.writeString(aiFile, origAiJson);
			else java.nio.file.Files.deleteIfExists(aiFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardAnalyticsMultiElementSelectionFiltersEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		try {
			String[] elEvents = new String[] {
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:1 switch \\\"Pump\\\"\",\"value\":\"0 -> 1\",\"source\":\"AAU\"}",
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:2 sensor \\\"Temp\\\"\",\"value\":\"20 -> 24\",\"source\":\"AAU\"}",
					"{\"typeName\":\"Element State Changed\",\"subject\":\"node:3 signal \\\"Volt\\\"\",\"value\":\"220 -> 230\",\"source\":\"AAU\"}"
			};
			for (String ev : elEvents) {
				mockMvc.perform(post("/api/monitor/internal/event")
								.with(req -> { req.setRemoteAddr("127.0.0.1"); return req; })
								.contentType(MediaType.APPLICATION_JSON)
								.content(ev))
						.andExpect(status().isOk());
			}

			String dashPayload = """
					{
					  "name": "Multi Element Dash",
					  "slug": "multi-el-dash",
					  "widgets": [
					    {
					      "type": "analytics",
					      "title": "Pump + Temp Only",
					      "config": {
					        "plots": [
					          {
					            "trackMode": "element",
					            "chartType": "step",
					            "window": "24h",
					            "bucket": "hour",
					            "category": "RUNTIME",
					            "plotGroupBy": "state",
					            "plotMetric": "on_off_split",
					            "showPoints": false,
					            "curveStyle": "monotone",
					            "strokeWidth": 3.0,
					            "barOrientation": "vertical",
					            "barMode": "grouped",
					            "showValues": true,
					            "legendPosition": "bottom",
					            "xAxisTitle": "Timestamp",
					            "yAxisTitle": "State / Temp",
					            "elementFilters": ["node:1 switch \\"Pump\\"", "node:2 sensor \\"Temp\\""],
					            "elementLabels": {
					              "node:1 switch \\"Pump\\"": "Main Pump"
					            }
					          }
					        ]
					      }
					    }
					  ]
					}
					""";
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(dashPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.widgets[0].config.elementFilters.length()").value(2))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].elementFilters[0]").value("node:1 switch \"Pump\""))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].elementFilters[1]").value("node:2 sensor \"Temp\""))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].xAxisTitle").value("Timestamp"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].yAxisTitle").value("State / Temp"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].elementLabels['node:1 switch \"Pump\"']").value("Main Pump"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].plotGroupBy").value("state"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].plotMetric").value("on_off_split"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].showPoints").value(false))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].curveStyle").value("monotone"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].strokeWidth").value(3.0))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].barOrientation").value("vertical"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].barMode").value("grouped"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].showValues").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].legendPosition").value("bottom"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].bucket").value("hour"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.plots[0].category").value("RUNTIME"));

			mockMvc.perform(get("/api/u/multi-el-dash/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widgets[0].config.plots[0].xAxisTitle").value("Timestamp"))
					.andExpect(jsonPath("$.widgets[0].config.plots[0].yAxisTitle").value("State / Temp"))
					.andExpect(jsonPath("$.widgets[0].config.plots[0].elementLabels['node:1 switch \"Pump\"']").value("Main Pump"))
					.andExpect(jsonPath("$.widgets[0].config.plots[0].showPoints").value(false))
					.andExpect(jsonPath("$.widgets[0].config.plots[0].plotMetric").value("on_off_split"))
					.andExpect(jsonPath("$.widgets[0].config.plots[0].barMode").value("grouped"));

			// Query scoped /api/u/multi-el-dash/analytics with multiple selected elementFilter params
			mockMvc.perform(get("/api/u/multi-el-dash/analytics")
							.param("window", "24h")
							.param("elementFilter", "node:1 switch \"Pump\"")
							.param("elementFilter", "node:2 sensor \"Temp\""))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.summary.totalMatching").value(2))
					.andExpect(jsonPath("$.elementTransitions.length()").value(2))
					.andExpect(jsonPath("$.elementTransitions[0].element").value("node:1 switch \"Pump\""))
					.andExpect(jsonPath("$.elementTransitions[1].element").value("node:2 sensor \"Temp\""));

			// Admin /api/monitor/analytics also supports multi elementFilter params
			mockMvc.perform(get("/api/monitor/analytics")
							.cookie(tokenCookie)
							.param("window", "24h")
							.param("elementFilter", "node:1 switch \"Pump\"")
							.param("elementFilter", "node:2 sensor \"Temp\""))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.summary.totalMatching").value(2));

			// Studio & chart scripts ship multi-element checkbox picker, custom legend alias & axis label inputs + advanced plot options
			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-elem-chk")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-elem-alias")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-xlabel")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-ylabel")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-groupby")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-metric")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-pts")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-curve")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-orient")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-barmode")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-showvals")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-legend")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-bucket")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-cat")));

			mockMvc.perform(get("/analytics-charts.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("elementFilters")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("elementLabels")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("xAxisTitle")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("yAxisTitle")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("applyPlotPresentationOptions")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("on_duration_min")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("on_off_split")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("compactStacked")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("viewBox")));

			mockMvc.perform(get("/user-dashboard-view.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("compactStacked")));

			mockMvc.perform(get("/u/multi-el-dash"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-card-body:has(.ud-charts-wrap)")));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void hashAndEtagCachingAcrossDelegateVisualAndUserDashboard() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);
		tools.jackson.databind.ObjectMapper mapper = new tools.jackson.databind.ObjectMapper();

		java.nio.file.Path projectRoot = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && projectRoot != null; i++) {
			if (java.nio.file.Files.isDirectory(projectRoot.resolve("AAU"))) break;
			projectRoot = projectRoot.getParent();
		}
		assertNotNull(projectRoot);
		java.nio.file.Path workingFn = projectRoot.resolve("AAU").resolve("script").resolve("working.fn");
		java.nio.file.Path dashFile = projectRoot.resolve("AAU").resolve("script").resolve("user-dashboards").resolve("dashboards.json");

		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;
		String createdVisualId = null;

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			String fnScript = """
					1 ("Pump Control", "pump/ctrl", [DELEGATE]) {
					  <meta>
					    epoh = 2
					    user "op" "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
					    user "alice" "2bb80d537b1da3e38bd30361aa855686bde0eacd7162fef6a25fe97bf527a25b"
					  </meta>
					  <reading>
					    $1$c1
					  </reading>
					  <writing>
					    switch $1$f1
					  </writing>
					}
					""";
			java.nio.file.Files.writeString(workingFn, fnScript);

			// 1) Standard Delegate config hash check
			MvcResult dLogin = mockMvc.perform(post("/api/delegate/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"alice\",\"password\":\"secret\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.token").isNotEmpty())
					.andExpect(jsonPath("$.hash").isNotEmpty())
					.andReturn();
			java.util.Map<?, ?> dLoginMap = mapper.readValue(dLogin.getResponse().getContentAsString(), java.util.Map.class);
			String dTok = String.valueOf(dLoginMap.get("token"));
			String dHash = String.valueOf(dLoginMap.get("hash"));

			mockMvc.perform(get("/api/delegate/config")
							.header("Authorization", "Bearer " + dTok)
							.param("knownHash", dHash))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(true))
					.andExpect(jsonPath("$.hash").value(dHash))
					.andExpect(jsonPath("$.delegate").doesNotExist());

			mockMvc.perform(get("/api/delegate/config")
							.header("Authorization", "Bearer " + dTok)
							.param("knownHash", dHash)
							.param("ignoreCache", "true"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(false))
					.andExpect(jsonPath("$.delegate.name").value("Pump Control"));

			// Auth must still reject invalid tokens even if knownHash is sent
			mockMvc.perform(get("/api/delegate/config")
							.header("Authorization", "Bearer invalid_tok")
							.param("knownHash", dHash))
					.andExpect(status().isUnauthorized());

			// 2) Upload tiny PNG and create 2D Visual
			byte[] pngBytes = new byte[]{
					(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
					0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
					0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
					0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89,
					0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
					0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
					0x0D, 0x0A, 0x2D, (byte) 0xB4,
					0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, (byte) 0xAE, 0x42, 0x60, (byte) 0x82
			};
			org.springframework.mock.web.MockMultipartFile mf = new org.springframework.mock.web.MockMultipartFile(
					"file", "floorplan.png", "image/png", pngBytes);
			MvcResult upRes = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
							.multipart("/api/visualizations/2d/upload-image")
							.file(mf)
							.cookie(tokenCookie))
					.andExpect(status().isOk())
					.andReturn();
			java.util.Map<?, ?> upMap = mapper.readValue(upRes.getResponse().getContentAsString(), java.util.Map.class);
			String imageUrl = String.valueOf(upMap.get("imageUrl"));
			String imgFile = String.valueOf(upMap.get("filename"));

			String secretHash = "2bb80d537b1da3e38bd30361aa855686bde0eacd7162fef6a25fe97bf527a25b";
			java.util.Map<String, Object> visualReq = new java.util.LinkedHashMap<>();
			visualReq.put("name", "Cache Floor");
			visualReq.put("imageUrl", imageUrl);
			visualReq.put("username", "alice");
			visualReq.put("passwordHash", secretHash);
			visualReq.put("pages", java.util.List.of(
					java.util.Map.of(
							"id", "p1",
							"name", "Main Floor",
							"imageUrl", imageUrl,
							"items", java.util.List.of()
					)
			));
			MvcResult savedViz = mockMvc.perform(post("/api/visualizations/2d")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(visualReq)))
					.andExpect(status().isOk())
					.andReturn();
			@SuppressWarnings("unchecked")
			java.util.Map<String, Object> wObj = (java.util.Map<String, Object>) mapper.readValue(savedViz.getResponse().getContentAsString(), java.util.Map.class).get("widget");
			createdVisualId = String.valueOf(wObj.get("id"));

			MvcResult vLogin = mockMvc.perform(post("/api/delegate/visual/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"setName\":\"Cache Floor\",\"username\":\"alice\",\"passwordHash\":\"" + secretHash + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.hash").isNotEmpty())
					.andExpect(jsonPath("$.visual.pages[0].imageHash").isNotEmpty())
					.andReturn();
			java.util.Map<?, ?> vLoginMap = mapper.readValue(vLogin.getResponse().getContentAsString(), java.util.Map.class);
			String vTok = String.valueOf(vLoginMap.get("token"));
			String vHash = String.valueOf(vLoginMap.get("hash"));

			mockMvc.perform(get("/api/delegate/visual/config")
							.header("Authorization", "Bearer " + vTok)
							.param("knownHash", vHash))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(true))
					.andExpect(jsonPath("$.hash").value(vHash))
					.andExpect(jsonPath("$.visual").doesNotExist())
					.andExpect(jsonPath("$.values").exists());

			mockMvc.perform(get("/api/delegate/visual/config")
							.header("Authorization", "Bearer " + vTok)
							.param("knownHash", vHash)
							.param("ignoreCache", "true"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(false))
					.andExpect(jsonPath("$.visual.name").value("Cache Floor"));

			MvcResult imgRes = mockMvc.perform(get("/api/delegate/visual/images/" + imgFile)
							.header("Authorization", "Bearer " + vTok))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
					.andReturn();
			String etag = imgRes.getResponse().getHeader("ETag");

			mockMvc.perform(get("/api/delegate/visual/images/" + imgFile)
							.header("Authorization", "Bearer " + vTok)
							.header("If-None-Match", etag))
					.andExpect(status().isNotModified())
					.andExpect(content().bytes(new byte[0]));

			mockMvc.perform(get("/api/delegate/visual/images/" + imgFile)
							.header("Authorization", "Bearer " + vTok)
							.header("If-None-Match", etag)
							.param("ignoreCache", "true"))
					.andExpect(status().isOk());

			// 3) User Dashboard config hash, nodemap hash, page ETag & image ETag
			String dashPayload = """
					{
					  "name": "Cache Dash",
					  "slug": "cache-dash",
					  "widgets": [
					    { "type": "nodemap", "title": "Topology", "colSpan": 6 },
					    { "type": "viz2d", "title": "Floor", "colSpan": 6, "config": { "vizWidgetId": "%s" } }
					  ]
					}
					""".formatted(createdVisualId);
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(dashPayload))
					.andExpect(status().isOk());

			MvcResult uCfg = mockMvc.perform(get("/api/u/cache-dash/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.hash").isNotEmpty())
					.andExpect(jsonPath("$.widgets.length()").value(2))
					.andReturn();
			String uHash = String.valueOf(mapper.readValue(uCfg.getResponse().getContentAsString(), java.util.Map.class).get("hash"));

			mockMvc.perform(get("/api/u/cache-dash/config")
							.param("knownHash", uHash))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(true))
					.andExpect(jsonPath("$.hash").value(uHash))
					.andExpect(jsonPath("$.widgets").doesNotExist());

			MvcResult uMap = mockMvc.perform(get("/api/u/cache-dash/nodemap"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.nodesHash").isNotEmpty())
					.andExpect(jsonPath("$.nodes").isArray())
					.andReturn();
			String nodesHash = String.valueOf(mapper.readValue(uMap.getResponse().getContentAsString(), java.util.Map.class).get("nodesHash"));

			mockMvc.perform(get("/api/u/cache-dash/nodemap")
							.param("knownNodesHash", nodesHash))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.unchanged").value(true))
					.andExpect(jsonPath("$.nodesHash").value(nodesHash))
					.andExpect(jsonPath("$.nodes").doesNotExist())
					.andExpect(jsonPath("$.sys").exists());

			MvcResult uImg = mockMvc.perform(get("/api/u/cache-dash/images/viz2d/" + imgFile))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
					.andReturn();
			mockMvc.perform(get("/api/u/cache-dash/images/viz2d/" + imgFile)
							.header("If-None-Match", uImg.getResponse().getHeader("ETag")))
					.andExpect(status().isNotModified());

			MvcResult uPage = mockMvc.perform(get("/u/cache-dash"))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
					.andReturn();
			mockMvc.perform(get("/u/cache-dash")
							.header("If-None-Match", uPage.getResponse().getHeader("ETag")))
					.andExpect(status().isNotModified());
			mockMvc.perform(get("/u/cache-dash")
							.header("If-None-Match", uPage.getResponse().getHeader("ETag"))
							.param("reload", "1"))
					.andExpect(status().isOk());

			mockMvc.perform(get("/user-dashboard-view.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("knownHash")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("knownNodesHash")));
		} finally {
			if (createdVisualId != null) {
				mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
								.delete("/api/visualizations/2d/" + createdVisualId)
								.cookie(tokenCookie));
			}
			if (origWorkingFn != null) java.nio.file.Files.writeString(workingFn, origWorkingFn);
			else java.nio.file.Files.deleteIfExists(workingFn);
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardSystemResourcesWidgetEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		try {
			// Dashboard without system_resources must forbid access to /system-resources
			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"name\":\"No Res Dash\",\"slug\":\"no-res-dash\",\"widgets\":[{\"type\":\"clock\",\"title\":\"Clk\"}]}"))
					.andExpect(status().isOk());

			mockMvc.perform(get("/api/u/no-res-dash/system-resources"))
					.andExpect(status().isForbidden());

			// Dashboard with system_resources + credentials enforces auth and returns CPU, RAM & Disk
			String resDashPayload = """
					{
					  "name": "Spark Health",
					  "slug": "spark-health",
					  "users": [
					    { "username": "viewer", "password": "sparkres123" }
					  ],
					  "widgets": [
					    {
					      "type": "system_resources",
					      "title": "Spark System Resources",
					      "colSpan": 6,
					      "config": {
					        "showCpu": true,
					        "showRam": true,
					        "showDisk": true,
					        "showNetwork": true,
					        "showNetworkBreakdown": true,
					        "alwaysShowNetworkTable": true,
					        "showSparkDetails": true,
					        "layout": "cards",
					        "refreshIntervalSec": 5,
					        "autoRefresh": true
					      }
					    }
					  ]
					}
					""";

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(resDashPayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.widgets[0].type").value("system_resources"))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showCpu").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showRam").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showDisk").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showNetwork").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.showNetworkBreakdown").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.alwaysShowNetworkTable").value(true))
					.andExpect(jsonPath("$.dashboard.widgets[0].config.refreshIntervalSec").value(5));

			// Unauthenticated request must return 401
			mockMvc.perform(get("/api/u/spark-health/system-resources"))
					.andExpect(status().isUnauthorized());

			// Authenticated viewer gets live Spark CPU, RAM, Disk & Network + per-part breakdown
			MvcResult uLogin = mockMvc.perform(post("/api/u/spark-health/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"username\":\"viewer\",\"password\":\"sparkres123\"}"))
					.andExpect(status().isOk())
					.andReturn();
			String uTok = new tools.jackson.databind.ObjectMapper()
					.readTree(uLogin.getResponse().getContentAsString())
					.get("token").asText();

			mockMvc.perform(get("/api/u/spark-health/system-resources")
							.header("Authorization", "Bearer " + uTok)
							.header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.cpu.cores").isNumber())
					.andExpect(jsonPath("$.cpu.sparkPercent").isNumber())
					.andExpect(jsonPath("$.cpu.systemPercent").isNumber())
					.andExpect(jsonPath("$.memory.totalBytes").isNumber())
					.andExpect(jsonPath("$.memory.usedPercent").isNumber())
					.andExpect(jsonPath("$.memory.sparkHeapMaxBytes").isNumber())
					.andExpect(jsonPath("$.memory.sparkProcessBytes").isNumber())
					.andExpect(jsonPath("$.disk.sparkUsedBytes").isNumber())
					.andExpect(jsonPath("$.disk.sparkBreakdown.sharedBytes").isNumber())
					.andExpect(jsonPath("$.disk.totalBytes").isNumber())
					.andExpect(jsonPath("$.disk.usedPercent").isNumber())
					.andExpect(jsonPath("$.network.sparkOnly").value(true))
					.andExpect(jsonPath("$.network.totalRxBytes").isNumber())
					.andExpect(jsonPath("$.network.totalTxBytes").isNumber())
					.andExpect(jsonPath("$.network.internalBytes").isNumber())
					.andExpect(jsonPath("$.network.externalBytes").isNumber())
					.andExpect(jsonPath("$.network.totalBytes").value(org.hamcrest.Matchers.greaterThan(0)))
					.andExpect(jsonPath("$.network.parts.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(6)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='user_dashboards')].txBytes").value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.greaterThan(0))))
					.andExpect(jsonPath("$.network.parts[?(@.id=='user_dashboards')].scopeLabel").isNotEmpty());

			// Admin /api/system/resources requires admin cookie and returns Spark-only CPU, RAM, Disk & Network breakdown
			mockMvc.perform(get("/api/system/resources"))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(get("/api/system/resources").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true))
					.andExpect(jsonPath("$.network.sparkOnly").value(true))
					.andExpect(jsonPath("$.network.internalBytes").value(org.hamcrest.Matchers.greaterThan(0)))
					.andExpect(jsonPath("$.network.externalBytes").value(org.hamcrest.Matchers.greaterThan(0)))
					.andExpect(jsonPath("$.network.parts.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(12)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_internal')].label").value(org.hamcrest.Matchers.hasItem("AAU (Internal)")))
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_internal')].internalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_external')].externalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='api_bridge_internal')].internalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='api_bridge_external')].externalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='streamer_internal')].internalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='streamer_external')].externalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='mqtt_external')].externalOnly").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='user_dashboards')].scope").value(org.hamcrest.Matchers.hasItem("mixed")));

			// External browser status polling of AAU / API Bridge / Streamer and AI drawer script/config must NOT leak into service rows
			mockMvc.perform(get("/api/aau/status").cookie(tokenCookie).header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk());
			mockMvc.perform(get("/api/api-bridge/status").cookie(tokenCookie).header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk());
			mockMvc.perform(get("/api/streamer/status").cookie(tokenCookie).header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk());
			mockMvc.perform(get("/ai-assistant.js").cookie(tokenCookie).header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk());
			mockMvc.perform(get("/api/ai/config").cookie(tokenCookie).header("X-Forwarded-For", "192.168.1.50"))
					.andExpect(status().isOk());

			mockMvc.perform(get("/api/system/resources").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_external')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='api_bridge_external')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='streamer_external')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='ai_assistant')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)))
					.andExpect(jsonPath("$.network.parts[?(@.id=='ai_assistant')].serviceGroup").value(org.hamcrest.Matchers.hasItem("ai")));

			// Deactivating AI blocks /api/ai/chat and keeps ai_assistant at 0 bytes
			mockMvc.perform(post("/api/system/resources/service-state")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"service\":\"ai\",\"active\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.deactivatedServices.ai").value(true));

			mockMvc.perform(post("/api/ai/chat")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"message\":\"hello\"}"))
					.andExpect(status().isForbidden());

			mockMvc.perform(get("/api/system/resources").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.parts[?(@.id=='ai_assistant')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)));

			// Service deactivation stops traffic tracking for that service cleanly
			mockMvc.perform(post("/api/system/resources/service-state")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"service\":\"aau\",\"active\":false}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.deactivatedServices.aau").value(true));

			mockMvc.perform(post("/api/system/resources/service-state")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"service\":\"aau\",\"active\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.deactivatedServices.aau").value(false));

			// Internal AAU <-> MQTT RX/TX traffic is recorded into aau_internal
			mockMvc.perform(post("/api/system/internal/aau-mqtt-traffic")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"rxBytes\":140,\"txBytes\":65,\"internal\":true}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.ok").value(true));

			mockMvc.perform(get("/api/system/resources").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_internal')].rxBytes").value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.greaterThanOrEqualTo(140))))
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_internal')].txBytes").value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.greaterThanOrEqualTo(65))))
					.andExpect(jsonPath("$.network.parts[?(@.id=='aau_external')].totalBytes").value(org.hamcrest.Matchers.hasItem(0)));

			// Main dashboard, Studio, Viewer & viz-2d.css include dense grid packing, split components & Service Control
			mockMvc.perform(get("/viz-2d.css").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("grid-auto-flow: dense")));

			mockMvc.perform(get("/index.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("btnAddNetResWidget")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("networkResourcesWidgetCard")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("btnToggleNetResBreakdown")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("chkNetResAlwaysShowTable")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("netResCumulativeBar")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Service Control")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("data-svc-toggle")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Internal / External (Docker)")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("netres-scope-split")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Spark Hard Drive")));

			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("data-wtype=\"system_resources\"")));

			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wcResAlwaysShowTable")));

			mockMvc.perform(get("/u/spark-health"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("is-always-shown")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-net-cum-bar")));

			mockMvc.perform(get("/user-dashboard-view.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("alwaysShowNetworkTable")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Always show table")));
		} finally {
			if (origDashJson != null) java.nio.file.Files.writeString(dashFile, origDashJson);
			else java.nio.file.Files.deleteIfExists(dashFile);
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void userDashboardSingleElementWidgetsWorkEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("AAU"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path workingFn = root.resolve("AAU/script/working.fn");
		java.nio.file.Path dashFile = root.resolve("AAU/script/user-dashboards/dashboards.json");
		String origWorkingFn = java.nio.file.Files.exists(workingFn) ? java.nio.file.Files.readString(workingFn) : null;
		String origDashJson = java.nio.file.Files.exists(dashFile) ? java.nio.file.Files.readString(dashFile) : null;

		String script = """
				1("RoomNode", "room/one", [MASTER])
				{
				<meta>
				epoh = 5
				</meta>
				<variables>
				int $sw1 = 1
				int $fsw1 = null
				float $temp = 23.5
				string $sig1 = door_is_open
				string $trig1 = ready_state
				string $ftrig1 = null
				int[] $rngVals = [0-50]
				int[] $rngNames = [0-50]
				int $dimIdx = 12
				int $fdimIdx = null
				string[] $modeVals = ["eco", "heat", "cool"]
				string[] $modeNames = ["Eco", "Heat", "Cool"]
				int $modeIdx = 1
				int $fmodeIdx = null
				</variables>
				<sensors>
				sensor("Room Temp", 1, analog, $temp)
				signal("Door Signal", 2, $sig1)
				</sensors>
				<elements>
				switch("Main Light", 3, $sw1, $fsw1)
				trigger("LCD Banner", 4, $trig1, $ftrig1)
				list("Dimmer", 5, $rngVals, $rngNames, $dimIdx, $fdimIdx)
				list("HVAC Mode", 6, $modeVals, $modeNames, $modeIdx, $fmodeIdx)
				</elements>
				}
				""";

		try {
			java.nio.file.Files.createDirectories(workingFn.getParent());
			java.nio.file.Files.writeString(workingFn, script);

			// Studio catalog lists all 6 parsed script elements + list range detection
			mockMvc.perform(get("/api/user-dashboards").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.scriptElements.length()").value(6))
					.andExpect(jsonPath("$.scriptElements[?(@.elementKind=='signal')].readingVar").value(org.hamcrest.Matchers.hasItem("$sig1")))
					.andExpect(jsonPath("$.scriptElements[?(@.elementKind=='trigger')].forceVar").value(org.hamcrest.Matchers.hasItem("$ftrig1")))
					.andExpect(jsonPath("$.scriptElements[?(@.readingVar=='$dimIdx')].isRangeList").value(org.hamcrest.Matchers.hasItem(true)))
					.andExpect(jsonPath("$.scriptElements[?(@.readingVar=='$modeIdx')].isRangeList").value(org.hamcrest.Matchers.hasItem(false)));

			// Save dashboard with all 5 single_element kinds (omitting colSpan so server defaults to 2)
			String savePayload = """
					{
					  "name": "Single Elements Demo",
					  "slug": "se-demo",
					  "widgets": [
					    { "id": "w_sw", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "switch", "readingVar": "$sw1", "forceVar": "$fsw1", "label": "Ceiling Lamp" } },
					    { "id": "w_sen", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "sensor", "readingVar": "$temp", "label": "Ambient Temp", "unit": "°C" } },
					    { "id": "w_sig", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "signal", "readingVar": "$sig1", "label": "Front Door" } },
					    { "id": "w_trig", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "trigger", "readingVar": "$trig1", "forceVar": "$ftrig1", "label": "LCD Text" } },
					    { "id": "w_rng", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "list", "readingVar": "$dimIdx", "forceVar": "$fdimIdx", "label": "Dimmer" } },
					    { "id": "w_sel", "type": "single_element", "title": "", "config": { "nodeIndex": 1, "elementKind": "list", "readingVar": "$modeIdx", "forceVar": "$fmodeIdx", "label": "Mode" } }
					  ]
					}
					""";

			mockMvc.perform(post("/api/user-dashboards")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(savePayload))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.dashboard.widgets.length()").value(6))
					.andExpect(jsonPath("$.dashboard.widgets[0].colSpan").value(2))
					.andExpect(jsonPath("$.dashboard.widgets[3].colSpan").value(2))
					.andExpect(jsonPath("$.dashboard.widgets[4].colSpan").value(2));

			// Public/viewer config resolves singleElement payloads, initialVars, and listMeta range vs dropdown
			mockMvc.perform(get("/api/u/se-demo/config"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.widgets[0].singleElement.elementKind").value("switch"))
					.andExpect(jsonPath("$.widgets[0].singleElement.initialVars.$sw1").value("1"))
					.andExpect(jsonPath("$.widgets[1].singleElement.elementKind").value("sensor"))
					.andExpect(jsonPath("$.widgets[1].singleElement.unit").value("°C"))
					.andExpect(jsonPath("$.widgets[2].singleElement.initialVars.$sig1").value("door_is_open"))
					.andExpect(jsonPath("$.widgets[4].singleElement.listMeta.isRangeList").value(true))
					.andExpect(jsonPath("$.widgets[5].singleElement.listMeta.isRangeList").value(false))
					.andExpect(jsonPath("$.widgets[5].singleElement.listMeta.options[1].label").value("Heat"));

			// Read-only enforcement & variable whitelist on /write
			mockMvc.perform(post("/api/u/se-demo/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_sen\",\"nodeIndex\":1,\"varName\":\"$temp\",\"value\":\"99\"}"))
					.andExpect(status().isForbidden());

			mockMvc.perform(post("/api/u/se-demo/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_sig\",\"nodeIndex\":1,\"varName\":\"$sig1\",\"value\":\"hacked\"}"))
					.andExpect(status().isForbidden());

			mockMvc.perform(post("/api/u/se-demo/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_sw\",\"nodeIndex\":1,\"varName\":\"$sw1\",\"value\":\"0\"}"))
					.andExpect(status().isForbidden());

			mockMvc.perform(post("/api/u/se-demo/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_trig\",\"nodeIndex\":1,\"varName\":\"$ftrig1\",\"value\":\"bad)msg\"}"))
					.andExpect(status().isBadRequest());

			MvcResult trigRes = mockMvc.perform(post("/api/u/se-demo/write")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"widgetId\":\"w_trig\",\"nodeIndex\":1,\"varName\":\"$ftrig1\",\"value\":\"hello spark world\"}"))
					.andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(200), org.hamcrest.Matchers.is(502))))
					.andReturn();
			if (trigRes.getResponse().getStatus() == 200) {
				mockMvc.perform(get("/api/u/se-demo/config")).andExpect(status().isOk());
			}

			// Studio & Viewer assets contain single_element UI handlers
			mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("data-wtype=\"single_element\"")));
			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wcSeSelect")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("is-single-elem")))
					.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("btn-w-up"))));
			mockMvc.perform(get("/user-dashboard-view.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("mountSingleElementWidget")));
		} finally {
			if (origWorkingFn != null) {
				java.nio.file.Files.writeString(workingFn, origWorkingFn);
			} else {
				java.nio.file.Files.deleteIfExists(workingFn);
			}
			if (origDashJson != null) {
				java.nio.file.Files.writeString(dashFile, origDashJson);
			} else {
				java.nio.file.Files.deleteIfExists(dashFile);
			}
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}
	}

	@Test
	void startingServicesWithoutCertificatesIsBlockedWithClearMessage() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (java.nio.file.Files.isDirectory(root.resolve("SHARED"))) break;
			root = root.getParent();
		}
		assertNotNull(root);
		java.nio.file.Path sharedDir = root.resolve("SHARED");
		String[] certFiles = {"ca.key", "ca.crt", "broker.key", "broker.crt"};
		java.util.Map<String, byte[]> backups = new java.util.LinkedHashMap<>();
		for (String name : certFiles) {
			java.nio.file.Path p = sharedDir.resolve(name);
			if (java.nio.file.Files.isRegularFile(p)) {
				backups.put(name, java.nio.file.Files.readAllBytes(p));
				java.nio.file.Files.deleteIfExists(p);
			}
		}

		java.nio.file.Path appProps = root.resolve("UI/forge-node/src/main/resources/application.properties");
		String origAppProps = java.nio.file.Files.exists(appProps) ? java.nio.file.Files.readString(appProps) : null;

		try {
			mockMvc.perform(get("/api/certs/status").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.present").value(false))
					.andExpect(jsonPath("$.missingMessage").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/aau/start").cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/au/settings")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"exposeAu\":true}"))
					.andExpect(status().isOk());

			mockMvc.perform(post("/api/au/start")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"port\":10010}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/bridge/start")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"port\":8765}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/mqtt/local-apply").cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/mqtt/local-start").cookie(tokenCookie))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/streamer/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"https://127.0.0.1:10443\",\"username\":\"admin\",\"password\":\"secret\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			mockMvc.perform(post("/api/api-bridge/connect")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"https://127.0.0.1:10444\",\"username\":\"admin\",\"password\":\"secret\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.ok").value(false))
					.andExpect(jsonPath("$.certsPresent").value(false))
					.andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Certificates are not present")));

			// Dashboard UI includes the missing-certificate warning banner and guard
			mockMvc.perform(get("/index.html").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("missingCertsBanner")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("ensureCertificatesPresentOrAlert")));
		} finally {
			try {
				mockMvc.perform(post("/api/au/settings")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"exposeAu\":false}"));
			} catch (Exception ignored) {
			}
			if (origAppProps != null) {
				java.nio.file.Files.writeString(appProps, origAppProps);
			}
			for (String name : certFiles) {
				java.nio.file.Path p = sharedDir.resolve(name);
				if (backups.containsKey(name)) {
					java.nio.file.Files.write(p, backups.get(name));
				} else {
					java.nio.file.Files.deleteIfExists(p);
				}
			}
		}
	}

	@Test
	void networkTrafficRatesRemainConsistentAcrossRapidPollsAndAndroidDashboardAssetsReady() throws Exception {
		NetworkTrafficTracker tracker = new NetworkTrafficTracker();
		tracker.recordRx(NetworkTrafficTracker.PART_USER_DASHBOARDS, 4096L, false);
		tracker.recordTx(NetworkTrafficTracker.PART_USER_DASHBOARDS, 8192L, false);
		tracker.snapshot();
		Thread.sleep(1050L);
		tracker.recordRx(NetworkTrafficTracker.PART_USER_DASHBOARDS, 4096L, false);
		tracker.recordTx(NetworkTrafficTracker.PART_USER_DASHBOARDS, 8192L, false);

		java.util.Map<String, Object> snap1 = tracker.snapshot();
		java.util.Map<String, Object> snap2 = tracker.snapshot();
		long rxRate1 = ((Number) snap1.get("rxRateBps")).longValue();
		long txRate1 = ((Number) snap1.get("txRateBps")).longValue();
		long rxRate2 = ((Number) snap2.get("rxRateBps")).longValue();
		long txRate2 = ((Number) snap2.get("txRateBps")).longValue();

		org.junit.jupiter.api.Assertions.assertTrue(rxRate1 > 0, "Expected positive RX rate after 1s window");
		org.junit.jupiter.api.Assertions.assertTrue(txRate1 > 0, "Expected positive TX rate after 1s window");
		org.junit.jupiter.api.Assertions.assertEquals(rxRate1, rxRate2,
				"Rapid second poll within 1s must not clobber RX rate to 0");
		org.junit.jupiter.api.Assertions.assertEquals(txRate1, txRate2,
				"Rapid second poll within 1s must not clobber TX rate to 0");

		mockMvc.perform(get("/user-dashboard-view.html"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-card-analytics")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-card-system-res")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("min-height: 300px")))
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("width: auto !important;\n      height: auto !important;"))));

		mockMvc.perform(get("/user-dashboard-view.js"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("hasAndroidBridge")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-card-analytics")));

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		mockMvc.perform(get("/user-dashboards.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("ud-grid-free-slot")));

		mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString("computeGridRows")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("moveWidgetToIndex")));
	}

	@Test
	void calculatedConsumptionAnalyticsAndDashboardPersistenceEndToEnd() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		String b1 = "node:1 switch \"Calc Bulb 1\"";
		String b2 = "node:1 switch \"Calc Bulb 2\"";

		// Prior state before 1h window (Bulb 1 stayed ON into window), plus in-window transitions
		java.time.Instant now = java.time.Instant.now();
		String before1h = java.time.format.DateTimeFormatter.ISO_INSTANT.format(now.minusSeconds(7200));
		String in1hA = java.time.format.DateTimeFormatter.ISO_INSTANT.format(now.minusSeconds(1800));
		String in1hB = java.time.format.DateTimeFormatter.ISO_INSTANT.format(now.minusSeconds(900));

		monitorService.recordEvent("Element State Changed", b1, "0 -> 1", "TEST", "", before1h);
		monitorService.recordEvent("Element State Changed", b2, "0 -> 1", "TEST", "", in1hA);
		monitorService.recordEvent("Element State Changed", b1, "1 -> 0", "TEST", "", in1hB);

		// Create User Dashboard containing a calculated cumulative consumption plot for both bulbs
		String dashBody = """
			{
			  "name": "Energy Dashboard",
			  "title": "Energy Dashboard",
			  "slug": "calc-energy-demo",
			  "widgets": [
			    {
			      "id": "w_calc",
			      "type": "analytics",
			      "title": "Daily Bulb Consumption",
			      "colSpan": 6,
			      "config": {
			        "trackMode": "calculated",
			        "calcMode": "cumulative_total",
			        "calcUnit": "kWh",
			        "chartType": "area",
			        "window": "today",
			        "bucket": "auto",
			        "elementFilters": ["node:1 switch \\"Calc Bulb 1\\"", "node:1 switch \\"Calc Bulb 2\\""],
			        "elementLabels": {
			          "node:1 switch \\"Calc Bulb 1\\"": "Bulb 1",
			          "node:1 switch \\"Calc Bulb 2\\"": "Bulb 2"
			        },
			        "elementRates": {
			          "node:1 switch \\"Calc Bulb 1\\"": 0.1,
			          "node:1 switch \\"Calc Bulb 2\\"": 0.1
			        }
			      }
			    }
			  ]
			}
			""";

		MvcResult created = mockMvc.perform(post("/api/user-dashboards")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content(dashBody))
				.andExpect(status().isOk())
				.andReturn();
		String createdId = new tools.jackson.databind.ObjectMapper()
				.readTree(created.getResponse().getContentAsString())
				.path("dashboard").path("id").asText();
		org.junit.jupiter.api.Assertions.assertFalse(createdId.isEmpty());

		try {
			// Verify sanitized config preserves trackMode, calcMode, calcUnit, window=today, and elementRates
			mockMvc.perform(get("/api/u/calc-energy-demo/config"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"trackMode\":\"calculated\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"calcMode\":\"cumulative_total\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"calcUnit\":\"kWh\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"window\":\"today\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("0.1")));

			// Verify 1h analytics returns priorElementStates for Bulb 1 and transitions for Bulb 1 & 2
			mockMvc.perform(get("/api/u/calc-energy-demo/analytics")
							.param("window", "1h")
							.param("elementFilter", b1)
							.param("elementFilter", b2))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"priorElementStates\"")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Calc Bulb 1")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("Calc Bulb 2")));

			// Verify today window works
			mockMvc.perform(get("/api/u/calc-energy-demo/analytics")
							.param("window", "today")
							.param("elementFilter", b1)
							.param("elementFilter", b2))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("\"window\":\"today\"")));

			// Verify chart renderer and studio UI include calculated plot support
			mockMvc.perform(get("/analytics-charts.js"))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("buildCalculatedAnalyticsSpec")));
			mockMvc.perform(get("/user-dashboards.js").cookie(tokenCookie))
					.andExpect(status().isOk())
					.andExpect(content().string(org.hamcrest.Matchers.containsString("wc-p-elem-rate")))
					.andExpect(content().string(org.hamcrest.Matchers.containsString("cumulative_total")));
		} finally {
			mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/user-dashboards/" + createdId)
					.cookie(tokenCookie));
		}
	}

	@Test
	void auPublicBroadcastConfigAuthAndPlainTextRoutingWork() throws Exception {
		// Configuration UI & management API require admin authentication
		mockMvc.perform(get("/public-broadcast.html"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/login.html"));
		mockMvc.perform(get("/api/au/public-broadcasts"))
				.andExpect(status().isUnauthorized());

		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		// Verify AU button in index.html & dedicated Public Broadcast page load for admin
		mockMvc.perform(get("/index.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("btnPublicBroadcast")))
				.andExpect(content().string(containsString("Public Broadcast")));
		mockMvc.perform(get("/public-broadcast.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("AU Public Broadcast")));

		// Save an anonymous broadcast (/broadcast/temp) binding node 2 variable RES -> normalized $RES
		MvcResult anonRes = mockMvc.perform(post("/api/au/public-broadcasts")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Living Temp\",\"path\":\"temp\",\"nodeIndex\":2,\"sourceType\":\"variable\",\"target\":\"RES\",\"authMode\":\"anonymous\",\"enabled\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.broadcast.path").value("temp"))
				.andExpect(jsonPath("$.broadcast.target").value("$RES"))
				.andExpect(jsonPath("$.broadcast.authMode").value("anonymous"))
				.andReturn();

		// Save an API-key protected broadcast (/broadcast/secret-temp)
		MvcResult keyedRes = mockMvc.perform(post("/api/au/public-broadcasts")
						.cookie(tokenCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Protected Temp\",\"path\":\"secret-temp\",\"nodeIndex\":2,\"sourceType\":\"variable\",\"target\":\"$RES\",\"authMode\":\"api_key\",\"enabled\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.broadcast.authMode").value("api_key"))
				.andExpect(jsonPath("$.broadcast.apiKey").isNotEmpty())
				.andReturn();

		var mapper = new tools.jackson.databind.ObjectMapper();
		String anonId = mapper.readTree(anonRes.getResponse().getContentAsString()).path("broadcast").path("id").asText();
		String keyedId = mapper.readTree(keyedRes.getResponse().getContentAsString()).path("broadcast").path("id").asText();
		String apiKey = mapper.readTree(keyedRes.getResponse().getContentAsString()).path("broadcast").path("apiKey").asText();

		try {
			// Unknown broadcast path returns plain text 404 (not login redirect)
			mockMvc.perform(get("/broadcast/unknown-path"))
					.andExpect(status().isNotFound())
					.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN));

			// Anonymous broadcast bypasses admin auth and reaches AU check (403/503 plain text when AU off)
			mockMvc.perform(get("/broadcast/temp"))
					.andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(403), org.hamcrest.Matchers.is(503))))
					.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN));

			// Key-protected broadcast rejects missing or wrong key with 401 plain text
			mockMvc.perform(get("/broadcast/secret-temp"))
					.andExpect(status().isUnauthorized())
					.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN));
			mockMvc.perform(get("/broadcast/secret-temp").param("key", "wrong-key"))
					.andExpect(status().isUnauthorized());

			// Key-protected broadcast accepts ?key=, X-API-Key, or Authorization Bearer
			mockMvc.perform(get("/broadcast/secret-temp").param("key", apiKey))
					.andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(403), org.hamcrest.Matchers.is(503))));
			mockMvc.perform(get("/broadcast/secret-temp").header("X-API-Key", apiKey))
					.andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(403), org.hamcrest.Matchers.is(503))));
			mockMvc.perform(get("/broadcast/secret-temp").header("Authorization", "Bearer " + apiKey))
					.andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(403), org.hamcrest.Matchers.is(503))));

			// Duplicate path is rejected
			mockMvc.perform(post("/api/au/public-broadcasts")
							.cookie(tokenCookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"path\":\"temp\",\"nodeIndex\":2,\"sourceType\":\"variable\",\"target\":\"RES\",\"authMode\":\"anonymous\"}"))
					.andExpect(status().isBadRequest());
		} finally {
			mockMvc.perform(delete("/api/au/public-broadcasts/" + anonId).cookie(tokenCookie));
			mockMvc.perform(delete("/api/au/public-broadcasts/" + keyedId).cookie(tokenCookie));
		}
	}

	@Test
	void bandwidthOptimizationsEtagSlimPayloadsHubSnapshotAndCachingWork() throws Exception {
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie tokenCookie = loginResult.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(tokenCookie);

		// 1. Vendor assets get long max-age caching
		mockMvc.perform(get("/vendor/vega/vega.min.js"))
				.andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
						.string("Cache-Control", containsString("max-age=")));

		// 2. Analytics returns ETag and short-circuits with 304 Not Modified on matching If-None-Match
		MvcResult ana1 = mockMvc.perform(get("/api/monitor/analytics")
						.cookie(tokenCookie)
						.param("window", "24h")
						.param("scope", "element"))
				.andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists("ETag"))
				.andReturn();
		String etag = ana1.getResponse().getHeader("ETag");
		assertNotNull(etag);

		mockMvc.perform(get("/api/monitor/analytics")
						.cookie(tokenCookie)
						.param("window", "24h")
						.param("scope", "element")
						.header("If-None-Match", etag))
				.andExpect(status().isNotModified());

		String strongForm = etag.startsWith("W/") ? etag.substring(2) : etag;
		String weakForm = etag.startsWith("W/") ? etag : ("W/" + etag);
		mockMvc.perform(get("/api/monitor/analytics")
						.cookie(tokenCookie)
						.param("window", "24h")
						.param("scope", "element")
						.header("If-None-Match", strongForm))
				.andExpect(status().isNotModified());

		mockMvc.perform(get("/api/monitor/analytics")
						.cookie(tokenCookie)
						.param("window", "24h")
						.param("scope", "element")
						.header("If-None-Match", weakForm))
				.andExpect(status().isNotModified());

		// 3. System resources includeParts=0 omits detailed parts while keeping network totals
		mockMvc.perform(get("/api/system/resources")
						.cookie(tokenCookie)
						.param("includeParts", "0"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.network.totalBytes").exists())
				.andExpect(jsonPath("$.network.parts").doesNotExist());

		// 4. Consolidated Hub Snapshot returns all status maps + optional slim resources + includeConfig=0 slim MQTT
		mockMvc.perform(get("/api/system/hub-snapshot")
						.cookie(tokenCookie)
						.param("includeResources", "true")
						.param("includeParts", "false")
						.param("includeConfig", "false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true))
				.andExpect(jsonPath("$.aau").exists())
				.andExpect(jsonPath("$.au").exists())
				.andExpect(jsonPath("$.bridge").exists())
				.andExpect(jsonPath("$.mqtt.localConfigContent").doesNotExist())
				.andExpect(jsonPath("$.mqtt.localConfigDetails").doesNotExist())
				.andExpect(jsonPath("$.mqtt.defaultCerts").doesNotExist())
				.andExpect(jsonPath("$.certs").exists())
				.andExpect(jsonPath("$.streamer").exists())
				.andExpect(jsonPath("$.apiBridge").exists())
				.andExpect(jsonPath("$.resources.network.parts").doesNotExist());

		// 4b. Hub SSE stream connects cleanly without buffering/gzip interference and emits initial snapshot
		mockMvc.perform(get("/api/system/hub/stream")
						.cookie(tokenCookie)
						.header("Accept", "text/event-stream")
						.header("Accept-Encoding", "gzip"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));

		// 4c. Compact SSE resources delta strips static disk & idle zero-byte breakdown metadata,
		// and per-row CompactDiffState omits unchanged CPU/RAM/network/rows on subsequent ticks
		SystemResourcesSampler testSampler = new SystemResourcesSampler(networkTrafficTracker);
		java.util.Map<String, Object> fullSample = testSampler.sample(networkTrafficTracker, true);
		long prevDiskBytes = SystemResourcesSampler.extractDiskUsedBytes(fullSample);
		java.util.Map<String, Object> compactSample = SystemResourcesSampler.toCompactDelta(fullSample, true, prevDiskBytes);
		org.junit.jupiter.api.Assertions.assertEquals(Boolean.TRUE, compactSample.get("compact"));
		org.junit.jupiter.api.Assertions.assertFalse(compactSample.containsKey("disk"));
		var om = new tools.jackson.databind.ObjectMapper();
		org.junit.jupiter.api.Assertions.assertTrue(
				om.writeValueAsString(compactSample).length() < om.writeValueAsString(fullSample).length(),
				"Expected compact SSE resource frame to be smaller than full resource sample");

		SystemResourcesSampler.CompactDiffState diffState = new SystemResourcesSampler.CompactDiffState();
		diffState.seedFromFull(fullSample);
		java.util.Map<String, Object> unchangedDelta = SystemResourcesSampler.toCompactDelta(fullSample, true, diffState);
		org.junit.jupiter.api.Assertions.assertFalse(unchangedDelta.containsKey("disk"));
		org.junit.jupiter.api.Assertions.assertFalse(unchangedDelta.containsKey("cpu"));
		org.junit.jupiter.api.Assertions.assertFalse(unchangedDelta.containsKey("memory"));
		org.junit.jupiter.api.Assertions.assertFalse(unchangedDelta.containsKey("network"));

		networkTrafficTracker.recordTx(NetworkTrafficTracker.PART_ADMIN_UI, 512L, false);
		java.util.Map<String, Object> afterOneChange = testSampler.sample(networkTrafficTracker, true);
		java.util.Map<String, Object> singleRowDelta = SystemResourcesSampler.toCompactDelta(afterOneChange, true, diffState);
		org.junit.jupiter.api.Assertions.assertTrue(singleRowDelta.containsKey("network"));
		@SuppressWarnings("unchecked")
		java.util.Map<String, Object> netDelta = (java.util.Map<String, Object>) singleRowDelta.get("network");
		@SuppressWarnings("unchecked")
		java.util.List<java.util.Map<String, Object>> changedParts = (java.util.List<java.util.Map<String, Object>>) netDelta.get("parts");
		org.junit.jupiter.api.Assertions.assertNotNull(changedParts);
		org.junit.jupiter.api.Assertions.assertTrue(
				changedParts.size() < 4,
				"Expected only changed rows (not all 12) in per-row SSE diff, got " + changedParts.size());

		try {
			// 5. AuthFilter compresses eligible responses (>512 B) even when ETag is set AND tracks compressed wire bytes
			for (int i = 0; i < 6; i++) {
				monitorService.recordEvent("Element State Changed", "node:1 sensor \"temp\"", (20 + i) + ".0 -> " + (21 + i) + ".0", "RUNTIME", "127.0.0.1");
			}
			long beforeTx = networkTrafficTracker.snapshot(false).get("totalTxBytes") instanceof Number n
					? n.longValue() : 0L;
			MvcResult gzAna = mockMvc.perform(get("/api/monitor/analytics")
							.cookie(tokenCookie)
							.param("window", "24h")
							.param("scope", "element")
							.header("Accept-Encoding", "gzip"))
					.andExpect(status().isOk())
					.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
							.string("Content-Encoding", "gzip"))
					.andReturn();
			byte[] wireBytes = gzAna.getResponse().getContentAsByteArray();
			byte[] decompressed;
			try (var gzis = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(wireBytes))) {
				decompressed = gzis.readAllBytes();
			}
			String anaJson = new String(decompressed, java.nio.charset.StandardCharsets.UTF_8);
			org.junit.jupiter.api.Assertions.assertTrue(anaJson.contains("\"ok\":true"));
			org.junit.jupiter.api.Assertions.assertTrue(wireBytes.length < decompressed.length);
			long afterTx = networkTrafficTracker.snapshot(false).get("totalTxBytes") instanceof Number n
					? n.longValue() : 0L;
			long recordedDelta = afterTx - beforeTx;
			org.junit.jupiter.api.Assertions.assertTrue(
					recordedDelta < decompressed.length,
					"Expected NetworkTrafficTracker to count compressed wire bytes, got delta=" + recordedDelta + " vs raw=" + decompressed.length);

			// 6. Incremental analytics delta via sinceId returns only newly added Element State Changed rows
			long latestId = ((Number) com.jayway.jsonpath.JsonPath.read(anaJson, "$.latestElementId")).longValue();

			monitorService.recordEvent("Element State Changed", "node:1 sensor \"temp\"", "26.0 -> 27.5", "RUNTIME", "127.0.0.1");
			mockMvc.perform(get("/api/monitor/analytics")
							.cookie(tokenCookie)
							.param("window", "24h")
							.param("scope", "element")
							.param("sinceId", String.valueOf(latestId)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.delta").value(true))
					.andExpect(jsonPath("$.elementTransitions.length()").value(1))
					.andExpect(jsonPath("$.elementTransitions[0].newValue").value("27.5"));

			// 6b. agg=element_summary returns aggregated elementSummary rows without elementTransitions
			mockMvc.perform(get("/api/monitor/analytics")
							.cookie(tokenCookie)
							.param("window", "24h")
							.param("scope", "element")
							.param("agg", "element_summary"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.elementTransitions.length()").value(0))
					.andExpect(jsonPath("$.elementSummary.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
					.andExpect(jsonPath("$.elementSummary[0].element").value("node:1 sensor \"temp\""))
					.andExpect(jsonPath("$.elementSummary[0].count").value(7));

			// 6c. agg=line_bucket aggregates >300 transitions down cleanly while keeping latestElementId
			for (int i = 0; i < 310; i++) {
				monitorService.recordEvent("Element State Changed", "node:1 sensor \"temp\"", (20.0 + i * 0.1) + " -> " + (20.1 + i * 0.1), "RUNTIME", "127.0.0.1");
			}
			MvcResult bucketRes = mockMvc.perform(get("/api/monitor/analytics")
							.cookie(tokenCookie)
							.param("window", "24h")
							.param("scope", "element")
							.param("agg", "line_bucket"))
					.andExpect(status().isOk())
					.andReturn();
			String bucketJson = bucketRes.getResponse().getContentAsString();
			Number bucketCount = com.jayway.jsonpath.JsonPath.read(bucketJson, "$.elementTransitions.length()");
			Number bucketLatestId = com.jayway.jsonpath.JsonPath.read(bucketJson, "$.latestElementId");
			org.junit.jupiter.api.Assertions.assertTrue(
					bucketCount.intValue() < 300,
					"Expected agg=line_bucket to compact >300 events, got count=" + bucketCount);
			org.junit.jupiter.api.Assertions.assertTrue(
					bucketLatestId.longValue() > latestId,
					"Expected agg=line_bucket to preserve latestElementId");
		} finally {
			mockMvc.perform(delete("/api/monitor/records").cookie(tokenCookie));
		}

		// 7. /api/working-fn emits ETag and returns 304 Not Modified on matching If-None-Match (if script exists)
		MvcResult wfRes = mockMvc.perform(get("/api/working-fn").cookie(tokenCookie)).andReturn();
		if (wfRes.getResponse().getStatus() == 200) {
			String wfEtag = wfRes.getResponse().getHeader("ETag");
			assertNotNull(wfEtag);
			mockMvc.perform(get("/api/working-fn").cookie(tokenCookie).header("If-None-Match", wfEtag))
					.andExpect(status().isNotModified());
		}

		// 8. Versioned static scripts serve long-lived max-age Cache-Control header
		for (String jsPath : new String[] {
				"/user-dashboard-view.js",
				"/analytics-charts.js",
				"/script-editor/node-map-core.js",
				"/script-editor/parser.js"
		}) {
			MvcResult jsRes = mockMvc.perform(get(jsPath)).andExpect(status().isOk()).andReturn();
			String cc = jsRes.getResponse().getHeader("Cache-Control");
			assertNotNull(cc, "Expected Cache-Control header on " + jsPath);
			org.junit.jupiter.api.Assertions.assertTrue(
					cc.contains("max-age=2592000"),
					"Expected 30d max-age Cache-Control on " + jsPath + ", got " + cc);
		}
	}
}
