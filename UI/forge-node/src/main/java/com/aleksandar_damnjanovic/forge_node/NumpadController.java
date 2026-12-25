package com.aleksandar_damnjanovic.forge_node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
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
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manages Numerical Numpad protections (Phase, Delegate, 2D Visual, User Dashboard)
 * and runtime PIN verification with authority override for delegates, visuals, and dashboards.
 */
@RestController
@RequestMapping("/api/numpads")
public class NumpadController {

	private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
	private static final Pattern PIN_DIGITS_PATTERN = Pattern.compile("^[0-9]{1,32}$");
	private static final Pattern SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
	private static final Pattern VAR_NAME_PATTERN = Pattern.compile("^\\$?[A-Za-z0-9_]+$");
	private static final Pattern NODE_HEADER_PATTERN = Pattern.compile(
			"^([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[\\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\s*\\]\\s*\\)\\s*\\{");
	private static final Pattern PHASE_HEADER_PATTERN = Pattern.compile("(\\$[A-Za-z0-9_]+)\\s*=\\s*phase\\s*\\(");
	private static final Set<String> VALID_TARGET_TYPES = Set.of("phase", "delegate", "viz2d", "dashboard");

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final Object fileLock = new Object();

	@Autowired
	private DelegateController delegateController;

	@Autowired
	private DelegateVisualController delegateVisualController;

	@Autowired
	private Visualization2dController visualization2dController;

	@Autowired
	@Lazy
	private UserDashboardController userDashboardController;

	@Autowired(required = false)
	private MonitorService monitorService;

	/* ======================================================================
	 * Admin Studio Endpoints (/api/numpads — guarded by AuthFilter)
	 * ====================================================================== */

	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> listNumpadsStudio() {
		try {
			List<Map<String, Object>> rawNumpads = readNumpadsLocked();
			List<Map<String, Object>> phases = parsePhasesFromWorkingFn();
			List<Map<String, Object>> delegates = delegateController.listPublicDelegates();
			List<Map<String, Object>> vizOptions = listVizSummaries();
			List<Map<String, Object>> dashboards = userDashboardController.listDashboardSummariesForNumpad();

			List<Map<String, Object>> out = new ArrayList<>();
			for (Map<String, Object> np : rawNumpads) {
				out.add(sanitizeForAdmin(np, phases, delegates, vizOptions, dashboards));
			}

			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("numpads", out);
			resp.put("phases", phases);
			resp.put("delegates", delegates);
			resp.put("viz2dWidgets", vizOptions);
			resp.put("dashboards", dashboards);
			return ResponseEntity.ok(resp);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load numpads: " + e.getMessage()));
		}
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> saveNumpadStudio(@RequestBody Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
		}
		try {
			synchronized (fileLock) {
				List<Map<String, Object>> numpads = readNumpadsLocked();
				String rawId = stringVal(body.get("id"));
				String id = rawId.isEmpty()
						? "np_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
						: sanitizeId(rawId);
				if (id == null) {
					return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid numpad ID"));
				}

				String name = stringVal(body.get("name"));
				if (name.isEmpty()) {
					return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Numpad name is required"));
				}
				for (Map<String, Object> existingItem : numpads) {
					if (!id.equals(existingItem.get("id")) && name.equalsIgnoreCase(stringVal(existingItem.get("name")))) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "Another numpad already uses the name \"" + name + "\""
						));
					}
				}

				Map<String, Object> existing = null;
				int existingIdx = -1;
				for (int i = 0; i < numpads.size(); i++) {
					if (id.equals(numpads.get(i).get("id"))) {
						existing = numpads.get(i);
						existingIdx = i;
						break;
					}
				}

