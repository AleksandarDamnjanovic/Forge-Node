package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * REST API for managing 2D visualization widgets (blueprints, 3D renders, maps)
 * and their uploaded background images.
 * Persisted inside AAU/script/visualizations/ (mounted at ./scripts/visualizations in Docker).
 */
@RestController
@RequestMapping("/api/visualizations/2d")
public class Visualization2dController {

	private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
	private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");
	private static final Pattern SAFE_SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
	private static final Set<String> ALLOWED_IMAGE_EXTS = Set.of(
			".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".svg"
	);

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final ConcurrentHashMap<String, CachedDigest> imageDigestCache = new ConcurrentHashMap<>();

	private record CachedDigest(long size, long lastModifiedMillis, String sha256) {}

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private MonitorService monitorService;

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

	private Path resolveVizDir() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("visualizations");
	}

	Path resolveImagesDir() {
		return resolveVizDir().resolve("images");
	}

	private Path resolveWidgetsFile() {
		return resolveVizDir().resolve("widgets.json");
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> readWidgetsLocked() throws IOException {
		Path file = resolveWidgetsFile();
		if (!Files.isRegularFile(file)) {
			return new ArrayList<>();
		}
		String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
		if (raw.isEmpty()) {
			return new ArrayList<>();
		}
		Object parsed = objectMapper.readValue(raw, Object.class);
		if (parsed instanceof List<?> list) {
			List<Map<String, Object>> out = new ArrayList<>();
			for (Object item : list) {
				if (item instanceof Map<?, ?> m) {
					out.add(new LinkedHashMap<>((Map<String, Object>) m));
				}
			}
			return out;
		}
		return new ArrayList<>();
	}

	private void writeWidgetsLocked(List<Map<String, Object>> widgets) throws IOException {
		Path dir = resolveVizDir();
		Files.createDirectories(dir);
		String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(widgets);
		Files.writeString(resolveWidgetsFile(), json, StandardCharsets.UTF_8);
	}

	private static String sanitizeId(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		return SAFE_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
	}

	private static String sanitizeItemKind(Object raw) {
		String k = raw == null ? "sensor" : String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
		return switch (k) {
			case "sensor", "signal", "switch", "trigger", "list", "variable", "element", "node", "group", "array" -> k;
			default -> "sensor";
		};
	}

	private static String sanitizeDisplaySize(Object raw) {
		String s = raw == null ? "full" : String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
		return "half".equals(s) ? "half" : "full";
	}

	private static double clampPercent(Object raw, double fallback) {
		if (raw == null) {
			return fallback;
		}
		try {
			double v = Double.parseDouble(String.valueOf(raw));
			if (Double.isNaN(v) || Double.isInfinite(v)) {
				return fallback;
			}
			return Math.max(0.0, Math.min(100.0, Math.round(v * 100.0) / 100.0));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static int parseInt(Object raw, int fallback) {
		if (raw == null) {
			return fallback;
		}
		try {
			return Integer.parseInt(String.valueOf(raw).trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> sanitizeItems(Object rawItems) {
		return sanitizeItems(rawItems, 0);
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> sanitizeItems(Object rawItems, int depth) {
		List<Map<String, Object>> clean = new ArrayList<>();
		if (!(rawItems instanceof List<?> list) || depth > 4) {
			return clean;
		}
		for (Object entry : list) {
			if (!(entry instanceof Map<?, ?> rawMap)) {
				continue;
			}
			Map<String, Object> src = (Map<String, Object>) rawMap;
			Map<String, Object> item = new LinkedHashMap<>();
			String itemId = sanitizeId(src.get("id") != null ? String.valueOf(src.get("id")) : null);
			if (itemId == null) {
				itemId = "item_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
			}
			String kind = sanitizeItemKind(src.get("kind"));
			item.put("id", itemId);
			item.put("kind", kind);
			item.put("label", src.get("label") != null ? String.valueOf(src.get("label")).trim() : "");
			item.put("description", src.get("description") != null ? String.valueOf(src.get("description")).trim() : "");
			boolean showNodeMeta = !src.containsKey("showNodeMeta")
					|| src.get("showNodeMeta") == null
					|| Boolean.TRUE.equals(src.get("showNodeMeta"));
			item.put("showNodeMeta", showNodeMeta);
			item.put("nodeIndex", parseInt(src.get("nodeIndex"), 1));
			item.put("readingVar", src.get("readingVar") != null ? String.valueOf(src.get("readingVar")).trim() : "");
			item.put("forceVar", src.get("forceVar") != null ? String.valueOf(src.get("forceVar")).trim() : "");
			item.put("elementType", src.get("elementType") != null ? String.valueOf(src.get("elementType")).trim() : "");
			item.put("memberKind", src.get("memberKind") != null ? sanitizeItemKind(src.get("memberKind")) : "");
			if ("group".equals(kind) || "array".equals(kind) || src.get("members") instanceof List<?>) {
				Object rawMembers = src.get("members");
				item.put("members", rawMembers instanceof List<?> ? sanitizeItems(rawMembers, depth + 1) : new ArrayList<>());
			}
			item.put("onValue", src.get("onValue") != null ? String.valueOf(src.get("onValue")).trim() : "1");
			item.put("offValue", src.get("offValue") != null ? String.valueOf(src.get("offValue")).trim() : "0");
			item.put("unit", src.get("unit") != null ? String.valueOf(src.get("unit")).trim() : "");
			item.put("icon", src.get("icon") != null ? String.valueOf(src.get("icon")).trim() : "");
			item.put("color", src.get("color") != null ? String.valueOf(src.get("color")).trim() : "");
			item.put("size", src.get("size") != null ? String.valueOf(src.get("size")).trim() : "md");
			item.put("writable", Boolean.TRUE.equals(src.get("writable")));
			item.put("x", clampPercent(src.get("x"), 50.0));
			item.put("y", clampPercent(src.get("y"), 50.0));
			clean.add(item);
		}
		return clean;
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> sanitizePages(Object rawPages, String fallbackName, String fallbackImageUrl, Object fallbackItems) {
		List<Map<String, Object>> cleanPages = new ArrayList<>();
		if (rawPages instanceof List<?> list && !list.isEmpty()) {
			int idx = 1;
			for (Object entry : list) {
				if (!(entry instanceof Map<?, ?> rawMap)) {
					continue;
				}
				Map<String, Object> src = (Map<String, Object>) rawMap;
				String pageId = sanitizeId(src.get("id") != null ? String.valueOf(src.get("id")) : null);
				if (pageId == null) {
					pageId = "page_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
				}
				String pageName = src.get("name") != null ? String.valueOf(src.get("name")).trim() : "";
				if (pageName.isEmpty()) {
					pageName = "Set " + idx;
				}
				String pageImg = src.get("imageUrl") != null ? String.valueOf(src.get("imageUrl")).trim() : "";
				List<Map<String, Object>> pageItems = sanitizeItems(src.get("items"));

				Map<String, Object> page = new LinkedHashMap<>();
				page.put("id", pageId);
				page.put("name", pageName);
				page.put("imageUrl", pageImg);
				page.put("items", pageItems);
				cleanPages.add(page);
				idx++;
			}
		}
		if (cleanPages.isEmpty()) {
			Map<String, Object> single = new LinkedHashMap<>();
			single.put("id", "page_1");
			single.put("name", fallbackName == null || fallbackName.isEmpty() ? "View 1" : fallbackName);
			single.put("imageUrl", fallbackImageUrl == null ? "" : fallbackImageUrl);
			single.put("items", sanitizeItems(fallbackItems));
			cleanPages.add(single);
		}
		return cleanPages;
	}

	public static boolean isValidSha256Hex(String candidate) {
		return candidate != null && SAFE_SHA256_PATTERN.matcher(candidate.trim()).matches();
	}

	private static String maskSha256Hex(String hex) {
		if (!isValidSha256Hex(hex)) {
			return "";
		}
		String norm = hex.trim().toLowerCase(Locale.ROOT);
		return norm.substring(0, 8) + "••••••••" + norm.substring(norm.length() - 4);
	}

	private static boolean verifySha256Match(String storedHash, String candidateHash) {
		if (!isValidSha256Hex(storedHash) || !isValidSha256Hex(candidateHash)) {
			return false;
		}
		byte[] expected = storedHash.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
		byte[] actual = candidateHash.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
		return MessageDigest.isEqual(expected, actual);
	}

	private static boolean verifyPasswordHash(Map<String, Object> widget, String candidateHash) {
		if (widget == null) {
			return false;
		}
		String storedHash = widget.get("passwordHash") != null ? String.valueOf(widget.get("passwordHash")).trim() : "";
		return verifySha256Match(storedHash, candidateHash);
	}

	public static Map<String, Object> sanitizeWidgetForResponse(Map<String, Object> src) {
		if (src == null) {
			return null;
		}
		Map<String, Object> copy = new LinkedHashMap<>(src);
		String user = copy.get("username") != null ? String.valueOf(copy.get("username")).trim() : "";
		String hash = copy.get("passwordHash") != null ? String.valueOf(copy.get("passwordHash")).trim() : "";
		copy.remove("password");
		copy.remove("passwordHash");
		copy.put("username", user);
		copy.put("hasPassword", isValidSha256Hex(hash));
		copy.put("passwordHashMasked", maskSha256Hex(hash));

		List<Map<String, Object>> sanitizedUsers = new ArrayList<>();
		if (src.get("users") instanceof List<?> rawUsers) {
			for (Object uObj : rawUsers) {
				if (!(uObj instanceof Map<?, ?> um)) continue;
				String uName = um.get("username") != null ? String.valueOf(um.get("username")).trim() : "";
				String uHash = um.get("passwordHash") != null ? String.valueOf(um.get("passwordHash")).trim() : "";
				if (uName.isEmpty()) continue;
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("username", uName);
				entry.put("hasPassword", isValidSha256Hex(uHash));
				entry.put("passwordHashMasked", maskSha256Hex(uHash));
				sanitizedUsers.add(entry);
			}
		}
		copy.put("users", sanitizedUsers);
		return copy;
	}

	private static List<Map<String, Object>> sanitizeWidgetsForResponse(List<Map<String, Object>> widgets) {
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> w : widgets) {
			out.add(sanitizeWidgetForResponse(w));
		}
		return out;
	}

	public synchronized Map<String, Object> authenticateVisualWidget(String setName, String username, String passwordHash) {
		if (setName == null || username == null || passwordHash == null) {
			return null;
		}
		String targetSet = setName.trim();
		String targetUser = username.trim();
		String targetHash = passwordHash.trim();
		if (targetSet.isEmpty() || targetUser.isEmpty() || !isValidSha256Hex(targetHash)) {
			return null;
		}
		try {
			List<Map<String, Object>> widgets = readWidgetsLocked();
			for (Map<String, Object> w : widgets) {
				String wName = w.get("name") != null ? String.valueOf(w.get("name")).trim() : "";
				if (!wName.equalsIgnoreCase(targetSet)) {
					continue;
				}
				String wUser = w.get("username") != null ? String.valueOf(w.get("username")).trim() : "";
				if (!wUser.isEmpty() && wUser.equals(targetUser) && verifyPasswordHash(w, targetHash)) {
					return sanitizeWidgetForResponse(w);
				}
				if (w.get("users") instanceof List<?> extraUsers) {
					for (Object uObj : extraUsers) {
						if (!(uObj instanceof Map<?, ?> um)) continue;
						String euName = um.get("username") != null ? String.valueOf(um.get("username")).trim() : "";
						String euHash = um.get("passwordHash") != null ? String.valueOf(um.get("passwordHash")).trim() : "";
						if (!euName.isEmpty() && euName.equals(targetUser) && verifySha256Match(euHash, targetHash)) {
							return sanitizeWidgetForResponse(w);
						}
					}
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	public synchronized Map<String, Object> findSanitizedWidgetById(String widgetId) {
		String id = sanitizeId(widgetId);
		if (id == null) {
			return null;
		}
		try {
			for (Map<String, Object> w : readWidgetsLocked()) {
				if (id.equals(w.get("id"))) {
					return sanitizeWidgetForResponse(w);
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	public synchronized Map<String, Object> findSanitizedWidgetByName(String setName) {
		if (setName == null || setName.isBlank()) {
			return null;
		}
		String needle = setName.trim();
		try {
			for (Map<String, Object> w : readWidgetsLocked()) {
				String wName = w.get("name") != null ? String.valueOf(w.get("name")).trim() : "";
				if (wName.equalsIgnoreCase(needle)) {
					return sanitizeWidgetForResponse(w);
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	public byte[] readStoredImageBytes(String filename) throws IOException {
		if (filename == null || !SAFE_FILENAME_PATTERN.matcher(filename).matches() || filename.contains("..")) {
			return null;
		}
		Path imagesDir = resolveImagesDir().normalize();
		Path target = imagesDir.resolve(filename).normalize();
		if (!target.startsWith(imagesDir) || !Files.isRegularFile(target)) {
			return null;
		}
		return Files.readAllBytes(target);
	}

	public String getImageSha256Hex(String imageUrlOrFilename) {
		String filename = ContentHashUtils.extractImageFilename(imageUrlOrFilename);
		if (filename.isEmpty() || !SAFE_FILENAME_PATTERN.matcher(filename).matches() || filename.contains("..")) {
			return "";
		}
		try {
			Path imagesDir = resolveImagesDir().normalize();
			Path target = imagesDir.resolve(filename).normalize();
			if (!target.startsWith(imagesDir) || !Files.isRegularFile(target)) {
				imageDigestCache.remove(filename);
				return "";
			}
			long size = Files.size(target);
			long mtime = Files.getLastModifiedTime(target).toMillis();
			CachedDigest cached = imageDigestCache.get(filename);
			if (cached != null && cached.size() == size && cached.lastModifiedMillis() == mtime) {
				return cached.sha256();
			}
			String digest = ContentHashUtils.sha256Hex(Files.readAllBytes(target));
			imageDigestCache.put(filename, new CachedDigest(size, mtime, digest));
			return digest;
		} catch (IOException e) {
			return "";
		}
	}

	public MediaType resolveImageMediaType(String filename) {
		String lower = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".png")) return MediaType.IMAGE_PNG;
		if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return MediaType.IMAGE_JPEG;
		if (lower.endsWith(".gif")) return MediaType.IMAGE_GIF;
		if (lower.endsWith(".webp")) return MediaType.parseMediaType("image/webp");
		if (lower.endsWith(".bmp")) return MediaType.parseMediaType("image/bmp");
		if (lower.endsWith(".svg")) return MediaType.parseMediaType("image/svg+xml");
		return MediaType.APPLICATION_OCTET_STREAM;
	}

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> listWidgets() {
		try {
			List<Map<String, Object>> widgets = sanitizeWidgetsForResponse(readWidgetsLocked());
			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("widgets", widgets);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to load 2D visualizations: " + e.getMessage()
			));
		}
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> saveWidget(
			@RequestBody(required = false) Map<String, Object> body
	) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing widget payload"));
		}
		try {
			String requestedId = body.get("id") != null ? sanitizeId(String.valueOf(body.get("id"))) : null;
			String id = requestedId != null
					? requestedId
					: "viz2d_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

			String name = body.get("name") != null ? String.valueOf(body.get("name")).trim() : "";
			if (name.isEmpty()) {
				name = "2D Blueprint";
			}
			String description = body.get("description") != null ? String.valueOf(body.get("description")).trim() : "";
			String username = body.get("username") != null ? String.valueOf(body.get("username")).trim() : "";
			String rawPlainReject = body.get("password") != null ? String.valueOf(body.get("password")) : "";
			if (!rawPlainReject.isEmpty()) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "Plain-text passwords are not permitted; submit passwordHash (SHA-256 hex)."
				));
			}
			String incomingHash = body.get("passwordHash") != null ? String.valueOf(body.get("passwordHash")).trim() : "";
			boolean clearPassword = Boolean.TRUE.equals(body.get("clearPassword"));
			if (!clearPassword && !incomingHash.isEmpty() && !isValidSha256Hex(incomingHash)) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "Invalid passwordHash: expected 64-character SHA-256 hex digest."
				));
			}
			String normalizedHash = incomingHash.toLowerCase(Locale.ROOT);
			String imageUrl = body.get("imageUrl") != null ? String.valueOf(body.get("imageUrl")).trim() : "";
			boolean pinnedToDashboard = Boolean.TRUE.equals(body.get("pinnedToDashboard"));
			String displaySize = sanitizeDisplaySize(body.get("displaySize"));
			List<Map<String, Object>> pages = sanitizePages(body.get("pages"), name, imageUrl, body.get("items"));
			Map<String, Object> firstPage = pages.get(0);
			String primaryImageUrl = String.valueOf(firstPage.get("imageUrl"));
			@SuppressWarnings("unchecked")
			List<Map<String, Object>> primaryItems = (List<Map<String, Object>>) firstPage.get("items");

			List<Map<String, Object>> widgets = readWidgetsLocked();
			Map<String, Object> existingTarget = null;
			for (Map<String, Object> ex : widgets) {
				if (id.equals(ex.get("id"))) {
					existingTarget = ex;
					break;
				}
			}

			Map<String, String> existingExtraHashes = new LinkedHashMap<>();
			if (existingTarget != null && existingTarget.get("users") instanceof List<?> prevUsers) {
				for (Object puObj : prevUsers) {
					if (puObj instanceof Map<?, ?> pm) {
						String puName = pm.get("username") != null ? String.valueOf(pm.get("username")).trim() : "";
						String puHash = pm.get("passwordHash") != null ? String.valueOf(pm.get("passwordHash")).trim() : "";
						if (!puName.isEmpty() && isValidSha256Hex(puHash)) {
							existingExtraHashes.put(puName, puHash.toLowerCase(Locale.ROOT));
						}
					}
				}
			}
			List<Map<String, Object>> sanitizedExtraUsers = new ArrayList<>();
			if (body.get("users") instanceof List<?> rawUsers) {
				Set<String> seenUsers = new java.util.LinkedHashSet<>();
				if (!username.isEmpty()) seenUsers.add(username);
				for (Object uObj : rawUsers) {
					if (!(uObj instanceof Map<?, ?> um)) continue;
					String euName = um.get("username") != null ? String.valueOf(um.get("username")).trim() : "";
					if (euName.isEmpty() || !seenUsers.add(euName)) continue;
					if (um.get("password") != null && !String.valueOf(um.get("password")).isEmpty()) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "Plain-text passwords are not permitted in users list; submit passwordHash (SHA-256 hex)."
						));
					}
					String euHash = um.get("passwordHash") != null ? String.valueOf(um.get("passwordHash")).trim() : "";
					if (!euHash.isEmpty() && !isValidSha256Hex(euHash)) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "Invalid passwordHash for user \"" + euName + "\": expected 64-character SHA-256 hex digest."
						));
					}
					String finalHash = !euHash.isEmpty() ? euHash.toLowerCase(Locale.ROOT) : existingExtraHashes.getOrDefault(euName, "");
					if (finalHash.isEmpty()) {
						continue;
					}
					Map<String, Object> uEntry = new LinkedHashMap<>();
					uEntry.put("username", euName);
					uEntry.put("passwordHash", finalHash);
					sanitizedExtraUsers.add(uEntry);
				}
			}

			String now = Instant.now().toString();
			Map<String, Object> savedWidget = null;

			for (int i = 0; i < widgets.size(); i++) {
				Map<String, Object> existing = widgets.get(i);
				if (id.equals(existing.get("id"))) {
					existing.put("name", name);
					existing.put("description", description);
					existing.put("username", username);
					existing.remove("password");
					if (clearPassword) {
						existing.put("passwordHash", "");
					} else if (!normalizedHash.isEmpty()) {
						existing.put("passwordHash", normalizedHash);
					} else {
						String existingHash = existing.get("passwordHash") != null
								? String.valueOf(existing.get("passwordHash")).trim()
								: "";
						existing.put("passwordHash", isValidSha256Hex(existingHash) ? existingHash.toLowerCase(Locale.ROOT) : "");
					}
					existing.put("users", sanitizedExtraUsers);
					existing.put("imageUrl", primaryImageUrl);
					existing.put("pinnedToDashboard", pinnedToDashboard);
					existing.put("displaySize", displaySize);
					existing.put("items", primaryItems);
					existing.put("pages", pages);
					existing.put("updatedAt", now);
					savedWidget = existing;
					break;
				}
			}

			boolean isNewWidget = false;
			if (savedWidget == null) {
				isNewWidget = true;
				savedWidget = new LinkedHashMap<>();
				savedWidget.put("id", id);
				savedWidget.put("name", name);
				savedWidget.put("description", description);
				savedWidget.put("username", username);
				savedWidget.put("passwordHash", (!clearPassword && !normalizedHash.isEmpty()) ? normalizedHash : "");
				savedWidget.put("users", sanitizedExtraUsers);
				savedWidget.put("imageUrl", primaryImageUrl);
				savedWidget.put("pinnedToDashboard", pinnedToDashboard);
				savedWidget.put("displaySize", displaySize);
				savedWidget.put("items", primaryItems);
				savedWidget.put("pages", pages);
				savedWidget.put("createdAt", now);
				savedWidget.put("updatedAt", now);
				widgets.add(savedWidget);
			}

			writeWidgetsLocked(widgets);
			if (monitorService != null) {
				monitorService.recordAdminAction(
						isNewWidget ? "Visualization Created" : "Visualization Updated",
						"id=" + id + ", name=\"" + name + "\", pages=" + pages.size()
				);
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("widget", sanitizeWidgetForResponse(savedWidget));
			resp.put("widgets", sanitizeWidgetsForResponse(widgets));
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save 2D visualization: " + e.getMessage()
			));
		}
	}

	@PostMapping(value = "/{id}/pin", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> setWidgetPinned(
			@PathVariable("id") String rawId,
			@RequestBody(required = false) Map<String, Object> body
	) {
		String id = sanitizeId(rawId);
		if (id == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid widget ID"));
		}
		try {
			List<Map<String, Object>> widgets = readWidgetsLocked();
			Map<String, Object> target = null;
			for (Map<String, Object> w : widgets) {
				if (id.equals(w.get("id"))) {
					target = w;
					break;
				}
			}
			if (target == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
						"ok", false,
						"error", "2D visualization widget not found"
				));
			}
			boolean current = Boolean.TRUE.equals(target.get("pinnedToDashboard"));
			boolean next = (body != null && body.containsKey("pinned"))
					? Boolean.TRUE.equals(body.get("pinned"))
					: !current;
			target.put("pinnedToDashboard", next);
			if (body != null && body.containsKey("displaySize")) {
				target.put("displaySize", sanitizeDisplaySize(body.get("displaySize")));
			}
			target.put("updatedAt", Instant.now().toString());
			writeWidgetsLocked(widgets);
			if (monitorService != null) {
				monitorService.recordAdminAction(
						"Visualization Pin Changed",
						"id=" + id + ", pinned=" + next + ", size=" + target.get("displaySize")
				);
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("widget", sanitizeWidgetForResponse(target));
			resp.put("widgets", sanitizeWidgetsForResponse(widgets));
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to update dashboard pin state: " + e.getMessage()
			));
		}
	}

	@DeleteMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public synchronized ResponseEntity<Map<String, Object>> deleteWidget(@PathVariable("id") String rawId) {
		String id = sanitizeId(rawId);
		if (id == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid widget ID"));
		}
		try {
			List<Map<String, Object>> widgets = readWidgetsLocked();
			Map<String, Object> removed = null;
			List<Map<String, Object>> remaining = new ArrayList<>();
			for (Map<String, Object> w : widgets) {
				if (id.equals(w.get("id"))) {
					removed = w;
				} else {
					remaining.add(w);
				}
			}
			if (removed == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
						"ok", false,
						"error", "2D visualization widget not found"
				));
			}
			writeWidgetsLocked(remaining);
			if (monitorService != null) {
				monitorService.recordAdminAction(
						"Visualization Deleted",
						"id=" + id + ", name=\"" + removed.getOrDefault("name", "") + "\""
				);
			}
			cleanupUnusedImage(removed.get("imageUrl"), remaining);
			if (removed.get("pages") instanceof List<?> pages) {
				for (Object pObj : pages) {
					if (pObj instanceof Map<?, ?> pm) {
						cleanupUnusedImage(pm.get("imageUrl"), remaining);
					}
				}
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("widgets", sanitizeWidgetsForResponse(remaining));
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to delete 2D visualization: " + e.getMessage()
			));
		}
	}

	private void cleanupUnusedImage(Object removedUrlObj, List<Map<String, Object>> remaining) {
		if (removedUrlObj == null) {
			return;
		}
		String url = String.valueOf(removedUrlObj);
		String prefix = "/api/visualizations/2d/images/";
		if (!url.startsWith(prefix)) {
			return;
		}
		String filename = url.substring(prefix.length());
		if (!SAFE_FILENAME_PATTERN.matcher(filename).matches()) {
			return;
		}
		for (Map<String, Object> w : remaining) {
			if (url.equals(w.get("imageUrl"))) {
				return;
			}
			if (w.get("pages") instanceof List<?> pages) {
				for (Object pObj : pages) {
					if (pObj instanceof Map<?, ?> pm && url.equals(pm.get("imageUrl"))) {
						return;
					}
				}
			}
		}
		try {
			Path imagesDir = resolveImagesDir().normalize();
			Path target = imagesDir.resolve(filename).normalize();
			if (target.startsWith(imagesDir)) {
				Files.deleteIfExists(target);
			}
		} catch (Exception ignored) {
		}
	}

	@PostMapping(value = "/upload-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> uploadImage(@RequestParam("file") MultipartFile file) {
		if (file == null || file.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No image file provided"));
		}
		String origName = file.getOriginalFilename() == null ? "image.png" : file.getOriginalFilename().trim();
		String lower = origName.toLowerCase(Locale.ROOT);
		String ext = "";
		int dot = lower.lastIndexOf('.');
		if (dot >= 0) {
			ext = lower.substring(dot);
		}
		if (!ALLOWED_IMAGE_EXTS.contains(ext)) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"error", "Unsupported image format. Allowed: PNG, JPG, JPEG, WEBP, GIF, BMP, SVG"
			));
		}
		try {
			Path imagesDir = resolveImagesDir();
			Files.createDirectories(imagesDir);
			String storedName = "img_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + ext;
			Path target = imagesDir.resolve(storedName).normalize();
			if (!target.startsWith(imagesDir.normalize())) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid path"));
			}
			Files.write(target, file.getBytes());

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("filename", storedName);
			resp.put("originalName", origName);
			resp.put("imageUrl", "/api/visualizations/2d/images/" + storedName);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to upload image: " + e.getMessage()
			));
		}
	}

	@GetMapping("/images/{filename}")
	public ResponseEntity<byte[]> serveImage(
			@PathVariable("filename") String filename,
			HttpServletRequest request,
			@RequestParam(value = "ignoreCache", defaultValue = "false") boolean ignoreCache) {
		if (filename == null || !SAFE_FILENAME_PATTERN.matcher(filename).matches() || filename.contains("..")) {
			return ResponseEntity.badRequest().build();
		}
		try {
			Path imagesDir = resolveImagesDir().normalize();
			Path target = imagesDir.resolve(filename).normalize();
			if (!target.startsWith(imagesDir) || !Files.isRegularFile(target)) {
				return ResponseEntity.notFound().build();
			}
			byte[] bytes = Files.readAllBytes(target);
			MediaType mediaType = resolveImageMediaType(filename);
			return ContentHashUtils.buildCachedBinaryResponse(request, mediaType, bytes, filename, ignoreCache);
		} catch (Exception e) {
			return ResponseEntity.status(500).build();
		}
	}
}
