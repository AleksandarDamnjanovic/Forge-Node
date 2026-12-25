package com.aleksandar_damnjanovic.forge_node;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * REST endpoints for uploading and downloading TLS certificates/keys (SHARED/)
 * and Forge Node scripts (AAU/script/).
 */
@RestController
@RequestMapping("/api/files")
public class FileTransferController {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private StreamerController streamerController;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private AauConfigController aauConfigController;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private InstanceConfigController instanceConfigController;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MonitorService monitorService;

    private void mirrorToFullConfiguration() {
        if (instanceConfigController != null) {
            instanceConfigController.mirrorIfPreconfiguredAndPresent();
        }
    }

    private static final Set<String> ALLOWED_CERT_EXTENSIONS = Set.of(
            ".crt", ".key", ".pem", ".cer", ".ca", ".csr"
    );
    private static final Set<String> ALLOWED_SCRIPT_EXTENSIONS = Set.of(
            ".fn", ".txt"
    );

    private Path resolveProjectRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        for (int i = 0; i < 6 && cwd != null; i++) {
            if (Files.isDirectory(cwd.resolve("SHARED")) || Files.isDirectory(cwd.resolve("AAU"))) {
                return cwd;
            }
            cwd = cwd.getParent();
        }
        return Path.of("").toAbsolutePath().normalize();
    }

    private Path getSharedDir() throws IOException {
        Path dir = resolveProjectRoot().resolve("SHARED");
        Files.createDirectories(dir);
        return dir;
    }

    private Path getScriptsDir() throws IOException {
        Path dir = resolveProjectRoot().resolve("AAU").resolve("script");
        Files.createDirectories(dir);
        return dir;
    }

    private static String sanitizeFileName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String name = Path.of(rawName).getFileName().toString().trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")
                || name.contains("/") || name.contains("\\")) {
            return null;
        }
        return name;
    }

    private static boolean hasAllowedExtension(String fileName, Set<String> allowedExtensions) {
        String lower = fileName.toLowerCase();
        for (String ext : allowedExtensions) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private List<String> listFiles(Path dir, Set<String> allowedExtensions) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<String> files = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> hasAllowedExtension(name, allowedExtensions))
                    .sorted(Comparator.naturalOrder())
                    .forEach(files::add);
        }
        return files;
    }

    private ResponseEntity<byte[]> downloadSingleFile(Path dir, String rawName, Set<String> allowedExtensions)
            throws IOException {
        String fileName = sanitizeFileName(rawName);
        if (fileName == null || !hasAllowedExtension(fileName, allowedExtensions)) {
            return ResponseEntity.badRequest().build();
        }
        Path target = dir.resolve(fileName).normalize();
        if (!target.startsWith(dir) || !Files.isRegularFile(target)) {
            return ResponseEntity.notFound().build();
        }
        byte[] content = Files.readAllBytes(target);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(content);
    }

    private ResponseEntity<byte[]> downloadZip(Path dir, String zipFileName, Set<String> allowedExtensions)
            throws IOException {
        List<String> fileNames = listFiles(dir, allowedExtensions);
        if (fileNames.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (String name : fileNames) {
                Path file = dir.resolve(name).normalize();
                if (file.startsWith(dir) && Files.isRegularFile(file)) {
                    zos.putNextEntry(new ZipEntry(name));
                    zos.write(Files.readAllBytes(file));
                    zos.closeEntry();
                }
            }
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + zipFileName + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(baos.toByteArray());
    }

    private ResponseEntity<Map<String, Object>> uploadFiles(
            Path dir, MultipartFile[] files, Set<String> allowedExtensions) {
        if (files == null || files.length == 0) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "No files provided"));
        }
        List<String> saved = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                if (file.isEmpty()) {
                    continue;
                }
                String fileName = sanitizeFileName(file.getOriginalFilename());
                if (fileName == null || !hasAllowedExtension(fileName, allowedExtensions)) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "ok", false,
                            "error", "Unsupported file type: " + file.getOriginalFilename()
                    ));
                }
                Path target = dir.resolve(fileName).normalize();
                if (!target.startsWith(dir)) {
                    return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid file path"));
                }
                try (var in = file.getInputStream()) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                saved.add(fileName);
            }
            if (saved.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Uploaded files were empty"));
            }
            return ResponseEntity.ok(Map.of("ok", true, "files", saved));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("ok", false, "error", e.getMessage()));
        }
    }

    // --- Certificates & Keys (SHARED/) ---

    @GetMapping("/certs/list")
    public ResponseEntity<Map<String, Object>> listCerts() throws IOException {
        return ResponseEntity.ok(Map.of("ok", true, "files", listFiles(getSharedDir(), ALLOWED_CERT_EXTENSIONS)));
    }

    @GetMapping("/certs/download")
    public ResponseEntity<byte[]> downloadCert(@RequestParam("name") String name) throws IOException {
        return downloadSingleFile(getSharedDir(), name, ALLOWED_CERT_EXTENSIONS);
    }

    @GetMapping("/certs/download-all")
    public ResponseEntity<byte[]> downloadAllCerts() throws IOException {
        return downloadZip(getSharedDir(), "forge-node-certs.zip", ALLOWED_CERT_EXTENSIONS);
    }

    @PostMapping("/certs/upload")
    public ResponseEntity<Map<String, Object>> uploadCerts(@RequestParam("files") MultipartFile[] files)
            throws IOException {
        ResponseEntity<Map<String, Object>> resp = uploadFiles(getSharedDir(), files, ALLOWED_CERT_EXTENSIONS);
        if (resp.getStatusCode().is2xxSuccessful() && monitorService != null && resp.getBody() != null) {
            monitorService.recordAdminAction("Certificates Uploaded", "files=" + resp.getBody().get("files"));
        }
        return resp;
    }

    // --- Scripts (AAU/script/) ---

    @GetMapping("/scripts/list")
    public ResponseEntity<Map<String, Object>> listScripts() throws IOException {
        return ResponseEntity.ok(Map.of("ok", true, "files", listFiles(getScriptsDir(), ALLOWED_SCRIPT_EXTENSIONS)));
    }

    @GetMapping("/scripts/download")
    public ResponseEntity<byte[]> downloadScript(@RequestParam("name") String name) throws IOException {
        return downloadSingleFile(getScriptsDir(), name, ALLOWED_SCRIPT_EXTENSIONS);
    }

    @GetMapping("/scripts/download-all")
    public ResponseEntity<byte[]> downloadAllScripts() throws IOException {
        return downloadZip(getScriptsDir(), "forge-node-scripts.zip", ALLOWED_SCRIPT_EXTENSIONS);
    }

    @PostMapping("/scripts/upload")
    public ResponseEntity<Map<String, Object>> uploadScripts(@RequestParam("files") MultipartFile[] files)
            throws IOException {
        ResponseEntity<Map<String, Object>> resp = uploadFiles(getScriptsDir(), files, ALLOWED_SCRIPT_EXTENSIONS);
        if (resp.getStatusCode().is2xxSuccessful()) {
            mirrorToFullConfiguration();
            if (monitorService != null && resp.getBody() != null) {
                monitorService.recordAdminAction("Script Uploaded", "files=" + resp.getBody().get("files"));
            }
        }
        return resp;
    }

    private static final Pattern FN_HEADER_PATTERN = Pattern.compile(
            "^\\s*([0-9]+)\\s*\\(\\s*\"([^\"]*)\"\\s*,\\s*\"([^\"]*)\"\\s*,\\s*\\[\\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\\s*\\]\\s*\\)\\s*$"
    );

    private static final Pattern FN_TOPIC_PATTERN = Pattern.compile("^[A-Za-z0-9_-]+$");

    private static final Pattern FN_COUNTER_PATTERN = Pattern.compile(
            "^\\s*(?:(\\$[a-zA-Z0-9_]+)\\s*=\\s*)?counter\\s*\\(\\s*\"([^\"]+)\"\\s*,\\s*(0|1)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+|[0-9]+)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+)\\s*\\)\\s*$"
    );

    private static final Pattern FN_SERIAL_PATTERN = Pattern.compile(
            "^\\s*(?:(\\$[a-zA-Z0-9_]+)\\s*=\\s*)?serial\\s*\\(\\s*\"([^\"]+)\"\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+|-?[0-9]+)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+)\\s*,\\s*(\\$[a-zA-Z0-9_\\$]+|-?[0-9]+)\\s*\\)\\s*$"
    );

    private static final Pattern FN_PHASE_PATTERN = Pattern.compile(
            "^\\s*(\\$[a-zA-Z0-9_]+)\\s*=\\s*phase\\s*\\((.*)\\)\\s*$",
            Pattern.DOTALL
    );

    private static final Pattern FN_CROSS_VAR_PATTERN = Pattern.compile("^\\$([0-9]+)(\\$[a-zA-Z0-9_]+)$");

    private record FnVarDef(boolean isGlobal, String type, String value) {}

    private record FnElemDef(String elType, String valueVar, String forceVar, String listValuesVar) {}

    private record FnNodePrograms(int nodeId, String progBlock) {}

    private record FnDelegateBlock(int nodeId, String metaBlock, String readingBlock, String writingBlock) {}

    private static final Pattern FN_SYNC_GROUP_PATTERN = Pattern.compile("^array\\s+(\\$[a-zA-Z0-9_]+)\\s*=\\s*\\[([^\\]]*)\\](?:\\s+\"([^\"]*)\")?\\s*$");

    private static Map<String, FnVarDef> parseFnVariablesBlock(String varsBlock) {
        Map<String, FnVarDef> vars = new LinkedHashMap<>();
        if (varsBlock == null || varsBlock.isBlank()) {
            return vars;
        }
        for (String rawLine : varsBlock.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            String leftPart;
            String valuePart;
            int eqIdx = line.indexOf('=');
            if (eqIdx != -1) {
                leftPart = line.substring(0, eqIdx).trim();
                valuePart = line.substring(eqIdx + 1).trim();
            } else {
                String[] fallback = line.split("\\s+");
                if (fallback.length < 3) {
                    continue;
                }
                boolean g = "global".equals(fallback[0]) || "g".equals(fallback[0]);
                int off = g ? 1 : 0;
                if (fallback.length < off + 3) {
                    continue;
                }
                String[] lim = line.split("\\s+", off + 3);
                leftPart = (g ? fallback[0] + " " : "") + fallback[off] + " " + fallback[off + 1];
                valuePart = lim.length > off + 2 ? lim[off + 2].trim() : "";
            }
            String[] leftTokens = leftPart.split("\\s+");
            boolean isGlobal = leftTokens.length >= 1 && ("global".equals(leftTokens[0]) || "g".equals(leftTokens[0]));
            int offset = isGlobal ? 1 : 0;
            if (leftTokens.length < offset + 2) {
                continue;
            }
            String type = leftTokens[offset];
            String name = leftTokens[offset + 1];
            vars.put(name, new FnVarDef(isGlobal, type, valuePart));
        }
        return vars;
    }

    private static String validateTimestampVarZero(
            int nodeId,
            String progKind,
            String varRef,
            Map<Integer, Map<String, FnVarDef>> varsByNode
    ) {
        if (varRef == null || varRef.isBlank()) {
            return "Invalid .fn script: " + progKind + " timestamp variable cannot be empty in node #" + nodeId;
        }
        String trimmedRef = varRef.trim();
        FnVarDef varDef = null;
        Matcher crossMatcher = FN_CROSS_VAR_PATTERN.matcher(trimmedRef);
        if (crossMatcher.matches()) {
            int targetNodeId = Integer.parseInt(crossMatcher.group(1));
            Map<String, FnVarDef> targetVars = varsByNode.get(targetNodeId);
            if (targetVars != null) {
                varDef = targetVars.get(crossMatcher.group(2));
                if (varDef != null && !varDef.isGlobal()) {
                    return "Invalid .fn script: " + progKind + " timestamp variable \"" + trimmedRef
                            + "\" in node #" + nodeId + " must reference a global int variable initialized to 0";
                }
            }
        } else {
            Map<String, FnVarDef> localVars = varsByNode.get(nodeId);
            if (localVars != null) {
                varDef = localVars.get(trimmedRef);
            }
        }
        if (varDef != null && (!"int".equals(varDef.type()) || !"0".equals(varDef.value()))) {
            return "Invalid .fn script: " + progKind + " timestamp variable \"" + trimmedRef
                    + "\" in node #" + nodeId + " must have type int and initial value 0 (found "
                    + varDef.type() + " = " + varDef.value() + ")";
        }
        return null;
    }

    private static boolean hasTagPair(String block, String tag) {
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int b = block.indexOf(open);
        int e = block.indexOf(close);
        return b != -1 && e != -1 && e > b;
    }

    private static String validateFnScriptContent(String content) {
        if (content == null || content.isBlank()) {
            return "Invalid .fn script: content cannot be empty";
        }
        int depth = 0;
        boolean inString = false;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (ch == '"' && (i == 0 || content.charAt(i - 1) != '\\')) {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (ch == '{') {
                depth++;
                if (depth > 1) {
                    return "Invalid .fn script: unexpected nested '{'";
                }
            } else if (ch == '}') {
                depth--;
                if (depth < 0) {
                    return "Invalid .fn script: unexpected '}' without matching '{'";
                }
            }
        }
        if (inString) {
            return "Invalid .fn script: unterminated string literal";
        }
        if (depth != 0) {
            return "Invalid .fn script: unclosed node block (missing '}')";
        }

        String[] units = content.split("\\}", -1);
        int nodeCount = 0;
        Set<Integer> seenIds = new HashSet<>();
        Set<Integer> delegateIds = new HashSet<>();
        Map<Integer, Map<String, FnVarDef>> varsByNode = new LinkedHashMap<>();
        Map<Integer, List<FnElemDef>> elementsByNode = new LinkedHashMap<>();
        Set<Integer> streamIds = new HashSet<>();
        List<FnDelegateBlock> delegateBlocks = new ArrayList<>();
        List<FnNodePrograms> nodePrograms = new ArrayList<>();
        for (String unit : units) {
            if (unit.isBlank()) {
                continue;
            }
            int openBrace = unit.indexOf('{');
            if (openBrace == -1) {
                return "Invalid .fn script: unexpected content outside node block";
            }
            String header = unit.substring(0, openBrace);
            Matcher m = FN_HEADER_PATTERN.matcher(header);
            if (!m.matches()) {
                return "Invalid .fn script: malformed node header";
            }
            int nodeId = Integer.parseInt(m.group(1));
            if (!seenIds.add(nodeId)) {
                return "Invalid .fn script: duplicate node index " + nodeId;
            }
            String humanName = m.group(2);
            if (humanName.isBlank() || humanName.contains("{") || humanName.contains("}")
                    || humanName.contains("\n") || humanName.contains("\r")) {
                return "Invalid .fn script: node #" + nodeId + " human-readable name cannot be empty or contain braces or line breaks";
            }
            String topic = m.group(3);
            if (!FN_TOPIC_PATTERN.matcher(topic).matches()) {
                return "Invalid .fn script: node #" + nodeId + " topic \"" + topic + "\" must use only Latin letters, digits, '-' or '_'";
            }
            String role = m.group(4);
            if ("STREAM".equals(role)) {
                if (!hasTagPair(unit, "meta")) {
                    return "Invalid .fn script: STREAM node #" + nodeId + " is missing <meta>...</meta>";
                }
                streamIds.add(nodeId);
                nodeCount++;
                continue;
            }
            if ("DELEGATE".equals(role)) {
                if (!hasTagPair(unit, "meta")) {
                    return "Invalid .fn script: DELEGATE node #" + nodeId + " is missing <meta>...</meta>";
                }
                if (!hasTagPair(unit, "reading")) {
                    return "Invalid .fn script: DELEGATE node #" + nodeId + " is missing <reading>...</reading>";
                }
                if (!hasTagPair(unit, "writing")) {
                    return "Invalid .fn script: DELEGATE node #" + nodeId + " is missing <writing>...</writing>";
                }
                delegateIds.add(nodeId);
                int mS = unit.indexOf("<meta>") + "<meta>".length();
                int mE = unit.indexOf("</meta>");
                int rS = unit.indexOf("<reading>") + "<reading>".length();
                int rE = unit.indexOf("</reading>");
                int wS = unit.indexOf("<writing>") + "<writing>".length();
                int wE = unit.indexOf("</writing>");
                delegateBlocks.add(new FnDelegateBlock(nodeId, unit.substring(mS, mE), unit.substring(rS, rE), unit.substring(wS, wE)));
                nodeCount++;
                continue;
            }
            if (("SHUNT".equals(role) || "BRIDGE".equals(role) || "SLAVE".equals(role))
                    && !hasTagPair(unit, "meta")) {
                return "Invalid .fn script: " + role + " node #" + nodeId + " is missing <meta>...</meta>";
            }
            if (hasTagPair(unit, "meta")) {
                int metaStart = unit.indexOf("<meta>") + "<meta>".length();
                int metaEnd = unit.indexOf("</meta>");
                String metaBlock = unit.substring(metaStart, metaEnd);
                for (String rawMetaLine : metaBlock.split("\\R")) {
                    String metaLine = rawMetaLine.trim();
                    if (metaLine.startsWith("main_epoch")) {
                        int eq = metaLine.indexOf('=');
                        if (eq == -1) {
                            return "Invalid .fn script: node #" + nodeId + " main_epoch requires '='";
                        }
                        String rawVal = metaLine.substring(eq + 1).trim();
                        if (!"null".equalsIgnoreCase(rawVal)) {
                            try {
                                double epVal = Double.parseDouble(rawVal);
                                if (!Double.isFinite(epVal) || epVal <= 0) {
                                    return "Invalid .fn script: node #" + nodeId + " main_epoch must be a positive number in seconds";
                                }
                            } catch (NumberFormatException ex) {
                                return "Invalid .fn script: node #" + nodeId + " main_epoch must be a positive number in seconds";
                            }
                        }
                    }
                }
            }
            for (String tag : List.of("variables", "sensors", "elements", "programs")) {
                if (!hasTagPair(unit, tag)) {
                    return "Invalid .fn script: node #" + nodeId + " is missing <" + tag + ">...</" + tag + ">";
                }
            }
            int varsStart = unit.indexOf("<variables>") + "<variables>".length();
            int varsEnd = unit.indexOf("</variables>");
            varsByNode.put(nodeId, parseFnVariablesBlock(unit.substring(varsStart, varsEnd)));
            int elemStart = unit.indexOf("<elements>") + "<elements>".length();
            int elemEnd = unit.indexOf("</elements>");
            elementsByNode.put(nodeId, parseFnElementsBlock(unit.substring(elemStart, elemEnd)));
            int progStart = unit.indexOf("<programs>") + "<programs>".length();
            int progEnd = unit.indexOf("</programs>");
            nodePrograms.add(new FnNodePrograms(nodeId, unit.substring(progStart, progEnd)));
            nodeCount++;
        }
        if (nodeCount == 0) {
            return "Invalid .fn script: at least one node block is required";
        }
        String delSyncErr = validateDelegateSyncGroups(delegateBlocks, seenIds, delegateIds, streamIds, varsByNode, elementsByNode);
        if (delSyncErr != null) {
            return delSyncErr;
        }
        for (FnNodePrograms np : nodePrograms) {
            for (String rawStmt : np.progBlock().split(";")) {
                String stmt = rawStmt.trim();
                if (stmt.isEmpty()) {
                    continue;
                }
                if (stmt.contains("counter(") || stmt.matches("(?s).*\\bcounter\\s*\\(.*")) {
                    Matcher counterMatcher = FN_COUNTER_PATTERN.matcher(stmt);
                    if (!counterMatcher.matches()) {
                        return "Invalid .fn script: malformed counter(...) program in node #" + np.nodeId();
                    }
                    String tickErr = validateTimestampVarZero(np.nodeId(), "counter", counterMatcher.group(6), varsByNode);
                    if (tickErr != null) {
                        return tickErr;
                    }
                } else if (stmt.contains("serial(") || stmt.matches("(?s).*\\bserial\\s*\\(.*")) {
                    Matcher serialMatcher = FN_SERIAL_PATTERN.matcher(stmt);
                    if (!serialMatcher.matches()) {
                        return "Invalid .fn script: malformed serial(...) program in node #" + np.nodeId();
                    }
                    String timeErr = validateTimestampVarZero(np.nodeId(), "serial", serialMatcher.group(5), varsByNode);
                    if (timeErr != null) {
                        return timeErr;
                    }
                } else if (!stmt.contains("valCondition(") && (stmt.contains("phase(") || stmt.matches("(?s).*(?:^|[=\\s])phase\\s*\\(.*"))) {
                    Matcher phaseMatcher = FN_PHASE_PATTERN.matcher(stmt);
                    if (!phaseMatcher.matches()) {
                        return "Invalid .fn script: malformed phase(...) program in node #" + np.nodeId() + " (must start with $funVar = phase(...))";
                    }
                    String body = phaseMatcher.group(2);
                    int validStmtCount = 0;
                    for (String line : body.split("\\R")) {
                        String ln = line.trim();
                        if (ln.isEmpty()) {
                            continue;
                        }
                        boolean isWait = ln.matches("^wait\\s*\\(\\s*(?:[0-9]+(?:\\.[0-9]+)?|\\$[a-zA-Z0-9_\\$]+)\\s*\\)$");
                        boolean isAssign = ln.matches("^\\$[a-zA-Z0-9_\\$]+\\s*=\\s*(?:\\$[a-zA-Z0-9_\\$]+|-?[0-9]+(?:\\.[0-9]+)?|\"[^\"]*\"|[a-zA-Z0-9_.\\-]+)$");
                        if (!isWait && !isAssign) {
                            return "Invalid .fn script: malformed statement inside phase(" + phaseMatcher.group(1) + ") in node #" + np.nodeId() + ": " + ln;
                        }
                        validStmtCount++;
                    }
                    if (validStmtCount == 0) {
                        return "Invalid .fn script: phase(" + phaseMatcher.group(1) + ") in node #" + np.nodeId() + " must contain at least one statement";
                    }
                }
            }
        }
        return null;
    }

    private static List<FnElemDef> parseFnElementsBlock(String elemBlock) {
        List<FnElemDef> elems = new ArrayList<>();
        if (elemBlock == null || elemBlock.isBlank()) return elems;
        for (String rawLine : elemBlock.split("\\R")) {
            String line = rawLine.trim().replaceAll(";+$", "").trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("switch") || line.startsWith("trigger")) {
                Matcher m = Pattern.compile("^(switch|trigger)\\s*\\(\\s*\"[^\"]*\"\\s*,\\s*[^,]+\\s*,\\s*([^,]+)\\s*,\\s*([^)]+)\\s*\\)").matcher(line);
                if (m.find()) {
                    elems.add(new FnElemDef(m.group(1), m.group(2).trim(), m.group(3).trim(), ""));
                }
            } else if (line.startsWith("list")) {
                Matcher m = Pattern.compile("^list\\s*\\(\\s*\"[^\"]*\"\\s*,\\s*[^,]+\\s*,\\s*([^,]+)\\s*,\\s*[^,]+\\s*,\\s*([^,]+)\\s*,\\s*([^)]+)\\s*\\)").matcher(line);
                if (m.find()) {
                    elems.add(new FnElemDef("list", m.group(2).trim(), m.group(3).trim(), m.group(1).trim()));
                }
            }
        }
        return elems;
    }

    private static String normalizeSpanFromArrayValue(String rawVal) {
        if (rawVal == null) return "";
        String s = rawVal.trim();
        if (!s.startsWith("[") || !s.endsWith("]")) return s;
        String inner = s.substring(1, s.length() - 1).trim();
        if (inner.isEmpty()) return "";
        Matcher rangeM = Pattern.compile("^(-?[0-9]+)\\s*-\\s*(-?[0-9]+)$").matcher(inner);
        if (rangeM.matches()) {
            int start = Integer.parseInt(rangeM.group(1));
            int end = Integer.parseInt(rangeM.group(2));
            if (Math.abs(end - start) <= 4096) {
                int step = start <= end ? 1 : -1;
                StringBuilder sb = new StringBuilder();
                for (int v = start; step > 0 ? v <= end : v >= end; v += step) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(v);
                }
                return sb.toString();
            }
            return "range:" + start + ".." + end;
        }
        StringBuilder sb = new StringBuilder();
        for (String part : inner.split(",")) {
            String p = part.trim().replaceAll("^\"|\"$", "");
            if (!p.isEmpty()) {
                if (sb.length() > 0) sb.append(',');
                sb.append(p);
            }
        }
        return sb.toString();
    }

    private static String validateDelegateSyncGroups(
            List<FnDelegateBlock> delegateBlocks,
            Set<Integer> seenIds,
            Set<Integer> delegateIds,
            Set<Integer> streamIds,
            Map<Integer, Map<String, FnVarDef>> varsByNode,
            Map<Integer, List<FnElemDef>> elementsByNode
    ) {
        for (FnDelegateBlock db : delegateBlocks) {
            Map<String, List<String>> syncGroups = new LinkedHashMap<>();
            for (String rawLine : db.metaBlock().split("\\R")) {
                String line = rawLine.trim();
                if (!line.startsWith("array")) continue;
                Matcher sgM = FN_SYNC_GROUP_PATTERN.matcher(line);
                if (!sgM.matches()) continue;
                String sgName = sgM.group(1).trim();
                if (syncGroups.containsKey(sgName)) {
                    return "Invalid .fn script: duplicate sync group \"" + sgName + "\" in DELEGATE node #" + db.nodeId();
                }
                List<String> members = new ArrayList<>();
                for (String rawRef : sgM.group(2).split(",")) {
                    String trimmed = rawRef.trim();
                    if (!trimmed.isEmpty()) members.add(trimmed);
                }
                if (members.isEmpty()) {
                    return "Invalid .fn script: sync group \"" + sgName + "\" in DELEGATE node #" + db.nodeId() + " cannot be empty";
                }

                String baseSpanKey = null;
                String baseRef = null;
                for (String memberRef : members) {
                    Matcher cm = FN_CROSS_VAR_PATTERN.matcher(memberRef);
                    if (!cm.matches()) {
                        return "Invalid .fn script: sync group \"" + sgName + "\" in DELEGATE node #" + db.nodeId()
                                + " has invalid member \"" + memberRef + "\" (expected $<nodeId>$<varName>)";
                    }
                    int tId = Integer.parseInt(cm.group(1));
                    String tVar = cm.group(2);
                    if (!seenIds.contains(tId) || delegateIds.contains(tId)) {
                        return "Invalid .fn script: sync group \"" + sgName + "\" references unknown or DELEGATE node #" + tId;
                    }
                    if (streamIds.contains(tId)) {
                        String spanKey = "stream";
                        if (baseSpanKey == null) {
                            baseSpanKey = spanKey;
                            baseRef = memberRef;
                        } else if (!baseSpanKey.equals(spanKey)) {
                            return "Invalid .fn script: sync group \"" + sgName + "\" mixes incompatible member types (" + baseRef + " vs " + memberRef + ")";
                        }
                        continue;
                    }
                    Map<String, FnVarDef> nodeVars = varsByNode.get(tId);
                    FnVarDef vDef = nodeVars != null ? nodeVars.get(tVar) : null;
                    if (vDef == null) {
                        return "Invalid .fn script: sync group \"" + sgName + "\" references missing variable \"" + memberRef + "\"";
                    }
                    if (!vDef.isGlobal()) {
                        return "Invalid .fn script: sync group \"" + sgName + "\" member \"" + memberRef + "\" must be declared global";
                    }

                    String spanKey = null;
                    for (FnElemDef el : elementsByNode.getOrDefault(tId, List.of())) {
                        if (tVar.equals(el.valueVar()) && !tVar.equals(el.forceVar())) {
                            return "Invalid .fn script: sync group \"" + sgName + "\" must use force variable \""
                                    + el.forceVar() + "\" instead of programmable variable \"" + memberRef + "\"";
                        }
                        if (tVar.equals(el.forceVar())) {
                            if ("list".equals(el.elType())) {
                                FnVarDef listValDef = nodeVars.get(el.listValuesVar());
                                spanKey = "list_force:" + normalizeSpanFromArrayValue(listValDef != null ? listValDef.value() : "");
                            } else {
                                spanKey = el.elType() + "_force";
                            }
                            break;
                        }
                    }
                    if (spanKey == null) {
                        spanKey = "var:" + vDef.type();
                    }
                    if (baseSpanKey == null) {
                        baseSpanKey = spanKey;
                        baseRef = memberRef;
                    } else if (!baseSpanKey.equals(spanKey)) {
                        return "Invalid .fn script: sync group \"" + sgName + "\" mixes incompatible types or list spans (" + baseRef + " vs " + memberRef + ")";
                    }
                }
                syncGroups.put(sgName, members);
            }

            for (String rawLine : db.readingBlock().split("\\R")) {
                String line = rawLine.trim();
                if (line.isEmpty()) continue;
                String stripped = line.replaceAll("\"[^\"]*\"", "").trim().replaceAll("\\s+", " ");
                Matcher arrM = Pattern.compile("^array\\s*\\[([^\\]]*)\\]\\s*$").matcher(stripped);
                if (arrM.matches()) {
                    List<String> members = new ArrayList<>();
                    for (String rawItem : arrM.group(1).split(",")) {
                        String tok = rawItem.trim();
                        if (!tok.isEmpty()) members.add(tok);
                    }
                    if (members.isEmpty()) {
                        return "Invalid .fn script: DELEGATE node #" + db.nodeId() + " <reading> group cannot be empty";
                    }
                    for (String memberRef : members) {
                        Matcher cm = FN_CROSS_VAR_PATTERN.matcher(memberRef);
                        if (!cm.matches()) {
                            return "Invalid .fn script: DELEGATE node #" + db.nodeId()
                                    + " <reading> group has invalid member \"" + memberRef + "\" (expected $<nodeId>$<varName>)";
                        }
                        int tId = Integer.parseInt(cm.group(1));
                        String tVar = cm.group(2);
                        if (!seenIds.contains(tId) || delegateIds.contains(tId)) {
                            return "Invalid .fn script: DELEGATE node #" + db.nodeId()
                                    + " <reading> group references unknown or DELEGATE node #" + tId;
                        }
                        if (!streamIds.contains(tId)) {
                            Map<String, FnVarDef> nodeVars = varsByNode.get(tId);
                            if (nodeVars == null || !nodeVars.containsKey(tVar)) {
                                return "Invalid .fn script: DELEGATE node #" + db.nodeId()
                                        + " <reading> group references missing variable \"" + memberRef + "\"";
                            }
                        }
                    }
                }
            }

            for (String rawLine : db.writingBlock().split("\\R")) {
                String line = rawLine.trim();
                if (line.isEmpty()) continue;
                String stripped = line.replaceAll("\"[^\"]*\"", "").trim().replaceAll("\\s+", " ");
                Matcher arrM = Pattern.compile("^array\\s*\\[([^\\]]*)\\]\\s*$").matcher(stripped);
                if (arrM.matches()) {
                    for (String rawItem : arrM.group(1).split(",")) {
                        String tok = rawItem.trim();
                        if (tok.matches("^\\$[a-zA-Z0-9_]+$") && !syncGroups.containsKey(tok)) {
                            return "Invalid .fn script: DELEGATE node #" + db.nodeId()
                                    + " <writing> references undefined sync group \"" + tok + "\"";
                        }
                    }
                    continue;
                }
                String[] parts = stripped.split(" ");
                String singleRef = parts.length >= 2 ? parts[1].trim() : (parts.length == 1 ? parts[0].trim() : "");
                if (singleRef.matches("^\\$[a-zA-Z0-9_]+$") && !syncGroups.containsKey(singleRef)) {
                    return "Invalid .fn script: DELEGATE node #" + db.nodeId()
                            + " <writing> references undefined sync group \"" + singleRef + "\"";
                }
            }
        }
        return null;
    }

    @PostMapping("/scripts/save")
    public ResponseEntity<Map<String, Object>> saveScript(@RequestBody Map<String, Object> body) {
        if (body == null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request body is required"));
        }
        String rawName = body.get("fileName") == null ? "" : String.valueOf(body.get("fileName"));
        String fileName = sanitizeFileName(rawName);
        if (fileName == null || !fileName.toLowerCase().endsWith(".fn")) {
            return ResponseEntity.badRequest().body(Map.of(
                    "ok", false,
                    "error", "Invalid script filename (must end with .fn)"
            ));
        }
        String content = body.get("content") == null ? "" : String.valueOf(body.get("content"));
        String validationError = validateFnScriptContent(content);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", validationError));
        }
        boolean skipAauRestart = body.get("skipAauRestart") != null
                && Boolean.parseBoolean(String.valueOf(body.get("skipAauRestart")));
        try {
            Path dir = getScriptsDir();
            Path target = dir.resolve(fileName).normalize();
            if (!target.startsWith(dir)) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Invalid file path"));
            }
            String previousContent = Files.isRegularFile(target) ? Files.readString(target, StandardCharsets.UTF_8) : "";
            Files.writeString(target, content, StandardCharsets.UTF_8);
            if ("working.fn".equalsIgnoreCase(fileName)) {
                Path scriptFn = dir.resolve("script.fn").normalize();
                if (Files.isRegularFile(scriptFn)) {
                    Files.writeString(scriptFn, content, StandardCharsets.UTF_8);
                }
            } else if ("script.fn".equalsIgnoreCase(fileName)) {
                Path workingFn = dir.resolve("working.fn").normalize();
                if (Files.isRegularFile(workingFn)) {
                    Files.writeString(workingFn, content, StandardCharsets.UTF_8);
                }
            }
            if (streamerController != null && ("working.fn".equalsIgnoreCase(fileName) || "script.fn".equalsIgnoreCase(fileName))) {
                streamerController.syncAllStreamsIfConnected();
            }

            boolean isRemoteAau = aauConfigController != null && aauConfigController.isRemoteAau();
            boolean isLocalRunning = aauConfigController != null && aauConfigController.isLocalAauRunning();
            boolean isOperational = aauConfigController != null
                    ? aauConfigController.isOperationalScriptName(fileName)
                    : ("working.fn".equalsIgnoreCase(fileName) || "script.fn".equalsIgnoreCase(fileName));

            boolean localRestarted = false;
            boolean remoteRestartRequired = false;
            if (!skipAauRestart && isOperational) {
                if (!isRemoteAau && isLocalRunning) {
                    localRestarted = aauConfigController.restartLocalAauIfRunning();
                    isLocalRunning = aauConfigController.isLocalAauRunning();
                } else if (isRemoteAau) {
                    remoteRestartRequired = true;
                }
            }

            mirrorToFullConfiguration();
            if (monitorService != null) {
                jakarta.servlet.http.HttpServletRequest req = MonitorService.currentRequest();
                String actor = monitorService.resolveAdminActor(req);
                String src = req == null ? "SYSTEM" : MonitorService.detectAdminSource(req);
                monitorService.diffAndRecordNodeChanges(fileName, previousContent, content, actor, src, req);
                monitorService.recordEvent("Script Saved", actor,
                        "file=" + fileName + ", chars=" + content.length() + ", operational=" + isOperational,
                        src, req);
            }
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("ok", true);
            resp.put("fileName", fileName);
            resp.put("path", "AAU/script/" + fileName);
            resp.put("operationalScript", isOperational);
            resp.put("remoteAau", isRemoteAau);
            resp.put("localAauRunning", isLocalRunning);
            resp.put("localAauRestarted", localRestarted);
            resp.put("remoteAauRestartRequired", remoteRestartRequired);
            return ResponseEntity.ok(resp);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("ok", false, "error", e.getMessage()));
        }
    }

    private static final String PYTHON_AAU_LIVE_PUSH_SCRIPT = """
import glob, json, os, ssl, sys, threading, time
from pathlib import Path

extra_site = (
    glob.glob(os.path.expanduser("~/.local/lib/python*/site-packages"))
    + glob.glob(os.path.expanduser("~/.var/app/*/data/python/lib/python*/site-packages"))
)
for p in extra_site:
    if p not in sys.path:
        sys.path.insert(0, p)

import paho.mqtt.client as mqttClient

payload = json.loads(sys.stdin.read())
root = Path(payload["projectRoot"])
commands = payload.get("commands") or []
reply_timeout = float(payload.get("timeoutSeconds") or 2.0)

def parse_kv_file(path):
    out = {}
    if not path.is_file():
        return out
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        v = v.strip()
        if len(v) >= 2 and v.startswith('"') and v.endswith('"'):
            v = v[1:-1]
        out[k] = v
    return out

def resolve_broker_config():
    shared_ca = root / "SHARED" / "ca.crt"
    candidates = []

    # 1. AAU/configuration.conf
    aau_cfg = parse_kv_file(root / "AAU" / "configuration.conf")
    if aau_cfg.get("address") and aau_cfg.get("password"):
        ca_raw = aau_cfg.get("certificate", "")
        ca_path = (root / "AAU" / ca_raw).resolve() if ca_raw and not os.path.isabs(ca_raw) else Path(ca_raw) if ca_raw else shared_ca
        if not ca_path.is_file() and shared_ca.is_file():
            ca_path = shared_ca
        candidates.append({
            "host": aau_cfg.get("address", "127.0.0.1"),
            "port": int(aau_cfg.get("port", "8883") or 8883),
            "user": aau_cfg.get("user", "admin"),
            "password": aau_cfg.get("password", ""),
            "ca": str(ca_path),
        })

    # 2. mqtt-monitor/mqtt.conf
    mon_cfg = parse_kv_file(root / "UI" / "forge-node" / "src" / "main" / "resources" / "static" / "mqtt-monitor" / "mqtt.conf")
    if mon_cfg.get("ip") and mon_cfg.get("password"):
        ca_raw = mon_cfg.get("ca_cert_path", "")
        ca_path = Path(ca_raw) if ca_raw else shared_ca
        if not ca_path.is_file() and shared_ca.is_file():
            ca_path = shared_ca
        candidates.append({
            "host": mon_cfg.get("ip", "127.0.0.1"),
            "port": int(mon_cfg.get("port", "8883") or 8883),
            "user": mon_cfg.get("username", "admin"),
            "password": mon_cfg.get("password", ""),
            "ca": str(ca_path),
        })

    # 3. AU configuration
    au_cfg = parse_kv_file(root / "AAU" / "script" / "au configuration" / "au-configuration.conf")
    if au_cfg.get("address") and au_cfg.get("password"):
        ca_raw = au_cfg.get("ca", "")
        ca_path = (root / "AAU" / "script" / "au configuration" / ca_raw).resolve() if ca_raw and not os.path.isabs(ca_raw) else Path(ca_raw) if ca_raw else shared_ca
        if not ca_path.is_file() and shared_ca.is_file():
            ca_path = shared_ca
        candidates.append({
            "host": au_cfg.get("address", "127.0.0.1"),
            "port": int(au_cfg.get("port", "8883") or 8883),
            "user": au_cfg.get("user", "admin"),
            "password": au_cfg.get("password", ""),
            "ca": str(ca_path),
        })

    # 4. Local MQTT configuration (helpers/heplers)
    for hdir in ("helpers", "heplers"):
        l_cfg = parse_kv_file(root / hdir / "mqtt-configuration.conf")
        users_raw = l_cfg.get("users", "").strip().lstrip("[").rstrip("]")
        admin_pw = ""
        for part in users_raw.split(","):
            if "=" in part:
                u, p = part.split("=", 1)
                if u.strip() == "admin":
                    admin_pw = p.strip()
                    break
        if admin_pw:
            ca_raw = l_cfg.get("ca.crt", "")
            ca_path = Path(ca_raw) if ca_raw else shared_ca
            if not ca_path.is_file() and shared_ca.is_file():
                ca_path = shared_ca
            candidates.append({
                "host": "127.0.0.1",
                "port": int(l_cfg.get("port", "8883") or 8883),
                "user": "admin",
                "password": admin_pw,
                "ca": str(ca_path),
            })

    return candidates

candidates = resolve_broker_config()
if not candidates:
    print(json.dumps({"ok": False, "error": "No MQTT broker credentials configured (configure AAU, MQTT Monitor, or Local MQTT first)."}))
    sys.exit(0)

resp_event = threading.Event()
latest_response = {"text": ""}
conn_event = threading.Event()
conn_rc = {"rc": -1}

def on_connect(client, userdata, flags, rc):
    conn_rc["rc"] = rc
    if rc == 0:
        client.subscribe("admin")
    conn_event.set()

def on_message(client, userdata, msg):
    try:
        txt = msg.payload.decode("utf-8", errors="replace").strip()
        if txt.startswith("--response--") or txt == "--no result--" or txt == "--message not properly formated--":
            latest_response["text"] = txt
            resp_event.set()
    except Exception:
        pass

connected_client = None
last_err = ""
for cfg in candidates:
    if not os.path.isfile(cfg["ca"]):
        last_err = f"CA certificate not found at {cfg['ca']}"
        continue
    try:
        conn_event.clear()
        conn_rc["rc"] = -1
        client = mqttClient.Client()
        client.on_connect = on_connect
        client.on_message = on_message
        ctx = ssl._create_unverified_context()
        ctx.load_verify_locations(cafile=cfg["ca"])
        client.tls_set_context(ctx)
        client.tls_insecure_set(True)
        client.username_pw_set(cfg["user"], cfg["password"])
        client.connect(cfg["host"], cfg["port"], keepalive=15)
        client.loop_start()
        if conn_event.wait(3.0) and conn_rc["rc"] == 0:
            connected_client = client
            break
        client.loop_stop()
        client.disconnect()
        last_err = f"Connection to {cfg['host']}:{cfg['port']} returned code {conn_rc['rc']}"
    except Exception as e:
        last_err = str(e)

if connected_client is None:
    print(json.dumps({"ok": False, "error": f"Could not connect to MQTT broker to reach AAU: {last_err}"}))
    sys.exit(0)

time.sleep(0.15)
results = []
applied_count = 0
aau_responded = False
restarted = False

for cmd in commands:
    resp_event.clear()
    latest_response["text"] = ""
    connected_client.publish("admin", cmd)
    got_reply = resp_event.wait(reply_timeout)
    raw_reply = latest_response["text"] if got_reply else ""
    clean_reply = raw_reply.replace("--response--", "").replace("--end response--", "").strip()
    if got_reply:
        aau_responded = True
    is_updated = ("UPDATED" in clean_reply)
    is_restarted = ("RESTARTING" in clean_reply)
    if is_updated:
        applied_count += 1
    if is_restarted:
        restarted = True
    results.append({
        "command": cmd,
        "responded": got_reply,
        "response": clean_reply if got_reply else f"Published (no AAU reply within {reply_timeout:.1f}s)",
        "updated": is_updated,
        "restarted": is_restarted,
    })

connected_client.loop_stop()
connected_client.disconnect()

print(json.dumps({
    "ok": True,
    "totalCount": len(commands),
    "appliedCount": applied_count,
    "aauResponded": aau_responded,
    "restarted": restarted,
    "results": results,
}))
""";

    @PostMapping("/scripts/apply-live-changes")
    public ResponseEntity<Map<String, Object>> applyLiveChangesToAau(@RequestBody Map<String, Object> body) {
        if (body == null || !(body.get("commands") instanceof List<?> rawList)) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "A 'commands' array is required"));
        }
        List<String> commands = new ArrayList<>();
        for (Object item : rawList) {
            if (item != null) {
                String cmd = String.valueOf(item).trim();
                if (!cmd.isEmpty()) {
                    commands.add(cmd);
                }
            }
        }
        if (commands.isEmpty()) {
            return ResponseEntity.ok(Map.of(
                    "ok", true,
                    "totalCount", 0,
                    "appliedCount", 0,
                    "aauResponded", false,
                    "results", List.of()
            ));
        }
        Map<String, Object> parsed = publishAdminCommands(commands, 2.0);
        int code = parsed.containsKey("_httpStatus") ? ((Number) parsed.remove("_httpStatus")).intValue() : 200;
        if (monitorService != null && code < 400) {
            String summary = commands.size() == 1 ? commands.get(0) : (commands.size() + " commands");
            monitorService.recordAdminAction("Live Admin Command Applied", summary);
        }
        return ResponseEntity.status(code).body(parsed);
    }

    Map<String, Object> publishAdminCommands(List<String> commands, double timeoutSeconds) {
        try {
            Path root = resolveProjectRoot();
            ProcessBuilder pb = new ProcessBuilder("python3", "-c", PYTHON_AAU_LIVE_PUSH_SCRIPT);
            pb.directory(root.toFile());
            pb.redirectErrorStream(true);
            Process proc = pb.start();

            StringBuilder jsonIn = new StringBuilder();
            jsonIn.append("{\"projectRoot\":\"").append(escapeJsonString(root.toString()))
                    .append("\",\"timeoutSeconds\":").append(timeoutSeconds)
                    .append(",\"commands\":[");
            for (int i = 0; i < commands.size(); i++) {
                if (i > 0) jsonIn.append(",");
                jsonIn.append("\"").append(escapeJsonString(commands.get(i))).append("\"");
            }
            jsonIn.append("]}");

            try (OutputStream os = proc.getOutputStream()) {
                os.write(jsonIn.toString().getBytes(StandardCharsets.UTF_8));
                os.flush();
            }

            String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            boolean finished = proc.waitFor(20, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "Timed out while contacting AAU over MQTT admin");
                err.put("_httpStatus", 504);
                return err;
            }

            String jsonLine = null;
            String[] lines = out.split("\\R");
            for (int i = lines.length - 1; i >= 0; i--) {
                String trimmed = lines[i].trim();
                if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                    jsonLine = trimmed;
                    break;
                }
            }
            if (jsonLine == null) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "Invalid response from AAU admin helper: " + out);
                err.put("_httpStatus", 500);
                return err;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = new tools.jackson.databind.ObjectMapper().readValue(jsonLine, LinkedHashMap.class);
            return parsed;
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", "Failed to dispatch changes to AAU: " + e.getMessage());
            err.put("_httpStatus", 500);
            return err;
        }
    }

    private static String escapeJsonString(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
