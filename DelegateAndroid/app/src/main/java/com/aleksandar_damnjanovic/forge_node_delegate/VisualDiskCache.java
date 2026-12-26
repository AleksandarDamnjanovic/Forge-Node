package com.aleksandar_damnjanovic.forge_node_delegate;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Persistent per-profile disk cache for 2D Visual background/floorplan images.
 * Images are retained across restarts and sign-outs, and old/replaced images are deleted
 * whenever updated or when the owning profile is deleted.
 */
public final class VisualDiskCache {

    private static final String ROOT_DIR_NAME = "visual_image_cache";
    private static final String INDEX_FILE_NAME = "index.json";

    private VisualDiskCache() {
    }

    public static String resolveScopeKey(DelegateSession.DelegateProfile profile) {
        if (profile == null) {
            return "default";
        }
        if (!profile.ephemeral && profile.id != null && !profile.id.trim().isEmpty()) {
            return "profile_" + profile.id.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        }
        String seed = DelegateApiClient.normalizeBaseUrl(profile.serverUrl)
                + "|" + (profile.visualSetName == null ? "" : profile.visualSetName.trim());
        return "ephemeral_" + DelegateApiClient.sha256Hex(seed).substring(0, 24);
    }

    public static synchronized byte[] readValidImageBytes(
            Context ctx,
            String scopeKey,
            String imageUrl,
            String expectedImageHash) {
        if (ctx == null || imageUrl == null || imageUrl.trim().isEmpty()) {
            return null;
        }
        File scopeDir = resolveScopeDir(ctx, scopeKey, false);
        if (scopeDir == null || !scopeDir.isDirectory()) {
            return null;
        }
        JSONObject index = readIndex(scopeDir);
        JSONObject entry = index.optJSONObject(imageUrl.trim());
        if (entry == null) {
            return null;
        }
        String fileName = entry.optString("file", "").trim();
        String storedHash = entry.optString("imageHash", "").trim().toLowerCase(Locale.ROOT);
        if (fileName.isEmpty()) {
            return null;
        }
        String cleanExpected = expectedImageHash == null ? "" : expectedImageHash.trim().toLowerCase(Locale.ROOT);
        if (!cleanExpected.isEmpty() && !cleanExpected.equals(storedHash)) {
            deleteFileSafe(new File(scopeDir, fileName));
            index.remove(imageUrl.trim());
            writeIndex(scopeDir, index);
            return null;
        }
        File imgFile = new File(scopeDir, fileName);
        if (!imgFile.isFile()) {
            index.remove(imageUrl.trim());
            writeIndex(scopeDir, index);
            return null;
        }
        try {
            byte[] bytes = readAllBytes(imgFile);
            if (bytes.length == 0) {
                deleteFileSafe(imgFile);
                index.remove(imageUrl.trim());
                writeIndex(scopeDir, index);
                return null;
            }
            if (!cleanExpected.isEmpty()) {
                String actualHash = DelegateApiClient.sha256Hex(bytes).toLowerCase(Locale.ROOT);
                if (!cleanExpected.equals(actualHash)) {
                    deleteFileSafe(imgFile);
                    index.remove(imageUrl.trim());
                    writeIndex(scopeDir, index);
                    return null;
                }
            }
            return bytes;
        } catch (Exception ignored) {
            return null;
        }
    }

    public static synchronized String getStoredImageHash(Context ctx, String scopeKey, String imageUrl) {
        if (ctx == null || imageUrl == null || imageUrl.trim().isEmpty()) {
            return "";
        }
        File scopeDir = resolveScopeDir(ctx, scopeKey, false);
        if (scopeDir == null || !scopeDir.isDirectory()) {
            return "";
        }
        JSONObject index = readIndex(scopeDir);
        JSONObject entry = index.optJSONObject(imageUrl.trim());
        if (entry == null) {
            return "";
        }
        String fileName = entry.optString("file", "").trim();
        if (fileName.isEmpty() || !new File(scopeDir, fileName).isFile()) {
            return "";
        }
        return entry.optString("imageHash", "").trim().toLowerCase(Locale.ROOT);
    }

