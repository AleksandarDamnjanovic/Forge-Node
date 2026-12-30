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
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/stream")
public class StreamHttpController {

	private final StreamerStateService state;

	public StreamHttpController(StreamerStateService state) {
		this.state = state;
	}

	@GetMapping(value = "/status/{topic}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> topicStatus(
			@PathVariable String topic,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			HttpServletRequest req) {
		String[] creds = extractCredentials(req, "X-Stream-User", "X-Stream-Pass", qUser, qPass);
		if (!state.authenticateStreamNode(topic, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid stream node credentials"));
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"topic", topic,
				"channels", state.getChannelsForTopic(topic)
		));
	}

	@GetMapping(value = "/status/{topic}/{varName}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> channelStatus(
			@PathVariable String topic,
			@PathVariable String varName,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			HttpServletRequest req) {
		String[] creds = extractCredentials(req, "X-Stream-User", "X-Stream-Pass", qUser, qPass);
		if (!state.authenticateStreamNode(topic, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid stream node credentials"));
		}
		Map<String, Object> snap = state.getChannelSnapshot(topic, varName);
		if (snap == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Channel not found"));
		}
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("topic", topic);
		resp.putAll(snap);
		return ResponseEntity.ok(resp);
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
		cs.updatedAt = Math.max(System.currentTimeMillis(), cs.updatedAt + 1);
		if ("once".equals(cs.mode)) {
			cs.open = false;
		}
		return ResponseEntity.ok(Map.of(
				"ok", true,
				"bytes", bytes.length,
				"mode", cs.mode,
				"updatedAt", cs.updatedAt
		));
	}

	@GetMapping(value = "/info/{topic}/{varName}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> delegateChannelInfo(
			@PathVariable String topic,
			@PathVariable String varName,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			HttpServletRequest req) {
		String[] creds = extractCredentials(req, "X-Delegate-User", "X-Delegate-Pass", qUser, qPass);
		if (!state.authenticateDelegate(topic, varName, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized delegate"));
		}
		Map<String, Object> snap = state.getChannelSnapshot(topic, varName);
		if (snap == null) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "Stream channel not found"));
		}
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("ok", true);
		resp.put("topic", topic);
		resp.putAll(snap);
		return ResponseEntity.ok(resp);
	}

	@GetMapping(value = "/{topic}/{varName}")
	public ResponseEntity<?> fetchOnce(
			@PathVariable String topic,
			@PathVariable String varName,
			@RequestParam(value = "user", required = false) String qUser,
			@RequestParam(value = "pass", required = false) String qPass,
			@RequestParam(value = "since", required = false) Long since,
			HttpServletRequest req) {
		String[] creds = extractCredentials(req, "X-Delegate-User", "X-Delegate-Pass", qUser, qPass);
		if (!state.authenticateDelegate(topic, varName, creds[0], creds[1])) {
			return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Unauthorized delegate"));
		}
		StreamerStateService.ChannelState cs = state.getChannel(topic, varName);
		String etag = (cs != null && cs.lastPayload.length > 0)
				? ("W/\"" + cs.updatedAt + "-" + cs.lastPayload.length + "\"")
				: "";
		if (!etag.isEmpty() && matchesIfNoneMatch(req, etag)) {
			return ResponseEntity.status(304)
					.header(HttpHeaders.ETAG, etag)
					.header(HttpHeaders.CACHE_CONTROL, "no-cache")
					.build();
		}
		if (since != null) {
			long currentUpdatedAt = cs == null ? 0L : cs.updatedAt;
			if (cs == null || cs.lastPayload.length == 0 || currentUpdatedAt <= since) {
				return ResponseEntity.status(202).body(Map.of(
						"ok", false,
						"pending", true,
						"updatedAt", currentUpdatedAt
				));
			}
		} else if (cs == null || cs.lastPayload.length == 0) {
			return ResponseEntity.status(404).body(Map.of("ok", false, "error", "No stream data available yet"));
		}
		MediaType ct = contentTypeForExtension(cs.extension);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + state.cleanVarName(varName) + cs.extension + "\"")
				.header(HttpHeaders.CACHE_CONTROL, "no-cache")
				.header(HttpHeaders.ETAG, etag)
				.header("X-Stream-Updated-At", String.valueOf(cs.updatedAt))
				.header("X-Stream-Mode", cs.mode)
				.header("X-Stream-Extension", cs.extension)
				.contentType(ct)
				.body(cs.lastPayload);
	}

	private static boolean matchesIfNoneMatch(HttpServletRequest req, String etag) {
		if (req == null || etag == null || etag.isEmpty()) return false;
		String inm = req.getHeader("If-None-Match");
		if (inm == null || inm.isBlank()) return false;
		String target = normalizeEtag(etag);
		for (String token : inm.split(",")) {
			String clean = token.trim();
			if ("*".equals(clean) || target.equals(normalizeEtag(clean))) {
				return true;
			}
		}
		return false;
	}

	private static String normalizeEtag(String raw) {
		String s = raw == null ? "" : raw.trim();
		if (s.startsWith("W/")) s = s.substring(2).trim();
		if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
			s = s.substring(1, s.length() - 1);
		}
		return s;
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
			case ".webp" -> MediaType.parseMediaType("image/webp");
			case ".bmp" -> MediaType.parseMediaType("image/bmp");
			case ".pdf" -> MediaType.APPLICATION_PDF;
			case ".mp3" -> MediaType.parseMediaType("audio/mpeg");
			case ".wav" -> MediaType.parseMediaType("audio/wav");
			case ".ogg" -> MediaType.parseMediaType("audio/ogg");
			case ".m4a" -> MediaType.parseMediaType("audio/mp4");
			case ".aac" -> MediaType.parseMediaType("audio/aac");
			case ".flac" -> MediaType.parseMediaType("audio/flac");
			case ".mp4" -> MediaType.parseMediaType("video/mp4");
			case ".webm" -> MediaType.parseMediaType("video/webm");
			case ".3gp" -> MediaType.parseMediaType("video/3gpp");
			case ".mkv" -> MediaType.parseMediaType("video/x-matroska");
			case ".txt", ".log", ".md", ".conf", ".fn", ".ini" -> MediaType.TEXT_PLAIN;
			case ".csv" -> MediaType.parseMediaType("text/csv");
			case ".xml" -> MediaType.APPLICATION_XML;
			case ".json" -> MediaType.APPLICATION_JSON;
			default -> MediaType.APPLICATION_OCTET_STREAM;
		};
	}
}