				String rawPin = stringVal(body.get("pin"));
				String rawPinHash = stringVal(body.get("pinHash"));
				String pinHash = "";
				if (!rawPin.isEmpty()) {
					if (!PIN_DIGITS_PATTERN.matcher(rawPin).matches()) {
						return ResponseEntity.badRequest().body(Map.of(
								"ok", false,
								"error", "Numerical password must contain digits only (0-9)"
						));
					}
					pinHash = sha256Hex(rawPin);
				} else if (!rawPinHash.isEmpty()) {
					if (!SHA256_PATTERN.matcher(rawPinHash).matches()) {
						return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid SHA-256 PIN hash"));
					}
					pinHash = rawPinHash.toLowerCase(Locale.ROOT);
				} else if (existing != null && SHA256_PATTERN.matcher(stringVal(existing.get("pinHash"))).matches()) {
					pinHash = stringVal(existing.get("pinHash")).toLowerCase(Locale.ROOT);
				} else {
					return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Numerical password (digits 0-9) is required"));
				}

				String targetType = stringVal(body.get("targetType")).toLowerCase(Locale.ROOT);
				if (!VALID_TARGET_TYPES.contains(targetType)) {
					return ResponseEntity.badRequest().body(Map.of(
							"ok", false,
							"error", "targetType must be one of: phase, delegate, viz2d, dashboard"
					));
				}

				String errorMessage = stringVal(body.get("errorMessage"));
				if (errorMessage.isEmpty()) {
					errorMessage = "Incorrect numerical password";
				}
				String successMessage = stringVal(body.get("successMessage"));
				String description = stringVal(body.get("description"));

				Map<String, Object> saved = new LinkedHashMap<>();
				saved.put("id", id);
				saved.put("name", name);
				saved.put("description", description);
				saved.put("pinHash", pinHash);
				saved.put("errorMessage", errorMessage);
				saved.put("successMessage", successMessage);
				saved.put("targetType", targetType);
				saved.put("updatedAt", System.currentTimeMillis());

				switch (targetType) {
					case "phase" -> {
						int nodeIdx = parseInt(body.get("phaseNodeIndex"), -1);
						String rawVar = stringVal(body.get("phaseVar"));
						if (nodeIdx <= 0 || rawVar.isEmpty() || !VAR_NAME_PATTERN.matcher(rawVar).matches()) {
							return ResponseEntity.badRequest().body(Map.of(
									"ok", false,
									"error", "Phase target requires a valid phaseNodeIndex and phaseVar (e.g. $ff)"
							));
						}
						String normVar = rawVar.startsWith("$") ? rawVar : ("$" + rawVar);
						saved.put("phaseNodeIndex", nodeIdx);
						saved.put("phaseVar", normVar);
					}
					case "delegate" -> {
						int delIdx = parseInt(body.get("delegateIndex"), -1);
						if (delIdx <= 0 || delegateController.findPublicDelegateByIndex(delIdx) == null) {
							return ResponseEntity.badRequest().body(Map.of(
									"ok", false,
									"error", "Selected DELEGATE node was not found in working.fn"
							));
						}
						saved.put("delegateIndex", delIdx);
					}
					case "viz2d" -> {
						String vizId = stringVal(body.get("vizWidgetId"));
						if (vizId.isEmpty() || visualization2dController.findSanitizedWidgetById(vizId) == null) {
							return ResponseEntity.badRequest().body(Map.of(
									"ok", false,
									"error", "Selected 2D visual widget was not found"
							));
						}
						saved.put("vizWidgetId", vizId);
					}
					case "dashboard" -> {
						String dashId = stringVal(body.get("dashboardId"));
						boolean exists = userDashboardController.listDashboardSummariesForNumpad().stream()
								.anyMatch(d -> dashId.equals(stringVal(d.get("id"))));
						if (dashId.isEmpty() || !exists) {
							return ResponseEntity.badRequest().body(Map.of(
									"ok", false,
									"error", "Selected User Dashboard was not found"
							));
						}
						saved.put("dashboardId", dashId);
					}
				}

				if (existingIdx >= 0) {
					numpads.set(existingIdx, saved);
				} else {
					numpads.add(saved);
				}
				writeNumpadsLocked(numpads);

				if (monitorService != null) {
					monitorService.recordAdminAction(
							existingIdx >= 0 ? "Numpad Updated" : "Numpad Created",
							"id=" + id + ", name=\"" + name + "\", targetType=" + targetType
					);
				}

