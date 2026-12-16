package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"admin.username=testadmin",
		"admin.password=testpass123",
		"expose-mqtt=true",
		"expose-au=false",
		"run-on-preconfigured=true"
})
@AutoConfigureMockMvc
class InstanceConfigMirrorTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private InstanceConfigController instanceConfigController;

	private Path resolveProjectRoot() {
		Path root = Path.of("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && root != null; i++) {
			if (Files.isDirectory(root.resolve("AAU")) || Files.isDirectory(root.resolve("SHARED"))) {
				return root;
			}
			root = root.getParent();
		}
		return Path.of("").toAbsolutePath().normalize();
	}

	private Cookie login() throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"testadmin\",\"password\":\"testpass123\"}"))
				.andExpect(status().isOk())
				.andReturn();
		Cookie c = res.getResponse().getCookie(AuthController.TOKEN_COOKIE_NAME);
		assertNotNull(c);
		return c;
	}

	@Test
	void mirrorsAllUpdatesOnlyAfterFullConfigExistsWhenPreconfiguredEnabled() throws Exception {
		Cookie cookie = login();
		Path root = resolveProjectRoot();
		Path fullCfgFile = root.resolve("AAU/script/full-configuration/full-configuration.conf");
		Path aauCfgFile = root.resolve("AAU/configuration.conf");
		Path aauModeFile = root.resolve("AAU/script/localAAUconfigurations/aau-mode");
		Path auCfgFile = root.resolve("AAU/script/au configuration/au-configuration.conf");
		Path themeCfgFile = root.resolve("AAU/script/themes/theme-config.conf");
		Path defaultScriptFile = root.resolve("AAU/script/default-script.conf");
		Path workingFnFile = root.resolve("AAU/script/working.fn");
		Path scriptFnFile = root.resolve("AAU/script/script.fn");
		Path testScript = root.resolve("AAU/script/mirror_test_script.fn");
		Path mqttConfFile = root.resolve("UI/forge-node/src/main/resources/static/mqtt-monitor/mqtt.conf");
		Path appPropsFile = root.resolve("UI/forge-node/src/main/resources/application.properties");
		Path skillMdFile = root.resolve("forge-node-skill/SKILL.md");
		Path skillClientFile = root.resolve("forge-node-skill/scripts/client.py");

		String origFullCfg = Files.exists(fullCfgFile) ? Files.readString(fullCfgFile) : null;
		String origAauCfg = Files.exists(aauCfgFile) ? Files.readString(aauCfgFile) : null;
		String origAauMode = Files.exists(aauModeFile) ? Files.readString(aauModeFile) : null;
		String origAuCfg = Files.exists(auCfgFile) ? Files.readString(auCfgFile) : null;
		String origThemeCfg = Files.exists(themeCfgFile) ? Files.readString(themeCfgFile) : null;
		String origDefaultScript = Files.exists(defaultScriptFile) ? Files.readString(defaultScriptFile) : null;
		String origWorkingFn = Files.exists(workingFnFile) ? Files.readString(workingFnFile) : null;
		String origScriptFn = Files.exists(scriptFnFile) ? Files.readString(scriptFnFile) : null;
		String origMqttConf = Files.exists(mqttConfFile) ? Files.readString(mqttConfFile) : null;
		String origAppProps = Files.exists(appPropsFile) ? Files.readString(appPropsFile) : null;
		String origSkillMd = Files.exists(skillMdFile) ? Files.readString(skillMdFile) : null;
		String origSkillClient = Files.exists(skillClientFile) ? Files.readString(skillClientFile) : null;

		try {
			// 1. When full-configuration.conf does NOT exist yet, updates must NOT create it.
			Files.deleteIfExists(fullCfgFile);

			mockMvc.perform(post("/api/theme")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"colorTheme\":\"github-dark\",\"uiStyle\":\"forge-classic\",\"iconPack\":\"emoji\"}"))
					.andExpect(status().isOk());
			assertFalse(Files.exists(fullCfgFile), "full-configuration.conf must not be auto-created before first manual save");

			// 2. First manual save creates full-configuration.conf
			mockMvc.perform(post("/api/instance/full-config/save")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"bridgePort\":8765,\"auPort\":10010,\"exposeAu\":false,\"remoteAau\":true,\"remoteMqtt\":true}"))
					.andExpect(status().isOk());
			assertTrue(Files.exists(fullCfgFile));

			// 3. Subsequent updates across MQTT, AAU, AU, scripts, default script, and theme must mirror into full-configuration.conf
			mockMvc.perform(post("/api/theme")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"colorTheme\":\"nord-frost\"}"))
					.andExpect(status().isOk());
			assertTrue(Files.readString(fullCfgFile).contains("theme.colorTheme=nord-frost"));

			mockMvc.perform(post("/api/mqtt/settings")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteMqtt\":false}"))
					.andExpect(status().isOk());
			assertTrue(Files.readString(fullCfgFile).contains("mqtt.remoteMqtt=false"));

			mockMvc.perform(post("/api/aau/settings")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"remoteAau\":false}"))
					.andExpect(status().isOk());
			assertTrue(Files.readString(fullCfgFile).contains("aau.remoteAau=false"));

			mockMvc.perform(post("/api/au/settings")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"exposeAu\":true,\"auPort\":10022}"))
					.andExpect(status().isOk());
			String afterAu = Files.readString(fullCfgFile);
			assertTrue(afterAu.contains("au.exposed=true"));
			assertTrue(afterAu.contains("au.port=10022"));

			String validScript = """
					1("MirrorTest","mirrorTest",[MASTER]) {
					<variables>
					int $c1 = 0
					</variables>
					<sensors>
					</sensors>
					<elements>
					</elements>
					<programs>
					</programs>
					}
					""";
			mockMvc.perform(post("/api/files/scripts/save")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content(new tools.jackson.databind.ObjectMapper().writeValueAsString(
									Map.of("fileName", "mirror_test_script.fn", "content", validScript, "skipAauRestart", true))))
					.andExpect(status().isOk());

			mockMvc.perform(post("/api/working-fn/default")
							.cookie(cookie)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"fileName\":\"mirror_test_script.fn\"}"))
					.andExpect(status().isOk());
			assertTrue(Files.readString(fullCfgFile).contains("default_script=mirror_test_script.fn"));

			// 4. Verify run-on-preconfigured=false skips mirroring even when full-configuration.conf exists
			MqttBridgeController mockBridge = org.mockito.Mockito.mock(MqttBridgeController.class);
			org.mockito.Mockito.when(mockBridge.resolveFullConfigDir()).thenReturn(fullCfgFile.getParent());
			InstanceConfigController disabledCtrl = new InstanceConfigController(
					mockBridge,
					org.mockito.Mockito.mock(AauConfigController.class),
					org.mockito.Mockito.mock(AuConfigController.class),
					"false"
			);
			String beforeDisabled = Files.readString(fullCfgFile);
			disabledCtrl.mirrorIfPreconfiguredAndPresent();
			assertEquals(beforeDisabled, Files.readString(fullCfgFile));
			org.mockito.Mockito.verify(mockBridge, org.mockito.Mockito.never()).getDefaultScriptName();
		} finally {
			Files.deleteIfExists(testScript);
			if (origFullCfg != null) Files.writeString(fullCfgFile, origFullCfg);
			else Files.deleteIfExists(fullCfgFile);
			if (origAauCfg != null) Files.writeString(aauCfgFile, origAauCfg);
			else Files.deleteIfExists(aauCfgFile);
			if (origAauMode != null) Files.writeString(aauModeFile, origAauMode);
			else Files.deleteIfExists(aauModeFile);
			if (origAuCfg != null) Files.writeString(auCfgFile, origAuCfg);
			else Files.deleteIfExists(auCfgFile);
			if (origThemeCfg != null) Files.writeString(themeCfgFile, origThemeCfg);
			else Files.deleteIfExists(themeCfgFile);
			if (origDefaultScript != null) Files.writeString(defaultScriptFile, origDefaultScript);
			else Files.deleteIfExists(defaultScriptFile);
			if (origWorkingFn != null) Files.writeString(workingFnFile, origWorkingFn);
			else Files.deleteIfExists(workingFnFile);
			if (origScriptFn != null) Files.writeString(scriptFnFile, origScriptFn);
			else Files.deleteIfExists(scriptFnFile);
			if (origMqttConf != null) Files.writeString(mqttConfFile, origMqttConf);
			if (origAppProps != null) Files.writeString(appPropsFile, origAppProps);
			if (origSkillMd != null) Files.writeString(skillMdFile, origSkillMd);
			if (origSkillClient != null) Files.writeString(skillClientFile, origSkillClient);
		}
	}
}
