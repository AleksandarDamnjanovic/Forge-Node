package com.aleksandar_damnjanovic.fn_streamer;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/stream")
public class StreamHttpController {

	private final StreamerStateService state;

	public StreamHttpController(StreamerStateService state) {
		this.state = state;
	}

	@PostMapping(value = "/{topic}/{varName}")
	public ResponseEntity<Map<String, Object>> ingestOnce(
			@PathVariable String topic,
			@PathVariable String varName,
			HttpServletRequest req,
			@RequestBody(required = false) byte[] payload) {
		String[] creds = extractCredentials(req, "X-Stream-User", "X-Stream-Pass", null, null);
		if (!state.authenticateStreamNode(topic, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid stream node credentials"));
		}
		if (!state.isChannelOpen(topic, varName)) {
			return ResponseEntity.status(423).body(Map.of("ok", false, "error", "Stream channel is closed"));
		}
		StreamerStateService.ChannelState cs = state.getChannel(topic, varName);
		byte[] bytes = payload == null ? new byte[0] : payload;
		cs.lastPayload = bytes;
		cs.updatedAt = System.currentTimeMillis();
		if ("once".equals(cs.mode)) {
			cs.open = false;
		}
		return ResponseEntity.ok(Map.of("ok", true, "bytes", bytes.length, "mode", cs.mode));
	}

	@GetMapping(value = "/{topic}/{varName}")
	public ResponseEntity<?> fetchOnce(
			@PathVariable String topic,
			@PathVariable String varName,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			HttpServletRequest req) {
		String[] creds = extractCredentials(req, "X-Delegate-User", "X-Delegate-Pass", qUser, qPass);
		if (!state.authenticateDelegate(topic, varName, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized delegate"));
		}
		StreamerStateService.ChannelState cs = state.getChannel(topic, varName);
		if (cs == null || cs.lastPayload.length == 0) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "No stream data available yet"));
		}
		MediaType ct = contentTypeForExtension(cs.extension);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + state.cleanVarName(varName) + cs.extension + "\"")
				.contentType(ct)
				.body(cs.lastPayload);
	}

	private String[] extractCredentials(HttpServletRequest req, String userHeader, String passHeader, String qUser, String qPass) {
		String u = req.getHeader(userHeader);
		String p = req.getHeader(passHeader);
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
		if ((u == null || u.isEmpty()) && qUser != null) u = qUser;
		if ((p == null || p.isEmpty()) && qPass != null) p = qPass;
		return new String[]{u == null ? "" : u, p == null ? "" : p};
	}

	private MediaType contentTypeForExtension(String ext) {
		if (ext == null) return MediaType.APPLICATION_OCTET_STREAM;
		return switch (ext.trim().toLowerCase(Locale.ROOT)) {
			case ".jpg", ".jpeg" -> MediaType.IMAGE_JPEG;
			case ".png" -> MediaType.IMAGE_PNG;
			case ".gif" -> MediaType.IMAGE_GIF;
			case ".mp3" -> MediaType.parseMediaType("audio/mpeg");
			case ".mp4" -> MediaType.parseMediaType("video/mp4");
			case ".txt", ".log" -> MediaType.TEXT_PLAIN;
			case ".json" -> MediaType.APPLICATION_JSON;
			default -> MediaType.APPLICATION_OCTET_STREAM;
		};
	}
}