    public static synchronized void storeImageBytes(
            Context ctx,
            String scopeKey,
            String imageUrl,
            String serverImageHash,
            byte[] bytes) {
        if (ctx == null || imageUrl == null || imageUrl.trim().isEmpty() || bytes == null || bytes.length == 0) {
            return;
        }
        File scopeDir = resolveScopeDir(ctx, scopeKey, true);
        if (scopeDir == null) {
            return;
        }
        String key = imageUrl.trim();
        String computedHash = DelegateApiClient.sha256Hex(bytes).toLowerCase(Locale.ROOT);
        String finalHash = (serverImageHash != null && !serverImageHash.trim().isEmpty())
                ? serverImageHash.trim().toLowerCase(Locale.ROOT)
                : computedHash;

        String fileName = DelegateApiClient.sha256Hex(key + "|" + finalHash).substring(0, 28) + ".img";
        File target = new File(scopeDir, fileName);

        JSONObject index = readIndex(scopeDir);
        JSONObject prev = index.optJSONObject(key);
        if (prev != null) {
            String prevFile = prev.optString("file", "").trim();
            if (!prevFile.isEmpty() && !prevFile.equals(fileName)) {
                deleteFileSafe(new File(scopeDir, prevFile));
            }
        }

        try (FileOutputStream fos = new FileOutputStream(target, false)) {
            fos.write(bytes);
            fos.flush();
            JSONObject entry = new JSONObject();
            entry.put("file", fileName);
            entry.put("imageHash", finalHash);
            index.put(key, entry);
            writeIndex(scopeDir, index);
        } catch (Exception ignored) {
            deleteFileSafe(target);
        }
    }

    public static synchronized void pruneUnusedImages(
            Context ctx,
            String scopeKey,
            Map<String, String> activeUrlToHash) {
        if (ctx == null) {
            return;
        }
        File scopeDir = resolveScopeDir(ctx, scopeKey, false);
        if (scopeDir == null || !scopeDir.isDirectory()) {
            return;
        }
        JSONObject index = readIndex(scopeDir);
        boolean modified = false;
        Set<String> keepFiles = new HashSet<>();

        Iterator<String> it = index.keys();
        while (it.hasNext()) {
            String url = it.next();
            JSONObject entry = index.optJSONObject(url);
            String fileName = entry != null ? entry.optString("file", "").trim() : "";
            String storedHash = entry != null ? entry.optString("imageHash", "").trim().toLowerCase(Locale.ROOT) : "";

            boolean keep = activeUrlToHash != null && activeUrlToHash.containsKey(url);
            if (keep) {
                String expectedHash = activeUrlToHash.get(url);
                String cleanExpected = expectedHash == null ? "" : expectedHash.trim().toLowerCase(Locale.ROOT);
                if (!cleanExpected.isEmpty() && !cleanExpected.equals(storedHash)) {
                    keep = false;
                }
            }

            if (!keep || fileName.isEmpty() || !new File(scopeDir, fileName).isFile()) {
                if (!fileName.isEmpty()) {
                    deleteFileSafe(new File(scopeDir, fileName));
                }
                it.remove();
                modified = true;
            } else {
                keepFiles.add(fileName);
            }
        }

        if (modified) {
            writeIndex(scopeDir, index);
        }

        File[] files = scopeDir.listFiles();
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                if (!INDEX_FILE_NAME.equals(n) && !keepFiles.contains(n)) {
                    deleteFileSafe(f);
                }
            }
        }
    }

    public static synchronized void deleteScope(Context ctx, String scopeKey) {
        if (ctx == null) {
            return;
        }
        File scopeDir = resolveScopeDir(ctx, scopeKey, false);
        if (scopeDir == null || !scopeDir.exists()) {
            return;
        }
        deleteRecursively(scopeDir);
    }

    private static File resolveScopeDir(Context ctx, String scopeKey, boolean create) {
        String cleanScope = (scopeKey == null || scopeKey.trim().isEmpty())
                ? "default"
                : scopeKey.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        File root = new File(ctx.getFilesDir(), ROOT_DIR_NAME);
        File scopeDir = new File(root, cleanScope);
        if (create && !scopeDir.exists()) {
            scopeDir.mkdirs();
        }
        return scopeDir;
    }

    private static JSONObject readIndex(File scopeDir) {
        File idxFile = new File(scopeDir, INDEX_FILE_NAME);
        if (!idxFile.isFile()) {
            return new JSONObject();
        }
        try {
            byte[] bytes = readAllBytes(idxFile);
            if (bytes.length == 0) {
                return new JSONObject();
            }
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void writeIndex(File scopeDir, JSONObject index) {
        File idxFile = new File(scopeDir, INDEX_FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(idxFile, false)) {
            fos.write(index.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Exception ignored) {
        }
    }

    private static byte[] readAllBytes(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }
    }

    private static void deleteFileSafe(File file) {
        if (file != null && file.exists()) {
            try {
                file.delete();
            } catch (Exception ignored) {
            }
        }
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        deleteFileSafe(f);
    }
}
