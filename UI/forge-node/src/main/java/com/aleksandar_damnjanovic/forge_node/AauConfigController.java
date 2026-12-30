package com.aleksandar_damnjanovic.forge_node;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@RestController
@RequestMapping("/api/aau")
public class AauConfigController {

	private static final List<String> REQUIRED_PATH_KEYS = List.of(
			"scriptFile",
			"logFile",
			"certificate",
			"serverKey",
			"serverCertificate"
	);

	private volatile boolean remoteAau = true;
	private Process localAauProcess;
	private Path localAauStartupLog;
	private volatile String lastAauError = "";

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private FileTransferController fileTransferController;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private InstanceConfigController instanceConfigController;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private NetworkTrafficTracker networkTrafficTracker;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	@org.springframework.context.annotation.Lazy
	private MqttBridgeController mqttBridgeController;

	public AauConfigController() {
	}

	private void mirrorToFullConfiguration() {
		if (instanceConfigController != null) {
			instanceConfigController.mirrorIfPreconfiguredAndPresent();
		}
	}

	private void mirrorToDefaultAauPresetIfPresent(String confContent) {
		if (confContent == null || confContent.isBlank()) {
			return;
		}
		try {
			String defaultName = sanitizeAauConfFileName(readDefaultAauConfigName());
			if (defaultName != null) {
				Path dir = resolveLocalAauConfigsDir();
				Path target = dir.resolve(defaultName).normalize();
				if (target.startsWith(dir.normalize()) && Files.isRegularFile(target)) {
					Files.writeString(target, confContent, StandardCharsets.UTF_8);
				}
			}
		} catch (Exception ignored) {
		}
	}