				List<Map<String, Object>> phases = parsePhasesFromWorkingFn();
				List<Map<String, Object>> delegates = delegateController.listPublicDelegates();
				List<Map<String, Object>> vizOptions = listVizSummaries();
				List<Map<String, Object>> dashboards = userDashboardController.listDashboardSummariesForNumpad();

				List<Map<String, Object>> sanitizedList = new ArrayList<>();
				for (Map<String, Object> np : numpads) {
					sanitizedList.add(sanitizeForAdmin(np, phases, delegates, vizOptions, dashboards));
				}

				Map<String, Object> resp = new LinkedHashMap<>();
				resp.put("ok", true);
				resp.put("numpad", sanitizeForAdmin(saved, phases, delegates, vizOptions, dashboards));
				resp.put("numpads", sanitizedList);
				return ResponseEntity.ok(resp);
			}
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to save numpad: " + e.getMessage()));
		}
	}

	@DeleteMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> deleteNumpadStudio(@PathVariable("id") String rawId) {
		String id = sanitizeId(rawId);
		if (id == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid numpad ID"));
		}
		try {
			synchronized (fileLock) {
				List<Map<String, Object>> numpads = readNumpadsLocked();
				Map<String, Object> removed = null;
				List<Map<String, Object>> remaining = new ArrayList<>();
				for (Map<String, Object> np : numpads) {
					if (id.equals(np.get("id"))) {
						removed = np;
					} else {
						remaining.add(np);
					}
				}
				if (removed == null) {
					return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("ok", false, "error", "Numpad not found"));
				}
				writeNumpadsLocked(remaining);
				if (monitorService != null) {
					monitorService.recordAdminAction(
							"Numpad Deleted",
							"id=" + id + ", name=\"" + stringVal(removed.get("name")) + "\""
					);
				}

				List<Map<String, Object>> phases = parsePhasesFromWorkingFn();
				List<Map<String, Object>> delegates = delegateController.listPublicDelegates();
				List<Map<String, Object>> vizOptions = listVizSummaries();
				List<Map<String, Object>> dashboards = userDashboardController.listDashboardSummariesForNumpad();
				List<Map<String, Object>> sanitizedList = new ArrayList<>();
				for (Map<String, Object> np : remaining) {
					sanitizedList.add(sanitizeForAdmin(np, phases, delegates, vizOptions, dashboards));
				}
				return ResponseEntity.ok(Map.of("ok", true, "numpads", sanitizedList));
			}
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to delete numpad: " + e.getMessage()));
		}
	}

	/* ======================================================================
	 * Public Runtime Endpoints (/api/numpads/public/** — exempted by AuthFilter)
	 * ====================================================================== */

	@GetMapping(value = "/public/resolve", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> resolvePublicNumpad(
			@RequestParam(value = "id", required = false) String idParam,
			@RequestParam(value = "name", required = false) String nameParam,
			@RequestParam(value = "query", required = false) String queryParam) {
		try {
			String needle = !stringVal(idParam).isEmpty()
					? stringVal(idParam)
					: (!stringVal(nameParam).isEmpty() ? stringVal(nameParam) : stringVal(queryParam));
			if (needle.isEmpty()) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Numpad name or ID is required"));
			}
			Map<String, Object> found = findNumpadByIdOrName(needle);
			if (found == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
						"ok", false,
						"error", "Numpad \"" + needle + "\" was not found"
				));
			}
			return ResponseEntity.ok(Map.of("ok", true, "numpad", buildPublicNumpadInfo(found)));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to resolve numpad: " + e.getMessage()));
		}
	}

	@GetMapping(value = "/public/{id}/info", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getPublicNumpadInfo(@PathVariable("id") String rawId) {
		try {
			Map<String, Object> found = findNumpadByIdOrName(stringVal(rawId));
			if (found == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("ok", false, "error", "Numpad not found"));
			}
			return ResponseEntity.ok(Map.of("ok", true, "numpad", buildPublicNumpadInfo(found)));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Failed to load numpad: " + e.getMessage()));
		}
	}

	@PostMapping(value = {"/public/unlock", "/public/{id}/unlock"}, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> unlockNumpad(
			@PathVariable(value = "id", required = false) String pathId,
			@RequestBody(required = false) Map<String, Object> body,
			HttpServletRequest request) {
		try {
			String needle = !stringVal(pathId).isEmpty()
					? stringVal(pathId)
					: (body == null ? "" : (!stringVal(body.get("id")).isEmpty()
					? stringVal(body.get("id"))
					: (!stringVal(body.get("numpadId")).isEmpty() ? stringVal(body.get("numpadId")) : stringVal(body.get("name")))));
			if (needle.isEmpty()) {
				return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Numpad ID or name is required"));
			}
			Map<String, Object> numpad = findNumpadByIdOrName(needle);
			if (numpad == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("ok", false, "error", "Numpad not found"));
			}

			String rawPin = body == null ? "" : stringVal(body.get("pin"));
			String rawPinHash = body == null ? "" : stringVal(body.get("pinHash"));
			String candidateHash = "";
			if (!rawPin.isEmpty()) {
				if (PIN_DIGITS_PATTERN.matcher(rawPin).matches()) {
					candidateHash = sha256Hex(rawPin);
				}
			} else if (SHA256_PATTERN.matcher(rawPinHash).matches()) {
				candidateHash = rawPinHash.toLowerCase(Locale.ROOT);
			}

			String numpadId = stringVal(numpad.get("id"));
			String numpadName = stringVal(numpad.get("name"));
			String expectedHash = stringVal(numpad.get("pinHash")).toLowerCase(Locale.ROOT);
			String errMsg = stringVal(numpad.get("errorMessage"));
			if (errMsg.isEmpty()) errMsg = "Incorrect numerical password";
			String targetType = stringVal(numpad.get("targetType")).toLowerCase(Locale.ROOT);
			String source = MonitorService.detectDelegateSource(request, "NUMPAD");

			if (candidateHash.isEmpty() || !constantTimeEqualsHex(candidateHash, expectedHash)) {
				if (monitorService != null) {
					monitorService.recordEvent(
							"Numpad Unlock Failed",
							"numpad:" + numpadName,
							"numpad=\"" + numpadName + "\" (" + numpadId + "), targetType=" + targetType,
							source,
							request
					);
				}
				return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
						"ok", false,
						"error", errMsg
				));
			}

			String actor = "numpad:" + numpadName;
			String successMessage = stringVal(numpad.get("successMessage"));
			Map<String, Object> resp = new LinkedHashMap<>();
			resp.put("ok", true);
			resp.put("numpadId", numpadId);
			resp.put("numpadName", numpadName);
			resp.put("targetType", targetType);

			switch (targetType) {
				case "phase" -> {
					int nodeIdx = parseInt(numpad.get("phaseNodeIndex"), -1);
					String rawVar = stringVal(numpad.get("phaseVar"));
					String normVar = rawVar.startsWith("$") ? rawVar : ("$" + rawVar);
					if (nodeIdx <= 0 || normVar.length() < 2) {
						return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("ok", false, "error", "Connected phase is not configured"));
					}
					String command = "writeVar(" + nodeIdx + ", " + normVar + ", 1)";
					boolean dispatched = delegateVisualController.publishAdminCommand(command);
					if (monitorService != null) {
						monitorService.recordEvent(
								"Numpad Phase Executed",
								actor,
								"numpad=\"" + numpadName + "\" (" + numpadId + "), cmd=" + command + ", mqttDispatched=" + dispatched,
								source,
								request
						);
					}
					resp.put("phaseNodeIndex", nodeIdx);
					resp.put("phaseVar", normVar);
					resp.put("command", command);
					resp.put("mqttDispatched", dispatched);
					resp.put("message", successMessage.isEmpty() ? ("Phase " + normVar + " on Node #" + nodeIdx + " activated") : successMessage);
					return ResponseEntity.ok(resp);
				}
				case "delegate" -> {
					int delIdx = parseInt(numpad.get("delegateIndex"), -1);
					Map<String, Object> unlockData = delegateController.issueNumpadOverrideLogin(delIdx, actor);
					if (unlockData == null) {
						return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
								"ok", false,
								"error", "Connected delegate node #" + delIdx + " was not found in working.fn"
						));
					}
					if (monitorService != null) {
						monitorService.recordEvent(
								"Numpad Unlocked",
								actor,
								"numpad=\"" + numpadName + "\" (" + numpadId + "), target=delegate:" + delIdx,
								source,
								request
						);
					}
					resp.putAll(unlockData);
					resp.put("message", successMessage.isEmpty() ? "Delegate unlocked" : successMessage);
					return ResponseEntity.ok(resp);
				}
				case "viz2d" -> {
					String vizId = stringVal(numpad.get("vizWidgetId"));
					Map<String, Object> unlockData = delegateVisualController.issueNumpadOverrideLogin(vizId, actor);
					if (unlockData == null) {
						return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
								"ok", false,
								"error", "Connected 2D visual widget was not found"
						));
					}
					if (monitorService != null) {
						monitorService.recordEvent(
								"Numpad Unlocked",
								actor,
								"numpad=\"" + numpadName + "\" (" + numpadId + "), target=visual:" + vizId,
								source,
								request
						);
					}
					resp.putAll(unlockData);
					resp.put("message", successMessage.isEmpty() ? "2D Visual unlocked" : successMessage);
					return ResponseEntity.ok(resp);
				}
				case "dashboard" -> {
					String dashId = stringVal(numpad.get("dashboardId"));
					Map<String, Object> unlockData = userDashboardController.issueNumpadOverrideLogin(dashId, actor);
					if (unlockData == null) {
						return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
								"ok", false,
								"error", "Connected User Dashboard was not found"
						));
					}
					if (monitorService != null) {
						monitorService.recordEvent(
								"Numpad Unlocked",
								actor,
								"numpad=\"" + numpadName + "\" (" + numpadId + "), target=dashboard:" + dashId,
								source,
								request
						);
					}
					resp.putAll(unlockData);
					resp.put("message", successMessage.isEmpty() ? "User Dashboard unlocked" : successMessage);
					return ResponseEntity.ok(resp);
				}
				default -> {
					return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Unsupported numpad targetType"));
				}
			}
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of("ok", false, "error", "Unlock failed: " + e.getMessage()));
		}
	}

	/* ======================================================================
	 * Package-Private Lookup Helpers (used by UserDashboardController)
	 * ====================================================================== */

	Map<String, Object> findNumpadForDashboard(String dashboardId) {
		if (dashboardId == null || dashboardId.isBlank()) {
			return null;
		}
		try {
			for (Map<String, Object> np : readNumpadsLocked()) {
				if ("dashboard".equalsIgnoreCase(stringVal(np.get("targetType")))
						&& dashboardId.equals(stringVal(np.get("dashboardId")))) {
					Map<String, Object> safe = new LinkedHashMap<>();
					safe.put("id", np.get("id"));
					safe.put("name", np.get("name"));
					safe.put("description", np.get("description"));
					return safe;
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	/* ======================================================================
	 * Storage, Phase Parsing & Helpers
	 * ====================================================================== */

	private Map<String, Object> findNumpadByIdOrName(String needle) throws IOException {
		if (needle == null || needle.isBlank()) return null;
		List<Map<String, Object>> all = readNumpadsLocked();
		for (Map<String, Object> np : all) {
			if (needle.equals(stringVal(np.get("id")))) {
				return np;
			}
		}
		for (Map<String, Object> np : all) {
			if (needle.equalsIgnoreCase(stringVal(np.get("name")))) {
				return np;
			}
		}
		return null;
	}

	private Map<String, Object> buildPublicNumpadInfo(Map<String, Object> np) {
		List<Map<String, Object>> phases = parsePhasesFromWorkingFn();
		List<Map<String, Object>> delegates = delegateController.listPublicDelegates();
		List<Map<String, Object>> vizOptions = listVizSummaries();
		List<Map<String, Object>> dashboards = userDashboardController.listDashboardSummariesForNumpad();

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("id", np.get("id"));
		out.put("name", np.get("name"));
		out.put("description", stringVal(np.get("description")));
		out.put("targetType", stringVal(np.get("targetType")).toLowerCase(Locale.ROOT));
		out.put("targetLabel", resolveTargetLabel(np, phases, delegates, vizOptions, dashboards));
		if (np.get("delegateIndex") != null) out.put("delegateIndex", np.get("delegateIndex"));
		if (np.get("vizWidgetId") != null) out.put("vizWidgetId", np.get("vizWidgetId"));
		if (np.get("dashboardId") != null) {
			String did = stringVal(np.get("dashboardId"));
			out.put("dashboardId", did);
			for (Map<String, Object> d : dashboards) {
				if (did.equals(stringVal(d.get("id")))) {
					out.put("dashboardSlug", stringVal(d.get("slug")));
					break;
				}
			}
		}
		return out;
	}

	private Map<String, Object> sanitizeForAdmin(
			Map<String, Object> np,
			List<Map<String, Object>> phases,
			List<Map<String, Object>> delegates,
			List<Map<String, Object>> vizOptions,
			List<Map<String, Object>> dashboards) {
		Map<String, Object> copy = new LinkedHashMap<>(np);
		String hash = stringVal(np.get("pinHash"));
		copy.remove("pinHash");
		copy.remove("pin");
		copy.put("hasPin", SHA256_PATTERN.matcher(hash).matches());
		copy.put("targetLabel", resolveTargetLabel(np, phases, delegates, vizOptions, dashboards));
		return copy;
	}

	private String resolveTargetLabel(
			Map<String, Object> np,
			List<Map<String, Object>> phases,
			List<Map<String, Object>> delegates,
			List<Map<String, Object>> vizOptions,
			List<Map<String, Object>> dashboards) {
		String t = stringVal(np.get("targetType")).toLowerCase(Locale.ROOT);
		return switch (t) {
			case "phase" -> {
				int idx = parseInt(np.get("phaseNodeIndex"), -1);
				String pVar = stringVal(np.get("phaseVar"));
				for (Map<String, Object> ph : phases) {
					if (parseInt(ph.get("nodeIndex"), -1) == idx && pVar.equals(stringVal(ph.get("varName")))) {
						yield stringVal(ph.get("label"));
					}
				}
				yield "Phase " + pVar + " (Node #" + idx + ")";
			}
			case "delegate" -> {
				int idx = parseInt(np.get("delegateIndex"), -1);
				for (Map<String, Object> d : delegates) {
					if (parseInt(d.get("index"), -1) == idx) {
						yield stringVal(d.get("name")) + " (Node #" + idx + ")";
					}
				}
				yield "Delegate #" + idx;
			}
			case "viz2d" -> {
				String vid = stringVal(np.get("vizWidgetId"));
				for (Map<String, Object> v : vizOptions) {
					if (vid.equals(stringVal(v.get("id")))) {
						yield stringVal(v.get("name"));
					}
				}
				yield "2D Visual " + vid;
			}
			case "dashboard" -> {
				String did = stringVal(np.get("dashboardId"));
				for (Map<String, Object> d : dashboards) {
					if (did.equals(stringVal(d.get("id")))) {
						yield stringVal(d.get("title")) + " (/u/" + stringVal(d.get("slug")) + ")";
					}
				}
				yield "User Dashboard " + did;
			}
			default -> t;
		};
	}

	private List<Map<String, Object>> listVizSummaries() {
		List<Map<String, Object>> out = new ArrayList<>();
		ResponseEntity<Map<String, Object>> resp = visualization2dController.listWidgets();
		if (resp.getBody() != null && resp.getBody().get("widgets") instanceof List<?> list) {
			for (Object obj : list) {
				if (obj instanceof Map<?, ?> wm) {
					Map<String, Object> item = new LinkedHashMap<>();
					item.put("id", wm.get("id"));
					item.put("name", wm.get("name"));
					item.put("description", wm.get("description"));
					out.add(item);
				}
			}
		}
		return out;
	}

	private List<Map<String, Object>> parsePhasesFromWorkingFn() {
		List<Map<String, Object>> out = new ArrayList<>();
		Path fnPath = resolveProjectRoot().resolve("AAU").resolve("script").resolve("working.fn");
		if (!Files.isRegularFile(fnPath)) {
			return out;
		}
		String content;
		try {
			content = Files.readString(fnPath, StandardCharsets.UTF_8);
		} catch (IOException e) {
			return out;
		}
		for (String rawUnit : content.split("\\}")) {
			String unit = rawUnit.trim();
			if (unit.isEmpty()) continue;
			Matcher hm = NODE_HEADER_PATTERN.matcher(unit);
			if (!hm.find()) continue;
			int nodeIndex = Integer.parseInt(hm.group(1));
			String nodeName = hm.group(2).trim();
			String progs = extractTag(unit, "programs");
			if (progs == null || progs.isBlank()) continue;
			Matcher pm = PHASE_HEADER_PATTERN.matcher(progs);
			while (pm.find()) {
				String varName = pm.group(1).trim();
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("nodeIndex", nodeIndex);
				entry.put("nodeName", nodeName);
				entry.put("varName", varName);
				entry.put("label", "Node #" + nodeIndex + " (" + nodeName + ") · " + varName);
				out.add(entry);
			}
		}
		return out;
	}

	private List<Map<String, Object>> readNumpadsLocked() throws IOException {
		synchronized (fileLock) {
			Path file = resolveNumpadsFile();
			if (!Files.isRegularFile(file)) {
				return new ArrayList<>();
			}
			String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
			if (raw.isEmpty()) {
				return new ArrayList<>();
			}
			Object parsed = objectMapper.readValue(raw, Object.class);
			List<Map<String, Object>> list = new ArrayList<>();
			if (parsed instanceof List<?> rawList) {
				for (Object o : rawList) {
					if (o instanceof Map<?, ?> m) {
						Map<String, Object> copy = new LinkedHashMap<>();
						for (Map.Entry<?, ?> e : m.entrySet()) {
							if (e.getKey() != null) {
								copy.put(String.valueOf(e.getKey()), e.getValue());
							}
						}
						list.add(copy);
					}
				}
			}
			return list;
		}
	}

	private void writeNumpadsLocked(List<Map<String, Object>> numpads) throws IOException {
		Path file = resolveNumpadsFile();
		Files.createDirectories(file.getParent());
		String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(numpads);
		Files.writeString(file, json, StandardCharsets.UTF_8);
	}

	private Path resolveNumpadsFile() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("numpads").resolve("numpads.json");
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

	private static String extractTag(String unit, String tag) {
		String open = "<" + tag + ">";
		String close = "</" + tag + ">";
		int b = unit.indexOf(open);
		int e = unit.indexOf(close);
		if (b < 0 || e < 0 || e <= b + open.length()) {
			return null;
		}
		return unit.substring(b + open.length(), e);
	}

	private static String sanitizeId(String raw) {
		if (raw == null) return null;
		String s = raw.trim();
		return SAFE_ID_PATTERN.matcher(s).matches() ? s : null;
	}

	private static int parseInt(Object o, int fallback) {
		if (o instanceof Number n) return n.intValue();
		if (o == null) return fallback;
		try {
			return Integer.parseInt(String.valueOf(o).trim());
		} catch (Exception e) {
			return fallback;
		}
	}

	private static String stringVal(Object o) {
		return o == null ? "" : String.valueOf(o).trim();
	}

	private static String sha256Hex(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] digest = md.digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder(digest.length * 2);
			for (byte b : digest) {
				sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
			}
			return sb.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private static boolean constantTimeEqualsHex(String a, String b) {
		if (a == null || b == null || a.length() != 64 || b.length() != 64) {
			return false;
		}
		return MessageDigest.isEqual(
				a.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
				b.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
		);
	}
}
