package com.aleksandar_damnjanovic.forge_node;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-step tool-calling AI agent that uses the bundled forge-node-skill
 * instructions and executes AU commands via Forge Node's /api/au/command endpoint.
 */
public class AiAgentRunner {

    public static final String TOOL_NAME = "execute_au_command";
    private static final int MAX_STEPS = 12;

    public static final class ToolStep {
        public final String command;
        public final String output;
        public final boolean allowed;

        public ToolStep(String command, String output, boolean allowed) {
            this.command = command;
            this.output = output;
            this.allowed = allowed;
        }
    }

    public static final class ChatTurn {
        public final boolean isUser;
        public final String text;
        public final List<ToolStep> steps;

        public ChatTurn(boolean isUser, String text, List<ToolStep> steps) {
            this.isUser = isUser;
            this.text = text == null ? "" : text;
            this.steps = steps == null ? new ArrayList<>() : steps;
        }
    }

    public static final class RunResult {
        public final String replyText;
        public final List<ToolStep> steps;

        public RunResult(String replyText, List<ToolStep> steps) {
            this.replyText = replyText;
            this.steps = steps;
        }
    }

    public interface AgentCallback {
        void onProgress(String statusText);
        boolean confirmWriteCommand(String command);
    }

    private final String systemPrompt;
    private final String serverBaseUrl;
    private final String serverToken;
    private final boolean confirmWrites;

    public AiAgentRunner(Context ctx, String serverBaseUrl, String serverToken, boolean confirmWrites) {
        this.systemPrompt = buildSystemPrompt(ctx);
        this.serverBaseUrl = serverBaseUrl;
        this.serverToken = serverToken;
        this.confirmWrites = confirmWrites;
    }

    private static String buildSystemPrompt(Context ctx) {
        String skillMd = loadSkillAsset(ctx);
        return "You are the Forge Node AI Assistant inside the Admin Android app.\n"
                + "You have ONE tool: `execute_au_command(command)` which executes a command directly on the connected Forge Node Administrative Unit (AU) via `/api/au/command`.\n"
                + "MOBILE TOOL RULES:\n"
                + "1. Wherever the Forge Node skill documentation shows `python PATH/client.py <command>`, DO NOT output shell commands; instead call `execute_au_command` with `<command>` as the `command` argument (e.g., `read-node-count`, `read-header 1`, `read-elements 1`, `read-sensors 1`, `read-var 1 $res01`, `write-variable 1 $f1 1`, `write-variable 1 $f1 null`).\n"
                + "2. Do NOT escape `$` with a backslash (`\\$`) when passing arguments to `execute_au_command`; pass `$varName` directly.\n"
                + "3. Always inspect relevant nodes first (`read-node-count` -> `read-header <idx>` -> `read-sensors` / `read-elements` / `read-variables` / `read-var`) before answering or modifying state.\n"
                + "4. Node human-readable names may contain Cyrillic or other international letters; match user requests against those human-readable names.\n"
                + "5. Keep final answers clear, concise, and helpful (suitable for reading or voice playback). If a command fails or the user denies a write, explain it clearly.\n\n"
                + "--- BUNDLED FORGE NODE SKILL ---\n"
                + skillMd;
    }

