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
    private static final String KEY_APP_STYLE = "app_style";

    // Legacy single-delegate keys for one-time migration
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_DELEGATE_JSON = "delegate_json";
    private static final String KEY_REMEMBER = "remember";

    private static final String OVERRIDE_PREFIX = "override|";

    public static final class DelegateProfile {
        public static final String TYPE_DELEGATE = "delegate";
        public static final String TYPE_STREAM = "stream";
        public static final String TYPE_VISUAL = "visual";
        public static final String TYPE_USER_DASHBOARD = "dashboard";
        public static final String TYPE_NUMPAD = "numpad";

        public String id;
        public String profileType;
        public String serverUrl;
        public String streamerUrl;
        public String delegateTopicOrName;
        public int delegateIndex;
        public String delegateName;
        public String delegateTopic;
        public String streamTopic;
        public String streamVarName;
        public String streamMode;
        public String streamExtension;
        public String username;
        public String password;
        public String token;
        public String delegateJson;
        public String delegateHash;
        public String visualSetName;
        public String visualJson;
        public String visualHash;
        public String dashboardSlug;
        public String dashboardTitle;
        public boolean dashboardRequiresAuth;
        public String dashboardAuthMode;
        public String dashboardPreferredStyle;
        public String dashboardConfigJson;
        public String dashboardConfigHash;
        public String numpadId;
        public String numpadName;
        public String numpadTargetType;
        public String numpadTargetLabel;
        public transient boolean ephemeral;
        public String iconKey;

        public DelegateProfile() {
            this.id = UUID.randomUUID().toString();
            this.profileType = TYPE_DELEGATE;
            this.serverUrl = "";
            this.streamerUrl = "";
            this.delegateTopicOrName = "";
            this.delegateIndex = 0;
            this.delegateName = "";
            this.delegateTopic = "";
            this.streamTopic = "";
            this.streamVarName = "";
            this.streamMode = "once";
            this.streamExtension = ".jpg";
            this.username = "";
            this.password = "";
            this.token = "";
            this.delegateJson = "";
            this.delegateHash = "";
            this.visualSetName = "";
            this.visualJson = "";
            this.visualHash = "";
            this.dashboardSlug = "";
            this.dashboardTitle = "";
            this.dashboardRequiresAuth = false;
            this.dashboardAuthMode = "";
            this.dashboardPreferredStyle = "";
            this.dashboardConfigJson = "";
            this.dashboardConfigHash = "";
            this.numpadId = "";
            this.numpadName = "";
            this.numpadTargetType = "";
            this.numpadTargetLabel = "";
            this.ephemeral = false;
            this.iconKey = DelegateIcons.DEFAULT_KEY;
        }

        public boolean isStreamProfile() {
            return TYPE_STREAM.equalsIgnoreCase(profileType);
        }

        public boolean isVisualProfile() {
            return TYPE_VISUAL.equalsIgnoreCase(profileType);
        }

        public boolean isUserDashboardProfile() {
            return TYPE_USER_DASHBOARD.equalsIgnoreCase(profileType);
        }

        public boolean isNumpadProfile() {
            return TYPE_NUMPAD.equalsIgnoreCase(profileType);
        }

        public String getDisplayTitle() {
            if (isNumpadProfile()) {
                if (numpadName != null && !numpadName.trim().isEmpty()) {
                    return numpadName.trim();
                }
                if (delegateName != null && !delegateName.trim().isEmpty()) {
                    return delegateName.trim();
                }
                return "Numerical Numpad";
            }
            if (isUserDashboardProfile()) {
                if (dashboardTitle != null && !dashboardTitle.trim().isEmpty()) {
                    return dashboardTitle.trim();
                }
                if (delegateName != null && !delegateName.trim().isEmpty()) {
                    return delegateName.trim();
                }
                if (dashboardSlug != null && !dashboardSlug.trim().isEmpty()) {
                    return "/u/" + dashboardSlug.trim();
                }
                return "User Dashboard";
            }
            if (isVisualProfile()) {
                if (visualSetName != null && !visualSetName.trim().isEmpty()) {
                    return visualSetName.trim();
                }
                if (delegateName != null && !delegateName.trim().isEmpty()) {
                    return delegateName.trim();
                }
                return "2D Visual";
            }
            if (isStreamProfile()) {
                if (delegateName != null && !delegateName.trim().isEmpty()) {
                    return delegateName.trim();
                }
                if (streamTopic != null && !streamTopic.trim().isEmpty()) {
                    String vn = streamVarName == null ? "" : streamVarName.trim();
                    return vn.isEmpty() ? streamTopic.trim() : (streamTopic.trim() + " / " + vn);
                }
                return "Stream";
            }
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
            applyDelegateJson(jsonStr, this.delegateHash);
        }

        public void applyDelegateJson(String jsonStr, String hash) {
            this.delegateJson = jsonStr == null ? "" : jsonStr;
            if (hash != null) {
                this.delegateHash = hash.trim();
            }
            if (this.delegateJson.isEmpty()) {
                return;
            }
            try {
                JSONObject obj = new JSONObject(this.delegateJson);
                this.delegateIndex = obj.optInt("index", this.delegateIndex);
                String name = obj.optString("name", "").trim();
                String topic = obj.optString("topic", "").trim();
                String sUrl = obj.optString("streamerUrl", "").trim();
                if (!name.isEmpty()) {
                    this.delegateName = name;
                }
                if (!topic.isEmpty()) {
                    this.delegateTopic = topic;
                }
                if ((this.streamerUrl == null || this.streamerUrl.trim().isEmpty()) && !sUrl.isEmpty()) {
                    this.streamerUrl = DelegateApiClient.resolveReachableStreamerUrl(sUrl, this.serverUrl);
                }
            } catch (Exception ignored) {
            }
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id == null ? UUID.randomUUID().toString() : id);
                String resolvedType = isStreamProfile()
                        ? TYPE_STREAM
                        : (isVisualProfile()
                        ? TYPE_VISUAL
                        : (isUserDashboardProfile()
                        ? TYPE_USER_DASHBOARD
                        : (isNumpadProfile() ? TYPE_NUMPAD : TYPE_DELEGATE)));
                obj.put("profileType", resolvedType);
                obj.put("serverUrl", serverUrl == null ? "" : serverUrl);
                obj.put("streamerUrl", streamerUrl == null ? "" : streamerUrl);
                obj.put("delegateTopicOrName", delegateTopicOrName == null ? "" : delegateTopicOrName);
                obj.put("delegateIndex", delegateIndex);
                obj.put("delegateName", delegateName == null ? "" : delegateName);
                obj.put("delegateTopic", delegateTopic == null ? "" : delegateTopic);
                obj.put("streamTopic", streamTopic == null ? "" : streamTopic);
                obj.put("streamVarName", streamVarName == null ? "" : streamVarName);
                obj.put("streamMode", streamMode == null ? "once" : streamMode);
                obj.put("streamExtension", streamExtension == null ? ".jpg" : streamExtension);
                obj.put("username", username == null ? "" : username);
                obj.put("password", password == null ? "" : password);
                obj.put("token", token == null ? "" : token);
                obj.put("delegateJson", delegateJson == null ? "" : delegateJson);
                obj.put("delegateHash", delegateHash == null ? "" : delegateHash);
                obj.put("visualSetName", visualSetName == null ? "" : visualSetName);
                obj.put("visualJson", visualJson == null ? "" : visualJson);
                obj.put("visualHash", visualHash == null ? "" : visualHash);
                obj.put("dashboardSlug", dashboardSlug == null ? "" : dashboardSlug);
                obj.put("dashboardTitle", dashboardTitle == null ? "" : dashboardTitle);
                obj.put("dashboardRequiresAuth", dashboardRequiresAuth);
                obj.put("dashboardAuthMode", dashboardAuthMode == null ? "" : dashboardAuthMode);
                obj.put("dashboardPreferredStyle", dashboardPreferredStyle == null ? "" : dashboardPreferredStyle);
                obj.put("dashboardConfigJson", dashboardConfigJson == null ? "" : dashboardConfigJson);
                obj.put("dashboardConfigHash", dashboardConfigHash == null ? "" : dashboardConfigHash);
                obj.put("numpadId", numpadId == null ? "" : numpadId);
                obj.put("numpadName", numpadName == null ? "" : numpadName);
                obj.put("numpadTargetType", numpadTargetType == null ? "" : numpadTargetType);
                obj.put("numpadTargetLabel", numpadTargetLabel == null ? "" : numpadTargetLabel);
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
            p.profileType = obj.optString("profileType", TYPE_DELEGATE);
            if (p.profileType.isEmpty()) {
                p.profileType = TYPE_DELEGATE;
            }
            p.serverUrl = obj.optString("serverUrl", "");
            p.streamerUrl = obj.optString("streamerUrl", "");
            p.delegateTopicOrName = obj.optString("delegateTopicOrName", "");
            p.delegateIndex = obj.optInt("delegateIndex", 0);
            p.delegateName = obj.optString("delegateName", "");
            p.delegateTopic = obj.optString("delegateTopic", "");
            p.streamTopic = obj.optString("streamTopic", "");
            p.streamVarName = obj.optString("streamVarName", "");
            p.streamMode = obj.optString("streamMode", "once");
            p.streamExtension = obj.optString("streamExtension", ".jpg");
            p.username = obj.optString("username", "");
            p.password = obj.optString("password", "");
            p.token = obj.optString("token", "");
            p.delegateJson = obj.optString("delegateJson", "");
            p.delegateHash = obj.optString("delegateHash", "");
            p.visualSetName = obj.optString("visualSetName", "");
            p.visualJson = obj.optString("visualJson", "");
            p.visualHash = obj.optString("visualHash", "");
            p.dashboardSlug = obj.optString("dashboardSlug", "");
            p.dashboardTitle = obj.optString("dashboardTitle", "");
            p.dashboardRequiresAuth = obj.optBoolean("dashboardRequiresAuth", false);
            p.dashboardAuthMode = obj.optString("dashboardAuthMode", "");
            p.dashboardPreferredStyle = obj.optString("dashboardPreferredStyle", "");
            p.dashboardConfigJson = obj.optString("dashboardConfigJson", "");
            p.dashboardConfigHash = obj.optString("dashboardConfigHash", "");
            p.numpadId = obj.optString("numpadId", "");
            p.numpadName = obj.optString("numpadName", "");
            p.numpadTargetType = obj.optString("numpadTargetType", "");
            p.numpadTargetLabel = obj.optString("numpadTargetLabel", "");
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

    private final Context appContext;
    private final SharedPreferences prefs;

    public DelegateSession(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = this.appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureMigrated();
    }

    public String getAppStyle() {
        return DelegateTheme.resolveStyleKey(prefs.getString(KEY_APP_STYLE, DelegateTheme.STYLE_LIGHT));
    }

    public void setAppStyle(String style) {
        prefs.edit().putString(KEY_APP_STYLE, DelegateTheme.resolveStyleKey(style)).apply();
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
            if (p.isStreamProfile() || p.isVisualProfile() || p.isUserDashboardProfile() || p.isNumpadProfile()) {
                continue;
            }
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

    public synchronized DelegateProfile findDuplicateStream(String rawStreamerUrl, String streamTopic, String streamVarName, String excludeProfileId) {
        String normalizedUrl = DelegateApiClient.normalizeStreamerUrl(rawStreamerUrl);
        String cleanTopic = streamTopic == null ? "" : streamTopic.trim();
        String cleanVar = streamVarName == null ? "" : streamVarName.trim().replaceFirst("^\\$", "");
        for (DelegateProfile p : getProfiles()) {
            if (!p.isStreamProfile()) {
                continue;
            }
            if (excludeProfileId != null && excludeProfileId.equals(p.id)) {
                continue;
            }
            if (!normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeStreamerUrl(p.streamerUrl))) {
                continue;
            }
            String pVar = p.streamVarName == null ? "" : p.streamVarName.trim().replaceFirst("^\\$", "");
            if (cleanTopic.equals(p.streamTopic == null ? "" : p.streamTopic.trim())
                    && cleanVar.equals(pVar)) {
                return p;
            }
        }
        return null;
    }

    public synchronized DelegateProfile findDuplicateVisual(String rawServerUrl, String setName, String excludeProfileId) {
        String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawServerUrl);
        String cleanSet = setName == null ? "" : setName.trim().toLowerCase(java.util.Locale.ROOT);
        for (DelegateProfile p : getProfiles()) {
            if (!p.isVisualProfile()) {
                continue;
            }
            if (excludeProfileId != null && excludeProfileId.equals(p.id)) {
                continue;
            }
            if (!normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(p.serverUrl))) {
                continue;
            }
            String pSet = p.visualSetName == null ? "" : p.visualSetName.trim().toLowerCase(java.util.Locale.ROOT);
            if (!cleanSet.isEmpty() && cleanSet.equals(pSet)) {
                return p;
            }
        }
        return null;
    }

    public synchronized DelegateProfile findDuplicateDashboard(String rawServerUrl, String slug, String excludeProfileId) {
        String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawServerUrl);
        String cleanSlug = DelegateApiClient.normalizeDashboardSlug(slug);
        for (DelegateProfile p : getProfiles()) {
            if (!p.isUserDashboardProfile()) {
                continue;
            }
            if (excludeProfileId != null && excludeProfileId.equals(p.id)) {
                continue;
            }
            if (!normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(p.serverUrl))) {
                continue;
            }
            String pSlug = DelegateApiClient.normalizeDashboardSlug(p.dashboardSlug);
            if (!cleanSlug.isEmpty() && cleanSlug.equals(pSlug)) {
                return p;
            }
        }
        return null;
    }

    public synchronized DelegateProfile findDuplicateNumpad(String rawServerUrl, String numpadId, String numpadName, String excludeProfileId) {
        String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawServerUrl);
        String cleanId = numpadId == null ? "" : numpadId.trim();
        String cleanName = numpadName == null ? "" : numpadName.trim().toLowerCase(java.util.Locale.ROOT);
        for (DelegateProfile p : getProfiles()) {
            if (!p.isNumpadProfile()) {
                continue;
            }
            if (excludeProfileId != null && excludeProfileId.equals(p.id)) {
                continue;
            }
            if (!normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(p.serverUrl))) {
                continue;
            }
            if (!cleanId.isEmpty() && cleanId.equals(p.numpadId == null ? "" : p.numpadId.trim())) {
                return p;
            }
            if (!cleanName.isEmpty() && cleanName.equals(p.numpadName == null ? "" : p.numpadName.trim().toLowerCase(java.util.Locale.ROOT))) {
                return p;
            }
        }
        return null;
    }

    public static DelegateProfile parseInlineProfile(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return null;
        }
        try {
            DelegateProfile p = DelegateProfile.fromJson(new JSONObject(rawJson));
            p.ephemeral = true;
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized void addProfile(DelegateProfile profile) {
        List<DelegateProfile> list = getProfiles();
        list.add(profile);
        saveProfiles(list);
    }

    public synchronized void updateProfile(DelegateProfile updated) {
        if (updated == null || updated.id == null || updated.ephemeral) {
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

    private interface ReorderTargetResolver {
        int resolveTarget(int currentIndex, int size);
    }

    public synchronized int moveProfileBy(String id, int delta) {
        if (delta == 0) {
            return -1;
        }
        return reorderProfile(id, (idx, size) -> idx + delta);
    }

    public synchronized int moveProfileToEdge(String id, boolean toTop) {
        return reorderProfile(id, (idx, size) -> toTop ? 0 : (size - 1));
    }

    private int reorderProfile(String id, ReorderTargetResolver resolver) {
        if (id == null || id.isEmpty()) {
            return -1;
        }
        List<DelegateProfile> list = getProfiles();
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (id.equals(list.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return -1;
        }
        int targetIdx = Math.max(0, Math.min(list.size() - 1, resolver.resolveTarget(idx, list.size())));
        if (targetIdx == idx) {
            return idx;
        }
        DelegateProfile moved = list.remove(idx);
        list.add(targetIdx, moved);
        saveProfiles(list);
        return targetIdx;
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
        if (removed != null && removed.isVisualProfile()) {
            VisualDiskCache.deleteScope(appContext, VisualDiskCache.resolveScopeKey(removed));
        }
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
