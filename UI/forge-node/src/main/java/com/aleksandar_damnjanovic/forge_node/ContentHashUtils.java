package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic SHA-256 content hashing and HTTP ETag / conditional response utilities.
 */
final class ContentHashUtils {

	private ContentHashUtils() {
	}

	static String sha256Hex(byte[] bytes) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] digest = md.digest(bytes == null ? new byte[0] : bytes);
			return HexFormat.of().formatHex(digest);
		} catch (Exception e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	static String sha256Hex(String text) {
		return sha256Hex((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
	}

	static String canonicalJsonSha256(Object obj) {
		StringBuilder sb = new StringBuilder(256);
		appendCanonical(sb, obj);
		return sha256Hex(sb.toString());
	}

	static boolean hashMatches(String expectedHash, String candidateHash) {
		if (expectedHash == null || candidateHash == null) {
			return false;
		}
		String a = normalizeHashToken(expectedHash);
		String b = normalizeHashToken(candidateHash);
		if (a.isEmpty() || b.isEmpty()) {
			return false;
		}
		return MessageDigest.isEqual(
				a.getBytes(StandardCharsets.UTF_8),
				b.getBytes(StandardCharsets.UTF_8)
		);
	}

	static String buildEtag(String sha256Hex) {
		String clean = normalizeHashToken(sha256Hex);
		return "\"" + clean + "\"";
	}

	static boolean ifNoneMatchMatches(HttpServletRequest request, String etag) {
		if (request == null || etag == null || etag.isBlank()) {
			return false;
		}
		String header = request.getHeader("If-None-Match");
		if (header == null || header.isBlank()) {
			return false;
		}
		String target = normalizeEtagToken(etag);
		if (target.isEmpty()) {
			return false;
		}
		for (String part : header.split(",")) {
			String token = part.trim();
			if ("*".equals(token)) {
				return true;
			}
			if (MessageDigest.isEqual(
					target.getBytes(StandardCharsets.UTF_8),
					normalizeEtagToken(token).getBytes(StandardCharsets.UTF_8))) {
				return true;
			}
		}
		return false;
	}

	static ResponseEntity<byte[]> buildCachedBinaryResponse(
			HttpServletRequest request,
			MediaType mediaType,
			byte[] bytes,
			String filename,
			boolean ignoreCache) {
		String sha = sha256Hex(bytes);
		String etag = buildEtag(sha);
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(mediaType != null ? mediaType : MediaType.APPLICATION_OCTET_STREAM);
		headers.set("X-Content-Hash", sha);
		headers.set("X-Content-Type-Options", "nosniff");
		if (filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".svg")) {
			headers.set("Content-Security-Policy", "sandbox");
		}
		if (ignoreCache) {
			headers.setCacheControl(CacheControl.noStore());
			return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
		}
		headers.setCacheControl(CacheControl.noCache());
		headers.setETag(etag);
		if (ifNoneMatchMatches(request, etag)) {
			return new ResponseEntity<>(headers, HttpStatus.NOT_MODIFIED);
		}
		return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
	}

	static String extractImageFilename(String imageUrlOrFilename) {
		if (imageUrlOrFilename == null) {
			return "";
		}
		String s = imageUrlOrFilename.trim();
		if (s.isEmpty()) {
			return "";
		}
		int q = s.indexOf('?');
		if (q >= 0) {
			s = s.substring(0, q);
		}
		int h = s.indexOf('#');
		if (h >= 0) {
			s = s.substring(0, h);
		}
		int slash = s.lastIndexOf('/');
		if (slash >= 0) {
			s = s.substring(slash + 1);
		}
		return s.trim();
	}

	private static String normalizeHashToken(String raw) {
		if (raw == null) {
			return "";
		}
		return raw.trim().toLowerCase(Locale.ROOT);
	}

	private static String normalizeEtagToken(String raw) {
		if (raw == null) {
			return "";
		}
		String s = raw.trim();
		if (s.startsWith("W/") || s.startsWith("w/")) {
			s = s.substring(2).trim();
		}
		if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
			s = s.substring(1, s.length() - 1);
		}
		return s.trim().toLowerCase(Locale.ROOT);
	}

	private static void appendCanonical(StringBuilder sb, Object value) {
		if (value == null) {
			sb.append("null");
			return;
		}
		if (value instanceof Boolean || value instanceof Number) {
			sb.append(value);
			return;
		}
		if (value instanceof Map<?, ?> map) {
			List<Map.Entry<?, ?>> entries = new ArrayList<>(map.entrySet());
			entries.sort(Comparator.comparing(e -> String.valueOf(e.getKey())));
			sb.append('{');
			boolean first = true;
			for (Map.Entry<?, ?> entry : entries) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				appendJsonString(sb, String.valueOf(entry.getKey()));
				sb.append(':');
				appendCanonical(sb, entry.getValue());
			}
			sb.append('}');
			return;
		}
		if (value instanceof Collection<?> col) {
			sb.append('[');
			boolean first = true;
			for (Object item : col) {
				if (!first) {
					sb.append(',');
				}
				first = false;
				appendCanonical(sb, item);
			}
			sb.append(']');
			return;
		}
		if (value.getClass().isArray()) {
			sb.append('[');
			int len = Array.getLength(value);
			for (int i = 0; i < len; i++) {
				if (i > 0) {
					sb.append(',');
				}
				appendCanonical(sb, Array.get(value, i));
			}
			sb.append(']');
			return;
		}
		appendJsonString(sb, String.valueOf(value));
	}

	private static void appendJsonString(StringBuilder sb, String s) {
		sb.append('"');
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\b' -> sb.append("\\b");
				case '\f' -> sb.append("\\f");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> {
					if (c < 0x20) {
						sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
					} else {
						sb.append(c);
					}
				}
			}
		}
		sb.append('"');
	}
}
