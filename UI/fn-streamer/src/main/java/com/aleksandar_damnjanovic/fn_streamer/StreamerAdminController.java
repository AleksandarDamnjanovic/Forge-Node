package com.aleksandar_damnjanovic.fn_streamer;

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
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class StreamerAdminController {

	private final String adminUsername;
	private final String adminPassword;
	private final StreamerStateService state;

	public StreamerAdminController(
			@Value("${streamer.admin.username:streamer_admin}") String adminUsername,
			@Value("${streamer.admin.password:streamer_pass}") String adminPassword,
			StreamerStateService state
	) {
		this.adminUsername = adminUsername;
		this.adminPassword = adminPassword;
		this.state = state;
	}

	private boolean isAuthorized(HttpServletRequest req) {
		String u = req.getHeader("X-Streamer-User");
		String p = req.getHeader("X-Streamer-Pass");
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
		return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid streamer admin credentials"));
	}

	@PostMapping(value = "/connect", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> connect(HttpServletRequest req) {
		if (!isAuthorized(req)) return unauthorized();
		return ResponseEntity.ok(Map.of("ok", true, "status", "connected"));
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
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing body"));
		}
		String caCrt = body.get("caCrt") == null ? "" : String.valueOf(body.get("caCrt"));
		String brokerCrt = body.get("brokerCrt") == null ? "" : String.valueOf(body.get("brokerCrt"));
		state.saveCerts(caCrt, brokerCrt);
		return ResponseEntity.ok(Map.of("ok", true, "hasCerts", state.hasCerts()));
	}

	@SuppressWarnings("unchecked")
	@PostMapping(value = "/attach", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> attachNodes(
			HttpServletRequest req,
			@RequestBody(required = false) Map<String, Object> body) {
		if (!isAuthorized(req)) return unauthorized();
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing body"));
		}

		List<StreamerStateService.StreamNodeConfig> nodes = new ArrayList<>();
		Object rawNodes = body.get("streamNodes");
		if (rawNodes instanceof List<?> list) {
			for (Object item : list) {
				if (item instanceof Map<?, ?> m) {
					StreamerStateService.StreamNodeConfig cfg = new StreamerStateService.StreamNodeConfig();
					cfg.index = m.get("index") instanceof Number n ? n.intValue() : 0;
					cfg.name = str(m.get("name"));
					cfg.topic = str(m.get("topic"));
					cfg.user = str(m.get("user"));
					cfg.password = str(m.get("password"));
					Object rawCtrls = m.get("controls");
					if (rawCtrls instanceof List<?> cList) {
						for (Object cObj : cList) {
							if (cObj instanceof Map<?, ?> cm) {
								StreamerStateService.ControlSpec cs = new StreamerStateService.ControlSpec();
								cs.varName = str(cm.get("varName"));
								cs.mode = str(cm.get("mode"));
								cs.extension = str(cm.get("extension"));
								cfg.controls.add(cs);
							}
						}
					}
					nodes.add(cfg);
				}
			}
		}

		List<StreamerStateService.DelegateAuthConfig> delegates = new ArrayList<>();
		Object rawDelegates = body.get("delegates");
		if (rawDelegates instanceof List<?> dList) {
			for (Object item : dList) {
				if (item instanceof Map<?, ?> m) {
					StreamerStateService.DelegateAuthConfig d = new StreamerStateService.DelegateAuthConfig();
					d.index = m.get("index") instanceof Number n ? n.intValue() : 0;
					d.username = str(m.get("username"));
					d.password = str(m.get("password"));
					Object rawRefs = m.get("allowedRefs");
					if (rawRefs instanceof List<?> rList) {
						for (Object r : rList) {
							if (r != null) d.allowedRefs.add(String.valueOf(r).trim());
						}
					}
					delegates.add(d);
				}
			}
		}

		state.attach(nodes, delegates);
		return ResponseEntity.ok(state.getStatusSnapshot());
	}

	@PostMapping(value = "/channel/open", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> openChannel(
			HttpServletRequest req,
			@RequestBody(required = false) Map<String, Object> body) {
		if (!isAuthorized(req)) return unauthorized();
		if (body == null) return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing body"));
		String topic = str(body.get("topic"));
		String varName = str(body.get("varName"));
		String mode = str(body.get("mode"));
		String extension = str(body.get("extension"));
		if (topic.isEmpty() || varName.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "topic and varName required"));
		}
		StreamerStateService.ChannelState cs = state.openChannel(topic, varName, mode, extension);
		return ResponseEntity.ok(Map.of("ok", true, "channel", cs.key, "open", cs.open));
	}

	@PostMapping(value = "/channel/close", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> closeChannel(
			HttpServletRequest req,
			@RequestBody(required = false) Map<String, Object> body) {
		if (!isAuthorized(req)) return unauthorized();
		if (body == null) return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing body"));
		String topic = str(body.get("topic"));
		String varName = str(body.get("varName"));
		if (topic.isEmpty() || varName.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "topic and varName required"));
		}
		StreamerStateService.ChannelState cs = state.closeChannel(topic, varName);
		return ResponseEntity.ok(Map.of("ok", true, "channel", cs.key, "open", cs.open));
	}

	private String str(Object o) {
		return o == null ? "" : String.valueOf(o).trim();
	}
}
