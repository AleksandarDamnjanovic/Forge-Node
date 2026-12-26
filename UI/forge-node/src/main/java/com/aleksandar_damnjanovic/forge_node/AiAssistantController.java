package com.aleksandar_damnjanovic.forge_node;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/ai")
public class AiAssistantController {

	private static final int MAX_TOOL_STEPS = 12;

	private static final Set<String> AU_READ_ONLY_COMMANDS = Set.of(
			"read-header",
			"read-variables",
			"read-sensors",
			"read-elements",
			"read-programs",
			"read-node-count",
			"read-var",
			"get-sensor-readings",
			"get-signal-readings",
			"read-meta",
			"read-reading",
			"read-writing",
			"help"
	);

	public enum AccessMode {
		PRIVACY,
		READ_ONLY,
		FULL_ADMIN;

		public static AccessMode parse(String raw) {
			if (raw != null) {
				for (AccessMode m : values()) {
					if (m.name().equalsIgnoreCase(raw.trim())) {
						return m;
					}
				}
			}
			return PRIVACY;
		}
	}

	public enum ProviderType {
		GEMINI("Google Gemini", "https://generativelanguage.googleapis.com", "gemini-2.5-flash", true),
		OPENAI("ChatGPT (OpenAI)", "https://api.openai.com/v1", "gpt-4o-mini", true),
		GROK("Grok (xAI)", "https://api.x.ai/v1", "grok-3-mini", true),
		ANTHROPIC("Claude (Anthropic)", "https://api.anthropic.com", "claude-sonnet-4-20250514", true),
		LM_STUDIO("LM Studio / Local OpenAI", "http://host.docker.internal:1234/v1", "local-model", false);

		public final String displayName;
		public final String defaultBaseUrl;
		public final String defaultModel;
		public final boolean requiresApiKey;

		ProviderType(String displayName, String defaultBaseUrl, String defaultModel, boolean requiresApiKey) {
			this.displayName = displayName;
			this.defaultBaseUrl = defaultBaseUrl;
			this.defaultModel = defaultModel;
			this.requiresApiKey = requiresApiKey;
		}

		public static ProviderType parse(String raw) {
			if (raw != null) {
				for (ProviderType t : values()) {
					if (t.name().equalsIgnoreCase(raw.trim())) {
						return t;
					}
				}
			}
			return GEMINI;
		}
	}

	private static final class AiProfile {
		String id;
		String name;
		ProviderType provider;
		String baseUrl;
		String apiKey;
		String model;
	}

	private static final class AiConfigState {
		AccessMode accessMode = AccessMode.PRIVACY;
		String activeProfileId = "";
		final List<AiProfile> profiles = new ArrayList<>();
	}

	private static final class PendingApproval {
		final String approvalId;
		final String toolName;
		final String title;
		final String summary;
		final Map<String, Object> args;
		// Provider-specific continuation context
		final String providerCallId; // OpenAI / Anthropic tool call ID
		final String providerFnName;
		final List<Map<String, Object>> remainingProviderCalls = new ArrayList<>();

		PendingApproval(String toolName, String title, String summary, Map<String, Object> args,
		                String providerCallId, String providerFnName) {
			this.approvalId = UUID.randomUUID().toString();
			this.toolName = toolName;
			this.title = title;
			this.summary = summary;
			this.args = args == null ? Map.of() : args;
			this.providerCallId = providerCallId;
			this.providerFnName = providerFnName;
		}
	}

	public interface ScopedAiRuntime {
		String buildSystemPrompt(AccessMode globalMode, String pageContext);
		List<Map<String, Object>> buildToolSpecs(AccessMode effectiveMode);
		boolean isWriteTool(String toolName, Map<String, Object> args);
		String summarizeToolCall(String toolName, Map<String, Object> args);
		String approvalTitle(String toolName, Map<String, Object> args);
		String executeTool(String toolName, Map<String, Object> args, AccessMode effectiveMode, boolean userApproved);
	}

	private static final class ChatSessionState {
		final String sessionId;
		final List<Map<String, Object>> geminiContents = new ArrayList<>();
		final List<Map<String, Object>> openAiMessages = new ArrayList<>();
		final List<Map<String, Object>> anthropicMessages = new ArrayList<>();
		ProviderType lastProvider;
		String lastSystemPrompt;
		PendingApproval pendingApproval;
		final List<Map<String, Object>> currentTurnSteps = new ArrayList<>();
		int currentStepCount = 0;

