package com.aleksandar_damnjanovic.forge_node;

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
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tracks whether a user has viewed/acknowledged the basic Spark setup instructions
 * via AAU/script/basic-instructions/basic_instruction_checked.conf.
 */
@RestController
@RequestMapping("/api/basic-instructions")
public class BasicInstructionController {

	private static final String CONF_REL_PATH = "AAU/script/basic-instructions/basic_instruction_checked.conf";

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

	private Path resolveConfigDir() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("basic-instructions");
	}

	private Path resolveConfigFile() {
		return resolveConfigDir().resolve("basic_instruction_checked.conf");
	}

	private static boolean parseBool(String raw, boolean fallback) {
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String v = raw.trim();
		if ("true".equalsIgnoreCase(v) || "1".equals(v) || "yes".equalsIgnoreCase(v)) {
			return true;
		}
		if ("false".equalsIgnoreCase(v) || "0".equals(v) || "no".equalsIgnoreCase(v)) {
			return false;
		}
		return fallback;
	}

	private Map<String, String> readConfigMap(Path file) {
		Map<String, String> map = new LinkedHashMap<>();
		if (!Files.isRegularFile(file)) {
			return map;
		}
		try {
			for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String line = raw.trim();
				if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
					continue;
				}
				int eq = line.indexOf('=');
				String key = line.substring(0, eq).trim();
				String val = line.substring(eq + 1).trim();
				map.put(key, val);
			}
		} catch (Exception ignored) {
		}
		return map;
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> getStatus() {
		Path file = resolveConfigFile();
		boolean exists = Files.isRegularFile(file);
		Map<String, String> cfg = exists ? readConfigMap(file) : Map.of();
		boolean checked = exists && parseBool(cfg.get("checked"), false);
		String checkedAt = checked ? cfg.getOrDefault("checked_at", "") : "";

		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("exists", exists);
		resp.put("checked", checked);
		resp.put("checkedAt", checkedAt);
		resp.put("path", CONF_REL_PATH);
		return ResponseEntity.ok(resp);
	}

	@PostMapping(value = "/check", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> markChecked(
			@RequestBody(required = false) Map<String, Object> body
	) {
		boolean checked = true;
		if (body != null && body.containsKey("checked") && body.get("checked") != null) {
			checked = parseBool(String.valueOf(body.get("checked")), true);
		}

		try {
			Path dir = resolveConfigDir();
			Files.createDirectories(dir);
			String checkedAt = checked ? Instant.now().toString() : "";

			StringBuilder sb = new StringBuilder();
			sb.append("# Forge Node — Basic Setup Instructions Acknowledgment\n");
			sb.append("checked=").append(checked).append("\n");
			if (!checkedAt.isEmpty()) {
				sb.append("checked_at=").append(checkedAt).append("\n");
			}

			Files.writeString(resolveConfigFile(), sb.toString(), StandardCharsets.UTF_8);

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("exists", true);
			resp.put("checked", checked);
			resp.put("checkedAt", checkedAt);
			resp.put("path", CONF_REL_PATH);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save basic_instruction_checked.conf: " + e.getMessage()
			));
		}
	}
}
