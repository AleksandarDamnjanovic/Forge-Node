package com.aleksandar_damnjanovic.fn_api_bridge;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

@RestController
@RequestMapping("/api/node")
public class NodeApiController {

	private final ApiBridgeStateService state;

	public NodeApiController(ApiBridgeStateService state) {
		this.state = state;
	}

	@GetMapping(value = "/stream/{topic}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public ResponseEntity<?> streamInstructions(
			HttpServletRequest req,
			@PathVariable String topic,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass) {
		String[] creds = extractCredentials(req, qUser, qPass, topic);
		try {
			ApiBridgeStateService.NodeSession session = state.authenticateAndGetSession(topic, creds[0], creds[1]);
			SseEmitter emitter = state.registerSse(session);
			return ResponseEntity.ok()
					.header("Cache-Control", "no-cache")
					.header("X-Accel-Buffering", "no")
					.body(emitter);
		} catch (ApiBridgeStateService.UnauthorizedNodeException u) {
			return ResponseEntity.status(401).contentType(MediaType.TEXT_PLAIN).body("ERR: " + u.getMessage());
		} catch (ApiBridgeStateService.BridgeNotConfiguredException cfg) {
			return ResponseEntity.status(503).contentType(MediaType.TEXT_PLAIN).body("ERR: " + cfg.getMessage());
		} catch (Exception e) {
			return ResponseEntity.status(502).contentType(MediaType.TEXT_PLAIN).body("ERR: " + e.getMessage());
		}
	}

	@PostMapping(value = "/publish/{topic}", produces = MediaType.TEXT_PLAIN_VALUE)
	public ResponseEntity<String> publishRaw(
			HttpServletRequest req,
			@PathVariable String topic,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			@RequestBody(required = false) String rawPayload) {
		String[] creds = extractCredentials(req, qUser, qPass, topic);
		try {
			state.publishRaw(topic, creds[0], creds[1], rawPayload);
			return ResponseEntity.ok("OK");
		} catch (ApiBridgeStateService.UnauthorizedNodeException u) {
			return ResponseEntity.status(401).body("ERR: " + u.getMessage());
		} catch (ApiBridgeStateService.BridgeNotConfiguredException cfg) {
			return ResponseEntity.status(503).body("ERR: " + cfg.getMessage());
		} catch (Exception e) {
			return ResponseEntity.status(502).body("ERR: " + e.getMessage());
		}
	}

	@PostMapping(value = "/sync/{topic}", produces = MediaType.TEXT_PLAIN_VALUE)
	public ResponseEntity<String> syncRaw(
			HttpServletRequest req,
			@PathVariable String topic,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			@RequestBody(required = false) String rawPayload) {
		String[] creds = extractCredentials(req, qUser, qPass, topic);
		try {
			ApiBridgeStateService.NodeSession session = state.authenticateAndGetSession(topic, creds[0], creds[1]);
			String cleanPayload = rawPayload == null ? "" : rawPayload.trim();
			if (!cleanPayload.isEmpty()) {
				session.client.publish(session.topic, cleanPayload);
			}
			List<String> instructions = state.drainInstructions(session);
			return ResponseEntity.ok(String.join(" ", instructions));
		} catch (ApiBridgeStateService.UnauthorizedNodeException u) {
			return ResponseEntity.status(401).body("ERR: " + u.getMessage());
		} catch (ApiBridgeStateService.BridgeNotConfiguredException cfg) {
			return ResponseEntity.status(503).body("ERR: " + cfg.getMessage());
		} catch (Exception e) {
			return ResponseEntity.status(502).body("ERR: " + e.getMessage());
		}
	}

	private String[] extractCredentials(HttpServletRequest req, String qUser, String qPass, String topic) {
		String u = req.getHeader("X-Node-User");
		String p = req.getHeader("X-Node-Pass");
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
		if ((u == null || u.isBlank()) && qUser != null && !qUser.isBlank()) {
			u = qUser;
		}
		if ((u == null || u.isBlank()) && topic != null && !topic.isBlank()) {
			u = topic.trim();
		}
		if ((p == null || p.isEmpty()) && qPass != null) {
			p = qPass;
		}
		return new String[]{u == null ? "" : u.trim(), p == null ? "" : p};
	}
}
