package com.aleksandar_damnjanovic.forge_node_delegate;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class DelegateSession {
    private static final String PREFS = "fn_delegate_prefs";
    private static final String KEY_PROFILES = "delegate_profiles";

    // Legacy single-delegate keys for one-time migration
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_DELEGATE_JSON = "delegate_json";
    private static final String KEY_REMEMBER = "remember";

    private static final String OVERRIDE_PREFIX = "override|";

    public static final class DelegateProfile {
        public String id;
        public String serverUrl;
        public String delegateTopicOrName;
        public int delegateIndex;
        public String delegateName;
        public String delegateTopic;
        public String username;
        public String password;
        public String token;
        public String delegateJson;
        public String iconKey;

        public DelegateProfile() {
            this.id = UUID.randomUUID().toString();
            this.serverUrl = "";
            this.delegateTopicOrName = "";
            this.delegateIndex = 0;
            this.delegateName = "";
            this.delegateTopic = "";
            this.username = "";
            this.password = "";
            this.token = "";
            this.delegateJson = "";
            this.iconKey = DelegateIcons.DEFAULT_KEY;
        }

        public String getDisplayTitle() {
            if (delegateName != null && !delegateName.trim().isEmpty()) {
                return delegateName.trim();
            }
            if (delegateJson != null && !delegateJson.trim().isEmpty()) {
                try {
                    String parsedName = new JSONObject(delegateJson).optString("name", "").trim();
                    if (!parsedName.isEmpty()) {
                        this.delegateName = parsedName;
                        return parsedName;
                    }
                } catch (Exception ignored) {
                }
            }
            if (delegateTopicOrName != null && !delegateTopicOrName.trim().isEmpty()) {
                String val = delegateTopicOrName.trim();
                if (delegateTopic == null || delegateTopic.trim().isEmpty() || !val.equals(delegateTopic.trim())) {
                    return val;
                }
            }
            return "Delegate";
        }

        public String getEffectiveFilterTopicOrName() {
            if (delegateTopic != null && !delegateTopic.trim().isEmpty()) {
                return delegateTopic.trim();
            }
            return delegateTopicOrName == null ? "" : delegateTopicOrName.trim();
        }

        public boolean matchesIdentifier(String identifier) {
            if (identifier == null) return false;
            String needle = identifier.trim();
            if (needle.isEmpty()) return false;
            return needle.equals(delegateTopic)
                    || needle.equals(delegateName)
                    || needle.equals(delegateTopicOrName);
        }

        public void applyDelegateJson(String jsonStr) {
            this.delegateJson = jsonStr == null ? "" : jsonStr;
            if (this.delegateJson.isEmpty()) {
                return;
            }
            try {
                JSONObject obj = new JSONObject(this.delegateJson);
                this.delegateIndex = obj.optInt("index", this.delegateIndex);
                String name = obj.optString("name", "").trim();
                String topic = obj.optString("topic", "").trim();
                if (!name.isEmpty()) {
                    this.delegateName = name;
                }
                if (!topic.isEmpty()) {
                    this.delegateTopic = topic;
                }
            } catch (Exception ignored) {
            }
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id == null ? UUID.randomUUID().toString() : id);
                obj.put("serverUrl", serverUrl == null ? "" : serverUrl);
                obj.put("delegateTopicOrName", delegateTopicOrName == null ? "" : delegateTopicOrName);
                obj.put("delegateIndex", delegateIndex);
                obj.put("delegateName", delegateName == null ? "" : delegateName);
                obj.put("delegateTopic", delegateTopic == null ? "" : delegateTopic);
                obj.put("username", username == null ? "" : username);
                obj.put("password", password == null ? "" : password);
                obj.put("token", token == null ? "" : token);
                obj.put("delegateJson", delegateJson == null ? "" : delegateJson);
                obj.put("iconKey", DelegateIcons.resolve(iconKey).key);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static DelegateProfile fromJson(JSONObject obj) {
            DelegateProfile p = new DelegateProfile();
            p.id = obj.optString("id", UUID.randomUUID().toString());
            if (p.id.isEmpty()) {
                p.id = UUID.randomUUID().toString();
            }
            p.serverUrl = obj.optString("serverUrl", "");
            p.delegateTopicOrName = obj.optString("delegateTopicOrName", "");
            p.delegateIndex = obj.optInt("delegateIndex", 0);
            p.delegateName = obj.optString("delegateName", "");
            p.delegateTopic = obj.optString("delegateTopic", "");
            p.username = obj.optString("username", "");
            p.password = obj.optString("password", "");
            p.token = obj.optString("token", "");
            p.delegateJson = obj.optString("delegateJson", "");
            p.iconKey = DelegateIcons.resolve(obj.optString("iconKey", "")).key;
            if (p.delegateName.isEmpty() && !p.delegateJson.isEmpty()) {
                p.applyDelegateJson(p.delegateJson);
            }
            return p;
        }
    }

    public static final class ItemOverride {
        public final boolean useDefaults;
        public final String customLabel;
        public final String customUnit;

        public ItemOverride(boolean useDefaults, String customLabel, String customUnit) {
            this.useDefaults = useDefaults;
            this.customLabel = customLabel == null ? "" : customLabel;
            this.customUnit = customUnit == null ? "" : customUnit;
        }
    }

    private final SharedPreferences prefs;

    public DelegateSession(Context context) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureMigrated();
    }

    private synchronized void ensureMigrated() {
        if (prefs.contains(KEY_PROFILES)) {
            return;
        }
        String legacyServer = prefs.getString(KEY_SERVER_URL, "");
        String legacyToken = prefs.getString(KEY_TOKEN, "");
        String legacyJson = prefs.getString(KEY_DELEGATE_JSON, "");
        String legacyUser = prefs.getString(KEY_USERNAME, "");

        JSONArray arr = new JSONArray();
        if (!legacyServer.isEmpty() && (!legacyToken.isEmpty() || !legacyJson.isEmpty())) {
            DelegateProfile migrated = new DelegateProfile();
            migrated.serverUrl = DelegateApiClient.normalizeBaseUrl(legacyServer);
            migrated.username = legacyUser;
            migrated.token = legacyToken;
            migrated.applyDelegateJson(legacyJson);
            migrated.delegateTopicOrName = migrated.getEffectiveFilterTopicOrName();
            if (migrated.delegateTopicOrName.isEmpty()) {
                migrated.delegateTopicOrName = migrated.delegateName;
            }
            arr.put(migrated.toJson());
        }

        SharedPreferences.Editor ed = prefs.edit();
        ed.putString(KEY_PROFILES, arr.toString());
        ed.remove(KEY_SERVER_URL);
        ed.remove(KEY_USERNAME);
        ed.remove(KEY_TOKEN);
        ed.remove(KEY_DELEGATE_JSON);
        ed.remove(KEY_REMEMBER);
        ed.apply();
    }

    public synchronized List<DelegateProfile> getProfiles() {
        List<DelegateProfile> list = new ArrayList<>();
        String raw = prefs.getString(KEY_PROFILES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    list.add(DelegateProfile.fromJson(obj));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private synchronized void saveProfiles(List<DelegateProfile> profiles) {
        JSONArray arr = new JSONArray();
        for (DelegateProfile p : profiles) {
            arr.put(p.toJson());
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply();
    }

    public synchronized DelegateProfile getProfileById(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (DelegateProfile p : getProfiles()) {
            if (id.equals(p.id)) {
                return p;
            }
        }
        return null;
    }

    public synchronized DelegateProfile findDuplicate(String rawServerUrl, int delegateIndex, String topicOrName, String excludeProfileId) {
        String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawServerUrl);
        for (DelegateProfile p : getProfiles()) {
            if (excludeProfileId != null && excludeProfileId.equals(p.id)) {
                continue;
            }
            if (!normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(p.serverUrl))) {
                continue;
            }
            if (delegateIndex > 0 && p.delegateIndex > 0 && p.delegateIndex == delegateIndex) {
                return p;
            }
            if (topicOrName != null && !topicOrName.trim().isEmpty() && p.matchesIdentifier(topicOrName)) {
                return p;
            }
        }
        return null;
    }

    public synchronized void addProfile(DelegateProfile profile) {
        List<DelegateProfile> list = getProfiles();
        list.add(profile);
        saveProfiles(list);
    }

    public synchronized void updateProfile(DelegateProfile updated) {
        if (updated == null || updated.id == null) {
            return;
        }
        List<DelegateProfile> list = getProfiles();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (updated.id.equals(list.get(i).id)) {
                list.set(i, updated);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(updated);
        }
        saveProfiles(list);
    }

    public synchronized void removeProfile(String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        List<DelegateProfile> list = getProfiles();
        DelegateProfile removed = null;
        List<DelegateProfile> remaining = new ArrayList<>();
        for (DelegateProfile p : list) {
            if (id.equals(p.id)) {
                removed = p;
            } else {
                remaining.add(p);
            }
        }
        saveProfiles(remaining);
        if (removed != null && removed.delegateIndex > 0) {
            boolean stillUsed = false;
            for (DelegateProfile p : remaining) {
                if (p.delegateIndex == removed.delegateIndex
                        && p.serverUrl.equalsIgnoreCase(removed.serverUrl)) {
                    stillUsed = true;
                    break;
                }
            }
            if (!stillUsed) {
                clearAllOverrides(removed.serverUrl, removed.delegateIndex);
            }
        }
    }

    private String overrideKey(String serverUrl, int delegateIndex, String ref) {
        return OVERRIDE_PREFIX + DelegateApiClient.normalizeBaseUrl(serverUrl) + "|" + delegateIndex + "|" + ref;
    }

    public ItemOverride getItemOverride(String serverUrl, int delegateIndex, String ref) {
        String raw = prefs.getString(overrideKey(serverUrl, delegateIndex, ref), "");
        if (raw.isEmpty()) {
            return new ItemOverride(true, "", "");
        }
        try {
            JSONObject obj = new JSONObject(raw);
            return new ItemOverride(
                    obj.optBoolean("useDefaults", true),
                    obj.optString("customLabel", ""),
                    obj.optString("customUnit", "")
            );
        } catch (Exception e) {
            return new ItemOverride(true, "", "");
        }
    }

    public void saveItemOverride(String serverUrl, int delegateIndex, String ref, boolean useDefaults, String customLabel, String customUnit) {
        String key = overrideKey(serverUrl, delegateIndex, ref);
        if (useDefaults) {
            prefs.edit().remove(key).apply();
            return;
        }
        try {
            JSONObject obj = new JSONObject();
            obj.put("useDefaults", false);
            obj.put("customLabel", customLabel == null ? "" : customLabel.trim());
            obj.put("customUnit", customUnit == null ? "" : customUnit.trim());
            prefs.edit().putString(key, obj.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void clearAllOverrides(String serverUrl, int delegateIndex) {
        String prefix = OVERRIDE_PREFIX + DelegateApiClient.normalizeBaseUrl(serverUrl) + "|" + delegateIndex + "|";
        SharedPreferences.Editor ed = prefs.edit();
        Map<String, ?> all = prefs.getAll();
        for (String k : all.keySet()) {
            if (k.startsWith(prefix)) {
                ed.remove(k);
            }
        }
        ed.apply();
    }

    public void pruneStaleOverrides(String serverUrl, int delegateIndex, Set<String> activeRefs) {
        String prefix = OVERRIDE_PREFIX + DelegateApiClient.normalizeBaseUrl(serverUrl) + "|" + delegateIndex + "|";
        SharedPreferences.Editor ed = prefs.edit();
        Map<String, ?> all = prefs.getAll();
        for (String k : all.keySet()) {
            if (k.startsWith(prefix)) {
                String ref = k.substring(prefix.length());
                if (!activeRefs.contains(ref)) {
                    ed.remove(k);
                }
            }
        }
        ed.apply();
    }
}
