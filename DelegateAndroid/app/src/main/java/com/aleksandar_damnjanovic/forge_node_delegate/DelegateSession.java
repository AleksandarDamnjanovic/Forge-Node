package com.aleksandar_damnjanovic.forge_node_delegate;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Map;
import java.util.Set;

public class DelegateSession {
    private static final String PREFS = "fn_delegate_prefs";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_DELEGATE_JSON = "delegate_json";
    private static final String KEY_REMEMBER = "remember";
    private static final String OVERRIDE_PREFIX = "override|";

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
    }

    public String getServerUrl() {
        return prefs.getString(KEY_SERVER_URL, "");
    }

    public String getUsername() {
        return prefs.getString(KEY_USERNAME, "");
    }

    public String getToken() {
        return prefs.getString(KEY_TOKEN, "");
    }

    public String getDelegateJson() {
        return prefs.getString(KEY_DELEGATE_JSON, "");
    }

    public boolean isRemembered() {
        return prefs.getBoolean(KEY_REMEMBER, true);
    }

    public boolean isLoggedIn() {
        return !getServerUrl().isEmpty() && !getToken().isEmpty();
    }

    public void saveLogin(String serverUrl, String username, String token, String delegateJson, boolean remember) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean(KEY_REMEMBER, remember);
        ed.putString(KEY_SERVER_URL, serverUrl);
        ed.putString(KEY_USERNAME, remember ? username : "");
        ed.putString(KEY_TOKEN, token);
        ed.putString(KEY_DELEGATE_JSON, delegateJson);
        ed.apply();
    }

    public void updateDelegateJson(String delegateJson) {
        prefs.edit().putString(KEY_DELEGATE_JSON, delegateJson).apply();
    }

    public void clearAuth() {
        SharedPreferences.Editor ed = prefs.edit();
        ed.remove(KEY_TOKEN);
        ed.remove(KEY_DELEGATE_JSON);
        ed.apply();
    }

    private String overrideKey(int delegateIndex, String ref) {
        return OVERRIDE_PREFIX + getServerUrl() + "|" + delegateIndex + "|" + ref;
    }

    public ItemOverride getItemOverride(int delegateIndex, String ref) {
        String raw = prefs.getString(overrideKey(delegateIndex, ref), "");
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

    public void saveItemOverride(int delegateIndex, String ref, boolean useDefaults, String customLabel, String customUnit) {
        String key = overrideKey(delegateIndex, ref);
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

    public void clearAllOverrides(int delegateIndex) {
        String prefix = OVERRIDE_PREFIX + getServerUrl() + "|" + delegateIndex + "|";
        SharedPreferences.Editor ed = prefs.edit();
        Map<String, ?> all = prefs.getAll();
        for (String k : all.keySet()) {
            if (k.startsWith(prefix)) {
                ed.remove(k);
            }
        }
        ed.apply();
    }

    public void pruneStaleOverrides(int delegateIndex, Set<String> activeRefs) {
        String prefix = OVERRIDE_PREFIX + getServerUrl() + "|" + delegateIndex + "|";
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