	private Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("AAU")) || Files.isDirectory(cwd.resolve("SHARED"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	private Path resolveAauDir() {
		return resolveProjectRoot().resolve("AAU");
	}

	private Path resolveConfigPath() {
		return resolveAauDir().resolve("configuration.conf");
	}

	private Path resolveLocalAauConfigsDir() {
		return resolveAauDir().resolve("script").resolve("localAAUconfigurations");
	}

	private String readDefaultAauConfigName() {
		Path defaultFile = resolveLocalAauConfigsDir().resolve("default-configuration");
		if (!Files.isRegularFile(defaultFile)) {
			return "";
		}
		try {
			return Files.readString(defaultFile, StandardCharsets.UTF_8).trim();
		} catch (Exception e) {
			return "";
		}
	}

	private String sanitizeAauConfFileName(String rawName) {
		if (rawName == null || rawName.isBlank()) {
			return null;
		}
		String name = Paths.get(rawName.trim()).getFileName().toString().trim();
		if (name.isEmpty() || ".".equals(name) || ".." .equals(name) || name.contains("/") || name.contains("\\")) {
			return null;
		}
		if ("default-configuration".equalsIgnoreCase(name)) {
			return null;
		}
		if (!name.toLowerCase().endsWith(".conf")) {
			name = name + ".conf";
		}
		return name;
	}

	private boolean isAauConfigReadyInContainer(Path confPath) {
		if (!Files.isRegularFile(confPath)) {
			return false;
		}
		Map<String, Object> cfg = readConfigurationConf(confPath);
		Path script = resolvePathWithinContainer(stringVal(cfg.get("scriptFile")));
		Path ca = resolvePathWithinContainer(stringVal(cfg.get("certificate")));
		return script != null && Files.isRegularFile(script)
				&& ca != null && Files.isRegularFile(ca)
				&& !stringVal(cfg.get("password")).isEmpty();
	}

	private Path resolveAauModePath() {
		return resolveLocalAauConfigsDir().resolve("aau-mode");
	}

	private boolean resolveInitialRemoteAauFromConfig() {
		Path modeFile = resolveAauModePath();
		if (Files.isRegularFile(modeFile)) {
			try {
				String raw = Files.readString(modeFile, StandardCharsets.UTF_8).trim();
				if (raw.contains("=")) {
					raw = raw.substring(raw.indexOf('=') + 1).trim();
				}
				if ("false".equalsIgnoreCase(raw) || "local".equalsIgnoreCase(raw) || "0".equals(raw)) {
					return false;
				}
				if ("true".equalsIgnoreCase(raw) || "remote".equalsIgnoreCase(raw) || "1".equals(raw)) {
					return true;
				}
			} catch (Exception ignored) {
			}
		}
		if (!readDefaultAauConfigName().isEmpty()) {
			return false;
		}
		return true;
	}

	private void persistRemoteAauToConfig(boolean newRemoteAau) {
		try {
			Path modeFile = resolveAauModePath();
			Files.createDirectories(modeFile.getParent());
			Files.writeString(modeFile, "remote_aau=" + newRemoteAau + "\n", StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	@PostConstruct
	public void applyDefaultAauConfigOnStartup() {
		applyDefaultAauPresetIfPresent();
		this.remoteAau = resolveInitialRemoteAauFromConfig();
		if (networkTrafficTracker != null) {
			networkTrafficTracker.setRemoteAauMode(this.remoteAau);
		}
	}

	private void applyDefaultAauPresetIfPresent() {
		String defaultName = sanitizeAauConfFileName(readDefaultAauConfigName());
		if (defaultName == null) {
			return;
		}
		Path dir = resolveLocalAauConfigsDir();
		Path source = dir.resolve(defaultName).normalize();
		if (!source.startsWith(dir.normalize()) || !Files.isRegularFile(source)) {
			return;
		}
		try {
			Map<String, Object> cfg = readConfigurationConf(source);
			Path confPath = resolveConfigPath();
			Files.createDirectories(confPath.getParent());
			Files.writeString(confPath, formatConfigurationConf(cfg), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	private String readAndCleanupStartupLog(Path logPath) {
		if (logPath == null) {
			return "";
		}
		try {
			String content = Files.isRegularFile(logPath)
					? Files.readString(logPath, StandardCharsets.UTF_8).trim()
					: "";
			Files.deleteIfExists(logPath);
			return content;
		} catch (Exception ignored) {
			return "";
		}
	}

	private String buildAauExitError(int code, String errOut) {
		String trimmed = errOut == null ? "" : errOut.trim();
		if (trimmed.length() > 2000) {
			trimmed = "...\n" + trimmed.substring(trimmed.length() - 2000);
		}
		if (trimmed.isEmpty()) {
			return "AAU/base.py exited with code " + code;
		}
		return "AAU/base.py exited with code " + code + ":\n" + trimmed;
	}

	public synchronized boolean isLocalAauRunning() {
		if (localAauProcess == null) {
			return false;
		}
		if (localAauProcess.isAlive()) {
			return true;
		}
		int code = localAauProcess.exitValue();
		String errOut = readAndCleanupStartupLog(localAauStartupLog);
		localAauStartupLog = null;
		localAauProcess = null;
		this.lastAauError = buildAauExitError(code, errOut);
		return false;
	}

	@PreDestroy
	public synchronized void stopLocalAauOnShutdown() {
		if (localAauProcess != null && localAauProcess.isAlive()) {
			localAauProcess.destroy();
		}
		readAndCleanupStartupLog(localAauStartupLog);
		localAauStartupLog = null;
	}

	@GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getStatus() {
		boolean running = isLocalAauRunning();
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("remoteAau", remoteAau);
		resp.put("localAauRunning", running);
		resp.put("lastError", running ? "" : lastAauError);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/settings", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> updateAauSettings(@RequestBody Map<String, Object> body) {
		ResponseEntity<Map<String, Object>> resp = updateAauSettingsInternal(body);
		if (resp.getStatusCode().is2xxSuccessful()) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private synchronized ResponseEntity<Map<String, Object>> updateAauSettingsInternal(Map<String, Object> body) {
		if (body != null && body.containsKey("remoteAau")) {
			this.remoteAau = Boolean.parseBoolean(String.valueOf(body.get("remoteAau")));
			persistRemoteAauToConfig(this.remoteAau);
			if (networkTrafficTracker != null) {
				networkTrafficTracker.setRemoteAauMode(this.remoteAau);
			}
		}
		if (!this.remoteAau && !isAauConfigReadyInContainer(resolveConfigPath())) {
			applyDefaultAauPresetIfPresent();
			if (!isAauConfigReadyInContainer(resolveConfigPath())) {
				syncConfigFromLocalMqttInternal(true);
			}
		}
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("remoteAau", this.remoteAau);
		return ResponseEntity.ok(resp);
	}

	@GetMapping(value = "/logs", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getAauLogs() {
		Path defaultLogPath = resolveAauDir().resolve("script").resolve("log.txt");
		Path logPath = defaultLogPath;
		Map<String, Object> cfg = readConfigurationConf(resolveConfigPath());
		String configuredLog = stringVal(cfg.get("logFile"));
		if (!configuredLog.isEmpty()) {
			Path resolved = resolvePathWithinContainer(configuredLog);
			if (resolved != null) {
				logPath = resolved;
			}
		}
		String content = "";
		boolean exists = Files.isRegularFile(logPath);
		if (exists) {
			try {
				content = Files.readString(logPath, StandardCharsets.UTF_8);
			} catch (Exception ignored) {
			}
		}
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("exists", exists);
		resp.put("path", logPath.toAbsolutePath().normalize().toString());
		resp.put("content", content);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/start", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> startLocalAau() {
		ResponseEntity<Map<String, Object>> resp = startLocalAauInternal();
		if (resp.getStatusCode().is2xxSuccessful()) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private String missingCertificatesError() {
		if (isAauConfigReadyInContainer(resolveConfigPath())) {
			Map<String, Object> cfg = readConfigurationConf(resolveConfigPath());
			Path cert = resolvePathWithinContainer(stringVal(cfg.get("certificate")));
			Path key = resolvePathWithinContainer(stringVal(cfg.get("serverKey")));
			Path srv = resolvePathWithinContainer(stringVal(cfg.get("serverCertificate")));
			if (cert != null && Files.isRegularFile(cert)
					&& key != null && Files.isRegularFile(key)
					&& srv != null && Files.isRegularFile(srv)) {
				return null;
			}
		}
		if (mqttBridgeController != null) {
			if (!mqttBridgeController.areSharedCertificatesPresent()) {
				return mqttBridgeController.missingSharedCertificatesMessage();
			}
		} else {
			Path sharedDir = resolveProjectRoot().resolve("SHARED");
			if (!Files.isRegularFile(sharedDir.resolve("ca.crt"))
					|| !Files.isRegularFile(sharedDir.resolve("broker.crt"))
					|| !Files.isRegularFile(sharedDir.resolve("broker.key"))) {
				return "Certificates are not present in SHARED/ (ca.crt, broker.crt, broker.key). Forge Node cannot run without certificates — please create, restore, or upload certificates first.";
			}
		}
		return null;
	}

	private synchronized ResponseEntity<Map<String, Object>> startLocalAauInternal() {
		if (isLocalAauRunning()) {
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"localAauRunning", true,
					"message", "Local AAU is already running"
			));
		}

		this.lastAauError = "";
		readAndCleanupStartupLog(localAauStartupLog);
		localAauStartupLog = null;

		String missingCertErr = missingCertificatesError();
		if (missingCertErr != null) {
			this.lastAauError = missingCertErr;
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"localAauRunning", false,
					"certsPresent", false,
					"error", missingCertErr
			));
		}

		Path aauDir = resolveAauDir();
		Path basePy = aauDir.resolve("base.py");
		if (!Files.exists(basePy)) {
			this.lastAauError = "AAU/base.py not found";
			return ResponseEntity.status(404).body(Map.of(
					"ok", false,
					"localAauRunning", false,
					"error", this.lastAauError
			));
		}

		try {
			if (!isAauConfigReadyInContainer(resolveConfigPath())) {
				applyDefaultAauPresetIfPresent();
				if (!isAauConfigReadyInContainer(resolveConfigPath())) {
					syncConfigFromLocalMqttInternal(true);
				}
			}
			Map<String, Object> aauCfg = readConfigurationConf(resolveConfigPath());
			for (String certKey : List.of("certificate", "serverKey", "serverCertificate")) {
				Path certPath = resolvePathWithinContainer(stringVal(aauCfg.get(certKey)));
				if (certPath == null || !Files.isRegularFile(certPath)) {
					String err = "Cannot start Local AAU: missing certificate file for '" + certKey + "' (" + stringVal(aauCfg.get(certKey)) + "). Please create, restore, or upload certificates first.";
					this.lastAauError = err;
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"localAauRunning", false,
							"certsPresent", false,
							"error", err
					));
				}
			}
			Path startupLog = Files.createTempFile("forge-node-aau-", ".log");
			ProcessBuilder pb = new ProcessBuilder("python3", "base.py");
			pb.directory(aauDir.toFile());
			pb.environment().remove("FN_ADMIN_USER");
			pb.environment().remove("FN_ADMIN_PASSWORD");
			pb.redirectErrorStream(true);
			pb.redirectOutput(startupLog.toFile());
			localAauProcess = pb.start();
			localAauStartupLog = startupLog;

			boolean exited = localAauProcess.waitFor(1200, TimeUnit.MILLISECONDS);
			if (exited) {
				int code = localAauProcess.exitValue();
				localAauProcess = null;
				String errOut = readAndCleanupStartupLog(localAauStartupLog);
				localAauStartupLog = null;
				String errMsg = buildAauExitError(code, errOut);
				this.lastAauError = errMsg;
				if (monitorService != null) {
					monitorService.recordAdminAction("AAU Error", errMsg);
				}
				return ResponseEntity.status(500).body(Map.of(
						"ok", false,
						"localAauRunning", false,
						"error", errMsg
				));
			}
			startupLog.toFile().deleteOnExit();
			if (networkTrafficTracker != null) {
				networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_AAU, true);
			}
			if (monitorService != null) {
				monitorService.recordAdminAction("AAU Started", "Local AAU started");
			}

			return ResponseEntity.ok(Map.of(
					"ok", true,
					"localAauRunning", true
			));
		} catch (Exception e) {
			readAndCleanupStartupLog(localAauStartupLog);
			localAauStartupLog = null;
			this.lastAauError = "Failed to start AAU/base.py: " + e.getMessage();
			if (monitorService != null) {
				monitorService.recordAdminAction("AAU Error", this.lastAauError);
			}
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"localAauRunning", false,
					"error", this.lastAauError
			));
		}
	}

	@PostMapping(value = "/stop", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> stopLocalAau() {
		ResponseEntity<Map<String, Object>> resp = stopLocalAauInternal();
		if (resp.getStatusCode().is2xxSuccessful()) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private synchronized ResponseEntity<Map<String, Object>> stopLocalAauInternal() {
		this.lastAauError = "";
		if (networkTrafficTracker != null) {
			networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_AAU, false);
		}
		if (localAauProcess != null && localAauProcess.isAlive()) {
			localAauProcess.destroy();
			try {
				if (!localAauProcess.waitFor(3, TimeUnit.SECONDS)) {
					localAauProcess.destroyForcibly();
					localAauProcess.waitFor(1, TimeUnit.SECONDS);
				}
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			}
		}
		localAauProcess = null;
		readAndCleanupStartupLog(localAauStartupLog);
		localAauStartupLog = null;
		if (monitorService != null) {
			monitorService.recordAdminAction("AAU Stopped", "Local AAU stopped");
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"localAauRunning", false
		));
	}

	public synchronized boolean restartLocalAauIfRunning() {
		if (remoteAau || !isLocalAauRunning()) {
			return false;
		}
		ResponseEntity<Map<String, Object>> res = restartLocalAauInternal();
		Map<String, Object> body = res.getBody();
		return res.getStatusCode().is2xxSuccessful() && body != null && Boolean.TRUE.equals(body.get("localAauRunning"));
	}

	synchronized ResponseEntity<Map<String, Object>> restartLocalAauInternal() {
		stopLocalAauInternal();
		return startLocalAauInternal();
	}

	boolean isOperationalScriptName(String rawFileName) {
		if (rawFileName == null || rawFileName.isBlank()) {
			return false;
		}
		String fileName = Paths.get(rawFileName.trim()).getFileName().toString().trim();
		if ("working.fn".equalsIgnoreCase(fileName) || "script.fn".equalsIgnoreCase(fileName)) {
			return true;
		}
		String configured = stringVal(readConfigurationConf(resolveConfigPath()).get("scriptFile"));
		if (!configured.isEmpty()) {
			String cfgName = Paths.get(configured).getFileName().toString().trim();
			if (fileName.equalsIgnoreCase(cfgName)) {
				return true;
			}
		}
		Path defaultScriptConf = resolveAauDir().resolve("script").resolve("default-script.conf");
		if (Files.isRegularFile(defaultScriptConf)) {
			try {
				for (String raw : Files.readAllLines(defaultScriptConf, StandardCharsets.UTF_8)) {
					String line = raw.trim();
					if (line.startsWith("default_script") && line.contains("=")) {
						String defName = line.substring(line.indexOf('=') + 1).trim();
						if (fileName.equalsIgnoreCase(defName)) {
							return true;
						}
					}
				}
			} catch (Exception ignored) {
			}
		}
		return false;
	}

	@PostMapping(value = "/restart", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> restartAau(
			@RequestBody(required = false) Map<String, Object> body) {
		ResponseEntity<Map<String, Object>> resp = restartAauInternal(body);
		if (resp.getStatusCode().is2xxSuccessful()) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private synchronized ResponseEntity<Map<String, Object>> restartAauInternal(Map<String, Object> body) {
		if (!remoteAau) {
			ResponseEntity<Map<String, Object>> startResp = restartLocalAauInternal();
			Map<String, Object> payload = new LinkedHashMap<>();
			if (startResp.getBody() != null) {
				payload.putAll(startResp.getBody());
			}
			payload.put("mode", "local");
			payload.put("remoteAau", false);
			payload.put("restarted", Boolean.TRUE.equals(payload.get("localAauRunning")));
			return ResponseEntity.status(startResp.getStatusCode()).body(payload);
		}

		if (fileTransferController == null) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"mode", "remote",
					"remoteAau", true,
					"error", "MQTT admin publisher is unavailable"
			));
		}

		boolean syncScript = body != null && Boolean.parseBoolean(String.valueOf(body.getOrDefault("syncScript", "true")));
		String scriptContent = body != null && body.get("scriptContent") != null
				? String.valueOf(body.get("scriptContent"))
				: "";

		if (syncScript && scriptContent.trim().isEmpty()) {
			Path workingFn = resolveAauDir().resolve("script").resolve("working.fn");
			if (Files.isRegularFile(workingFn)) {
				try {
					scriptContent = Files.readString(workingFn, StandardCharsets.UTF_8);
				} catch (Exception ignored) {
				}
			}
		}

		String command;
		String commandType;
		if (syncScript && !scriptContent.trim().isEmpty()) {
			String b64 = Base64.getEncoder().encodeToString(scriptContent.getBytes(StandardCharsets.UTF_8));
			command = "applyScriptAndRestart(" + b64 + ")";
			commandType = "applyScriptAndRestart";
		} else {
			command = "restartAAU()";
			commandType = "restartAAU";
		}

		Map<String, Object> pushResult = fileTransferController.publishAdminCommands(List.of(command), 3.5);
		boolean ok = Boolean.TRUE.equals(pushResult.get("ok"));
		boolean aauResponded = Boolean.TRUE.equals(pushResult.get("aauResponded"));
		boolean restarted = Boolean.TRUE.equals(pushResult.get("restarted")) || aauResponded;

		Map<String, Object> out = new LinkedHashMap<>(pushResult);
		out.put("mode", "remote");
		out.put("remoteAau", true);
		out.put("commandType", commandType);
		out.put("restarted", restarted);
		if (monitorService != null) {
			monitorService.recordAdminAction(ok ? "AAU Restarted" : "AAU Error", "mode=remote, command=" + commandType);
		}
		return ResponseEntity.status(ok ? 200 : 502).body(out);
	}

	@GetMapping(value = "/files", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> listVolumeFiles() {
		Path projectRoot = resolveProjectRoot();
		List<Map<String, String>> files = new ArrayList<>();

		Path scriptDir = projectRoot.resolve("AAU").resolve("script");
		collectFiles(scriptDir, "script/", "AAU/script", files);
		Path defaultLog = scriptDir.resolve("log.txt").toAbsolutePath().normalize();
		if (!Files.exists(defaultLog)) {
			files.add(Map.of(
					"name", "log.txt",
					"group", "AAU/script",
					"relativePath", "script/log.txt",
					"absolutePath", defaultLog.toString()
			));
		}
		collectFiles(projectRoot.resolve("AAU").resolve("certs"), "certs/", "AAU/certs", files);
		collectFiles(projectRoot.resolve("SHARED"), "../SHARED/", "SHARED", files);

		return ResponseEntity.ok(Map.of(
				"ok", true,
				"containerRoot", projectRoot.toAbsolutePath().normalize().toString(),
				"files", files
		));
	}

	private void collectFiles(Path dir, String relPrefix, String group, List<Map<String, String>> out) {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> stream = Files.list(dir)) {
			stream.filter(Files::isRegularFile)
					.filter(p -> !MonitorService.isMonitorArtifactFile(p.getFileName().toString()))
					.sorted()
					.forEach(p -> {
						String name = p.getFileName().toString();
						out.add(Map.of(
								"name", name,
								"group", group,
								"relativePath", relPrefix + name,
								"absolutePath", p.toAbsolutePath().normalize().toString()
						));
					});
		} catch (Exception ignored) {
		}
	}

	@GetMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getConfig() {
		Path confPath = resolveConfigPath();
		Map<String, Object> cfg = (!remoteAau && !isAauConfigReadyInContainer(confPath))
				? syncConfigFromLocalMqttInternal(false)
				: readConfigurationConf(confPath);
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("remoteAau", remoteAau);
		resp.put("localAauRunning", isLocalAauRunning());
		resp.put("localMqttConfigFound", Files.isRegularFile(resolveLocalMqttConfPath()));
		resp.put("defaultConfig", readDefaultAauConfigName());
		resp.put("path", "AAU/configuration.conf");
		resp.put("config", cfg);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/sync-local-mqtt", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> syncFromLocalMqtt() {
		if (!Files.isRegularFile(resolveLocalMqttConfPath())) {
			return ResponseEntity.status(404).body(Map.of(
					"ok", false,
					"error", "helpers/mqtt-configuration.conf was not found"
			));
		}
		Map<String, Object> cfg = syncConfigFromLocalMqttInternal(true);
		mirrorToFullConfiguration();
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"path", "AAU/configuration.conf",
				"config", cfg
		));
	}

	private Path resolveLocalMqttConfPath() {
		Path root = resolveProjectRoot();
		Path p1 = root.resolve("helpers").resolve("mqtt-configuration.conf");
		if (Files.isRegularFile(p1)) {
			return p1;
		}
		Path p2 = root.resolve("heplers").resolve("mqtt-configuration.conf");
		if (Files.isRegularFile(p2)) {
			return p2;
		}
		return p1;
	}

	private Map<String, Object> syncConfigFromLocalMqttInternal(boolean writeToDisk) {
		Path confPath = resolveConfigPath();
		Map<String, Object> cfg = readConfigurationConf(confPath);
		Path localMqttConf = resolveLocalMqttConfPath();
		if (!Files.isRegularFile(localMqttConf)) {
			return cfg;
		}

		try {
			String content = Files.readString(localMqttConf, StandardCharsets.UTF_8);
			Map<String, String> local = parseKeyValueLines(content);
			Path projectRoot = resolveProjectRoot();
			Path aauDir = resolveAauDir();

			String currentScript = stringVal(cfg.get("scriptFile"));
			cfg.put("scriptFile", resolveScriptRelativePath(aauDir, currentScript));
			cfg.put("backupScriptFile", "");
			cfg.put("logFile", "script/log.txt");

			cfg.put("certificate", toAauRelativeCertPath(aauDir, projectRoot, local.get("ca.crt"), "ca.crt"));
			cfg.put("serverKey", toAauRelativeCertPath(aauDir, projectRoot, local.get("broker.key"), "broker.key"));
			cfg.put("serverCertificate", toAauRelativeCertPath(aauDir, projectRoot, local.get("broker.crt"), "broker.crt"));

			String addr = stringVal(local.get("address"));
			if (addr.isEmpty() || "0.0.0.0".equals(addr) || "::".equals(addr)) {
				addr = "127.0.0.1";
			}
			cfg.put("address", addr);

			String portStr = stringVal(local.get("port"));
			if (!portStr.isEmpty()) {
				try {
					int p = Integer.parseInt(portStr);
					if (p >= 1 && p <= 65535) {
						cfg.put("port", p);
					}
				} catch (NumberFormatException ignored) {
				}
			}

			String[] adminCreds = extractAdminCredentials(local.get("users"));
			if (!adminCreds[0].isEmpty()) {
				cfg.put("user", adminCreds[0]);
			}
			if (!adminCreds[1].isEmpty()) {
				cfg.put("password", adminCreds[1]);
			}

			if (writeToDisk) {
				String formatted = formatConfigurationConf(cfg);
				Files.createDirectories(confPath.getParent());
				Files.writeString(confPath, formatted, StandardCharsets.UTF_8);
				mirrorToDefaultAauPresetIfPresent(formatted);
			}
		} catch (Exception ignored) {
		}
		return cfg;
	}

	private Map<String, String> parseKeyValueLines(String content) {
		Map<String, String> map = new LinkedHashMap<>();
		if (content == null) {
			return map;
		}
		for (String raw : content.split("\\R")) {
			String line = raw.trim();
			if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
				continue;
			}
			int eq = line.indexOf('=');
			map.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
		}
		return map;
	}

	private String[] extractAdminCredentials(String usersRaw) {
		if (usersRaw == null || usersRaw.isBlank()) {
			return new String[] { "", "" };
		}
		String trimmed = usersRaw.trim();
		if (trimmed.startsWith("[")) trimmed = trimmed.substring(1);
		if (trimmed.endsWith("]")) trimmed = trimmed.substring(0, trimmed.length() - 1);
		String firstUser = "";
		String firstPass = "";
		for (String part : trimmed.split(",")) {
			String seg = part.trim();
			int eq = seg.indexOf('=');
			if (eq <= 0) continue;
			String u = seg.substring(0, eq).trim();
			String p = seg.substring(eq + 1).trim();
			if (firstUser.isEmpty()) {
				firstUser = u;
				firstPass = p;
			}
			if ("admin".equalsIgnoreCase(u)) {
				return new String[] { u, p };
			}
		}
		return new String[] { firstUser, firstPass };
	}

	private String resolveScriptRelativePath(Path aauDir, String currentScriptFile) {
		Path scriptDir = aauDir.resolve("script");
		if (currentScriptFile != null && !currentScriptFile.isBlank() && !isAbsolutePath(currentScriptFile)) {
			Path candidate = aauDir.resolve(currentScriptFile).normalize();
			if (candidate.startsWith(scriptDir) && Files.isRegularFile(candidate)) {
				return currentScriptFile;
			}
		}
		if (Files.isRegularFile(scriptDir.resolve("script.fn"))) {
			return "script/script.fn";
		}
		if (Files.isDirectory(scriptDir)) {
			try (Stream<Path> stream = Files.list(scriptDir)) {
				List<String> fnFiles = stream
						.filter(Files::isRegularFile)
						.map(p -> p.getFileName().toString())
						.filter(name -> name.toLowerCase().endsWith(".fn"))
						.sorted()
						.toList();
				for (String name : fnFiles) {
					if (!"working.fn".equals(name) && !"backup-script.fn".equals(name)) {
						return "script/" + name;
					}
				}
				if (!fnFiles.isEmpty()) {
					return "script/" + fnFiles.get(0);
				}
			} catch (Exception ignored) {
			}
		}
		return "script/script.fn";
	}

	private String toAauRelativeCertPath(Path aauDir, Path projectRoot, String configuredPath, String defaultFileName) {
		String fileName = defaultFileName;
		if (configuredPath != null && !configuredPath.isBlank()) {
			try {
				Path p = Paths.get(configuredPath.trim());
				if (!p.isAbsolute()) {
					p = projectRoot.resolve(p).normalize();
				}
				if (p.getFileName() != null) {
					fileName = p.getFileName().toString();
				}
				if (Files.isRegularFile(p) && p.normalize().startsWith(projectRoot.normalize())) {
					return aauDir.relativize(p.normalize()).toString().replace('\\', '/');
				}
			} catch (Exception ignored) {
			}
		}
		if (Files.isRegularFile(projectRoot.resolve("SHARED").resolve(fileName))) {
			return "../SHARED/" + fileName;
		}
		if (Files.isRegularFile(aauDir.resolve("certs").resolve(defaultFileName))) {
			return "certs/" + defaultFileName;
		}
		return "../SHARED/" + defaultFileName;
	}

	private String validateAndBuildConfig(Map<String, Object> body, Map<String, Object> saved) {
		if (body == null) {
			return "Missing request body";
		}

		for (String key : REQUIRED_PATH_KEYS) {
			String val = stringVal(body.get(key));
			if (val.isEmpty()) {
				return key + " is mandatory and must not be empty";
			}
			Path resolved = resolvePathWithinContainer(val);
			if (resolved == null) {
				return key + " must point inside the container (e.g. " + resolveProjectRoot() + "/AAU/... or relative to AAU/)";
			}
			if (!"logFile".equals(key) && !Files.isRegularFile(resolved)) {
				return key + " does not exist inside the container: " + resolved;
			}
		}

		String backupScriptFile = stringVal(body.get("backupScriptFile"));
		if (!backupScriptFile.isEmpty()) {
			Path resolvedBackup = resolvePathWithinContainer(backupScriptFile);
			if (resolvedBackup == null) {
				return "backupScriptFile must point inside the container";
			}
			if (!Files.isRegularFile(resolvedBackup)) {
				return "backupScriptFile does not exist inside the container: " + resolvedBackup;
			}
		}

		String address = stringVal(body.get("address"));
		if (address.isEmpty()) {
			return "MQTT IP address is mandatory";
		}

		int port;
		try {
			port = Integer.parseInt(String.valueOf(body.get("port")).trim());
			if (port < 1 || port > 65535) {
				throw new NumberFormatException("out of range");
			}
		} catch (Exception e) {
			return "MQTT server port must be a number between 1 and 65535";
		}

		String user = stringVal(body.get("user"));
		if (user.isEmpty()) {
			return "user is mandatory";
		}

		String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
		if (password.isEmpty()) {
			return "password is mandatory";
		}

		saved.put("scriptFile", stringVal(body.get("scriptFile")));
		saved.put("backupScriptFile", backupScriptFile);
		saved.put("logFile", stringVal(body.get("logFile")));
		saved.put("certificate", stringVal(body.get("certificate")));
		saved.put("serverKey", stringVal(body.get("serverKey")));
		saved.put("serverCertificate", stringVal(body.get("serverCertificate")));
		saved.put("address", address);
		saved.put("port", port);
		saved.put("user", user);
		saved.put("password", password);
		return null;
	}

	@PostMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> saveConfig(@RequestBody Map<String, Object> body) {
		Map<String, Object> saved = new LinkedHashMap<>();
		String validationError = validateAndBuildConfig(body, saved);
		if (validationError != null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", validationError));
		}

		try {
			Path confPath = resolveConfigPath();
			String formatted = formatConfigurationConf(saved);
			Files.createDirectories(confPath.getParent());
			Files.writeString(confPath, formatted, StandardCharsets.UTF_8);
			mirrorToDefaultAauPresetIfPresent(formatted);
			mirrorToFullConfiguration();

			return ResponseEntity.ok(Map.of(
					"ok", true,
					"path", "AAU/configuration.conf",
					"config", saved
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to write AAU/configuration.conf: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/configs/list", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> listSavedAauConfigs() {
		Path dir = resolveLocalAauConfigsDir();
		String defaultConfig = readDefaultAauConfigName();
		List<Map<String, Object>> files = new ArrayList<>();
		if (Files.isDirectory(dir)) {
			try (Stream<Path> stream = Files.list(dir)) {
				stream.filter(Files::isRegularFile)
						.map(p -> p.getFileName().toString())
						.filter(name -> !"default-configuration".equals(name) && name.toLowerCase().endsWith(".conf"))
						.sorted()
						.forEach(name -> files.add(Map.of(
								"name", name,
								"isDefault", name.equals(defaultConfig)
						)));
			} catch (Exception ignored) {
			}
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"defaultConfig", defaultConfig,
				"files", files
		));
	}

	@PostMapping(value = "/configs/save", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> saveNamedAauConfig(@RequestBody Map<String, Object> body) {
		ResponseEntity<Map<String, Object>> resp = saveNamedAauConfigInternal(body);
		if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null && Boolean.TRUE.equals(resp.getBody().get("isDefault"))) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private synchronized ResponseEntity<Map<String, Object>> saveNamedAauConfigInternal(Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String fileName = sanitizeAauConfFileName(body.get("fileName") == null ? "" : String.valueOf(body.get("fileName")));
		if (fileName == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Valid configuration name is required (cannot be 'default-configuration')"));
		}

		Map<String, Object> saved = new LinkedHashMap<>();
		String validationError = validateAndBuildConfig(body, saved);
		if (validationError != null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", validationError));
		}

		try {
			Path dir = resolveLocalAauConfigsDir();
			Files.createDirectories(dir);
			Path target = dir.resolve(fileName).normalize();
			if (!target.startsWith(dir.normalize())) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid file path"));
			}
			String content = formatConfigurationConf(saved);
			Files.writeString(target, content, StandardCharsets.UTF_8);

			boolean setAsDefault = Boolean.parseBoolean(String.valueOf(body.getOrDefault("setAsDefault", false)));
			if (setAsDefault) {
				Files.writeString(dir.resolve("default-configuration"), fileName, StandardCharsets.UTF_8);
				Path confPath = resolveConfigPath();
				Files.createDirectories(confPath.getParent());
				Files.writeString(confPath, content, StandardCharsets.UTF_8);
			}

			String activeDefault = readDefaultAauConfigName();
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"fileName", fileName,
					"isDefault", fileName.equals(activeDefault),
					"defaultConfig", activeDefault,
					"path", "AAU/script/localAAUconfigurations/" + fileName,
					"config", saved
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save AAU configuration: " + e.getMessage()
			));
		}
	}

	@PostMapping(value = "/configs/load", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> loadNamedAauConfig(@RequestBody Map<String, Object> body) {
		ResponseEntity<Map<String, Object>> resp = loadNamedAauConfigInternal(body);
		if (resp.getStatusCode().is2xxSuccessful()) {
			mirrorToFullConfiguration();
		}
		return resp;
	}

	private synchronized ResponseEntity<Map<String, Object>> loadNamedAauConfigInternal(Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String fileName = sanitizeAauConfFileName(body.get("fileName") == null ? "" : String.valueOf(body.get("fileName")));
		if (fileName == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid configuration filename"));
		}

		try {
			Path dir = resolveLocalAauConfigsDir();
			Path source = dir.resolve(fileName).normalize();
			if (!source.startsWith(dir.normalize()) || !Files.isRegularFile(source)) {
				return ResponseEntity.status(404).body(Map.of(
						"ok", false,
						"error", "AAU configuration not found: " + fileName
				));
			}
			Map<String, Object> cfg = readConfigurationConf(source);
			Path confPath = resolveConfigPath();
			Files.createDirectories(confPath.getParent());
			Files.writeString(confPath, formatConfigurationConf(cfg), StandardCharsets.UTF_8);

			boolean setAsDefault = Boolean.parseBoolean(String.valueOf(body.getOrDefault("setAsDefault", false)));
			if (setAsDefault) {
				Files.createDirectories(dir);
				Files.writeString(dir.resolve("default-configuration"), fileName, StandardCharsets.UTF_8);
			}

			String activeDefault = readDefaultAauConfigName();
			return ResponseEntity.ok(Map.of(
					"ok", true,
					"fileName", fileName,
					"isDefault", fileName.equals(activeDefault),
					"defaultConfig", activeDefault,
					"config", cfg
			));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to load AAU configuration: " + e.getMessage()
			));
		}
	}

	private Map<String, Object> readConfigurationConf(Path confPath) {
		Map<String, Object> cfg = new LinkedHashMap<>();
		cfg.put("scriptFile", "script/script.fn");
		cfg.put("backupScriptFile", "script/backup-script.fn");
		cfg.put("logFile", "script/log.txt");
		cfg.put("certificate", "certs/ca.crt");
		cfg.put("serverKey", "certs/broker.key");
		cfg.put("serverCertificate", "certs/broker.crt");
		cfg.put("address", "192.168.0.24");
		cfg.put("port", 8883);
		cfg.put("user", "admin");
		cfg.put("password", "");

		if (!Files.exists(confPath)) {
			return cfg;
		}
		try {
			List<String> lines = Files.readAllLines(confPath, StandardCharsets.UTF_8);
			for (String raw : lines) {
				String line = raw.trim();
				if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
					continue;
				}
				int eq = line.indexOf('=');
				String key = line.substring(0, eq).trim();
				String val = line.substring(eq + 1).trim();
				if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
					val = val.substring(1, val.length() - 1);
				}
				if ("port".equals(key)) {
					try {
						cfg.put("port", Integer.parseInt(val));
					} catch (NumberFormatException ignored) {
					}
				} else if (cfg.containsKey(key)) {
					cfg.put(key, val);
				}
			}
		} catch (Exception ignored) {
		}
		return cfg;
	}

	private String formatConfigurationConf(Map<String, Object> cfg) {
		StringBuilder sb = new StringBuilder();
		sb.append("scriptFile = \"").append(escapeConf(cfg.get("scriptFile"))).append("\"\n");
		sb.append("backupScriptFile = \"").append(escapeConf(cfg.get("backupScriptFile"))).append("\"\n");
		sb.append("logFile = \"").append(escapeConf(cfg.get("logFile"))).append("\"\n");
		sb.append("certificate = \"").append(escapeConf(cfg.get("certificate"))).append("\"\n");
		sb.append("serverKey = \"").append(escapeConf(cfg.get("serverKey"))).append("\"\n");
		sb.append("serverCertificate = \"").append(escapeConf(cfg.get("serverCertificate"))).append("\"\n");
		sb.append("address = \"").append(escapeConf(cfg.get("address"))).append("\"\n");
		sb.append("port = ").append(cfg.get("port")).append("\n");
		sb.append("user = \"").append(escapeConf(cfg.get("user"))).append("\"\n");
		sb.append("password = \"").append(escapeConf(cfg.get("password"))).append("\"\n");
		return sb.toString();
	}

	private String stringVal(Object obj) {
		return obj == null ? "" : String.valueOf(obj).trim();
	}

	private Path resolvePathWithinContainer(String rawPath) {
		if (rawPath == null || rawPath.isBlank()) {
			return null;
		}
		String p = rawPath.trim();
		if (p.startsWith("\\") || (p.length() >= 2 && Character.isLetter(p.charAt(0)) && p.charAt(1) == ':')) {
			return null;
		}
		try {
			Path projectRoot = resolveProjectRoot().toAbsolutePath().normalize();
			Path candidate = p.startsWith("/")
					? Paths.get(p).toAbsolutePath().normalize()
					: resolveAauDir().resolve(p).toAbsolutePath().normalize();
			return candidate.startsWith(projectRoot) ? candidate : null;
		} catch (Exception e) {
			return null;
		}
	}

	private boolean isAbsolutePath(String p) {
		if (p.startsWith("/") || p.startsWith("\\")) {
			return true;
		}
		return p.length() >= 2 && Character.isLetter(p.charAt(0)) && p.charAt(1) == ':';
	}

	private String escapeConf(Object obj) {
		String s = obj == null ? "" : String.valueOf(obj);
		return s.replace("\"", "\\\"");
	}

	// --- Package-private helpers for InstanceConfigController ---

	boolean isRemoteAau() {
		return remoteAau;
	}

	synchronized void setRemoteAauInMemory(boolean remoteAau) {
		this.remoteAau = remoteAau;
		persistRemoteAauToConfig(remoteAau);
		if (networkTrafficTracker != null) {
			networkTrafficTracker.setRemoteAauMode(remoteAau);
		}
	}

	String getDefaultAauConfigName() {
		return readDefaultAauConfigName();
	}

	Map<String, Object> getAauConfigSnapshot() {
		return readConfigurationConf(resolveConfigPath());
	}

	synchronized void restorePreconfiguredAau(
			boolean newRemoteAau,
			String defaultConfigName,
			Map<String, Object> cfgFields
	) {
		setRemoteAauInMemory(newRemoteAau);
		String cleanDef = sanitizeAauConfFileName(defaultConfigName);
		boolean appliedFromPreset = false;
		if (cleanDef != null) {
			Path dir = resolveLocalAauConfigsDir();
			Path source = dir.resolve(cleanDef).normalize();
			if (source.startsWith(dir.normalize()) && Files.isRegularFile(source)) {
				try {
					Files.createDirectories(dir);
					Files.writeString(dir.resolve("default-configuration"), cleanDef, StandardCharsets.UTF_8);
					Map<String, Object> cfg = readConfigurationConf(source);
					Path confPath = resolveConfigPath();
					Files.createDirectories(confPath.getParent());
					Files.writeString(confPath, formatConfigurationConf(cfg), StandardCharsets.UTF_8);
					appliedFromPreset = true;
				} catch (Exception ignored) {
				}
			}
		}
		if (!appliedFromPreset && cfgFields != null && !stringVal(cfgFields.get("scriptFile")).isEmpty()) {
			try {
				Map<String, Object> merged = readConfigurationConf(resolveConfigPath());
				for (String k : List.of("scriptFile", "backupScriptFile", "logFile", "certificate", "serverKey", "serverCertificate", "address", "user", "password")) {
					if (cfgFields.containsKey(k)) {
						merged.put(k, stringVal(cfgFields.get(k)));
					}
				}
				if (cfgFields.get("port") != null) {
					try {
						int p = Integer.parseInt(String.valueOf(cfgFields.get("port")).trim());
						if (p >= 1 && p <= 65535) {
							merged.put("port", p);
						}
					} catch (NumberFormatException ignored) {
					}
				}
				Path confPath = resolveConfigPath();
				Files.createDirectories(confPath.getParent());
				Files.writeString(confPath, formatConfigurationConf(merged), StandardCharsets.UTF_8);
			} catch (Exception ignored) {
			}
		}
	}

	ResponseEntity<Map<String, Object>> startLocalAauForStartup() {
		return startLocalAauInternal();
	}
}