    private static String loadSkillAsset(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = ctx.getAssets().open("forge-node-skill.md");
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception e) {
            sb.append("Use Forge Node AU commands: read-node-count, read-header <id>, read-variables <id>, read-sensors <id>, read-elements <id>, read-programs <id>, read-var <id> <$var>, write-variable <id> <$var> <val>.");
        }
        return sb.toString();
    }

    public static boolean isReadOnlyCommand(String cmd) {
        if (cmd == null) return false;
        String clean = cmd.trim();
        if (clean.isEmpty()) return false;
        String first = clean.split("\\s+")[0].toLowerCase(Locale.ROOT);
        return "read-header".equals(first)
                || "read-variables".equals(first)
                || "read-sensors".equals(first)
                || "read-elements".equals(first)
                || "read-programs".equals(first)
                || "read-node-count".equals(first)
                || "read-var".equals(first)
                || "get-sensor-readings".equals(first)
                || "get-signal-readings".equals(first)
                || "read-meta".equals(first)
                || "read-reading".equals(first)
                || "read-writing".equals(first)
                || "help".equals(first);
    }

    private String executeAuCommand(String rawCommand, List<ToolStep> steps, AgentCallback cb) {
        String cmd = rawCommand == null ? "" : rawCommand.trim().replace("\\$", "$");
        if (cmd.isEmpty()) {
            return "Error: Empty AU command.";
        }
        if ("exit".equalsIgnoreCase(cmd)) {
            return "Error: 'exit' command is disabled.";
        }

        if (confirmWrites && !isReadOnlyCommand(cmd)) {
            if (cb != null) {
                cb.onProgress("Waiting for write confirmation…");
            }
            boolean allowed = cb != null && cb.confirmWriteCommand(cmd);
            if (!allowed) {
                String deniedMsg = "Denied by user: did not execute '" + cmd + "'.";
                steps.add(new ToolStep(cmd, deniedMsg, false));
                return deniedMsg;
            }
        }

        if (cb != null) {
            cb.onProgress("Running: " + cmd);
        }

        try {
            JSONObject body = new JSONObject();
            body.put("command", cmd);
            ForgeApiClient.ApiResponse res = ForgeApiClient.post(serverBaseUrl, "/api/au/command", body, serverToken);
            String out;
            if (res.isOk()) {
                JSONObject obj = new JSONObject(res.body);
                if (obj.optBoolean("ok", false)) {
                    out = obj.optString("response", "").trim();
                    if (out.isEmpty()) out = "(empty response)";
                } else {
                    out = "Error: " + obj.optString("error", "AU command failed");
                }
            } else {
                String errMsg = res.error != null && !res.error.isEmpty() ? res.error : res.body;
                try {
                    JSONObject obj = new JSONObject(res.body);
                    if (obj.has("error")) errMsg = obj.optString("error");
                } catch (Exception ignored) {
                }
                out = "HTTP " + res.statusCode + " Error: " + errMsg;
            }
            steps.add(new ToolStep(cmd, out, true));
            return out;
        } catch (Exception e) {
            String err = "Error executing command: " + (e.getMessage() != null ? e.getMessage() : e.toString());
            steps.add(new ToolStep(cmd, err, true));
            return err;
        }
    }

    public RunResult run(
            AiConfigStore.AiProfile profile,
            List<ChatTurn> history,
            String userMessage,
            AtomicBoolean cancelled,
            AgentCallback cb) throws Exception {

        List<ToolStep> steps = new ArrayList<>();
        switch (profile.provider) {
            case GEMINI:
                return runGemini(profile, history, userMessage, steps, cancelled, cb);
            case ANTHROPIC:
                return runAnthropic(profile, history, userMessage, steps, cancelled, cb);
            case OPENAI:
            case GROK:
            case LM_STUDIO:
            default:
                return runOpenAiCompatible(profile, history, userMessage, steps, cancelled, cb);
        }
    }

    private RunResult runGemini(
            AiConfigStore.AiProfile profile,
            List<ChatTurn> history,
            String userMessage,
            List<ToolStep> steps,
            AtomicBoolean cancelled,
            AgentCallback cb) throws Exception {

        String base = AiClient.normalizeBaseUrl(profile.baseUrl);
        String model = profile.model.trim();
        if (model.startsWith("models/")) {
            model = model.substring("models/".length());
        }
        String url = base + "/v1beta/models/" + URLEncoder.encode(model, "UTF-8")
                + ":generateContent?key=" + URLEncoder.encode(profile.apiKey, "UTF-8");

        JSONArray contents = new JSONArray();
        for (ChatTurn turn : history) {
            if (turn.text.trim().isEmpty()) continue;
            JSONObject msg = new JSONObject();
            msg.put("role", turn.isUser ? "user" : "model");
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", turn.text));
            msg.put("parts", parts);
            contents.put(msg);
        }
        contents.put(new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", userMessage))));

        JSONObject fnDecl = new JSONObject()
                .put("name", TOOL_NAME)
                .put("description", "Execute an Administrative Unit (AU) command on the Forge Node server via /api/au/command.")
                .put("parameters", new JSONObject()
                        .put("type", "OBJECT")
                        .put("properties", new JSONObject()
                                .put("command", new JSONObject()
                                        .put("type", "STRING")
                                        .put("description", "AU command string, e.g. 'read-node-count', 'read-header 1', 'read-elements 1', 'read-var 1 $res01', 'write-variable 1 $f1 1'.")))
                        .put("required", new JSONArray().put("command")));
        JSONArray tools = new JSONArray().put(
                new JSONObject().put("functionDeclarations", new JSONArray().put(fnDecl))
        );

        for (int step = 0; step < MAX_STEPS; step++) {
            if (cancelled.get()) {
                throw new Exception("Cancelled");
            }
            if (cb != null) {
                cb.onProgress(step == 0 ? "Thinking…" : "Analyzing results…");
            }

            JSONObject req = new JSONObject();
            req.put("systemInstruction", new JSONObject()
                    .put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt))));
            req.put("contents", contents);
            req.put("tools", tools);

            AiClient.HttpResult res = AiClient.postJson(url, null, req, 60000);
            if (!res.isOk()) {
                throw new Exception(AiClient.extractApiError(res));
            }

            JSONObject respObj = new JSONObject(res.body);
            JSONArray candidates = respObj.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new Exception("Gemini returned no candidates.");
            }
            JSONObject candidate0 = candidates.getJSONObject(0);
            JSONObject contentObj = candidate0.optJSONObject("content");
            if (contentObj == null) {
                String finishReason = candidate0.optString("finishReason", "unknown");
                throw new Exception("Gemini returned empty content (finishReason=" + finishReason + ").");
            }
            JSONArray parts = contentObj.optJSONArray("parts");
            if (parts == null) {
                parts = new JSONArray();
            }

            // Preserve full model parts (including any thoughtSignature on Gemini 2.5/3)
            contents.put(new JSONObject().put("role", "model").put("parts", parts));

            List<JSONObject> fnCalls = new ArrayList<>();
            StringBuilder textOut = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null) continue;
                if (part.has("functionCall")) {
                    fnCalls.add(part.getJSONObject("functionCall"));
                } else if (part.has("text") && !part.optBoolean("thought", false)) {
                    if (textOut.length() > 0) textOut.append("\n");
                    textOut.append(part.optString("text", ""));
                }
            }

            if (fnCalls.isEmpty()) {
                String finalTxt = textOut.toString().trim();
                return new RunResult(finalTxt.isEmpty() ? "(No response)" : finalTxt, steps);
            }

            JSONArray fnResponses = new JSONArray();
            for (JSONObject fc : fnCalls) {
                if (cancelled.get()) {
                    throw new Exception("Cancelled");
                }
                String fnName = fc.optString("name", TOOL_NAME);
                JSONObject args = fc.optJSONObject("args");
                String cmd = args != null ? args.optString("command", "") : "";
                String out = TOOL_NAME.equals(fnName)
                        ? executeAuCommand(cmd, steps, cb)
                        : ("Unknown tool: " + fnName);

                fnResponses.put(new JSONObject().put("functionResponse", new JSONObject()
                        .put("name", fnName)
                        .put("response", new JSONObject().put("output", out))));
            }
            contents.put(new JSONObject().put("role", "user").put("parts", fnResponses));
        }

        throw new Exception("Reached maximum tool-calling steps (" + MAX_STEPS + ").");
    }

    private RunResult runOpenAiCompatible(
            AiConfigStore.AiProfile profile,
            List<ChatTurn> history,
            String userMessage,
            List<ToolStep> steps,
            AtomicBoolean cancelled,
            AgentCallback cb) throws Exception {

        String base = AiClient.resolveOpenAiV1Base(profile.baseUrl);
        String url = base + "/chat/completions";

        Map<String, String> headers = new HashMap<>();
        String apiKey = profile.apiKey == null ? "" : profile.apiKey.trim();
        if (!apiKey.isEmpty()) {
            headers.put("Authorization", "Bearer " + apiKey);
        } else if (profile.provider == AiConfigStore.ProviderType.LM_STUDIO) {
            headers.put("Authorization", "Bearer lm-studio");
        }

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        for (ChatTurn turn : history) {
            if (turn.text.trim().isEmpty()) continue;
            messages.put(new JSONObject()
                    .put("role", turn.isUser ? "user" : "assistant")
                    .put("content", turn.text));
        }
        messages.put(new JSONObject().put("role", "user").put("content", userMessage));

        JSONArray tools = new JSONArray().put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                        .put("name", TOOL_NAME)
                        .put("description", "Execute an Administrative Unit (AU) command on the Forge Node server via /api/au/command.")
                        .put("parameters", new JSONObject()
                                .put("type", "object")
                                .put("properties", new JSONObject()
                                        .put("command", new JSONObject()
                                                .put("type", "string")
                                                .put("description", "AU command string, e.g. 'read-node-count', 'read-header 1', 'read-elements 1', 'read-var 1 $res01', 'write-variable 1 $f1 1'.")))
                                .put("required", new JSONArray().put("command")))));

        for (int step = 0; step < MAX_STEPS; step++) {
            if (cancelled.get()) {
                throw new Exception("Cancelled");
            }
            if (cb != null) {
                cb.onProgress(step == 0 ? "Thinking…" : "Analyzing results…");
            }

            JSONObject req = new JSONObject();
            req.put("model", profile.model.trim());
            req.put("messages", messages);
            req.put("tools", tools);

            AiClient.HttpResult res = AiClient.postJson(url, headers, req, 90000);
            if (!res.isOk()) {
                throw new Exception(AiClient.extractApiError(res));
            }

            JSONObject respObj = new JSONObject(res.body);
            JSONArray choices = respObj.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new Exception("Model returned no choices.");
            }
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            if (msg == null) {
                throw new Exception("Model returned an empty message.");
            }
            messages.put(msg);

            JSONArray toolCalls = msg.optJSONArray("tool_calls");
            if (toolCalls == null || toolCalls.length() == 0) {
                String content = msg.optString("content", "").trim();
                return new RunResult(content.isEmpty() ? "(No response)" : content, steps);
            }

            for (int i = 0; i < toolCalls.length(); i++) {
                if (cancelled.get()) {
                    throw new Exception("Cancelled");
                }
                JSONObject tc = toolCalls.optJSONObject(i);
                if (tc == null) continue;
                String callId = tc.optString("id", "call_" + i);
                JSONObject fn = tc.optJSONObject("function");
                String fnName = fn != null ? fn.optString("name", TOOL_NAME) : TOOL_NAME;
                String cmd = "";
                if (fn != null) {
                    Object rawArgs = fn.opt("arguments");
                    if (rawArgs instanceof JSONObject argsObj) {
                        cmd = argsObj.optString("command", "");
                    } else if (rawArgs != null) {
                        try {
                            JSONObject argsObj = new JSONObject(String.valueOf(rawArgs));
                            cmd = argsObj.optString("command", "");
                        } catch (Exception ignored) {
                            cmd = String.valueOf(rawArgs);
                        }
                    }
                }
                String out = TOOL_NAME.equals(fnName)
                        ? executeAuCommand(cmd, steps, cb)
                        : ("Unknown tool: " + fnName);

                messages.put(new JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", callId)
                        .put("content", out));
            }
        }

        throw new Exception("Reached maximum tool-calling steps (" + MAX_STEPS + ").");
    }

    private RunResult runAnthropic(
            AiConfigStore.AiProfile profile,
            List<ChatTurn> history,
            String userMessage,
            List<ToolStep> steps,
            AtomicBoolean cancelled,
            AgentCallback cb) throws Exception {

        String base = AiClient.normalizeBaseUrl(profile.baseUrl);
        String url = base.endsWith("/v1/messages") ? base : (base + "/v1/messages");

        Map<String, String> headers = new HashMap<>();
        headers.put("x-api-key", profile.apiKey == null ? "" : profile.apiKey.trim());
        headers.put("anthropic-version", "2023-06-01");

        JSONArray messages = new JSONArray();
        for (ChatTurn turn : history) {
            if (turn.text.trim().isEmpty()) continue;
            messages.put(new JSONObject()
                    .put("role", turn.isUser ? "user" : "assistant")
                    .put("content", turn.text));
        }
        messages.put(new JSONObject().put("role", "user").put("content", userMessage));

        JSONArray tools = new JSONArray().put(new JSONObject()
                .put("name", TOOL_NAME)
                .put("description", "Execute an Administrative Unit (AU) command on the Forge Node server via /api/au/command.")
                .put("input_schema", new JSONObject()
                        .put("type", "object")
                        .put("properties", new JSONObject()
                                .put("command", new JSONObject()
                                        .put("type", "string")
                                        .put("description", "AU command string, e.g. 'read-node-count', 'read-header 1', 'read-elements 1', 'read-var 1 $res01', 'write-variable 1 $f1 1'.")))
                        .put("required", new JSONArray().put("command"))));

        for (int step = 0; step < MAX_STEPS; step++) {
            if (cancelled.get()) {
                throw new Exception("Cancelled");
            }
            if (cb != null) {
                cb.onProgress(step == 0 ? "Thinking…" : "Analyzing results…");
            }

            JSONObject req = new JSONObject();
            req.put("model", profile.model.trim());
            req.put("max_tokens", 4096);
            req.put("system", systemPrompt);
            req.put("messages", messages);
            req.put("tools", tools);

            AiClient.HttpResult res = AiClient.postJson(url, headers, req, 60000);
            if (!res.isOk()) {
                throw new Exception(AiClient.extractApiError(res));
            }

            JSONObject respObj = new JSONObject(res.body);
            JSONArray contentArr = respObj.optJSONArray("content");
            if (contentArr == null) {
                contentArr = new JSONArray();
            }
            messages.put(new JSONObject().put("role", "assistant").put("content", contentArr));

            List<JSONObject> toolUses = new ArrayList<>();
            StringBuilder textOut = new StringBuilder();
            for (int i = 0; i < contentArr.length(); i++) {
                JSONObject block = contentArr.optJSONObject(i);
                if (block == null) continue;
                String bType = block.optString("type", "");
                if ("tool_use".equals(bType)) {
                    toolUses.add(block);
                } else if ("text".equals(bType)) {
                    if (textOut.length() > 0) textOut.append("\n");
                    textOut.append(block.optString("text", ""));
                }
            }

            if (toolUses.isEmpty()) {
                String finalTxt = textOut.toString().trim();
                return new RunResult(finalTxt.isEmpty() ? "(No response)" : finalTxt, steps);
            }

            JSONArray toolResults = new JSONArray();
            for (JSONObject tu : toolUses) {
                if (cancelled.get()) {
                    throw new Exception("Cancelled");
                }
                String toolId = tu.optString("id", "");
                String fnName = tu.optString("name", TOOL_NAME);
                JSONObject input = tu.optJSONObject("input");
                String cmd = input != null ? input.optString("command", "") : "";
                String out = TOOL_NAME.equals(fnName)
                        ? executeAuCommand(cmd, steps, cb)
                        : ("Unknown tool: " + fnName);

                toolResults.put(new JSONObject()
                        .put("type", "tool_result")
                        .put("tool_use_id", toolId)
                        .put("content", out));
            }
            messages.put(new JSONObject().put("role", "user").put("content", toolResults));
        }

        throw new Exception("Reached maximum tool-calling steps (" + MAX_STEPS + ").");
    }
}
