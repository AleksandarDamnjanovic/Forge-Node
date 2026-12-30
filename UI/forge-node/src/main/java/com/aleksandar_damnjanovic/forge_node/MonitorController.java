package com.aleksandar_damnjanovic.forge_node;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

	private final MonitorService monitorService;

	public MonitorController(MonitorService monitorService) {
		this.monitorService = monitorService;
	}

	@GetMapping(value = "/status", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getStatus() {
		try {
			return ResponseEntity.ok(monitorService.getStatus());
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to read telemetry status: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getConfig() {
		try {
			return ResponseEntity.ok(monitorService.getConfig());
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to load telemetry config: " + e.getMessage()
			));
		}
	}

	@PostMapping(value = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> updateSettings(
			@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
		}
		try {
			return ResponseEntity.ok(monitorService.updateSettings(body));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save telemetry settings: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/records", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getRecords(
			@RequestParam(value = "typeId", required = false) Integer typeId,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "severity", required = false) String severity,
			@RequestParam(value = "source", required = false) String source,
			@RequestParam(value = "search", required = false) String search,
			@RequestParam(value = "limit", required = false, defaultValue = "100") int limit,
			@RequestParam(value = "offset", required = false, defaultValue = "0") int offset) {
		try {
			Map<String, Object> filters = new LinkedHashMap<>();
			if (typeId != null) filters.put("typeId", typeId);
			if (category != null && !category.isBlank()) filters.put("category", category.trim());
			if (severity != null && !severity.isBlank()) filters.put("severity", severity.trim());
			if (source != null && !source.isBlank()) filters.put("source", source.trim());
			if (search != null && !search.isBlank()) filters.put("search", search.trim());
			filters.put("limit", limit);
			filters.put("offset", offset);
			return ResponseEntity.ok(monitorService.queryRecords(filters));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to query telemetry records: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/analytics", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getAnalytics(
			@RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
			@RequestParam(value = "window", required = false, defaultValue = "24h") String window,
			@RequestParam(value = "bucket", required = false, defaultValue = "auto") String bucket,
			@RequestParam(value = "scope", required = false) String scope,
			@RequestParam(value = "agg", required = false) String agg,
			@RequestParam(value = "sinceId", required = false, defaultValue = "0") long sinceId,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam(value = "subject", required = false) String subject,
			@RequestParam(value = "ipAddress", required = false) String ipAddress,
			@RequestParam(value = "elementFilter", required = false) List<String> elementFilter,
			@RequestParam(value = "elementFilters", required = false) List<String> elementFilters,
			@RequestParam(value = "targetFilter", required = false) String targetFilter) {
		try {
			Map<String, Object> filters = new LinkedHashMap<>();
			filters.put("window", window);
			filters.put("bucket", bucket);
			if (scope != null && !scope.isBlank()) filters.put("scope", scope.trim());
			if (agg != null && !agg.isBlank()) filters.put("agg", agg.trim());
			if (sinceId > 0) filters.put("sinceId", sinceId);
			if (ifNoneMatch != null && !ifNoneMatch.isBlank()) filters.put("ifNoneMatch", ifNoneMatch.trim());
			if (category != null && !category.isBlank()) filters.put("category", category.trim());
			if (typeName != null && !typeName.isBlank()) filters.put("typeName", typeName.trim());
			if (subject != null && !subject.isBlank()) filters.put("subject", subject.trim());
			if (ipAddress != null && !ipAddress.isBlank()) filters.put("ipAddress", ipAddress.trim());
			List<String> mergedElems = new java.util.ArrayList<>();
			if (elementFilters != null) {
				for (String e : elementFilters) {
					if (e != null && !e.isBlank() && !mergedElems.contains(e.trim())) mergedElems.add(e.trim());
				}
			}
			if (elementFilter != null) {
				for (String e : elementFilter) {
					if (e != null && !e.isBlank() && !mergedElems.contains(e.trim())) mergedElems.add(e.trim());
				}
			}
			if (!mergedElems.isEmpty()) {
				filters.put("elementFilters", mergedElems);
				if (mergedElems.size() == 1) filters.put("elementFilter", mergedElems.get(0));
			}
			if (targetFilter != null && !targetFilter.isBlank()) filters.put("targetFilter", targetFilter.trim());
			Map<String, Object> res = monitorService.getAnalytics(filters);
			String etag = res.get("etag") != null ? String.valueOf(res.remove("etag")) : "";
			if (Boolean.TRUE.equals(res.get("notModified")) && !etag.isEmpty()) {
				return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
						.header(org.springframework.http.HttpHeaders.ETAG, etag)
						.build();
			}
			ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
			if (!etag.isEmpty()) builder.header(org.springframework.http.HttpHeaders.ETAG, etag);
			return builder.body(res);
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to compute telemetry analytics: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/table", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getAnalyticsTable(
			@RequestParam(value = "tableMode", required = false, defaultValue = "user_activity") String tableMode,
			@RequestParam(value = "window", required = false, defaultValue = "24h") String window,
			@RequestParam(value = "userFilter", required = false) String userFilter,
			@RequestParam(value = "targetFilter", required = false) String targetFilter,
			@RequestParam(value = "activityScope", required = false, defaultValue = "all") String activityScope,
			@RequestParam(value = "elementFilter", required = false) String elementFilter,
			@RequestParam(value = "elementKind", required = false, defaultValue = "all") String elementKind,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "ipAddress", required = false) String ipAddress,
			@RequestParam(value = "search", required = false) String search,
			@RequestParam(value = "limit", required = false, defaultValue = "50") int limit) {
		try {
			Map<String, Object> filters = new LinkedHashMap<>();
			filters.put("tableMode", tableMode);
			filters.put("window", window);
			filters.put("activityScope", activityScope);
			filters.put("elementKind", elementKind);
			filters.put("limit", limit);
			if (userFilter != null && !userFilter.isBlank()) filters.put("userFilter", userFilter.trim());
			if (targetFilter != null && !targetFilter.isBlank()) filters.put("targetFilter", targetFilter.trim());
			if (elementFilter != null && !elementFilter.isBlank()) filters.put("elementFilter", elementFilter.trim());
			if (category != null && !category.isBlank()) filters.put("category", category.trim());
			if (ipAddress != null && !ipAddress.isBlank()) filters.put("ipAddress", ipAddress.trim());
			if (search != null && !search.isBlank()) filters.put("search", search.trim());
			return ResponseEntity.ok(monitorService.getAnalyticsTable(filters));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to load telemetry analytics table: " + e.getMessage()
			));
		}
	}

	@DeleteMapping(value = "/records", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> clearRecords() {
		try {
			return ResponseEntity.ok(monitorService.clearRecords());
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to clear telemetry records: " + e.getMessage()
			));
		}
	}

	@GetMapping(value = "/targets", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getTargets() {
		try {
			return ResponseEntity.ok(monitorService.getTargets());
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to load monitored delegates and elements: " + e.getMessage()
			));
		}
	}

	@PostMapping(value = "/targets", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> saveTargets(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
		}
		try {
			return ResponseEntity.ok(monitorService.saveTargets(body));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(Map.of(
					"ok", false,
					"error", "Failed to save monitored targets: " + e.getMessage()
			));
		}
	}

	@PostMapping(value = "/internal/event", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> recordInternalEvent(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing body"));
		}
		String typeName = body.get("typeName") == null ? "" : String.valueOf(body.get("typeName")).trim();
		String subject = body.get("subject") == null ? "" : String.valueOf(body.get("subject")).trim();
		String value = body.get("value") == null ? "" : String.valueOf(body.get("value")).trim();
		String source = body.get("source") == null ? "AAU" : String.valueOf(body.get("source")).trim();
		String ip = body.get("ipAddress") == null ? "" : String.valueOf(body.get("ipAddress")).trim();
		if (typeName.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing typeName"));
		}
		monitorService.recordEvent(typeName, subject, value, source, ip);
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@SuppressWarnings("unchecked")
	@GetMapping(value = "/export", produces = "text/csv")
	public ResponseEntity<byte[]> exportCsv(
			@RequestParam(value = "typeId", required = false) Integer typeId,
			@RequestParam(value = "category", required = false) String category,
			@RequestParam(value = "severity", required = false) String severity,
			@RequestParam(value = "source", required = false) String source,
			@RequestParam(value = "search", required = false) String search) {
		try {
			Map<String, Object> filters = new LinkedHashMap<>();
			if (typeId != null) filters.put("typeId", typeId);
			if (category != null && !category.isBlank()) filters.put("category", category.trim());
			if (severity != null && !severity.isBlank()) filters.put("severity", severity.trim());
			if (source != null && !source.isBlank()) filters.put("source", source.trim());
			if (search != null && !search.isBlank()) filters.put("search", search.trim());
			filters.put("limit", 1000);
			filters.put("offset", 0);
			Map<String, Object> data = monitorService.queryRecords(filters);
			List<Map<String, Object>> records = (List<Map<String, Object>>) data.getOrDefault("records", List.of());

			StringBuilder csv = new StringBuilder();
			csv.append("ID,Time,EventType,Category,Severity,Subject,IPAddress,Source,Value\n");
			for (Map<String, Object> r : records) {
				csv.append(r.get("id")).append(',')
						.append(csvEscape(r.get("time"))).append(',')
						.append(csvEscape(r.get("typeName"))).append(',')
						.append(csvEscape(r.get("category"))).append(',')
						.append(csvEscape(r.get("severity"))).append(',')
						.append(csvEscape(r.get("subject"))).append(',')
						.append(csvEscape(r.get("ipAddress"))).append(',')
						.append(csvEscape(r.get("source"))).append(',')
						.append(csvEscape(r.get("value"))).append('\n');
			}
			return ResponseEntity.ok()
					.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"forge-node-telemetry.csv\"")
					.body(csv.toString().getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			return ResponseEntity.status(500).body(("Failed to export CSV: " + e.getMessage()).getBytes(StandardCharsets.UTF_8));
		}
	}

	private static String csvEscape(Object val) {
		String s = val == null ? "" : String.valueOf(val);
		return "\"" + s.replace("\"", "\"\"") + "\"";
	}
}
