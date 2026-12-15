package com.aleksandar_damnjanovic.fn_api_bridge;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class ApiBridgeAdminController {

	private final String adminUsername;
	private final String adminPassword;
	private final ApiBridgeStateService state;

	public ApiBridgeAdminController(
			@Value("${bridge.admin.username:bridge_admin}") String adminUsername,
			@Value("${bridge.admin.password:bridge_pass}") String adminPassword,
			ApiBridgeStateService state
	) {
		this.adminUsername = adminUsername;
		this.adminPassword = adminPassword;
		this.state = state;
	}

	private boolean isAuthorized(HttpServletRequest req) {
		String u = req.getHeader("X-Bridge-User");
		String p = req.getHeader("X-Bridge-Pass");
		if (u == null || p == null) {
			String auth = req.getHeader("Authorization");
			if (auth != null && auth.regionMatches(true, 0, "Basic ", 0, 6)) {
				try {
					String decoded = new String(Base64.getDecoder().decode(auth.substring(6).trim()), StandardCharsets.UTF_8);
					int idx = decoded.indexOf(':');
					if (idx > 0) {
						u = decoded.substring(0, idx);
						p = decoded.substring(idx + 1);
					}
				} catch (Exception ignored) {
				}
			}
		}
		if (u == null || p == null) {
			return false;
		}
		return MessageDigest.isEqual(u.getBytes(StandardCharsets.UTF_8), adminUsername.getBytes(StandardCharsets.UTF_8))
				&& MessageDigest.isEqual(p.getBytes(StandardCharsets.UTF_8), adminPassword.getBytes(StandardCharsets.UTF_8));
	}

	private ResponseEntity<Map<String, Object>> unauthorized() {
		return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid fn-api-bridge admin credentials"));
	}

	@PostMapping(value = "/connect", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> connect(HttpServletRequest req) {
		if (!isAuthorized(req)) return unauthorized();
		return ResponseEntity.ok(Map.of("ok", true, "status", "connected"));
	}

	@PostMapping(value = "/disconnect", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> disconnect(HttpServletRequest req) {
		if (!isAuthorized(req)) return unauthorized();
		state.closeAllSessions();
		return ResponseEntity.ok(Map.of("ok", true, "status", "disconnected"));
	}

	@GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> status(HttpServletRequest req) {
		if (!isAuthorized(req)) return unauthorized();
		return ResponseEntity.ok(state.getStatusSnapshot());
	}

	@PostMapping(value = "/certs", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> uploadCerts(
			HttpServletRequest req,
			@RequestBody(required = false) Map<String, Object> body) {
		if (!isAuthorized(req)) return unauthorized();
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String caCrt = body.get("caCrt") == null ? "" : String.valueOf(body.get("caCrt")).trim();
		String brokerCrt = body.get("brokerCrt") == null ? "" : String.valueOf(body.get("brokerCrt")).trim();
		if (caCrt.isEmpty() && brokerCrt.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "At least one certificate (caCrt or brokerCrt) is required"));
		}
		state.saveCerts(caCrt, brokerCrt);
		return ResponseEntity.ok(Map.of("ok", true, "hasCerts", state.hasCerts()));
	}

	@PostMapping(value = "/broker", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> configureBroker(
			HttpServletRequest req,
			@RequestBody(required = false) Map<String, Object> body) {
		if (!isAuthorized(req)) return unauthorized();
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String host = body.get("host") == null ? "" : String.valueOf(body.get("host")).trim();
		int port = 8883;
		if (body.get("port") instanceof Number n) {
			port = n.intValue();
		} else if (body.get("port") != null) {
			try {
				port = Integer.parseInt(String.valueOf(body.get("port")).trim());
			} catch (NumberFormatException ignored) {
			}
		}
		if (host.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "MQTT broker host is required"));
		}
		boolean reset = Boolean.parseBoolean(String.valueOf(body.getOrDefault("resetSessions", true)));
		state.setBrokerConfig(host, port, reset);
		return ResponseEntity.ok(state.getStatusSnapshot());
	}
}