		ChatSessionState(String sessionId) {
			this.sessionId = sessionId;
		}
	}

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(12))
			.build();
	private final Map<String, ChatSessionState> chatSessions = new ConcurrentHashMap<>();
	private final Object configLock = new Object();

	private final AauConfigController aauConfigController;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private NetworkTrafficTracker networkTrafficTracker;
	private final AuConfigController auConfigController;
	private final MqttBridgeController mqttBridgeController;
	private final FileTransferController fileTransferController;
	private final StreamerController streamerController;
	private final InstanceConfigController instanceConfigController;

	@Autowired(required = false)
	private MonitorService monitorService;

	public AiAssistantController(
			@Autowired(required = false) @Lazy AauConfigController aauConfigController,
			@Autowired(required = false) @Lazy AuConfigController auConfigController,
			@Autowired(required = false) @Lazy MqttBridgeController mqttBridgeController,
			@Autowired(required = false) @Lazy FileTransferController fileTransferController,
			@Autowired(required = false) @Lazy StreamerController streamerController,
			@Autowired(required = false) @Lazy InstanceConfigController instanceConfigController) {
		this.aauConfigController = aauConfigController;
		this.auConfigController = auConfigController;
		this.mqttBridgeController = mqttBridgeController;
		this.fileTransferController = fileTransferController;
		this.streamerController = streamerController;
		this.instanceConfigController = instanceConfigController;
	}

	@jakarta.annotation.PostConstruct
	private void syncInitialAiTrafficState() {
		if (networkTrafficTracker == null) return;
		AiConfigState cfg = loadConfig();
		boolean active = cfg.accessMode != AccessMode.PRIVACY && isProfileReady(getActiveProfile(cfg));
		networkTrafficTracker.setServiceDeactivated(NetworkTrafficTracker.SERVICE_AI, !active);
		networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_AI, active);
	}

	private boolean isAiTrafficDisabled() {
		return networkTrafficTracker != null
				&& networkTrafficTracker.isServiceDeactivated(NetworkTrafficTracker.SERVICE_AI);
	}

	private Path resolveProjectRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("SHARED")) || Files.isDirectory(cwd.resolve("AAU"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	private Path resolveConfigPath() {
		return resolveProjectRoot().resolve("AAU").resolve("script").resolve("ai-assistant").resolve("ai-config.json");
	}

	@SuppressWarnings("unchecked")
	private AiConfigState loadConfig() {
		synchronized (configLock) {
			AiConfigState state = new AiConfigState();
			Path p = resolveConfigPath();
			if (!Files.isRegularFile(p)) {
				return state;
			}
			try {
				String raw = Files.readString(p, StandardCharsets.UTF_8);
				Map<String, Object> root = objectMapper.readValue(raw, Map.class);
				state.accessMode = AccessMode.parse(str(root.get("accessMode")));
				state.activeProfileId = str(root.get("activeProfileId"));
				Object profObj = root.get("profiles");
				if (profObj instanceof List<?> list) {
					for (Object item : list) {
						if (item instanceof Map<?, ?> m) {
							AiProfile prof = new AiProfile();
							prof.id = str(m.get("id"));
							if (prof.id.isEmpty()) prof.id = UUID.randomUUID().toString();
							prof.provider = ProviderType.parse(str(m.get("provider")));
							prof.name = str(m.get("name"));
							if (prof.name.isEmpty()) prof.name = prof.provider.displayName;
							prof.baseUrl = str(m.get("baseUrl"));
							if (prof.baseUrl.isEmpty()) prof.baseUrl = prof.provider.defaultBaseUrl;
							prof.apiKey = str(m.get("apiKey"));
							prof.model = str(m.get("model"));
							if (prof.model.isEmpty()) prof.model = prof.provider.defaultModel;
							state.profiles.add(prof);
						}
					}
				}
			} catch (Exception ignored) {
			}
			return state;
		}
	}

	private void saveConfig(AiConfigState state) {
		synchronized (configLock) {
			try {
				Path p = resolveConfigPath();
				Files.createDirectories(p.getParent());
				List<Map<String, Object>> profs = new ArrayList<>();
				for (AiProfile prof : state.profiles) {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", prof.id);
					m.put("name", prof.name);
					m.put("provider", prof.provider.name());
					m.put("baseUrl", prof.baseUrl);
					m.put("apiKey", prof.apiKey);
					m.put("model", prof.model);
					profs.add(m);
				}
				Map<String, Object> root = new LinkedHashMap<>();
				root.put("accessMode", state.accessMode.name());
				root.put("activeProfileId", state.activeProfileId);
				root.put("profiles", profs);
				Files.writeString(p, objectMapper.writeValueAsString(root), StandardCharsets.UTF_8);
			} catch (Exception ignored) {
			}
		}
	}

	private AiProfile getActiveProfile(AiConfigState state) {
		if (state.profiles.isEmpty()) return null;
		for (AiProfile p : state.profiles) {
			if (p.id.equals(state.activeProfileId)) {
				return p;
			}
		}
		return state.profiles.get(0);
	}

	private Map<String, Object> toPublicConfigMap(AiConfigState state) {
		List<Map<String, Object>> profs = new ArrayList<>();
		for (AiProfile p : state.profiles) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", p.id);
			m.put("name", p.name);
			m.put("provider", p.provider.name());
			m.put("providerDisplay", p.provider.displayName);
			m.put("baseUrl", p.baseUrl);
			m.put("model", p.model);
			m.put("requiresApiKey", p.provider.requiresApiKey);
			boolean hasKey = p.apiKey != null && !p.apiKey.isBlank();
			m.put("hasApiKey", hasKey);
			m.put("apiKeyMasked", maskSecret(p.apiKey));
			profs.add(m);
		}
		AiProfile active = getActiveProfile(state);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("accessMode", state.accessMode.name());
		out.put("activeProfileId", active != null ? active.id : "");
		out.put("profiles", profs);
		out.put("configured", isProfileReady(active));
		return out;
	}

	private boolean isProfileReady(AiProfile p) {
		if (p == null) return false;
		if (p.baseUrl == null || p.baseUrl.isBlank() || p.model == null || p.model.isBlank()) return false;
		return !p.provider.requiresApiKey || (p.apiKey != null && !p.apiKey.isBlank());
	}

	private String maskSecret(String s) {
		if (s == null || s.isBlank()) return "";
		String t = s.trim();
		if (t.length() <= 6) return "••••••";
		return "••••" + t.substring(t.length() - 4);
	}

	// --- Config & Model Discovery Endpoints ---

	@GetMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> getAiConfig() {
		return ResponseEntity.ok(toPublicConfigMap(loadConfig()));
	}

	@PostMapping(value = "/config", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> updateAiConfig(@RequestBody(required = false) Map<String, Object> body) {
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		AiConfigState state = loadConfig();

		if (body.containsKey("accessMode")) {
			AccessMode newMode = AccessMode.parse(str(body.get("accessMode")));
			if (newMode != state.accessMode) {
				state.accessMode = newMode;
				chatSessions.clear();
			}
		}

		if (body.containsKey("deleteProfileId")) {
			String delId = str(body.get("deleteProfileId"));
			state.profiles.removeIf(p -> p.id.equals(delId));
			if (delId.equals(state.activeProfileId)) {
				state.activeProfileId = state.profiles.isEmpty() ? "" : state.profiles.get(0).id;
			}
		}

		if (body.containsKey("selectProfileId")) {
			String selId = str(body.get("selectProfileId"));
			for (AiProfile p : state.profiles) {
				if (p.id.equals(selId)) {
					state.activeProfileId = selId;
					break;
				}
			}
		}

		if (body.get("saveProfile") instanceof Map<?, ?> rawProf) {
			String id = str(rawProf.get("id"));
			ProviderType pt = ProviderType.parse(str(rawProf.get("provider")));
			String name = str(rawProf.get("name"));
			String baseUrl = str(rawProf.get("baseUrl"));
			String model = str(rawProf.get("model"));
			String incomingKey = str(rawProf.get("apiKey"));
			boolean clearApiKey = Boolean.TRUE.equals(rawProf.get("clearApiKey"));

			if (baseUrl.isEmpty()) baseUrl = pt.defaultBaseUrl;
			if (model.isEmpty()) model = pt.defaultModel;
			if (name.isEmpty()) name = pt.displayName;

			AiProfile existing = null;
			if (!id.isEmpty()) {
				for (AiProfile p : state.profiles) {
					if (p.id.equals(id)) {
						existing = p;
						break;
					}
				}
			}

			String finalKey = incomingKey;
			if (clearApiKey) {
				finalKey = "";
			} else if (finalKey.isEmpty() && existing != null) {
				finalKey = existing.apiKey;
			}

			if (pt.requiresApiKey && finalKey.isEmpty()) {
				return ResponseEntity.badRequest().body(Map.of(
						"ok", false,
						"error", "API key is required for " + pt.displayName
				));
			}

			AiProfile target = existing != null ? existing : new AiProfile();
			if (target.id == null || target.id.isEmpty()) {
				target.id = UUID.randomUUID().toString();
			}
			target.name = name;
			target.provider = pt;
			target.baseUrl = baseUrl;
			target.model = model;
			target.apiKey = finalKey;

			if (existing == null) {
				state.profiles.add(0, target);
			}
			state.activeProfileId = target.id;
		}

		saveConfig(state);
		if (networkTrafficTracker != null) {
			boolean active = state.accessMode != AccessMode.PRIVACY && isProfileReady(getActiveProfile(state));
			networkTrafficTracker.setServiceDeactivated(NetworkTrafficTracker.SERVICE_AI, !active);
			networkTrafficTracker.setServiceRuntimeActive(NetworkTrafficTracker.SERVICE_AI, active);
		}
		if (monitorService != null) {
			monitorService.recordAdminAction("AI Config Changed", "accessMode=" + state.accessMode.name() + ", profiles=" + state.profiles.size());
		}
		return ResponseEntity.ok(toPublicConfigMap(state));
	}

	@SuppressWarnings("unchecked")
	@PostMapping(value = "/models", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> fetchModels(@RequestBody(required = false) Map<String, Object> body) {
		if (isAiTrafficDisabled()) {
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "AI Assistant & LLM traffic is deactivated."
			));
		}
		try {
			AiConfigState state = loadConfig();
			ProviderType pt = body != null && body.containsKey("provider")
					? ProviderType.parse(str(body.get("provider")))
					: (getActiveProfile(state) != null ? getActiveProfile(state).provider : ProviderType.GEMINI);
			String baseUrl = body != null && !str(body.get("baseUrl")).isEmpty()
					? str(body.get("baseUrl"))
					: pt.defaultBaseUrl;
			String apiKey = body != null ? str(body.get("apiKey")) : "";
			String profileId = body != null ? str(body.get("profileId")) : "";
			if (apiKey.isEmpty() && !profileId.isEmpty()) {
				for (AiProfile p : state.profiles) {
					if (p.id.equals(profileId)) {
						apiKey = p.apiKey;
						break;
					}
				}
			}

			List<String> models = new ArrayList<>();
			switch (pt) {
				case GEMINI -> {
					String url = normalizeBaseUrl(baseUrl) + "/v1beta/models?key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
					HttpResponse<String> resp = sendGet(url, Map.of());
					if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
						return ResponseEntity.status(502).body(Map.of("ok", false, "error", extractHttpError(resp)));
					}
					Map<String, Object> obj = objectMapper.readValue(resp.body(), Map.class);
					if (obj.get("models") instanceof List<?> arr) {
						for (Object item : arr) {
							if (!(item instanceof Map<?, ?> m)) continue;
							boolean supportsGen = false;
							if (m.get("supportedGenerationMethods") instanceof List<?> methods) {
								for (Object meth : methods) {
									if ("generateContent".equals(String.valueOf(meth))) {
										supportsGen = true;
										break;
									}
								}
							}
							if (!supportsGen) continue;
							String name = str(m.get("name"));
							if (name.startsWith("models/")) name = name.substring("models/".length());
							if (!name.isEmpty()) models.add(name);
						}
					}
				}
				case ANTHROPIC -> {
					String url = normalizeBaseUrl(baseUrl) + "/v1/models";
					HttpResponse<String> resp = sendGet(url, Map.of(
							"x-api-key", apiKey,
							"anthropic-version", "2023-06-01"
					));
					if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
						return ResponseEntity.status(502).body(Map.of("ok", false, "error", extractHttpError(resp)));
					}
					Map<String, Object> obj = objectMapper.readValue(resp.body(), Map.class);
					if (obj.get("data") instanceof List<?> arr) {
						for (Object item : arr) {
							if (item instanceof Map<?, ?> m) {
								String id = str(m.get("id"));
								if (!id.isEmpty()) models.add(id);
							}
						}
					}
				}
				case OPENAI, GROK, LM_STUDIO -> {
					String url = resolveOpenAiV1Base(baseUrl) + "/models";
					Map<String, String> headers = apiKey.isEmpty()
							? Map.of()
							: Map.of("Authorization", "Bearer " + apiKey);
					HttpResponse<String> resp = sendGet(url, headers);
					if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
						return ResponseEntity.status(502).body(Map.of("ok", false, "error", extractHttpError(resp)));
					}
					Map<String, Object> obj = objectMapper.readValue(resp.body(), Map.class);
					if (obj.get("data") instanceof List<?> arr) {
						for (Object item : arr) {
							if (item instanceof Map<?, ?> m) {
								String id = str(m.get("id"));
								if (!id.isEmpty()) models.add(id);
							}
						}
					}
				}
			}
			return ResponseEntity.ok(Map.of("ok", true, "models", models));
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of(
					"ok", false,
					"error", e.getMessage() != null ? e.getMessage() : "Failed to fetch models"
			));
		}
	}

	// --- Scoped AI Methods for User Dashboards (strictly isolated from Spark Admin tools & secrets) ---

	public Map<String, Object> getScopedAiStatus(boolean dashAllowControl) {
		AiConfigState cfg = loadConfig();
		AiProfile active = getActiveProfile(cfg);
		AccessMode effective = resolveScopedEffectiveMode(cfg.accessMode, dashAllowControl);
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("scoped", true);
		out.put("configured", isProfileReady(active));
		out.put("globalAccessMode", cfg.accessMode.name());
		out.put("accessMode", effective.name());
		out.put("allowControl", effective == AccessMode.FULL_ADMIN);
		if (active != null) {
			out.put("provider", active.provider.name());
			out.put("providerDisplay", active.provider.displayName);
			out.put("model", active.model);
			out.put("profileName", active.name);
		}
		return out;
	}

	private static AccessMode resolveScopedEffectiveMode(AccessMode globalMode, boolean dashAllowControl) {
		if (globalMode == AccessMode.PRIVACY) return AccessMode.PRIVACY;
		if (globalMode == AccessMode.READ_ONLY || !dashAllowControl) return AccessMode.READ_ONLY;
		return AccessMode.FULL_ADMIN;
	}

	public ResponseEntity<Map<String, Object>> clearScopedSession(String scopeKey, String rawSessionId) {
		String sid = str(rawSessionId);
		if (!sid.isEmpty()) {
			chatSessions.remove("ud:" + scopeKey + ":" + sid);
		}
		return ResponseEntity.ok(Map.of("ok", true));
	}

	public ResponseEntity<Map<String, Object>> runScopedChat(
			String scopeKey,
			Map<String, Object> body,
			boolean dashAllowControl,
			ScopedAiRuntime runtime) {
		if (isAiTrafficDisabled()) {
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "AI Assistant & LLM service is deactivated by the administrator."
			));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String userMessage = str(body.get("message"));
		if (userMessage.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Message cannot be empty"));
		}
		AiConfigState cfg = loadConfig();
		AiProfile profile = getActiveProfile(cfg);
		if (!isProfileReady(profile)) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"error", "AI Assistant has not been configured by the Spark administrator yet."
			));
		}

		AccessMode effectiveMode = resolveScopedEffectiveMode(cfg.accessMode, dashAllowControl);
		String publicSid = str(body.get("sessionId"));
		if (publicSid.isEmpty()) {
			publicSid = UUID.randomUUID().toString();
		}
		String internalSid = "ud:" + scopeKey + ":" + publicSid;
		String pageContext = str(body.get("pageContext"));

		ChatSessionState sess = chatSessions.computeIfAbsent(internalSid, ChatSessionState::new);
		if (sess.lastProvider != null && sess.lastProvider != profile.provider) {
			sess.geminiContents.clear();
			sess.openAiMessages.clear();
			sess.anthropicMessages.clear();
		}
		sess.lastProvider = profile.provider;
		sess.pendingApproval = null;
		sess.currentTurnSteps.clear();
		sess.currentStepCount = 0;
		sess.lastSystemPrompt = runtime.buildSystemPrompt(effectiveMode, pageContext);

		appendUserMessageToSession(sess, profile.provider, userMessage);

		try {
			Map<String, Object> res = continueAgentLoop(sess, effectiveMode, profile, runtime);
			res.put("sessionId", publicSid);
			return ResponseEntity.ok(res);
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of(
					"ok", false,
					"sessionId", publicSid,
					"error", e.getMessage() != null ? e.getMessage() : "AI request failed"
			));
		}
	}

	public ResponseEntity<Map<String, Object>> runScopedApprove(
			String scopeKey,
			Map<String, Object> body,
			boolean dashAllowControl,
			ScopedAiRuntime runtime) {
		if (isAiTrafficDisabled()) {
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "AI Assistant & LLM service is deactivated by the administrator."
			));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String publicSid = str(body.get("sessionId"));
		String approvalId = str(body.get("approvalId"));
		boolean approved = Boolean.TRUE.equals(body.get("approved"));

		ChatSessionState sess = chatSessions.get("ud:" + scopeKey + ":" + publicSid);
		if (sess == null || sess.pendingApproval == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No pending approval found for this session."));
		}
		PendingApproval pending = sess.pendingApproval;
		if (!pending.approvalId.equals(approvalId)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Approval ID mismatch."));
		}

		AiConfigState cfg = loadConfig();
		AiProfile profile = getActiveProfile(cfg);
		if (!isProfileReady(profile)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "AI provider is not configured."));
		}
		AccessMode effectiveMode = resolveScopedEffectiveMode(cfg.accessMode, dashAllowControl);
		if (effectiveMode != AccessMode.FULL_ADMIN) {
			sess.pendingApproval = null;
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "Dashboard AI control permissions were disabled. Action aborted."
			));
		}

		sess.pendingApproval = null;
		String toolOutput = approved
				? runtime.executeTool(pending.toolName, pending.args, effectiveMode, true)
				: "{\"ok\":false,\"denied\":true,\"message\":\"User denied approval for this dashboard action.\"}";
		recordStep(sess, pending.toolName, pending.summary, toolOutput, approved, true);

		try {
			Map<String, Object> res = finishPendingBatchAndContinue(sess, effectiveMode, profile, runtime, pending, toolOutput);
			res.put("sessionId", publicSid);
			return ResponseEntity.ok(res);
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of(
					"ok", false,
					"sessionId", publicSid,
					"error", e.getMessage() != null ? e.getMessage() : "AI continuation failed"
			));
		}
	}

	// --- Chat & Approval Endpoints ---

	@PostMapping(value = "/session/clear", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> clearSession(@RequestBody(required = false) Map<String, Object> body) {
		String sessionId = body == null ? "" : str(body.get("sessionId"));
		if (!sessionId.isEmpty()) {
			chatSessions.remove(sessionId);
		}
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@PostMapping(value = "/chat", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> chat(@RequestBody(required = false) Map<String, Object> body) {
		if (isAiTrafficDisabled()) {
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "AI Assistant & LLM service is deactivated."
			));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String userMessage = str(body.get("message"));
		if (userMessage.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Message cannot be empty"));
		}
		String pageContext = str(body.get("pageContext"));
		String sessionId = str(body.get("sessionId"));
		if (sessionId.isEmpty()) {
			sessionId = UUID.randomUUID().toString();
		}

		AiConfigState cfg = loadConfig();
		AiProfile profile = getActiveProfile(cfg);
		if (!isProfileReady(profile)) {
			return ResponseEntity.badRequest().body(Map.of(
					"ok", false,
					"error", "No AI provider configured yet. Open AI Provider Settings to add an API key or LM Studio endpoint."
			));
		}

		ChatSessionState sess = chatSessions.computeIfAbsent(sessionId, ChatSessionState::new);
		if (sess.lastProvider != null && sess.lastProvider != profile.provider) {
			// Provider switched mid-session: start clean provider history
			sess.geminiContents.clear();
			sess.openAiMessages.clear();
			sess.anthropicMessages.clear();
		}
		sess.lastProvider = profile.provider;
		sess.pendingApproval = null;
		sess.currentTurnSteps.clear();
		sess.currentStepCount = 0;

		String systemPrompt = buildSystemPrompt(cfg.accessMode, pageContext);
		sess.lastSystemPrompt = systemPrompt;

		appendUserMessageToSession(sess, profile.provider, userMessage);

		try {
			return ResponseEntity.ok(continueAgentLoop(sess, cfg.accessMode, profile, null));
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of(
					"ok", false,
					"sessionId", sessionId,
					"error", e.getMessage() != null ? e.getMessage() : "AI request failed"
			));
		}
	}

	@PostMapping(value = "/approve", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, Object>> approveAction(@RequestBody(required = false) Map<String, Object> body) {
		if (isAiTrafficDisabled()) {
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "AI Assistant & LLM service is deactivated."
			));
		}
		if (body == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Missing request body"));
		}
		String sessionId = str(body.get("sessionId"));
		String approvalId = str(body.get("approvalId"));
		boolean approved = Boolean.TRUE.equals(body.get("approved"));

		ChatSessionState sess = chatSessions.get(sessionId);
		if (sess == null || sess.pendingApproval == null) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No pending approval found for this session."));
		}
		PendingApproval pending = sess.pendingApproval;
		if (!pending.approvalId.equals(approvalId)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Approval ID mismatch."));
		}

		AiConfigState cfg = loadConfig();
		AiProfile profile = getActiveProfile(cfg);
		if (!isProfileReady(profile)) {
			return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "AI provider is not configured."));
		}
		if (cfg.accessMode != AccessMode.FULL_ADMIN) {
			sess.pendingApproval = null;
			return ResponseEntity.status(403).body(Map.of(
					"ok", false,
					"error", "Access mode changed out of Full Admin. Action aborted."
			));
		}

		sess.pendingApproval = null;

		String toolOutput;
		if (approved) {
			if (monitorService != null) {
				monitorService.recordAdminAction("AI Action Approved", pending.toolName + " - " + pending.summary);
			}
			toolOutput = executeToolDirect(pending.toolName, pending.args, cfg.accessMode, true);
		} else {
			if (monitorService != null) {
				monitorService.recordAdminAction("AI Action Denied", pending.toolName + " - " + pending.summary);
			}
			toolOutput = "{\"ok\":false,\"denied\":true,\"message\":\"User denied approval for this administrative action.\"}";
		}
		recordStep(sess, pending.toolName, pending.summary, toolOutput, approved, true);

		try {
			return ResponseEntity.ok(finishPendingBatchAndContinue(sess, cfg.accessMode, profile, null, pending, toolOutput));
		} catch (Exception e) {
			return ResponseEntity.status(502).body(Map.of(
					"ok", false,
					"sessionId", sessionId,
					"error", e.getMessage() != null ? e.getMessage() : "AI continuation failed"
			));
		}
	}

	private void appendUserMessageToSession(ChatSessionState sess, ProviderType provider, String userMessage) {
		switch (provider) {
			case GEMINI -> sess.geminiContents.add(Map.of(
					"role", "user",
					"parts", List.of(Map.of("text", userMessage))
			));
			case ANTHROPIC -> sess.anthropicMessages.add(Map.of(
					"role", "user",
					"content", userMessage
			));
			case OPENAI, GROK, LM_STUDIO -> sess.openAiMessages.add(Map.of(
					"role", "user",
					"content", userMessage
			));
		}
	}

	private Map<String, Object> continueAgentLoop(ChatSessionState sess, AccessMode mode, AiProfile profile, ScopedAiRuntime runtime) throws Exception {
		while (sess.currentStepCount < MAX_TOOL_STEPS) {
			sess.currentStepCount++;
			switch (profile.provider) {
				case GEMINI -> {
					Map<String, Object> res = stepGemini(sess, mode, profile, runtime);
					if (res != null) return res;
				}
				case ANTHROPIC -> {
					Map<String, Object> res = stepAnthropic(sess, mode, profile, runtime);
					if (res != null) return res;
				}
				case OPENAI, GROK, LM_STUDIO -> {
					Map<String, Object> res = stepOpenAi(sess, mode, profile, runtime);
					if (res != null) return res;
				}
			}
		}
		throw new Exception("Reached maximum AI tool-calling steps (" + MAX_TOOL_STEPS + ").");
	}

	private Map<String, Object> finishPendingBatchAndContinue(
			ChatSessionState sess,
			AccessMode mode,
			AiProfile profile,
			ScopedAiRuntime runtime,
			PendingApproval completedPending,
			String completedOutput) throws Exception {

		switch (profile.provider) {
			case GEMINI -> {
				List<Map<String, Object>> parts = new ArrayList<>();
				parts.add(Map.of("functionResponse", Map.of(
						"name", completedPending.providerFnName,
						"response", Map.of("output", completedOutput)
				)));
				Map<String, Object> interrupted = processGeminiCalls(sess, mode, runtime, completedPending.remainingProviderCalls, parts);
				if (interrupted != null) return interrupted;
			}
			case ANTHROPIC -> {
				List<Map<String, Object>> blocks = new ArrayList<>();
				blocks.add(Map.of(
						"type", "tool_result",
						"tool_use_id", completedPending.providerCallId,
						"content", completedOutput
				));
				Map<String, Object> interrupted = processAnthropicCalls(sess, mode, runtime, completedPending.remainingProviderCalls, blocks);
				if (interrupted != null) return interrupted;
			}
			case OPENAI, GROK, LM_STUDIO -> {
				sess.openAiMessages.add(Map.of(
						"role", "tool",
						"tool_call_id", completedPending.providerCallId,
						"content", completedOutput
				));
				Map<String, Object> interrupted = processOpenAiCalls(sess, mode, runtime, completedPending.remainingProviderCalls);
				if (interrupted != null) return interrupted;
			}
		}

		return continueAgentLoop(sess, mode, profile, runtime);
	}

	// --- Provider Step Implementations ---

	@SuppressWarnings("unchecked")
	private Map<String, Object> stepGemini(ChatSessionState sess, AccessMode mode, AiProfile profile, ScopedAiRuntime runtime) throws Exception {
		String base = normalizeBaseUrl(profile.baseUrl);
		String model = profile.model.trim();
		if (model.startsWith("models/")) model = model.substring("models/".length());
		String url = base + "/v1beta/models/" + URLEncoder.encode(model, StandardCharsets.UTF_8)
				+ ":generateContent?key=" + URLEncoder.encode(profile.apiKey, StandardCharsets.UTF_8);

		Map<String, Object> req = new LinkedHashMap<>();
		req.put("systemInstruction", Map.of("parts", List.of(Map.of("text", sess.lastSystemPrompt))));
		req.put("contents", sess.geminiContents);
		if (mode != AccessMode.PRIVACY) {
			List<Map<String, Object>> decls = buildGeminiToolDeclarations(mode, runtime);
			if (!decls.isEmpty()) {
				req.put("tools", List.of(Map.of("functionDeclarations", decls)));
			}
		}

		HttpResponse<String> resp = sendPost(url, Map.of(), objectMapper.writeValueAsString(req));
		if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
			throw new Exception(extractHttpError(resp));
		}

		Map<String, Object> root = objectMapper.readValue(resp.body(), Map.class);
		List<?> candidates = root.get("candidates") instanceof List<?> l ? l : List.of();
		if (candidates.isEmpty() || !(candidates.get(0) instanceof Map<?, ?> cand0)) {
			throw new Exception("Gemini returned no candidates.");
		}
		if (!(cand0.get("content") instanceof Map<?, ?> contentObj)) {
			throw new Exception("Gemini returned empty content (finishReason=" + str(cand0.get("finishReason")) + ").");
		}
		List<Map<String, Object>> parts = new ArrayList<>();
		if (contentObj.get("parts") instanceof List<?> rawParts) {
			for (Object p : rawParts) {
				if (p instanceof Map<?, ?> mp) {
					parts.add((Map<String, Object>) mp);
				}
			}
		}
		sess.geminiContents.add(Map.of("role", "model", "parts", parts));

		List<Map<String, Object>> fnCalls = new ArrayList<>();
		StringBuilder textOut = new StringBuilder();
		for (Map<String, Object> part : parts) {
			if (part.get("functionCall") instanceof Map<?, ?> fc) {
				fnCalls.add((Map<String, Object>) fc);
			} else if (part.containsKey("text") && !Boolean.TRUE.equals(part.get("thought"))) {
				if (textOut.length() > 0) textOut.append('\n');
				textOut.append(str(part.get("text")));
			}
		}

		if (fnCalls.isEmpty() || mode == AccessMode.PRIVACY) {
			return buildDoneResponse(sess, textOut.toString().trim());
		}

		List<Map<String, Object>> fnResponses = new ArrayList<>();
		Map<String, Object> interrupted = processGeminiCalls(sess, mode, runtime, fnCalls, fnResponses);
		if (interrupted != null) return interrupted;
		return null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> processGeminiCalls(
			ChatSessionState sess,
			AccessMode mode,
			ScopedAiRuntime runtime,
			List<Map<String, Object>> fnCalls,
			List<Map<String, Object>> accumulatedResponses) {

		for (int i = 0; i < fnCalls.size(); i++) {
			Map<String, Object> fc = fnCalls.get(i);
			String fnName = str(fc.get("name"));
			Map<String, Object> args = fc.get("args") instanceof Map<?, ?> m
					? (Map<String, Object>) m
					: Map.of();

			if (requiresApproval(fnName, args, mode, runtime)) {
				if (!accumulatedResponses.isEmpty()) {
					sess.geminiContents.add(Map.of("role", "user", "parts", new ArrayList<>(accumulatedResponses)));
				}
				PendingApproval pa = buildPendingApproval(fnName, args, "", fnName, runtime);
				for (int j = i + 1; j < fnCalls.size(); j++) {
					pa.remainingProviderCalls.add(fnCalls.get(j));
				}
				sess.pendingApproval = pa;
				return buildApprovalRequiredResponse(sess, pa);
			}

			String out = executeTool(fnName, args, mode, false, runtime);
			recordStep(sess, fnName, summarizeCall(fnName, args, runtime), out, true, false);
			accumulatedResponses.add(Map.of("functionResponse", Map.of(
					"name", fnName,
					"response", Map.of("output", out)
			)));
		}
		if (!accumulatedResponses.isEmpty()) {
			sess.geminiContents.add(Map.of("role", "user", "parts", accumulatedResponses));
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> stepOpenAi(ChatSessionState sess, AccessMode mode, AiProfile profile, ScopedAiRuntime runtime) throws Exception {
		String url = resolveOpenAiV1Base(profile.baseUrl) + "/chat/completions";
		Map<String, String> headers = new LinkedHashMap<>();
		if (profile.apiKey != null && !profile.apiKey.isBlank()) {
			headers.put("Authorization", "Bearer " + profile.apiKey.trim());
		} else if (profile.provider == ProviderType.LM_STUDIO) {
			headers.put("Authorization", "Bearer lm-studio");
		}

		List<Map<String, Object>> messages = new ArrayList<>();
		messages.add(Map.of("role", "system", "content", sess.lastSystemPrompt));
		messages.addAll(sess.openAiMessages);

		Map<String, Object> req = new LinkedHashMap<>();
		req.put("model", profile.model.trim());
		req.put("messages", messages);
		if (mode != AccessMode.PRIVACY) {
			List<Map<String, Object>> tools = buildOpenAiTools(mode, runtime);
			if (!tools.isEmpty()) {
				req.put("tools", tools);
			}
		}

		HttpResponse<String> resp = sendPost(url, headers, objectMapper.writeValueAsString(req));
		if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
			throw new Exception(extractHttpError(resp));
		}

		Map<String, Object> root = objectMapper.readValue(resp.body(), Map.class);
		List<?> choices = root.get("choices") instanceof List<?> l ? l : List.of();
		if (choices.isEmpty() || !(choices.get(0) instanceof Map<?, ?> ch0) || !(ch0.get("message") instanceof Map<?, ?> msgRaw)) {
			throw new Exception("Model returned no message choices.");
		}
		Map<String, Object> msg = (Map<String, Object>) msgRaw;
		sess.openAiMessages.add(msg);

		List<Map<String, Object>> toolCalls = new ArrayList<>();
		if (msg.get("tool_calls") instanceof List<?> tcs) {
			for (Object tc : tcs) {
				if (tc instanceof Map<?, ?> m) toolCalls.add((Map<String, Object>) m);
			}
		}

		if (toolCalls.isEmpty() || mode == AccessMode.PRIVACY) {
			return buildDoneResponse(sess, str(msg.get("content")));
		}

		Map<String, Object> interrupted = processOpenAiCalls(sess, mode, runtime, toolCalls);
		if (interrupted != null) return interrupted;
		return null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> processOpenAiCalls(ChatSessionState sess, AccessMode mode, ScopedAiRuntime runtime, List<Map<String, Object>> toolCalls) {
		for (int i = 0; i < toolCalls.size(); i++) {
			Map<String, Object> tc = toolCalls.get(i);
			String callId = str(tc.get("id"));
			if (callId.isEmpty()) callId = "call_" + i;
			Map<String, Object> fn = tc.get("function") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
			String fnName = str(fn.get("name"));
			Map<String, Object> args = parseToolArgs(fn.get("arguments"));

			if (requiresApproval(fnName, args, mode, runtime)) {
				PendingApproval pa = buildPendingApproval(fnName, args, callId, fnName, runtime);
				for (int j = i + 1; j < toolCalls.size(); j++) {
					pa.remainingProviderCalls.add(toolCalls.get(j));
				}
				sess.pendingApproval = pa;
				return buildApprovalRequiredResponse(sess, pa);
			}

			String out = executeTool(fnName, args, mode, false, runtime);
			recordStep(sess, fnName, summarizeCall(fnName, args, runtime), out, true, false);
			sess.openAiMessages.add(Map.of(
					"role", "tool",
					"tool_call_id", callId,
					"content", out
			));
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> stepAnthropic(ChatSessionState sess, AccessMode mode, AiProfile profile, ScopedAiRuntime runtime) throws Exception {
		String base = normalizeBaseUrl(profile.baseUrl);
		String url = base.endsWith("/v1/messages") ? base : (base + "/v1/messages");

		Map<String, Object> req = new LinkedHashMap<>();
		req.put("model", profile.model.trim());
		req.put("max_tokens", 4096);
		req.put("system", sess.lastSystemPrompt);
		req.put("messages", sess.anthropicMessages);
		if (mode != AccessMode.PRIVACY) {
			List<Map<String, Object>> tools = buildAnthropicTools(mode, runtime);
			if (!tools.isEmpty()) {
				req.put("tools", tools);
			}
		}

		HttpResponse<String> resp = sendPost(url, Map.of(
				"x-api-key", profile.apiKey.trim(),
				"anthropic-version", "2023-06-01"
		), objectMapper.writeValueAsString(req));
		if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
			throw new Exception(extractHttpError(resp));
		}

		Map<String, Object> root = objectMapper.readValue(resp.body(), Map.class);
		List<Map<String, Object>> contentArr = new ArrayList<>();
		if (root.get("content") instanceof List<?> rawList) {
			for (Object b : rawList) {
				if (b instanceof Map<?, ?> m) contentArr.add((Map<String, Object>) m);
			}
		}
		sess.anthropicMessages.add(Map.of("role", "assistant", "content", contentArr));

		List<Map<String, Object>> toolUses = new ArrayList<>();
		StringBuilder textOut = new StringBuilder();
		for (Map<String, Object> block : contentArr) {
			String type = str(block.get("type"));
			if ("tool_use".equals(type)) {
				toolUses.add(block);
			} else if ("text".equals(type)) {
				if (textOut.length() > 0) textOut.append('\n');
				textOut.append(str(block.get("text")));
			}
		}

		if (toolUses.isEmpty() || mode == AccessMode.PRIVACY) {
			return buildDoneResponse(sess, textOut.toString().trim());
		}

		List<Map<String, Object>> toolResults = new ArrayList<>();
		Map<String, Object> interrupted = processAnthropicCalls(sess, mode, runtime, toolUses, toolResults);
		if (interrupted != null) return interrupted;
		return null;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> processAnthropicCalls(
			ChatSessionState sess,
			AccessMode mode,
			ScopedAiRuntime runtime,
			List<Map<String, Object>> toolUses,
			List<Map<String, Object>> accumulatedResults) {

		for (int i = 0; i < toolUses.size(); i++) {
			Map<String, Object> tu = toolUses.get(i);
			String toolId = str(tu.get("id"));
			String fnName = str(tu.get("name"));
			Map<String, Object> args = tu.get("input") instanceof Map<?, ?> m
					? (Map<String, Object>) m
					: Map.of();

			if (requiresApproval(fnName, args, mode, runtime)) {
				if (!accumulatedResults.isEmpty()) {
					sess.anthropicMessages.add(Map.of("role", "user", "content", new ArrayList<>(accumulatedResults)));
				}
				PendingApproval pa = buildPendingApproval(fnName, args, toolId, fnName, runtime);
				for (int j = i + 1; j < toolUses.size(); j++) {
					pa.remainingProviderCalls.add(toolUses.get(j));
				}
				sess.pendingApproval = pa;
				return buildApprovalRequiredResponse(sess, pa);
			}

			String out = executeTool(fnName, args, mode, false, runtime);
			recordStep(sess, fnName, summarizeCall(fnName, args, runtime), out, true, false);
			accumulatedResults.add(Map.of(
					"type", "tool_result",
					"tool_use_id", toolId,
					"content", out
			));
		}
		if (!accumulatedResults.isEmpty()) {
			sess.anthropicMessages.add(Map.of("role", "user", "content", accumulatedResults));
		}
		return null;
	}

	private boolean requiresApproval(String toolName, Map<String, Object> args, AccessMode mode, ScopedAiRuntime runtime) {
		if (mode != AccessMode.FULL_ADMIN) return false;
		return runtime != null ? runtime.isWriteTool(toolName, args) : isWriteTool(toolName, args);
	}

	private String summarizeCall(String toolName, Map<String, Object> args, ScopedAiRuntime runtime) {
		return runtime != null ? runtime.summarizeToolCall(toolName, args) : summarizeToolCall(toolName, args);
	}

	private PendingApproval buildPendingApproval(String toolName, Map<String, Object> args, String callId, String fnName, ScopedAiRuntime runtime) {
		if (runtime != null) {
			return new PendingApproval(toolName, runtime.approvalTitle(toolName, args), runtime.summarizeToolCall(toolName, args), args, callId, fnName);
		}
		return buildPendingApproval(toolName, args, callId, fnName);
	}

	private String executeTool(String toolName, Map<String, Object> args, AccessMode mode, boolean userApproved, ScopedAiRuntime runtime) {
		return runtime != null
				? runtime.executeTool(toolName, args, mode, userApproved)
				: executeToolDirect(toolName, args, mode, userApproved);
	}

	// --- Tool Definitions, Access Enforcement, and Execution ---

	private boolean isWriteTool(String toolName, Map<String, Object> args) {
		return switch (toolName) {
			case "get_spark_status", "get_aau_logs", "get_cert_details", "list_scripts", "read_script", "get_configs" -> false;
			case "run_au_command" -> !isAuReadOnlyCommand(str(args.get("command")));
			default -> true;
		};
	}

	private boolean requiresUserApproval(String toolName, Map<String, Object> args, AccessMode mode) {
		if (mode != AccessMode.FULL_ADMIN) {
			return false; // READ_ONLY blocks writes inside executeToolDirect
		}
		return isWriteTool(toolName, args);
	}

	private boolean isAuReadOnlyCommand(String rawCmd) {
		String clean = rawCmd == null ? "" : rawCmd.trim();
		if (clean.isEmpty()) return false;
		String first = clean.split("\\s+")[0].toLowerCase(Locale.ROOT);
		return AU_READ_ONLY_COMMANDS.contains(first);
	}

	private PendingApproval buildPendingApproval(String toolName, Map<String, Object> args, String callId, String fnName) {
		String title = switch (toolName) {
			case "run_au_command" -> "Execute AU Command";
			case "save_script" -> "Save .fn Script: " + str(args.get("fileName"));
			case "set_default_script" -> "Set Default Script: " + str(args.get("fileName"));
			case "apply_live_script_changes" -> "Apply Live Changes to AAU";
			case "control_service" -> "Service Action: " + str(args.get("service")) + " → " + str(args.get("action"));
			case "update_config" -> "Update Configuration: " + str(args.get("target"));
			default -> "Administrative Action: " + toolName;
		};
		String summary = summarizeToolCall(toolName, args);
		return new PendingApproval(toolName, title, summary, args, callId, fnName);
	}

	private String summarizeToolCall(String toolName, Map<String, Object> args) {
		return switch (toolName) {
			case "run_au_command" -> "AU: " + str(args.get("command"));
			case "get_spark_status" -> "Inspect Spark service statuses";
			case "get_aau_logs" -> "Read AAU logs";
			case "get_cert_details" -> "Inspect TLS certificates";
			case "list_scripts" -> "List .fn scripts";
			case "read_script" -> "Read script: " + (str(args.get("fileName")).isEmpty() ? "active working.fn" : str(args.get("fileName")));
			case "get_configs" -> "Read config: " + str(args.get("target"));
			case "save_script" -> "Save script " + str(args.get("fileName")) + " (" + str(args.get("content")).length() + " chars)";
			case "set_default_script" -> "Set default script → " + str(args.get("fileName"));
			case "apply_live_script_changes" -> "Push live script diff to AAU";
			case "control_service" -> str(args.get("service")) + " · " + str(args.get("action"));
			case "update_config" -> "Update " + str(args.get("target"));
			default -> toolName;
		};
	}

	@SuppressWarnings("unchecked")
	private String executeToolDirect(String toolName, Map<String, Object> args, AccessMode mode, boolean userApproved) {
		if (mode == AccessMode.PRIVACY) {
			return "{\"ok\":false,\"error\":\"Full Privacy mode is active: AI cannot access Spark.\"}";
		}
		if (isWriteTool(toolName, args) && (mode != AccessMode.FULL_ADMIN || !userApproved)) {
			return "{\"ok\":false,\"error\":\"Blocked: administrative write action requires Full Admin mode and explicit user approval.\"}";
		}

		try {
			Object resultObj = switch (toolName) {
				case "run_au_command" -> {
					if (auConfigController == null) yield Map.of("ok", false, "error", "AU controller unavailable");
					String cmd = str(args.get("command")).replace("\\$", "$");
					if ("exit".equalsIgnoreCase(cmd)) yield Map.of("ok", false, "error", "'exit' command is disabled");
					yield auConfigController.executeAuCommand(Map.of("command", cmd)).getBody();
				}
				case "get_spark_status" -> {
					Map<String, Object> status = new LinkedHashMap<>();
					if (aauConfigController != null) status.put("aau", aauConfigController.getStatus().getBody());
					if (auConfigController != null) status.put("au", auConfigController.getStatus().getBody());
					if (mqttBridgeController != null) {
						status.put("mqtt", mqttBridgeController.getMqttStatus().getBody());
						status.put("bridge", mqttBridgeController.getBridgeStatus().getBody());
						status.put("defaultScript", mqttBridgeController.getDefaultWorkingFn().getBody());
					}
					if (streamerController != null) status.put("streamer", streamerController.getStatus().getBody());
					if (instanceConfigController != null) status.put("instanceConfig", instanceConfigController.getFullConfigStatus().getBody());
					yield status;
				}
				case "get_aau_logs" -> {
					if (aauConfigController == null) yield Map.of("ok", false, "error", "AAU controller unavailable");
					Map<String, Object> logsResp = aauConfigController.getAauLogs().getBody();
					if (logsResp == null) yield Map.of("ok", false, "error", "No log response");
					Map<String, Object> trimmed = new LinkedHashMap<>(logsResp);
					String content = str(logsResp.get("content"));
					int tailLines = 120;
					Object tlObj = args.get("tailLines");
					if (tlObj instanceof Number n) tailLines = Math.max(10, Math.min(300, n.intValue()));
					if (!content.isEmpty()) {
						String[] lines = content.split("\\r?\\n");
						if (lines.length > tailLines) {
							StringBuilder sb = new StringBuilder();
							for (int i = lines.length - tailLines; i < lines.length; i++) {
								if (sb.length() > 0) sb.append('\n');
								sb.append(lines[i]);
							}
							trimmed.put("content", sb.toString());
							trimmed.put("truncatedToLastLines", tailLines);
						}
					}
					yield trimmed;
				}
				case "get_cert_details" -> {
					if (mqttBridgeController == null) yield Map.of("ok", false, "error", "MQTT controller unavailable");
					yield mqttBridgeController.getCertsDetails().getBody();
				}
				case "list_scripts" -> {
					Map<String, Object> res = new LinkedHashMap<>();
					if (fileTransferController != null) res.put("files", fileTransferController.listScripts().getBody());
					if (mqttBridgeController != null) res.put("default", mqttBridgeController.getDefaultWorkingFn().getBody());
					yield res;
				}
				case "read_script" -> {
					String fileName = str(args.get("fileName"));
					if (fileName.isEmpty() || "working.fn".equalsIgnoreCase(fileName)) {
						if (mqttBridgeController != null) {
							ResponseEntity<?> r = mqttBridgeController.getWorkingFn();
							yield r.getBody();
						}
						yield Map.of("ok", false, "error", "MQTT controller unavailable");
					}
					if (fileTransferController == null) yield Map.of("ok", false, "error", "File controller unavailable");
					ResponseEntity<byte[]> dl = fileTransferController.downloadScript(fileName);
					if (!dl.getStatusCode().is2xxSuccessful() || dl.getBody() == null) {
						yield Map.of("ok", false, "error", "Script not found: " + fileName);
					}
					yield Map.of("ok", true, "fileName", fileName, "content", new String(dl.getBody(), StandardCharsets.UTF_8));
				}
				case "get_configs" -> {
					String target = str(args.get("target")).toLowerCase(Locale.ROOT);
					Map<String, Object> raw = switch (target) {
						case "aau" -> aauConfigController != null ? aauConfigController.getConfig().getBody() : Map.of("error", "AAU unavailable");
						case "au" -> auConfigController != null ? auConfigController.getAuConfig().getBody() : Map.of("error", "AU unavailable");
						case "mqtt_local" -> mqttBridgeController != null ? mqttBridgeController.getLocalMqttConfig().getBody() : Map.of("error", "MQTT unavailable");
						case "mqtt_status" -> mqttBridgeController != null ? mqttBridgeController.getMqttStatus().getBody() : Map.of("error", "MQTT unavailable");
						case "instance" -> instanceConfigController != null ? instanceConfigController.getFullConfigStatus().getBody() : Map.of("error", "Instance unavailable");
						case "theme" -> mqttBridgeController != null ? mqttBridgeController.getTheme().getBody() : Map.of("error", "Theme unavailable");
						default -> Map.of("ok", false, "error", "Unknown config target: " + target + ". Expected: aau, au, mqtt_local, mqtt_status, instance, theme");
					};
					yield redactSensitiveFields(raw);
				}
				case "save_script" -> {
					if (fileTransferController == null) yield Map.of("ok", false, "error", "File controller unavailable");
					yield fileTransferController.saveScript(Map.of(
							"fileName", str(args.get("fileName")),
							"content", str(args.get("content"))
					)).getBody();
				}
				case "set_default_script" -> {
					if (mqttBridgeController == null) yield Map.of("ok", false, "error", "MQTT controller unavailable");
					yield mqttBridgeController.setDefaultWorkingFn(Map.of("fileName", str(args.get("fileName")))).getBody();
				}
				case "apply_live_script_changes" -> {
					if (fileTransferController == null) yield Map.of("ok", false, "error", "File controller unavailable");
					Object cmds = args.get("commands");
					if (!(cmds instanceof List<?>)) {
						yield Map.of("ok", false, "error", "'commands' array is required");
					}
					yield fileTransferController.applyLiveChangesToAau(Map.of("commands", cmds)).getBody();
				}
				case "control_service" -> executeServiceControl(args);
				case "update_config" -> executeConfigUpdate(args);
				default -> Map.of("ok", false, "error", "Unknown tool: " + toolName);
			};

			return objectMapper.writeValueAsString(resultObj == null ? Map.of("ok", true) : resultObj);
		} catch (Exception e) {
			return "{\"ok\":false,\"error\":" + jsonQuote(e.getMessage() != null ? e.getMessage() : e.toString()) + "}";
		}
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> executeServiceControl(Map<String, Object> args) {
		String service = str(args.get("service")).toLowerCase(Locale.ROOT);
		String action = str(args.get("action")).toLowerCase(Locale.ROOT);
		Map<String, Object> params = args.get("params") instanceof Map<?, ?> m
				? (Map<String, Object>) m
				: Map.of();

		return switch (service) {
			case "aau" -> {
				if (aauConfigController == null) yield Map.of("ok", false, "error", "AAU controller unavailable");
				yield switch (action) {
					case "start" -> aauConfigController.startLocalAau().getBody();
					case "stop" -> aauConfigController.stopLocalAau().getBody();
					case "restart" -> {
						aauConfigController.stopLocalAau();
						yield aauConfigController.startLocalAau().getBody();
					}
					default -> Map.of("ok", false, "error", "Unsupported action for aau: " + action);
				};
			}
			case "au" -> {
				if (auConfigController == null) yield Map.of("ok", false, "error", "AU controller unavailable");
				yield switch (action) {
					case "start" -> auConfigController.startAu(params).getBody();
					case "stop" -> auConfigController.stopAu().getBody();
					case "restart" -> {
						auConfigController.stopAu();
						yield auConfigController.startAu(params).getBody();
					}
					default -> Map.of("ok", false, "error", "Unsupported action for au: " + action);
				};
			}
			case "mqtt_local" -> {
				if (mqttBridgeController == null) yield Map.of("ok", false, "error", "MQTT controller unavailable");
				yield switch (action) {
					case "apply" -> mqttBridgeController.applyLocalMqttConfig().getBody();
					case "start" -> mqttBridgeController.startLocalMqttServer().getBody();
					case "stop" -> mqttBridgeController.stopLocalMqttServer().getBody();
					case "restart" -> {
						mqttBridgeController.stopLocalMqttServer();
						yield mqttBridgeController.startLocalMqttServer().getBody();
					}
					default -> Map.of("ok", false, "error", "Unsupported action for mqtt_local: " + action);
				};
			}
			case "bridge" -> {
				if (mqttBridgeController == null) yield Map.of("ok", false, "error", "MQTT controller unavailable");
				yield switch (action) {
					case "start" -> mqttBridgeController.startBridge(params).getBody();
					case "stop" -> mqttBridgeController.stopBridgeEndpoint().getBody();
					default -> Map.of("ok", false, "error", "Unsupported action for bridge: " + action);
				};
			}
			case "streamer" -> {
				if (streamerController == null) yield Map.of("ok", false, "error", "Streamer controller unavailable");
				yield switch (action) {
					case "connect" -> streamerController.connect(params).getBody();
					case "disconnect" -> streamerController.disconnect().getBody();
					case "attach" -> streamerController.attach(params).getBody();
					default -> Map.of("ok", false, "error", "Unsupported action for streamer: " + action);
				};
			}
			default -> Map.of("ok", false, "error", "Unknown service: " + service);
		};
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> executeConfigUpdate(Map<String, Object> args) {
		String target = str(args.get("target")).toLowerCase(Locale.ROOT);
		Map<String, Object> cfg = args.get("config") instanceof Map<?, ?> m
				? (Map<String, Object>) m
				: Map.of();

		return switch (target) {
			case "aau_settings" -> aauConfigController != null ? aauConfigController.updateAauSettings(cfg).getBody() : Map.of("ok", false, "error", "AAU unavailable");
			case "aau_config" -> aauConfigController != null ? aauConfigController.saveConfig(cfg).getBody() : Map.of("ok", false, "error", "AAU unavailable");
			case "aau_sync_local_mqtt" -> aauConfigController != null ? aauConfigController.syncFromLocalMqtt().getBody() : Map.of("ok", false, "error", "AAU unavailable");
			case "au_settings" -> auConfigController != null ? auConfigController.updateAuSettings(cfg).getBody() : Map.of("ok", false, "error", "AU unavailable");
			case "au_config" -> auConfigController != null ? auConfigController.saveAuConfig(cfg).getBody() : Map.of("ok", false, "error", "AU unavailable");
			case "au_sync_local_mqtt" -> auConfigController != null ? auConfigController.syncAuFromLocalMqtt().getBody() : Map.of("ok", false, "error", "AU unavailable");
			case "mqtt_settings" -> mqttBridgeController != null ? mqttBridgeController.updateMqttSettings(cfg).getBody() : Map.of("ok", false, "error", "MQTT unavailable");
			case "mqtt_local_config" -> mqttBridgeController != null ? mqttBridgeController.createLocalMqttConfig(cfg).getBody() : Map.of("ok", false, "error", "MQTT unavailable");
			case "mqtt_local_sync_users" -> mqttBridgeController != null ? mqttBridgeController.syncLocalMqttUsers(cfg).getBody() : Map.of("ok", false, "error", "MQTT unavailable");
			case "instance_full_config_save" -> instanceConfigController != null ? instanceConfigController.saveFullConfiguration(cfg).getBody() : Map.of("ok", false, "error", "Instance unavailable");
			case "theme" -> mqttBridgeController != null ? mqttBridgeController.saveTheme(cfg).getBody() : Map.of("ok", false, "error", "Theme unavailable");
			default -> Map.of("ok", false, "error", "Unknown config target: " + target);
		};
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> redactSensitiveFields(Map<String, Object> input) {
		if (input == null) return Map.of();
		Map<String, Object> out = new LinkedHashMap<>();
		for (Map.Entry<String, Object> e : input.entrySet()) {
			String k = e.getKey();
			Object v = e.getValue();
			String kl = k.toLowerCase(Locale.ROOT);
			if (kl.contains("password") || kl.equals("apikey") || kl.equals("api_key") || kl.equals("token")) {
				out.put(k, (v != null && !String.valueOf(v).isEmpty()) ? "***" : "");
			} else if (v instanceof Map<?, ?> sub) {
				out.put(k, redactSensitiveFields((Map<String, Object>) sub));
			} else {
				out.put(k, v);
			}
		}
		return out;
	}

	// --- Tool Schemas ---

	private List<Map<String, Object>> buildToolSpecs(AccessMode mode) {
		List<Map<String, Object>> specs = new ArrayList<>();
		if (mode == AccessMode.PRIVACY) return specs;

		specs.add(toolSpec(
				"run_au_command",
				mode == AccessMode.READ_ONLY
						? "Execute a READ-ONLY AU command (read-node-count, read-header <id>, read-variables <id>, read-sensors <id>, read-elements <id>, read-programs <id>, read-var <id> <$var>, get-sensor-readings <id> <name>, read-meta <id>, read-reading <id>, read-writing <id>)."
						: "Execute an Administrative Unit (AU) command. Read commands run immediately; write/modify commands require user approval.",
				Map.of("command", Map.of("type", "string", "description", "Exact AU command string without escaping $, e.g. 'read-header 1' or 'write-variable 1 $f1 1'.")),
				List.of("command")
		));
		specs.add(toolSpec("get_spark_status", "Get live status of Spark services (AAU, AU, MQTT, Bridge, Streamer, default script, instance config).", Map.of(), List.of()));
		specs.add(toolSpec("get_aau_logs", "Read recent AAU log lines for troubleshooting.", Map.of("tailLines", Map.of("type", "integer", "description", "Number of trailing log lines to return (default 120).")), List.of()));
		specs.add(toolSpec("get_cert_details", "Inspect TLS certificates in SHARED/ (subjects, issuers, validity dates, SANs).", Map.of(), List.of()));
		specs.add(toolSpec("list_scripts", "List .fn scripts in AAU/script/ and show the active default script.", Map.of(), List.of()));
		specs.add(toolSpec("read_script", "Read the active working.fn script or a named .fn script from AAU/script/.", Map.of("fileName", Map.of("type", "string", "description", "Optional .fn filename (omit for active working.fn).")), List.of()));
		specs.add(toolSpec("get_configs", "Read Spark configuration (passwords redacted).", Map.of("target", Map.of("type", "string", "description", "One of: aau, au, mqtt_local, mqtt_status, instance, theme")), List.of("target")));

		if (mode == AccessMode.FULL_ADMIN) {
			specs.add(toolSpec(
					"save_script",
					"Validate and save a .fn script to AAU/script/. Requires user approval.",
					Map.of(
							"fileName", Map.of("type", "string", "description", "Target filename ending in .fn"),
							"content", Map.of("type", "string", "description", "Complete valid .fn script content")
					),
					List.of("fileName", "content")
			));
			specs.add(toolSpec(
					"set_default_script",
					"Set the active default .fn script in AAU/script/default-script.conf. Requires user approval.",
					Map.of("fileName", Map.of("type", "string", "description", "Existing .fn filename in AAU/script/")),
					List.of("fileName")
			));
			specs.add(toolSpec(
					"apply_live_script_changes",
					"Push live AU/script delta commands directly to running AAU without full restart. Requires user approval.",
					Map.of("commands", Map.of("type", "array", "items", Map.of("type", "string"), "description", "List of AU live diff commands")),
					List.of("commands")
			));
			specs.add(toolSpec(
					"control_service",
					"Start, stop, restart, or apply a Spark service. Requires user approval.",
					Map.of(
							"service", Map.of("type", "string", "description", "One of: aau, au, mqtt_local, bridge, streamer"),
							"action", Map.of("type", "string", "description", "Action for service (e.g. start, stop, restart, apply, connect, disconnect, attach)"),
							"params", Map.of("type", "object", "description", "Optional JSON parameters for the service action")
					),
					List.of("service", "action")
			));
			specs.add(toolSpec(
					"update_config",
					"Update a Spark configuration or sync local MQTT credentials. Requires user approval.",
					Map.of(
							"target", Map.of("type", "string", "description", "One of: aau_settings, aau_config, aau_sync_local_mqtt, au_settings, au_config, au_sync_local_mqtt, mqtt_settings, mqtt_local_config, mqtt_local_sync_users, instance_full_config_save, theme"),
							"config", Map.of("type", "object", "description", "Configuration JSON fields matching the target endpoint")
					),
					List.of("target")
			));
		}
		return specs;
	}

	private Map<String, Object> toolSpec(String name, String description, Map<String, Object> properties, List<String> required) {
		Map<String, Object> params = new LinkedHashMap<>();
		params.put("type", "object");
		params.put("properties", properties);
		if (required != null && !required.isEmpty()) {
			params.put("required", required);
		}
		return Map.of("name", name, "description", description, "parameters", params);
	}

	private List<Map<String, Object>> buildOpenAiTools(AccessMode mode, ScopedAiRuntime runtime) {
		List<Map<String, Object>> specs = runtime != null ? runtime.buildToolSpecs(mode) : buildToolSpecs(mode);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> spec : specs) {
			out.add(Map.of("type", "function", "function", spec));
		}
		return out;
	}

	private List<Map<String, Object>> buildAnthropicTools(AccessMode mode, ScopedAiRuntime runtime) {
		List<Map<String, Object>> specs = runtime != null ? runtime.buildToolSpecs(mode) : buildToolSpecs(mode);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> spec : specs) {
			out.add(Map.of(
					"name", spec.get("name"),
					"description", spec.get("description"),
					"input_schema", spec.get("parameters")
			));
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> buildGeminiToolDeclarations(AccessMode mode, ScopedAiRuntime runtime) {
		List<Map<String, Object>> specs = runtime != null ? runtime.buildToolSpecs(mode) : buildToolSpecs(mode);
		List<Map<String, Object>> out = new ArrayList<>();
		for (Map<String, Object> spec : specs) {
			Map<String, Object> params = (Map<String, Object>) spec.get("parameters");
			out.add(Map.of(
					"name", spec.get("name"),
					"description", spec.get("description"),
					"parameters", toUpperSchemaTypes(params)
			));
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> toUpperSchemaTypes(Map<String, Object> src) {
		Map<String, Object> out = new LinkedHashMap<>();
		for (Map.Entry<String, Object> e : src.entrySet()) {
			String k = e.getKey();
			Object v = e.getValue();
			if ("type".equals(k) && v instanceof String s) {
				out.put(k, s.toUpperCase(Locale.ROOT));
			} else if (v instanceof Map<?, ?> sub) {
				out.put(k, toUpperSchemaTypes((Map<String, Object>) sub));
			} else {
				out.put(k, v);
			}
		}
		return out;
	}

	// --- System Prompt & Response Helpers ---

	private String buildSystemPrompt(AccessMode mode, String pageContext) {
		String skill = loadKnowledgeDoc("forge-node-skill/SKILL.md", "ai/SKILL.md");
		String fnGuide = loadKnowledgeDoc("docs/fn_ai_guide.md", "ai/fn_ai_guide.md");

		String modeBanner = switch (mode) {
			case PRIVACY -> "ACCESS MODE: FULL PRIVACY (NO SYSTEM ACCESS). You have NO tools and CANNOT inspect or modify the live Spark server. Answer purely from Forge Node documentation or user-provided snippets.";
			case READ_ONLY -> "ACCESS MODE: READ-ONLY DIAGNOSTICS. You can inspect live Spark status, AU state, scripts, logs, configs, and TLS certs, but you CANNOT modify anything.";
			case FULL_ADMIN -> "ACCESS MODE: FULL ADMIN (APPROVAL REQUIRED). You can inspect Spark AND perform any administrative job (AU commands, saving scripts, configuring AAU/AU/MQTT, starting/stopping services). Any mutating/administrative tool call automatically pauses for explicit user approval before execution.";
		};

		StringBuilder sb = new StringBuilder();
		sb.append("You are the Spark (Forge Node Server) AI Assistant embedded in the Spark Web Interface.\n");
		sb.append(modeBanner).append("\n");
		if (pageContext != null && !pageContext.isBlank()) {
			sb.append("Current UI page: ").append(pageContext).append("\n");
		}
		sb.append("Important rules:\n");
		sb.append("- Do NOT escape '$' with a backslash when passing AU commands to `run_au_command` (use `$f1`, not `\\$f1`).\n");
		sb.append("- Node human-readable names support Cyrillic and other international alphabets, while machine topics must be Latin-only (`[A-Za-z0-9_-]+`).\n");
		sb.append("- When proposing administrative changes, be clear and concise about what will change and why.\n\n");
		if (!fnGuide.isEmpty()) {
			sb.append("--- FORGE NODE .FN SPECIFICATION ---\n").append(fnGuide).append("\n\n");
		}
		if (!skill.isEmpty()) {
			sb.append("--- FORGE NODE SKILL ---\n").append(skill).append("\n");
		}
		return sb.toString();
	}

	private String loadKnowledgeDoc(String diskRelPath, String classpathRel) {
		try {
			Path diskPath = resolveProjectRoot().resolve(diskRelPath);
			if (Files.isRegularFile(diskPath)) {
				return Files.readString(diskPath, StandardCharsets.UTF_8);
			}
		} catch (Exception ignored) {
		}
		try {
			ClassPathResource res = new ClassPathResource(classpathRel);
			if (res.exists()) {
				try (InputStream is = res.getInputStream()) {
					return new String(is.readAllBytes(), StandardCharsets.UTF_8);
				}
			}
		} catch (Exception ignored) {
		}
		return "";
	}

	private void recordStep(ChatSessionState sess, String toolName, String summary, String output, boolean allowed, boolean wasApproval) {
		Map<String, Object> step = new LinkedHashMap<>();
		step.put("tool", toolName);
		step.put("summary", summary);
		step.put("output", output);
		step.put("allowed", allowed);
		step.put("wasApproval", wasApproval);
		sess.currentTurnSteps.add(step);
	}

	private Map<String, Object> buildDoneResponse(ChatSessionState sess, String replyText) {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("status", "done");
		out.put("sessionId", sess.sessionId);
		out.put("reply", (replyText == null || replyText.isBlank()) ? "(No response)" : replyText.trim());
		out.put("steps", new ArrayList<>(sess.currentTurnSteps));
		return out;
	}

	private Map<String, Object> buildApprovalRequiredResponse(ChatSessionState sess, PendingApproval pa) {
		Map<String, Object> approval = new LinkedHashMap<>();
		approval.put("approvalId", pa.approvalId);
		approval.put("toolName", pa.toolName);
		approval.put("title", pa.title);
		approval.put("summary", pa.summary);
		approval.put("args", pa.args);

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("status", "approval_required");
		out.put("sessionId", sess.sessionId);
		out.put("approval", approval);
		out.put("steps", new ArrayList<>(sess.currentTurnSteps));
		return out;
	}

	// --- HTTP & JSON Helpers ---

	private HttpResponse<String> sendGet(String url, Map<String, String> headers) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder()
				.uri(URI.create(url))
				.timeout(Duration.ofSeconds(20))
				.header("Accept", "application/json")
				.GET();
		headers.forEach(b::header);
		HttpResponse<String> resp = httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		if (networkTrafficTracker != null) {
			long rx = resp.body() != null ? resp.body().getBytes(StandardCharsets.UTF_8).length : 0L;
			networkTrafficTracker.recordComponentExchange(
					NetworkTrafficTracker.PART_AI, 128L, rx + 128L, false, NetworkTrafficTracker.isInternalUrl(url));
		}
		return resp;
	}

	private HttpResponse<String> sendPost(String url, Map<String, String> headers, String jsonBody) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder()
				.uri(URI.create(url))
				.timeout(Duration.ofSeconds(90))
				.header("Content-Type", "application/json; charset=UTF-8")
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
		headers.forEach(b::header);
		HttpResponse<String> resp = httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		if (networkTrafficTracker != null) {
			long tx = jsonBody != null ? jsonBody.getBytes(StandardCharsets.UTF_8).length : 0L;
			long rx = resp.body() != null ? resp.body().getBytes(StandardCharsets.UTF_8).length : 0L;
			networkTrafficTracker.recordComponentExchange(
					NetworkTrafficTracker.PART_AI, tx + 160L, rx + 128L, false, NetworkTrafficTracker.isInternalUrl(url));
		}
		return resp;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> parseToolArgs(Object rawArgs) {
		if (rawArgs instanceof Map<?, ?> m) {
			return (Map<String, Object>) m;
		}
		if (rawArgs != null) {
			String s = String.valueOf(rawArgs).trim();
			if (!s.isEmpty()) {
				try {
					return objectMapper.readValue(s, Map.class);
				} catch (Exception ignored) {
				}
			}
		}
		return Collections.emptyMap();
	}

	@SuppressWarnings("unchecked")
	private String extractHttpError(HttpResponse<String> resp) {
		try {
			Map<String, Object> obj = objectMapper.readValue(resp.body(), Map.class);
			if (obj.get("error") instanceof Map<?, ?> err) {
				String m = str(err.get("message"));
				if (!m.isEmpty()) return "HTTP " + resp.statusCode() + ": " + m;
			}
			String m = str(obj.get("message"));
			if (m.isEmpty()) m = str(obj.get("error"));
			if (!m.isEmpty()) return "HTTP " + resp.statusCode() + ": " + m;
		} catch (Exception ignored) {
		}
		String snippet = resp.body() == null ? "" : resp.body().trim();
		if (snippet.length() > 220) snippet = snippet.substring(0, 220) + "...";
		return "HTTP " + resp.statusCode() + (snippet.isEmpty() ? "" : ": " + snippet);
	}

	private String normalizeBaseUrl(String raw) {
		String s = raw == null ? "" : raw.trim();
		if (!s.isEmpty() && !s.startsWith("http://") && !s.startsWith("https://")) {
			s = "http://" + s;
		}
		while (s.endsWith("/")) {
			s = s.substring(0, s.length() - 1);
		}
		return s;
	}

	private String resolveOpenAiV1Base(String raw) {
		String s = normalizeBaseUrl(raw);
		if (s.endsWith("/chat/completions")) {
			s = s.substring(0, s.length() - "/chat/completions".length());
		}
		if (!s.endsWith("/v1") && !s.contains("/v1/")) {
			s = s + "/v1";
		}
		return s;
	}

	private String jsonQuote(String s) {
		try {
			return objectMapper.writeValueAsString(s == null ? "" : s);
		} catch (Exception e) {
			return "\"\"";
		}
	}

	private String str(Object o) {
		return o == null ? "" : String.valueOf(o).trim();
	}
}
