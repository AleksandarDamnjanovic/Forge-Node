package com.aleksandar_damnjanovic.forge_node;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class AiConfigStore {

    public enum ProviderType {
        GEMINI("Google Gemini", "https://generativelanguage.googleapis.com", "gemini-2.5-flash", true),
        OPENAI("ChatGPT (OpenAI)", "https://api.openai.com/v1", "gpt-4o-mini", true),
        GROK("Grok (xAI)", "https://api.x.ai/v1", "grok-3-mini", true),
        ANTHROPIC("Claude (Anthropic)", "https://api.anthropic.com", "claude-sonnet-4-20250514", true),
        LM_STUDIO("LM Studio / Local OpenAI", "http://192.168.0.100:1234/v1", "local-model", false);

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

        public static ProviderType fromName(String raw) {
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

    public static final class AiProfile {
        public String id;
        public String name;
        public ProviderType provider;
        public String baseUrl;
        public String apiKey;
        public String model;

        public AiProfile() {
            this.id = UUID.randomUUID().toString();
            this.provider = ProviderType.GEMINI;
            this.name = ProviderType.GEMINI.displayName;
            this.baseUrl = ProviderType.GEMINI.defaultBaseUrl;
            this.apiKey = "";
            this.model = ProviderType.GEMINI.defaultModel;
        }

        public AiProfile(String id, String name, ProviderType provider, String baseUrl, String apiKey, String model) {
            this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
            this.provider = provider == null ? ProviderType.GEMINI : provider;
            this.name = (name == null || name.trim().isEmpty()) ? this.provider.displayName : name.trim();
            this.baseUrl = (baseUrl == null || baseUrl.trim().isEmpty()) ? this.provider.defaultBaseUrl : baseUrl.trim();
            this.apiKey = apiKey == null ? "" : apiKey.trim();
            this.model = (model == null || model.trim().isEmpty()) ? this.provider.defaultModel : model.trim();
        }

        public boolean isReady() {
            if (baseUrl == null || baseUrl.trim().isEmpty()) return false;
            if (model == null || model.trim().isEmpty()) return false;
            return !provider.requiresApiKey || (apiKey != null && !apiKey.trim().isEmpty());
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name);
                obj.put("provider", provider.name());
                obj.put("baseUrl", baseUrl);
                obj.put("apiKey", apiKey);
                obj.put("model", model);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static AiProfile fromJson(JSONObject obj) {
            ProviderType pt = ProviderType.fromName(obj.optString("provider", "GEMINI"));
            return new AiProfile(
                    obj.optString("id", ""),
                    obj.optString("name", pt.displayName),
                    pt,
                    obj.optString("baseUrl", pt.defaultBaseUrl),
                    obj.optString("apiKey", ""),
                    obj.optString("model", pt.defaultModel)
            );
        }
    }

    private static final String PREF_NAME = "forge_node_ai_prefs";
    private static final String KEY_PROFILES = "ai_profiles_v1";
    private static final String KEY_ACTIVE_PROFILE_ID = "ai_active_profile_id";
    private static final String KEY_CONFIRM_WRITES = "ai_confirm_writes";
    private static final String KEY_SPEAK_REPLIES = "ai_speak_replies";

    private final SharedPreferences prefs;

    public AiConfigStore(Context context) {
        this.prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public synchronized List<AiProfile> getProfiles() {
        List<AiProfile> list = new ArrayList<>();
        String raw = prefs.getString(KEY_PROFILES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    list.add(AiProfile.fromJson(o));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private synchronized void persistProfiles(List<AiProfile> list) {
        JSONArray arr = new JSONArray();
        for (AiProfile p : list) {
            arr.put(p.toJson());
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply();
    }

    public synchronized void saveProfile(AiProfile profile) {
        if (profile == null) return;
        List<AiProfile> list = getProfiles();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(profile.id)) {
                list.set(i, profile);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(0, profile);
        }
        persistProfiles(list);
        setActiveProfileId(profile.id);
    }

    public synchronized void deleteProfile(String id) {
        if (id == null || id.isEmpty()) return;
        List<AiProfile> list = getProfiles();
        list.removeIf(p -> p.id.equals(id));
        persistProfiles(list);
        if (id.equals(getActiveProfileId())) {
            setActiveProfileId(list.isEmpty() ? "" : list.get(0).id);
        }
    }

    public synchronized void setActiveProfileId(String id) {
        prefs.edit().putString(KEY_ACTIVE_PROFILE_ID, id == null ? "" : id).apply();
    }

    public synchronized String getActiveProfileId() {
        return prefs.getString(KEY_ACTIVE_PROFILE_ID, "");
    }

    public synchronized AiProfile getActiveProfile() {
        List<AiProfile> list = getProfiles();
        if (list.isEmpty()) {
            return null;
        }
        String activeId = getActiveProfileId();
        for (AiProfile p : list) {
            if (p.id.equals(activeId)) {
                return p;
            }
        }
        return list.get(0);
    }

    public boolean isConfirmWrites() {
        return prefs.getBoolean(KEY_CONFIRM_WRITES, true);
    }

    public void setConfirmWrites(boolean confirm) {
        prefs.edit().putBoolean(KEY_CONFIRM_WRITES, confirm).apply();
    }

    public boolean isSpeakReplies() {
        return prefs.getBoolean(KEY_SPEAK_REPLIES, false);
    }

    public void setSpeakReplies(boolean speak) {
        prefs.edit().putBoolean(KEY_SPEAK_REPLIES, speak).apply();
    }
}
