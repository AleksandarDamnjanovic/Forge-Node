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
				.andExpect(content().string(containsString("id=\"vizCardNodeMap\"")))
				.andExpect(content().string(containsString("id=\"selNodeMapWidgetSize\"")))
				.andExpect(content().string(containsString("id=\"btnAddNodeMapWidget\"")))
				.andExpect(content().string(containsString("Add Node Map Widget")))
				.andExpect(content().string(containsString("id=\"dashboardWidgetsGrid\"")))
				.andExpect(content().string(containsString("id=\"nodeMapWidgetCard\"")))
				.andExpect(content().string(containsString("id=\"btnToggleNodeMapSize\"")))
				.andExpect(content().string(containsString("id=\"nodeMapWidgetLink\"")))
				.andExpect(content().string(containsString("id=\"widgetMapSvg\"")))
				.andExpect(content().string(containsString("script-editor/node-map-core.js")));

		mockMvc.perform(get("/script-editor/node-map.html").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("node-map-core.js")));

		mockMvc.perform(get("/script-editor/node-map-core.js").cookie(tokenCookie))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("ForgeNodeMap")));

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

			InstanceConfigController controllerLocalMqtt = new InstanceConfigController(mockBridgeLocal, mockAau, mockAuDisabled, "true");
			controllerLocalMqtt.onApplicationReady();
			org.mockito.Mockito.verify(mockBridgeLocal).restoreAndStartLocalMqtt(
					org.mockito.Mockito.eq("default-local.conf"),
					org.mockito.Mockito.anyMap()
			);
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
}
