/**
 * Forge Node Studio — Interactive Application Logic
 */

const STORAGE_KEY = "forge_node_studio_script_v1";
const STORAGE_FILENAME_KEY = "forge_node_studio_filename_v1";
const STORAGE_DIRTY_KEY = "forge_node_studio_dirty_v1";

let appState = {
  model: { nodes: [] },
  baselineModel: null,
  currentCode: "",
  pendingLiveChanges: [],
  selectedNodeIdx: 0, // array index in model.nodes
  activeSectionTab: "all", // 'all' | 'variables' | 'sensors' | 'elements' | 'programs'
  fileName: "script.fn",
  defaultScript: "",
  fileHandle: null,
  isDirty: false,
  nodeFilter: "",
  quickVarCallback: null,
  autoAddVarsSensors: true,
  autoAddVarsElements: true,
  autoAddVarsPrograms: true,
  streamerStatus: {
    connected: false,
    streamerUrl: "",
    attachedIndices: [],
    streamNodes: [],
  },
};

// DOM References
const elNodeCount = document.getElementById("nodeCount");
const elNodeList = document.getElementById("nodeList");
const elNodeSearchInput = document.getElementById("nodeSearchInput");
const elTopologyCanvas = document.getElementById("topologyCanvas");
const elEditorWorkspace = document.getElementById("editorWorkspace");
const elCodeTextarea = document.getElementById("codeTextarea");
const elLineNumbers = document.getElementById("lineNumbers");
const elCodeStats = document.getElementById("codeStats");
const elDiagnosticsList = document.getElementById("diagnosticsList");
const elDiagCount = document.getElementById("diagCount");
const elValidationBadge = document.getElementById("validationBadge");
const elCurrentFileName = document.getElementById("currentFileName");
const elStatusDot = document.getElementById("statusDot");
const elChkAutoSyncCode = document.getElementById("chkAutoSyncCode");
const elFileInput = document.getElementById("fileInput");

function isFnFileName(name) {
  return typeof name === "string" && name.trim().toLowerCase().endsWith(".fn");
}

function updateDefaultScriptButton() {
  const btn = document.getElementById("btnSetDefaultScript");
  const lbl = document.getElementById("setDefaultScriptBtnLabel");
  if (!btn || !lbl) return;
  const isDefault = Boolean(appState.defaultScript && appState.fileName === appState.defaultScript && !appState.isDirty);
  lbl.textContent = isDefault ? "Default Script" : "Set Default";
  btn.classList.toggle("btn-default-active", isDefault);
  const tip = isDefault
    ? `Default Script: ${appState.defaultScript} (AAU/script/default-script.conf)`
    : (appState.defaultScript
      ? `Set as Default Script (current default: ${appState.defaultScript})`
      : "Set as Default Script (AAU/script/default-script.conf)");
  btn.setAttribute("data-tooltip", tip);
  btn.setAttribute("aria-label", tip);
}

// Initialize Studio
async function initApp() {
  const savedScript = localStorage.getItem(STORAGE_KEY);
  const savedFileName = localStorage.getItem(STORAGE_FILENAME_KEY);
  const hasUnsavedDraft = localStorage.getItem(STORAGE_DIRTY_KEY) === "1";

  let initialScript = savedScript && savedScript.trim().length > 0 ? savedScript : SAMPLE_FN_SCRIPT;
  let initialFileName = isFnFileName(savedFileName) ? savedFileName.trim() : "script.fn";
  let initialDirty = hasUnsavedDraft && Boolean(savedScript && savedScript.trim().length > 0);

  try {
    const res = await fetch("/api/working-fn", { cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      if (data.defaultScript) {
        appState.defaultScript = String(data.defaultScript).trim();
        if (!initialDirty && data.content && data.content.trim().length > 0) {
          initialScript = data.content;
          initialFileName = appState.defaultScript;
        }
      }
    }
  } catch (_) {}

  appState.fileName = initialFileName;
  appState.model = parseFnScript(initialScript);
  appState.currentCode = initialScript;
  appState.baselineModel = JSON.parse(JSON.stringify(appState.model));
  appState.selectedNodeIdx = 0;
  appState.isDirty = initialDirty;

  bindTopbarEvents();
  bindCodePanelEvents();
  bindQuickVarModalEvents();
  bindAauLiveDiffModalEvents();
  bindMqttSyncUsersModalEvents();
  bindRemoteAauRestartModalEvents();
  renderAll(true);
  if (typeof EventSource === "function") {
    connectStudioHubStream();
    window.addEventListener("pageshow", () => {
      if (!document.hidden) connectStudioHubStream();
    });
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) {
        closeStudioHubStream();
      } else {
        connectStudioHubStream();
      }
    });
    window.addEventListener("beforeunload", closeStudioHubStream);
  } else {
    await refreshStudioStreamerStatus();
    window.addEventListener("pageshow", refreshStudioStreamerStatus);
    document.addEventListener("visibilitychange", () => {
      if (!document.hidden) refreshStudioStreamerStatus();
    });
    setInterval(() => {
      if (!document.hidden) refreshStudioStreamerStatus();
    }, 4000);
  }
}

function isStreamNodeConnected(node) {
  if (!node || node.type !== "STREAM") return false;
  if (!appState.streamerStatus || !appState.streamerStatus.connected) return false;
  const attached = Array.isArray(appState.streamerStatus.attachedIndices)
    ? appState.streamerStatus.attachedIndices.map((x) => Number(x))
    : [];
  return attached.includes(Number(node.index));
}

function renderStudioStreamerBannerHtml(node) {
  if (!node || node.type !== "STREAM") return "";
  const isConn = isStreamNodeConnected(node);
  const url = escapeHtml(appState.streamerStatus?.streamerUrl || "fn-streamer");
  if (isConn) {
    return `
      <div class="stream-state-banner connected" id="streamWorkspaceBanner" style="margin-bottom:12px;">
        <span>🎥 <strong>STREAM CONNECTED</strong> — Node <code>#${escapeHtml(node.index)} (${escapeHtml(node.topic)})</code> is active on <code>${url}</code>.</span>
        <span class="stream-node-badge connected">● CONNECTED</span>
      </div>
    `;
  }
  const reason = appState.streamerStatus?.connected
    ? "fn-streamer is connected, but this node is not yet in saved AAU/script/working.fn (save as default to auto-connect)."
    : "fn-streamer is currently disconnected. Connect Streamer on Main Hub to automatically connect all [STREAM] nodes.";
  return `
    <div class="stream-state-banner disconnected" id="streamWorkspaceBanner" style="margin-bottom:12px;">
      <span>🔴 <strong>STREAM DISCONNECTED</strong> — ${escapeHtml(reason)}</span>
      <a href="/index.html#streamerSegment" class="btn btn-xs btn-secondary" style="text-decoration:none;">🔌 Open Main Hub</a>
    </div>
  `;
}

function updateStudioStreamerPill() {
  const pill = document.getElementById("studioStreamerPill");
  const lbl = document.getElementById("studioStreamerLabel");
  if (!pill || !lbl) return;
  const st = appState.streamerStatus || {};
  const isConn = Boolean(st.connected);
  const streamCount = (appState.model?.nodes || []).filter((n) => n.type === "STREAM").length;
  const attachedCount = Array.isArray(st.attachedIndices) ? st.attachedIndices.length : 0;
  pill.classList.toggle("connected", isConn);
  pill.classList.toggle("disconnected", !isConn);
  if (isConn) {
    lbl.textContent = streamCount > 0
      ? `🎥 Streamer: Connected (${attachedCount}/${streamCount} live)`
      : "🎥 Streamer: Connected (0 streams)";
  } else {
    lbl.textContent = streamCount > 0
      ? `🎥 Streamer: Disconnected (${streamCount} offline)`
      : "🎥 Streamer: Disconnected";
  }
}

let studioHubEventSource = null;
let studioHubReconnectTimer = null;

function applyStudioStreamerData(data) {
  if (!data || typeof data !== "object") return;
  const prevJson = JSON.stringify(appState.streamerStatus);
  appState.streamerStatus = {
    connected: Boolean(data.connected),
    streamerUrl: data.streamerUrl || "",
    attachedIndices: Array.isArray(data.attachedIndices) ? data.attachedIndices : [],
    streamNodes: Array.isArray(data.streamNodes) ? data.streamNodes : [],
  };
  updateStudioStreamerPill();
  if (prevJson !== JSON.stringify(appState.streamerStatus)) {
    renderSidebarNodes();
    const activeNode = appState.model?.nodes?.[appState.selectedNodeIdx];
    const existingBanner = document.getElementById("streamWorkspaceBanner");
    if (activeNode && activeNode.type === "STREAM" && existingBanner) {
      existingBanner.outerHTML = renderStudioStreamerBannerHtml(activeNode);
    }
  }
}

function closeStudioHubStream() {
  if (studioHubReconnectTimer) {
    clearTimeout(studioHubReconnectTimer);
    studioHubReconnectTimer = null;
  }
  if (studioHubEventSource) {
    try {
      studioHubEventSource.close();
    } catch (_) {}
    studioHubEventSource = null;
  }
}

function connectStudioHubStream() {
  if (studioHubEventSource || typeof EventSource !== "function" || document.hidden) return;
  let es;
  try {
    es = new EventSource("/api/system/hub/stream?includeResources=0&includeConfig=0");
  } catch (_) {
    refreshStudioStreamerStatus();
    return;
  }
  studioHubEventSource = es;
  const onHub = (e) => {
    if (studioHubEventSource !== es) return;
    try {
      const payload = JSON.parse(e.data || "{}");
      if (payload && payload.streamer) {
        applyStudioStreamerData(payload.streamer);
      }
    } catch (_) {}
  };
  es.addEventListener("snapshot", onHub);
  es.addEventListener("status", onHub);
  es.onerror = () => {
    if (studioHubEventSource !== es) return;
    if (es.readyState === EventSource.CLOSED) {
      closeStudioHubStream();
      if (!document.hidden && !studioHubReconnectTimer) {
        studioHubReconnectTimer = setTimeout(() => {
          studioHubReconnectTimer = null;
          if (!document.hidden) connectStudioHubStream();
        }, 5000);
      }
    }
  };
}

async function refreshStudioStreamerStatus() {
  try {
    const res = await fetch("/api/streamer/status", { cache: "no-store" });
    if (!res.ok) return;
    const data = await res.json();
    applyStudioStreamerData(data);
  } catch (_) {}
}

function showToast(msg) {
  const container = document.getElementById("toastContainer");
  const toast = document.createElement("div");
  toast.className = "toast";
  toast.textContent = msg;
  container.appendChild(toast);
  setTimeout(() => {
    toast.remove();
  }, 2600);
}

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

// Render Everything
function renderAll(updateCodeFromModel = true) {
  if (appState.selectedNodeIdx >= appState.model.nodes.length) {
    appState.selectedNodeIdx = Math.max(0, appState.model.nodes.length - 1);
  }

  elCurrentFileName.textContent = appState.fileName;
  elStatusDot.className = "status-dot" + (appState.isDirty ? " dirty" : "");
  updateDefaultScriptButton();
  updateStudioStreamerPill();

  renderSidebarNodes();
  renderTopology();
  renderWorkspace();

  if (updateCodeFromModel) {
    const code = serializeFnScript(appState.model);
    appState.currentCode = code;
    if (elCodeTextarea) {
      elCodeTextarea.value = code;
      updateCodeLineNumbers();
    }
    localStorage.setItem(STORAGE_KEY, code);
    localStorage.setItem(STORAGE_FILENAME_KEY, appState.fileName);
    localStorage.setItem(STORAGE_DIRTY_KEY, appState.isDirty ? "1" : "0");
  }

  renderDiagnostics();
}

function markDirtyAndSync() {
  appState.isDirty = true;
  renderAll(true);
}

// Sidebar Node List
function renderSidebarNodes() {
  const nodes = appState.model.nodes;
  elNodeCount.textContent = nodes.length;
  elNodeList.innerHTML = "";

  const q = appState.nodeFilter.trim().toLowerCase();

  nodes.forEach((node, idx) => {
    const matchText = `${node.index} ${node.name} ${node.topic} ${node.type}`.toLowerCase();
    if (q && !matchText.includes(q)) return;

    const item = document.createElement("div");
    item.className = "node-item" + (idx === appState.selectedNodeIdx ? " active" : "");
    const metaRight =
      node.type === "STREAM"
        ? (() => {
            const live = isStreamNodeConnected(node);
            return `<span class="stream-node-badge ${live ? "connected" : "disconnected"}">${live ? "● CONNECTED" : "○ DISCONNECTED"}</span>`;
          })()
        : node.type === "DELEGATE"
        ? `epoh: ${escapeHtml(node.meta?.epoh ?? 3)}s · ${(node.delegateReading || []).length}r · ${(node.delegateWriting || []).length}w`
        : `${node.variables.length}v · ${node.sensors.length}s · ${node.elements.length}e · ${node.programs.length}p`;
    item.innerHTML = `
      <div class="node-item-top">
        <div class="node-id-name">
          <span class="node-idx-badge">#${escapeHtml(node.index)}</span>
          <span>${node.type === "STREAM" ? "🎥 " : ""}${escapeHtml(node.name)}</span>
        </div>
        <span class="role-badge role-${escapeHtml(node.type)}">${escapeHtml(node.type)}</span>
      </div>
      <div class="node-item-meta">
        <span>topic: "${escapeHtml(node.topic)}"</span>
        <span>${metaRight}</span>
      </div>
    `;
    item.addEventListener("click", () => {
      appState.selectedNodeIdx = idx;
      renderAll(false);
    });
    elNodeList.appendChild(item);
  });
}

// Network Topology Mini-Panel
function renderTopology() {
  const nodes = appState.model.nodes;
  if (nodes.length === 0) {
    elTopologyCanvas.innerHTML = `<div class="empty-state">No nodes defined</div>`;
    return;
  }

  elTopologyCanvas.innerHTML = "";
  for (const n of nodes) {
    const row = document.createElement("div");
    row.className = "topo-row";
    const masterPart =
      n.meta.master !== null && n.meta.master !== ""
        ? `↑ master: #${n.meta.master}`
        : n.type === "BRIDGE"
        ? `↑ master: null (Bridge Superior · Direct MQTT)`
        : "";
    const slavesPart =
      n.meta.slaves && n.meta.slaves.length > 0
        ? `↓ slaves: [${n.meta.slaves.map((s) => "#" + s).join(", ")}]`
        : "";
    const mainEpPart =
      n.meta?.mainEpoch !== null && n.meta?.mainEpoch !== undefined && String(n.meta.mainEpoch).trim() !== ""
        ? `main_epoch=${n.meta.mainEpoch}s`
        : "";
    const links =
      n.type === "DELEGATE"
        ? `epoh=${n.meta?.epoh ?? 3}s  |  reading: ${(n.delegateReading || []).length} · writing: ${(n.delegateWriting || []).length}`
        : [masterPart, slavesPart, mainEpPart].filter(Boolean).join("  |  ") || "Standalone / Direct AAU";

    row.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;">
        <span><strong>#${escapeHtml(n.index)}</strong> ${escapeHtml(n.name)} <code style="color:var(--text-muted)">(${escapeHtml(n.topic)})</code></span>
        <span class="role-badge role-${escapeHtml(n.type)}">${escapeHtml(n.type)}</span>
      </div>
      <div class="topo-links">${escapeHtml(links)}</div>
    `;
    elTopologyCanvas.appendChild(row);
  }
}

// Center Workspace: Active Node Editor
function renderWorkspace() {
  const node = appState.model.nodes[appState.selectedNodeIdx];
  if (!node) {
    elEditorWorkspace.innerHTML = `
      <div class="empty-state" style="margin-top:40px;">
        <p style="font-size:14px;margin-bottom:10px;">No node selected or script is empty.</p>
        <button class="btn btn-primary" onclick="addNewNode()">＋ Create First Node</button>
      </div>
    `;
    return;
  }

  // Build datalist of variables for autocomplete in inputs
  const localVarNames = node.variables.map((v) => v.name);
  const crossNodeGlobalVars = [];
  for (const other of appState.model.nodes) {
    if (other.index !== node.index) {
      for (const v of other.variables) {
        if (v.isGlobal) {
          crossNodeGlobalVars.push(`$${other.index}${v.name}`);
        }
      }
    }
  }
  const allAutocompleteVars = [...localVarNames, ...crossNodeGlobalVars];

  const datalistHtml = `
    <datalist id="nodeVarsList">
      ${allAutocompleteVars.map((v) => `<option value="${escapeHtml(v)}"></option>`).join("")}
    </datalist>
    <datalist id="nodeVarsWithNullList">
      <option value="NULL"></option>
      ${allAutocompleteVars.map((v) => `<option value="${escapeHtml(v)}"></option>`).join("")}
    </datalist>
    <datalist id="nodeFunVarsList">
      ${node.variables
        .filter((v) => v.type === "fun")
        .map((v) => `<option value="${escapeHtml(v.name)}"></option>`)
        .join("")}
    </datalist>
  `;

  const isDelegate = node.type === "DELEGATE";
  const isStream = node.type === "STREAM";
  const showSection = (sec) => !isDelegate && !isStream && (appState.activeSectionTab === "all" || appState.activeSectionTab === sec);

  elEditorWorkspace.innerHTML = `
    ${datalistHtml}

    <!-- Node Toolbar -->
    <div class="node-toolbar">
      <div class="section-tabs">
        ${
          isStream
            ? `<button class="section-tab active" data-sec="all">Stream Configuration (&lt;meta&gt;)</button>`
            : isDelegate
            ? `<button class="section-tab active" data-sec="all">Delegate Configuration (&lt;meta&gt;, &lt;reading&gt; &amp; &lt;writing&gt;)</button>`
            : `
        <button class="section-tab ${appState.activeSectionTab === "all" ? "active" : ""}" data-sec="all">All Sections</button>
        <button class="section-tab ${appState.activeSectionTab === "variables" ? "active" : ""}" data-sec="variables">Variables (${node.variables.length})</button>
        <button class="section-tab ${appState.activeSectionTab === "sensors" ? "active" : ""}" data-sec="sensors">Sensors (${node.sensors.length})</button>
        <button class="section-tab ${appState.activeSectionTab === "elements" ? "active" : ""}" data-sec="elements">Elements (${node.elements.length})</button>
        <button class="section-tab ${appState.activeSectionTab === "programs" ? "active" : ""}" data-sec="programs">Programs (${node.programs.length})</button>
        `
        }
      </div>

      <div style="display:flex;gap:8px;">
        ${isDelegate || isStream ? "" : `<button type="button" class="btn btn-sm btn-secondary btn-icon-action" id="btnQuickAddVarModal" data-tooltip="Quick Variable" aria-label="Quick Variable"><span data-fn-icon="variable">＋</span></button>`}
        <button type="button" class="btn btn-sm btn-secondary btn-icon-action" id="btnDuplicateNode" data-tooltip="Duplicate Node" aria-label="Duplicate Node"><span data-fn-icon="copy">⧉</span></button>
        <button type="button" class="btn btn-sm btn-danger btn-icon-action" id="btnDeleteNode" data-tooltip="Delete Node" aria-label="Delete Node"><span data-fn-icon="trash">🗑</span></button>
      </div>
    </div>

    ${isStream ? renderStudioStreamerBannerHtml(node) : ""}

    <!-- Header & Meta Card -->
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">HEADER &amp; &lt;meta&gt;</span>
          <span class="card-title">Node #${escapeHtml(node.index)} — ${escapeHtml(node.name)}</span>
        </div>
        <span class="role-badge role-${escapeHtml(node.type)}">${escapeHtml(node.type)}</span>
      </div>
      <div class="card-body">
        <div class="header-grid">
          <div class="field-group">
            <label class="field-label">Node Index</label>
            <input type="number" min="1" class="input input-mono" id="inpNodeIndex" value="${escapeHtml(node.index)}" />
          </div>
          <div class="field-group">
            <label class="field-label">Human Name</label>
            <input type="text" class="input" id="inpNodeName" value="${escapeHtml(node.name)}" placeholder="e.g. First floor / Дневна соба" />
          </div>
          <div class="field-group">
            <label class="field-label">Machine Topic (Latin only, no spaces)</label>
            <input type="text" class="input input-mono" id="inpNodeTopic" value="${escapeHtml(node.topic)}" placeholder="e.g. 1f" />
          </div>
          <div class="field-group">
            <label class="field-label">Node Role</label>
            <select class="select input-mono" id="selNodeType">
              <option value="MASTER" ${node.type === "MASTER" ? "selected" : ""}>MASTER</option>
              <option value="SHUNT" ${node.type === "SHUNT" ? "selected" : ""}>SHUNT</option>
              <option value="BRIDGE" ${node.type === "BRIDGE" ? "selected" : ""}>BRIDGE</option>
              <option value="SLAVE" ${node.type === "SLAVE" ? "selected" : ""}>SLAVE</option>
              <option value="DELEGATE" ${node.type === "DELEGATE" ? "selected" : ""}>DELEGATE</option>
              <option value="STREAM" ${node.type === "STREAM" ? "selected" : ""}>STREAM</option>
            </select>
          </div>
        </div>

        ${
          isStream
            ? `
        <div class="meta-grid stream-meta-grid">
          <div class="field-group">
            <label class="field-label" for="inpMetaStreamUser">Stream Node User <span>(authenticates stream node to fn-streamer)</span></label>
            <input type="text" class="input input-mono input-sm" id="inpMetaStreamUser" value="${escapeHtml(node.meta?.streamUser ?? "")}" placeholder="e.g. cam_user" />
          </div>
          <div class="field-group">
            <label class="field-label" for="inpMetaStreamPass">Stream Node Password Hash <span>(SHA-256 hex)</span></label>
            <div style="display:flex;gap:6px;align-items:center;">
              <input type="text" class="input input-mono input-sm" id="inpMetaStreamPass" value="${escapeHtml(node.meta?.password ?? "")}" placeholder="64-char SHA-256 hex" style="flex:1;min-width:0;" />
              <button type="button" class="btn btn-secondary btn-sm" id="btnHashStreamPass" title="Convert a plain-text password to SHA-256 hash" style="white-space:nowrap;flex-shrink:0;">🔒 Hash Password</button>
            </div>
          </div>
        </div>
        `
            : isDelegate
            ? `
        <div class="meta-grid">
          <div class="field-group">
            <label class="field-label">Reading Interval <code>epoh</code> <span>(seconds between readings)</span></label>
            <input type="number" min="1" class="input input-mono input-sm" id="inpMetaEpoh" value="${escapeHtml(node.meta?.epoh ?? 3)}" placeholder="3" />
          </div>
          <div class="field-group" style="justify-content:center;">
            <label class="field-label">Delegate Read &amp; Write Protocol</label>
            <div style="font-size:12px;color:var(--text-muted);line-height:1.45;">
              Every <strong>${escapeHtml(node.meta?.epoh ?? 3)}s</strong>, the delegate node reads all <code>&lt;reading&gt;</code> and <code>&lt;writing&gt;</code> variables via <code>TL_&lt;nodeIdx&gt;_&lt;varName&gt;</code> → <code>RD_&lt;nodeIdx&gt;_&lt;value&gt;</code>. When a <code>&lt;writing&gt;</code> variable is modified on the delegate node, it immediately sends <code>RI_&lt;nodeIdx&gt;_&lt;varName&gt;_&lt;value&gt;</code>.
            </div>
          </div>
        </div>
        <div style="margin-top:12px;border-top:1px dashed var(--border);padding-top:10px;">
          <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:6px;">
            <span class="field-label" style="margin:0;">👥 Authorized Users <span>(serialized as <code>user "&lt;username&gt;" "&lt;sha256_hex&gt;"</code>)</span></span>
            <button type="button" class="btn btn-secondary btn-xs" id="btnAddDelegateExtraUser">＋ Add User</button>
          </div>
          <div id="delExtraUsersList" style="display:flex;flex-direction:column;gap:6px;">
            ${(() => {
              const rows = Array.isArray(node.meta?.users) ? [...node.meta.users] : [];
              const legU = String(node.meta?.username ?? "").trim();
              if (legU && !rows.some((r) => r?.username === legU)) {
                rows.unshift({ username: legU, password: String(node.meta?.password ?? "").trim() });
              }
              if (rows.length === 0) {
                return '<div style="font-size:12px;color:var(--text-muted);">No users configured yet. Click "+ Add User" to add a user with a 64-char SHA-256 hash.</div>';
              }
              return rows.map((du, uidx) => `
              <div style="display:grid;grid-template-columns:minmax(160px,1fr) minmax(240px,1.5fr) auto auto;gap:6px;align-items:center;">
                <input type="text" class="input input-mono input-sm inp-del-extra-user" data-uidx="${uidx}" value="${escapeHtml(du.username || "")}" placeholder="username" />
                <input type="text" class="input input-mono input-sm inp-del-extra-pass" data-uidx="${uidx}" value="${escapeHtml(du.password || "")}" placeholder="64-char SHA-256 hex" />
                <button type="button" class="btn btn-secondary btn-xs btn-hash-del-extra" data-uidx="${uidx}" title="Hash plaintext password into SHA-256 hex">🔒 Hash</button>
                <button type="button" class="btn btn-danger btn-xs btn-rm-del-extra" data-uidx="${uidx}" title="Remove user">✕</button>
              </div>
            `).join("");
            })()}
          </div>
        </div>
        `
            : `
        <div class="meta-grid">
          <div class="field-group">
            <label class="field-label">
              <span>Master Node ID <span>(${node.type === "BRIDGE" ? "leave empty for <code>master = null</code> / Bridge Superior" : "optional"})</span></span>
            </label>
            <input type="number" min="1" class="input input-mono input-sm" id="inpMetaMaster" value="${node.meta.master !== null ? escapeHtml(node.meta.master) : ""}" placeholder="${node.type === "BRIDGE" ? "null (Bridge Superior — Direct MQTT)" : "None"}" />
          </div>
          <div class="field-group">
            <label class="field-label">
              <span>Main Epoch <code>main_epoch</code> <span>(sec, overrides sensor epochs, e.g. 0.02)</span></span>
            </label>
            <input type="number" step="any" min="0.001" class="input input-mono input-sm" id="inpMetaMainEpoch" value="${node.meta?.mainEpoch !== null && node.meta?.mainEpoch !== undefined ? escapeHtml(node.meta.mainEpoch) : ""}" placeholder="Auto (shortest sensor / program)" title="Optional per-node epoch in seconds (e.g. 0.02 for 20 ms). Overrides sensor epochs on this node." />
          </div>
          <div class="field-group" style="grid-column: 1 / -1;">
            <label class="field-label">
              <span>Slaves Array <code>[id, id, ...]</code></span>
              <span style="font-weight:400;color:var(--text-dim)">Click chips to toggle or edit comma list</span>
            </label>
            <input type="text" class="input input-mono input-sm" id="inpMetaSlaves" value="${escapeHtml((node.meta.slaves || []).join(", "))}" placeholder="e.g. 2, 3, 4, 5" />
            <div class="slave-chips" id="slaveChipsContainer">
              ${appState.model.nodes
                .filter((other) => other.index !== node.index)
                .map((other) => {
                  const isSel = (node.meta.slaves || []).includes(Number(other.index));
                  return `<span class="slave-chip ${isSel ? "selected" : ""}" data-slave-id="${other.index}">#${other.index} (${escapeHtml(other.name)})</span>`;
                })
                .join("")}
            </div>
          </div>
        </div>
        `
        }
      </div>
    </div>

    ${isDelegate ? renderDelegateCardsHtml(node) : ""}
    ${isStream ? renderStreamCardHtml(node) : ""}

    <!-- VARIABLES SECTION -->
    ${showSection("variables") ? renderVariablesCardHtml(node) : ""}

    <!-- SENSORS SECTION -->
    ${showSection("sensors") ? renderSensorsCardHtml(node) : ""}

    <!-- ELEMENTS SECTION -->
    ${showSection("elements") ? renderElementsCardHtml(node) : ""}

    <!-- PROGRAMS SECTION -->
    ${showSection("programs") ? renderProgramsCardHtml(node) : ""}
  `;

  bindWorkspaceEvents(node);
}

function renderStreamCardHtml(node) {
  if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", streamUser: "", streamControls: [] };
  if (!Array.isArray(node.meta.streamControls)) node.meta.streamControls = [];
  const controls = node.meta.streamControls;

  const rowsHtml = controls
    .map((sc, idx) => {
      const vName = sc?.varName || "";
      const mode = sc?.mode === "continuous" ? "continuous" : "once";
      const ext = sc?.extension || ".jpg";
      return `
        <tr>
          <td style="font-family:var(--font-mono);color:var(--text-muted);">#${idx + 1}</td>
          <td>
            <input type="text" class="input input-sm input-mono stream-ctrl-var" data-idx="${idx}" value="${escapeHtml(vName)}" placeholder="$streamControl" />
          </td>
          <td>
            <select class="select select-sm input-mono stream-ctrl-mode" data-idx="${idx}">
              <option value="once" ${mode === "once" ? "selected" : ""}>once</option>
              <option value="continuous" ${mode === "continuous" ? "selected" : ""}>continuous</option>
            </select>
          </td>
          <td>
            <input type="text" class="input input-sm input-mono stream-ctrl-ext" data-idx="${idx}" value="${escapeHtml(ext)}" placeholder=".jpg / .mp4" />
          </td>
          <td style="font-size:12px;color:var(--text-muted);overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">
            Endpoint: <code>/${escapeHtml(node.topic)}/${escapeHtml(vName.replace(/^\$/, ""))}</code>
          </td>
          <td style="text-align:right;">
            <button class="btn-icon danger stream-ctrl-del" data-idx="${idx}" title="Remove stream control">✕</button>
          </td>
        </tr>
      `;
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">STREAM</span>
          <span class="card-title">Stream Control Variables (${controls.length})</span>
          <span class="card-subtitle">Variables default to <code>0</code>. Delegates can set them to <code>1</code> to open the stream channel on <code>fn-streamer</code>.</span>
        </div>
        <button type="button" class="btn btn-xs btn-primary" id="btnAddStreamControl">＋ Add Stream Control</button>
      </div>
      <div class="card-body">
        ${
          controls.length === 0
            ? `<div class="empty-state">No stream control variables yet. Click <strong>"＋ Add Stream Control"</strong> to define one (e.g. <code>$firstStreamControl once .jpg</code>).</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table stream-table">
              <thead>
                <tr>
                  <th style="width:54px;">Order</th>
                  <th style="width:200px;">Control Variable</th>
                  <th style="width:132px;">Mode</th>
                  <th style="width:110px;">Extension</th>
                  <th>Streamer Endpoint</th>
                  <th style="width:44px;"></th>
                </tr>
              </thead>
              <tbody>${rowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>
  `;
}

function collectAllReadableDelegateVariables(delegateNode) {
  const result = [];
  for (const other of appState.model.nodes) {
    if (other.index === delegateNode.index || other.type === "DELEGATE") continue;
    if (other.type === "STREAM") {
      for (const sc of other.meta?.streamControls || []) {
        if (!sc || !sc.varName) continue;
        const cleanVar = sc.varName.startsWith("$") ? sc.varName : `$${sc.varName}`;
        const ref = `$${other.index}${cleanVar}`;
        result.push({
          ref,
          nodeIndex: other.index,
          nodeName: other.name,
          nodeTopic: other.topic,
          varName: cleanVar,
          rawVarName: cleanVar.replace(/^\$/, ""),
          type: "int",
          isGlobal: false,
          value: "0",
        });
      }
      continue;
    }
    const roleMap = new Map();
    const progVarSet = new Set();
    const varValueMap = new Map();
    for (const v of other.variables || []) {
      const cleanVar = v.name.startsWith("$") ? v.name : `$${v.name}`;
      varValueMap.set(cleanVar, v.value);
    }
    for (const el of other.elements || []) {
      const norm = (s) => {
        const t = String(s || "").trim();
        return !t ? "" : t.startsWith("$") ? t : `$${t}`;
      };
      if (el.elType === "switch") {
        if (norm(el.value)) {
          roleMap.set(norm(el.value), "switch (1 / 0)");
          if (norm(el.value) !== norm(el.force)) progVarSet.add(norm(el.value));
        }
        if (norm(el.force)) roleMap.set(norm(el.force), 'switch-force ("1" / "0" / "")');
      } else if (el.elType === "trigger") {
        if (norm(el.value)) {
          roleMap.set(norm(el.value), "trigger");
          if (norm(el.value) !== norm(el.force)) progVarSet.add(norm(el.value));
        }
        if (norm(el.force)) roleMap.set(norm(el.force), 'trigger-force (val / "")');
      } else if (el.elType === "list") {
        const namesRaw = String(varValueMap.get(norm(el.listNames)) || "");
        const listHint = namesRaw ? ` ${namesRaw}` : "";
        if (norm(el.state)) {
          roleMap.set(norm(el.state), `list${listHint}`);
          if (norm(el.state) !== norm(el.force)) progVarSet.add(norm(el.state));
        }
        if (norm(el.force)) roleMap.set(norm(el.force), `list-force${listHint} / ""`);
      }
    }
    for (const v of other.variables || []) {
      const cleanVar = v.name.startsWith("$") ? v.name : `$${v.name}`;
      const ref = `$${other.index}${cleanVar}`;
      const fallbackRole = v.type === "fun" ? "fun (1 / 0)" : v.type;
      result.push({
        ref,
        nodeIndex: other.index,
        nodeName: other.name,
        nodeTopic: other.topic,
        varName: cleanVar,
        rawVarName: cleanVar.replace(/^\$/, ""),
        type: v.type,
        isGlobal: Boolean(v.isGlobal),
        value: v.value,
        delegateRole: roleMap.get(cleanVar) || fallbackRole,
        isElementProgVar: progVarSet.has(cleanVar),
      });
    }
  }
  return result;
}

function buildDelegateVarOptionsHtml(delegateNode, selectedRef = null, forWriting = false) {
  const groups = [];
  let foundSelected = false;
  const infoMap = new Map(collectAllReadableDelegateVariables(delegateNode).map((item) => [item.ref, item]));

  if (forWriting && Array.isArray(delegateNode.meta?.syncGroups) && delegateNode.meta.syncGroups.length > 0) {
    const sgOpts = delegateNode.meta.syncGroups
      .filter((sg) => sg && sg.name)
      .map((sg) => {
        const sgName = String(sg.name).trim();
        const refs = Array.isArray(sg.refs) ? sg.refs : [];
        const sgLbl = String(sg.label ?? "").trim();
        const isSel = selectedRef === sgName;
        if (isSel) foundSelected = true;
        const lblNote = sgLbl ? ` "${sgLbl}"` : "";
        return `<option value="${escapeHtml(sgName)}" ${isSel ? "selected" : ""}>${escapeHtml(sgName)}${escapeHtml(lblNote)} — sync group [${escapeHtml(refs.join(", "))}]</option>`;
      })
      .join("");
    if (sgOpts) {
      groups.push(`<optgroup label="Synchronized Command Groups (&lt;meta&gt;)">${sgOpts}</optgroup>`);
    }
  }

  for (const other of appState.model.nodes) {
    if (other.index === delegateNode.index || other.type === "DELEGATE") continue;
    if (other.type === "STREAM") {
      const ctrls = other.meta?.streamControls || [];
      if (ctrls.length === 0) continue;
      const opts = ctrls
        .map((sc) => {
          const cleanVar = sc.varName.startsWith("$") ? sc.varName : `$${sc.varName}`;
          const ref = `$${other.index}${cleanVar}`;
          const isSel = selectedRef === ref;
          if (isSel) foundSelected = true;
          return `<option value="${escapeHtml(ref)}" ${isSel ? "selected" : ""}>${escapeHtml(ref)} — int (${escapeHtml(sc.mode)} ${escapeHtml(sc.extension)})</option>`;
        })
        .join("");
      groups.push(
        `<optgroup label="Node #${other.index}: ${escapeHtml(other.name)} [STREAM]">${opts}</optgroup>`
      );
      continue;
    }
    const vars = other.variables || [];
    if (vars.length === 0) continue;
    const opts = vars
      .map((v) => {
        const cleanVar = v.name.startsWith("$") ? v.name : `$${v.name}`;
        const ref = `$${other.index}${cleanVar}`;
        const info = infoMap.get(ref);
        const isSel = selectedRef === ref;
        if (forWriting && info?.isElementProgVar && !isSel) {
          return "";
        }
        if (isSel) foundSelected = true;
        const suffix = forWriting && info?.isElementProgVar ? " [program var — use force var]" : "";
        return `<option value="${escapeHtml(ref)}" ${isSel ? "selected" : ""}>${escapeHtml(ref)} — ${v.isGlobal ? "global " : "local "}${escapeHtml(v.type)} (init: ${escapeHtml(v.value)})${escapeHtml(suffix)}</option>`;
      })
      .filter(Boolean)
      .join("");
    if (!opts) continue;
    groups.push(
      `<optgroup label="Node #${escapeHtml(other.index)} — ${escapeHtml(other.name)} (${escapeHtml(other.topic)})">${opts}</optgroup>`
    );
  }

  if (selectedRef && !foundSelected) {
    groups.unshift(
      `<optgroup label="Unresolved Reference"><option value="${escapeHtml(selectedRef)}" selected>${escapeHtml(selectedRef)} (not found in existing nodes)</option></optgroup>`
    );
  }

  return groups.join("");
}

function renderDelegateArrayBuilderHtml(members, optionsHtml, scope, idx, isMemberResolved, syncGroupLabelMap = null) {
  const chipsHtml = (members || [])
    .map((m, mIdx) => {
      const resolved = isMemberResolved(m);
      const sgLbl = syncGroupLabelMap && syncGroupLabelMap.get(m);
      const chipText = sgLbl ? `${m} (${sgLbl})` : m;
      const badStyle = resolved ? "" : ' style="border-color:var(--danger);color:#ff7b72;background:rgba(248,81,73,0.12);"';
      return `<span class="array-chip"${badStyle}>${escapeHtml(chipText)}<span class="array-chip-del delegate-arr-chip-del" data-scope="${scope}" data-idx="${idx}" data-midx="${mIdx}" title="Remove element">✕</span></span>`;
    })
    .join("");
  return `
    <div class="array-val-cell" style="margin-top:4px;">
      <div class="array-chips-wrap">
        ${chipsHtml || `<span style="font-size:11px;color:var(--text-muted);">No elements yet — pick one below and click <strong>＋ Add Element</strong>.</span>`}
      </div>
      <div class="array-picker-bar">
        <select class="select select-sm input-mono var-arr-picker delegate-arr-picker" data-scope="${scope}" data-idx="${idx}">
          ${optionsHtml}
        </select>
        <button type="button" class="btn btn-xs btn-secondary delegate-arr-add-btn" data-scope="${scope}" data-idx="${idx}">＋ Add Element</button>
      </div>
    </div>
  `;
}

function renderDelegateCardsHtml(node) {
  if (!Array.isArray(node.delegateReading)) {
    node.delegateReading = [];
  }
  if (!Array.isArray(node.delegateWriting)) {
    node.delegateWriting = [];
  }
  if (!node.delegateReadingMeta || typeof node.delegateReadingMeta !== "object") {
    node.delegateReadingMeta = {};
  }
  if (!node.meta || typeof node.meta !== "object") node.meta = {};
  if (!Array.isArray(node.meta.syncGroups)) node.meta.syncGroups = [];
  const syncGroupMap = new Map(
    node.meta.syncGroups
      .filter((sg) => sg && sg.name)
      .map((sg) => [String(sg.name).trim(), Array.isArray(sg.refs) ? sg.refs : []])
  );
  const syncGroupLabelMap = new Map(
    node.meta.syncGroups
      .filter((sg) => sg && sg.name && String(sg.label ?? "").trim() !== "")
      .map((sg) => [String(sg.name).trim(), String(sg.label).trim()])
  );
  const readableVars = collectAllReadableDelegateVariables(node);
  const readableMap = new Map(readableVars.map((item) => [item.ref, item]));
  const pickerOptionsHtml = buildDelegateVarOptionsHtml(node, null, false);
  const writingPickerOptionsHtml = buildDelegateVarOptionsHtml(node, null, true);
  const syncMemberPickerOptionsHtml = buildDelegateVarOptionsHtml(
    { ...node, meta: { ...(node.meta || {}), syncGroups: [] } },
    null,
    true
  );

  const syncGroupRowsHtml = node.meta.syncGroups
    .map((sg, idx) => {
      const sgName = String(sg?.name ?? "");
      const sgRefs = Array.isArray(sg?.refs) ? sg.refs : [];
      const sgLabel = String(sg?.label ?? "");
      const resolvedCount = sgRefs.filter((r) => readableMap.has(r)).length;
      return `
        <tr>
          <td style="width:52px;font-family:var(--font-mono);color:var(--text-muted);border-bottom:none;">#${idx + 1}</td>
          <td style="width:150px;border-bottom:none;">
            <input type="text" class="input input-sm input-mono delegate-sync-name" data-idx="${idx}" value="${escapeHtml(sgName)}" placeholder="$group_r" />
          </td>
          <td style="min-width:190px;border-bottom:none;">
            <input type="text" class="input input-sm input-mono delegate-sync-refs" data-idx="${idx}" value="${escapeHtml(`[${sgRefs.join(", ")}]`)}" placeholder="[$1$rf, $2$rf]" />
          </td>
          <td style="min-width:160px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-sync-label" data-idx="${idx}" value="${escapeHtml(sgLabel)}" placeholder="Friendly name (optional)" />
          </td>
          <td style="width:95px;font-size:11.5px;color:${resolvedCount === sgRefs.length && sgRefs.length > 0 ? "var(--success)" : "var(--danger)"};border-bottom:none;">
            ${resolvedCount}/${sgRefs.length} valid
          </td>
          <td style="width:44px;text-align:right;border-bottom:none;">
            <button class="btn-icon danger delegate-sync-del" data-idx="${idx}" title="Remove sync group">✕</button>
          </td>
        </tr>
        <tr>
          <td colspan="6" style="padding-top:0;padding-bottom:10px;">
            <div style="padding:6px 10px;border-radius:6px;background:var(--bg-subtle, rgba(255,255,255,0.03));border:1px solid var(--border);">
              ${renderDelegateArrayBuilderHtml(sgRefs, syncMemberPickerOptionsHtml, "sync", idx, (r) => readableMap.has(r))}
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  const readingRowsHtml = node.delegateReading
    .map((rEntry, idx) => {
      const isGroup = Boolean(rEntry && typeof rEntry === "object" && rEntry.type === "array");
      if (isGroup) {
        const memberRefs = Array.isArray(rEntry.refs) && rEntry.refs.length > 0
          ? rEntry.refs
          : String(rEntry.ref || "").slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        const rUnit = rEntry.unit || "";
        const rLabel = rEntry.label || "";
        const resolvedCount = memberRefs.filter((r) => readableMap.has(r)).length;
        return `
        <tr>
          <td style="width:52px;font-family:var(--font-mono);color:var(--text-muted);border-bottom:none;">#${idx + 1}</td>
          <td style="min-width:200px;border-bottom:none;">
            <input type="text" class="input input-sm input-mono delegate-reading-group-input" data-idx="${idx}" value="${escapeHtml(rEntry.ref || `[${memberRefs.join(", ")}]`)}" placeholder="[$1$temp, $2$temp]" />
          </td>
          <td style="width:100px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-reading-group-unit" data-idx="${idx}" value="${escapeHtml(rUnit)}" placeholder="°C / %" />
          </td>
          <td style="min-width:180px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-reading-group-label" data-idx="${idx}" value="${escapeHtml(rLabel)}" placeholder="Sensor group title" />
          </td>
          <td style="width:44px;text-align:right;border-bottom:none;">
            <button class="btn-icon danger delegate-reading-del" data-idx="${idx}" title="Remove from <reading>">✕</button>
          </td>
        </tr>
        <tr>
          <td colspan="5" style="padding-top:0;padding-bottom:10px;">
            <div style="display:flex;flex-direction:column;gap:6px;padding:8px 10px;border-radius:6px;background:var(--bg-subtle, rgba(255,255,255,0.03));border:1px solid var(--border);font-size:11.5px;color:var(--text-muted);">
              <div style="display:flex;flex-wrap:wrap;align-items:center;gap:8px 16px;">
                <span style="color:${resolvedCount === memberRefs.length && memberRefs.length > 0 ? "var(--text-main)" : "var(--danger)"};"><strong>Sensor Group:</strong> ${resolvedCount}/${memberRefs.length} variables resolved</span>
                <span><strong>Role:</strong> <code>grouped sensors (read-only)</code></span>
              </div>
              ${renderDelegateArrayBuilderHtml(memberRefs, pickerOptionsHtml, "reading", idx, (r) => readableMap.has(r))}
            </div>
          </td>
        </tr>
      `;
      }
      const ref = rEntry;
      const info = readableMap.get(ref);
      const parsed = String(ref ?? "").match(/^\$([0-9]+)\$([a-zA-Z0-9_]+)$/);
      const targetNodeIdx = info ? info.nodeIndex : parsed ? parsed[1] : "?";
      const rawVar = info ? info.rawVarName : parsed ? parsed[2] : "?";
      const tlToken = `TL_${targetNodeIdx}_${rawVar}`;
      const rdToken = `RD_${targetNodeIdx}_<val>`;
      const rMeta = node.delegateReadingMeta[ref] || {};
      const rUnit = rMeta.unit || "";
      const rLabel = rMeta.label || "";
      const metaLabel = info
        ? `Node #${escapeHtml(info.nodeIndex)} (${escapeHtml(info.nodeName)}) · ${info.isGlobal ? "global" : "local"} ${escapeHtml(info.type)}`
        : `Unresolved variable reference`;

      return `
        <tr>
          <td style="width:52px;font-family:var(--font-mono);color:var(--text-muted);border-bottom:none;">#${idx + 1}</td>
          <td style="min-width:200px;border-bottom:none;">
            <select class="select select-sm input-mono delegate-reading-select" data-idx="${idx}">
              ${buildDelegateVarOptionsHtml(node, ref)}
            </select>
          </td>
          <td style="width:100px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-reading-unit" data-ref="${escapeHtml(ref)}" value="${escapeHtml(rUnit)}" placeholder="°C / %" />
          </td>
          <td style="min-width:180px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-reading-label" data-ref="${escapeHtml(ref)}" value="${escapeHtml(rLabel)}" placeholder="Friendly name" />
          </td>
          <td style="width:44px;text-align:right;border-bottom:none;">
            <button class="btn-icon danger delegate-reading-del" data-idx="${idx}" title="Remove from <reading>">✕</button>
          </td>
        </tr>
        <tr>
          <td colspan="5" style="padding-top:0;padding-bottom:10px;">
            <div style="display:flex;flex-wrap:wrap;align-items:center;gap:8px 16px;padding:6px 10px;border-radius:6px;background:var(--bg-subtle, rgba(255,255,255,0.03));border:1px solid var(--border);font-size:11.5px;color:var(--text-muted);">
              <span style="color:${info ? "var(--text-main)" : "var(--danger)"};"><strong>Source:</strong> ${metaLabel}</span>
              <span style="font-family:var(--font-mono);"><strong>Poll:</strong> <code>${escapeHtml(tlToken)}</code> → <code>${escapeHtml(rdToken)}</code></span>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  const writingRowsHtml = node.delegateWriting
    .map((wItem, idx) => {
      const ref = wItem?.ref || "";
      const isGroup = (wItem?.type === "array" && String(ref).trim().startsWith("["));
      if (isGroup) {
        const memberRefs = Array.isArray(wItem.refs) && wItem.refs.length > 0
          ? wItem.refs
          : String(ref).slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        const wUnit = wItem?.unit || "";
        const wLabel = wItem?.label || "";
        const resolvedCount = memberRefs.filter((r) => readableMap.has(r) || syncGroupMap.has(r)).length;
        return `
        <tr>
          <td style="width:52px;font-family:var(--font-mono);color:var(--text-muted);border-bottom:none;">#${idx + 1}</td>
          <td style="width:105px;border-bottom:none;">
            <select class="select select-sm input-mono delegate-writing-type-select type-select-array" data-idx="${idx}">
              <option value="array" selected>array</option>
              <option value="string">string</option>
              <option value="int">int</option>
              <option value="float">float</option>
              <option value="fun">fun</option>
            </select>
          </td>
          <td style="min-width:200px;border-bottom:none;">
            <input type="text" class="input input-sm input-mono delegate-writing-group-input" data-idx="${idx}" value="${escapeHtml(ref)}" placeholder="[$8$rf, $8$gf, $8$bf]" />
          </td>
          <td style="width:100px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-writing-unit" data-idx="${idx}" value="${escapeHtml(wUnit)}" placeholder="°C / %" />
          </td>
          <td style="min-width:180px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-writing-label" data-idx="${idx}" value="${escapeHtml(wLabel)}" placeholder="Group title (e.g. Light color)" />
          </td>
          <td style="width:44px;text-align:right;border-bottom:none;">
            <button class="btn-icon danger delegate-writing-del" data-idx="${idx}" title="Remove from <writing>">✕</button>
          </td>
        </tr>
        <tr>
          <td colspan="6" style="padding-top:0;padding-bottom:10px;">
            <div style="display:flex;flex-direction:column;gap:6px;padding:8px 10px;border-radius:6px;background:var(--bg-subtle, rgba(255,255,255,0.03));border:1px solid var(--border);font-size:11.5px;color:var(--text-muted);">
              <div style="display:flex;flex-wrap:wrap;align-items:center;gap:8px 16px;">
                <span style="color:${resolvedCount === memberRefs.length && memberRefs.length > 0 ? "var(--text-main)" : "var(--danger)"};"><strong>Group:</strong> ${resolvedCount}/${memberRefs.length} elements resolved</span>
                <span><strong>Role:</strong> <code>grouped controls</code></span>
              </div>
              ${renderDelegateArrayBuilderHtml(memberRefs, writingPickerOptionsHtml, "writing", idx, (r) => readableMap.has(r) || syncGroupMap.has(r), syncGroupLabelMap)}
            </div>
          </td>
        </tr>
      `;
      }
      const info = readableMap.get(ref);
      const isSyncRef = !info && syncGroupMap.has(ref);
      const syncMembers = isSyncRef ? syncGroupMap.get(ref) : [];
      const wType = wItem?.type || (isSyncRef ? "array" : info ? info.type : "string");
      const wUnit = wItem?.unit || "";
      const wLabel = wItem?.label || "";
      const parsed = String(ref ?? "").match(/^\$([0-9]+)\$([a-zA-Z0-9_]+)$/);
      const targetNodeIdx = info ? info.nodeIndex : parsed ? parsed[1] : "?";
      const rawVar = info ? info.rawVarName : parsed ? parsed[2] : "?";
      const tlToken = isSyncRef ? syncMembers.map((mr) => `TL_${mr.slice(1).replace("$", "_$")}`).join(" ") : `TL_${targetNodeIdx}_${rawVar}`;
      const riToken = isSyncRef ? syncMembers.map((mr) => `RI_${mr.slice(1).replace("$", "_$")}_<val>`).join(" ") : `RI_${targetNodeIdx}_${rawVar}_<val>`;
      const metaLabel = isSyncRef
        ? `Synchronized Group [${escapeHtml(syncMembers.join(", "))}]`
        : info
        ? `Node #${escapeHtml(info.nodeIndex)} (${escapeHtml(info.nodeName)}) · ${info.isGlobal ? "global" : "local"} ${escapeHtml(info.type)}`
        : `Unresolved variable reference`;

      const roleHint = isSyncRef ? "synced control" : info?.delegateRole ? escapeHtml(info.delegateRole) : escapeHtml(wType);

      return `
        <tr>
          <td style="width:52px;font-family:var(--font-mono);color:var(--text-muted);border-bottom:none;">#${idx + 1}</td>
          <td style="width:105px;border-bottom:none;">
            <select class="select select-sm input-mono delegate-writing-type-select type-select-${escapeHtml(wType)}" data-idx="${idx}">
              <option value="int" ${wType === "int" ? "selected" : ""}>int</option>
              <option value="float" ${wType === "float" ? "selected" : ""}>float</option>
              <option value="string" ${wType === "string" ? "selected" : ""}>string</option>
              <option value="array" ${wType === "array" ? "selected" : ""}>array</option>
              <option value="fun" ${wType === "fun" ? "selected" : ""}>fun</option>
            </select>
          </td>
          <td style="min-width:200px;border-bottom:none;">
            <select class="select select-sm input-mono delegate-writing-select" data-idx="${idx}">
              ${buildDelegateVarOptionsHtml(node, ref, true)}
            </select>
          </td>
          <td style="width:100px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-writing-unit" data-idx="${idx}" value="${escapeHtml(wUnit)}" placeholder="°C / %" />
          </td>
          <td style="min-width:180px;border-bottom:none;">
            <input type="text" class="input input-sm delegate-writing-label" data-idx="${idx}" value="${escapeHtml(wLabel)}" placeholder="Friendly name" />
          </td>
          <td style="width:44px;text-align:right;border-bottom:none;">
            <button class="btn-icon danger delegate-writing-del" data-idx="${idx}" title="Remove from <writing>">✕</button>
          </td>
        </tr>
        <tr>
          <td colspan="6" style="padding-top:0;padding-bottom:10px;">
            <div style="display:flex;flex-wrap:wrap;align-items:center;gap:8px 16px;padding:6px 10px;border-radius:6px;background:var(--bg-subtle, rgba(255,255,255,0.03));border:1px solid var(--border);font-size:11.5px;color:var(--text-muted);">
              <span style="color:${info || isSyncRef ? "var(--text-main)" : "var(--danger)"};"><strong>Source:</strong> ${metaLabel}</span>
              <span><strong>Role:</strong> <code>${roleHint}</code></span>
              <span style="font-family:var(--font-mono);"><strong>Poll:</strong> <code>${escapeHtml(tlToken)}</code></span>
              <span style="font-family:var(--font-mono);"><strong>Remote Instruction:</strong> <code>${escapeHtml(riToken)}</code></span>
            </div>
          </td>
        </tr>
      `;
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;meta&gt; SYNC</span>
          <span class="card-title">Synchronized Command Groups (${node.meta.syncGroups.length})</span>
          <span class="card-subtitle">Define <code>array $group_name = [$1$var, $2$var, ...] "Friendly Name"</code> for compatible variables of the same role &amp; span so setting one sets all simultaneously</span>
        </div>
        <button type="button" class="btn btn-xs btn-secondary" id="btnAddDelegateSyncGroup">＋ Add Sync Group</button>
      </div>
      <div class="card-body">
        ${
          node.meta.syncGroups.length === 0
            ? `<div class="empty-state">No synchronized command groups yet. Click <strong>"＋ Add Sync Group"</strong> to combine matching controls across nodes (e.g. <code>array $group_r = [$1$rf, $2$rf] "Group Name"</code>).</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table">
              <thead>
                <tr>
                  <th style="width:52px;">Order</th>
                  <th style="width:150px;">Group Name</th>
                  <th style="min-width:190px;">Target Member References</th>
                  <th style="min-width:160px;">Friendly Name</th>
                  <th style="width:95px;">Status</th>
                  <th style="width:44px;"></th>
                </tr>
              </thead>
              <tbody>${syncGroupRowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;reading&gt;</span>
          <span class="card-title">Delegate Reading Variables (${node.delegateReading.length})</span>
          <span class="card-subtitle">Variables or <code>array [...]</code> sensor groups polled every <code>epoh</code> seconds from AAU (read-only)</span>
        </div>
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
          ${
            readableVars.length === 0
              ? `<span style="font-size:12px;color:var(--warning);">Define variables on another node first to select them here.</span>`
              : `
            <select class="select select-sm input-mono" id="selDelegateAddReading" style="width:auto;min-width:240px;max-width:360px;">
              ${pickerOptionsHtml}
            </select>
            <button type="button" class="btn btn-xs btn-primary" id="btnAddDelegateReading">＋ Add to &lt;reading&gt;</button>
            <button type="button" class="btn btn-xs btn-secondary" id="btnAddDelegateReadingGroup">＋ Add Sensor Group</button>
          `
          }
        </div>
      </div>
      <div class="card-body">
        ${
          node.delegateReading.length === 0
            ? `<div class="empty-state">No variables in <code>&lt;reading&gt;</code> yet. Pick an existing variable above and click <strong>"＋ Add to &lt;reading&gt;"</strong>.</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table">
              <thead>
                <tr>
                  <th style="width:52px;">Order</th>
                  <th style="min-width:200px;">Variable Reference (Existing Only)</th>
                  <th style="width:100px;">Unit</th>
                  <th style="min-width:180px;">Label</th>
                  <th style="width:44px;"></th>
                </tr>
              </thead>
              <tbody>${readingRowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;writing&gt;</span>
          <span class="card-title">Delegate Writing Variables (${node.delegateWriting.length})</span>
          <span class="card-subtitle">Typed variables (<code>&lt;type&gt; $&lt;node&gt;$&lt;var&gt;</code>) that this delegate node can both read every <code>epoh</code> and write immediately via <code>RI_</code></span>
        </div>
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
          ${
            readableVars.length === 0
              ? `<span style="font-size:12px;color:var(--warning);">Define variables on another node first to select them here.</span>`
              : `
            <select class="select select-sm input-mono" id="selDelegateAddWriting" style="width:auto;min-width:240px;max-width:360px;">
              ${writingPickerOptionsHtml}
            </select>
            <button type="button" class="btn btn-xs btn-primary" id="btnAddDelegateWriting">＋ Add to &lt;writing&gt;</button>
            <button type="button" class="btn btn-xs btn-secondary" id="btnAddDelegateWritingGroup">＋ Add Group</button>
          `
          }
        </div>
      </div>
      <div class="card-body">
        ${
          node.delegateWriting.length === 0
            ? `<div class="empty-state">No variables in <code>&lt;writing&gt;</code> yet. Pick an existing variable above and click <strong>"＋ Add to &lt;writing&gt;"</strong>.</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table">
              <thead>
                <tr>
                  <th style="width:52px;">Order</th>
                  <th style="width:105px;">Data Type</th>
                  <th style="min-width:200px;">Variable Reference (Existing Only)</th>
                  <th style="width:100px;">Unit</th>
                  <th style="min-width:180px;">Label</th>
                  <th style="width:44px;"></th>
                </tr>
              </thead>
              <tbody>${writingRowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>
  `;
}

function buildScriptVarOptionsHtml(node, excludeVarName = null) {
  const localVarOpts = node.variables
    .filter((v) => v.name !== excludeVarName)
    .map(
      (v) =>
        `<option value="${escapeHtml(v.name)}">${escapeHtml(v.name)} (Local Node #${escapeHtml(node.index)}, ${v.isGlobal ? "global " : ""}${escapeHtml(v.type)})</option>`
    )
    .join("");

  const remoteGlobalOpts = appState.model.nodes
    .filter((other) => other.index !== node.index)
    .flatMap((other) =>
      other.variables
        .filter((v) => v.isGlobal)
        .map((v) => {
          const ref = `$${other.index}${v.name}`;
          return `<option value="${escapeHtml(ref)}">${escapeHtml(ref)} — Node #${escapeHtml(other.index)} (${escapeHtml(other.name)}, global ${escapeHtml(v.type)})</option>`;
        })
    )
    .join("");

  return `
    <optgroup label="Node #${escapeHtml(node.index)} Variables (Local &amp; Global)">
      ${localVarOpts || `<option value="$c1">$c1</option>`}
    </optgroup>
    ${
      remoteGlobalOpts
        ? `<optgroup label="Global Variables From Other Nodes">${remoteGlobalOpts}</optgroup>`
        : ""
    }
  `;
}

function parseArrayTokens(rawVal) {
  const str = String(rawVal ?? "").trim();
  const inner = str.replace(/^\[|\]$/g, "").trim();
  if (!inner) return [];
  return inner
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
}

function appendTokenToArrayString(rawVal, token) {
  const items = parseArrayTokens(rawVal);
  items.push(token);
  return `[${items.join(", ")}]`;
}

function getTimestampVarNamesSet(node) {
  const locked = new Set();
  if (!node) return locked;
  const allNodes = appState.model?.nodes || [node];
  const crossPrefix = `$${node.index}$`;

  for (const srcNode of allNodes) {
    const isSameNode = srcNode.index === node.index;
    for (const p of srcNode.programs || []) {
      const refs = [];
      if (p.progType === "serial" && p.time) refs.push(String(p.time).trim());
      if (p.progType === "counter" && p.tick) refs.push(String(p.tick).trim());
      for (const ref of refs) {
        if (!ref.startsWith("$")) continue;
        if (ref.startsWith(crossPrefix)) {
          locked.add("$" + ref.slice(crossPrefix.length));
        } else if (isSameNode && !/^\$\d+\$/.test(ref)) {
          locked.add(ref);
        }
      }
    }
  }
  return locked;
}

function enforceTimestampVarZero(node, varRef) {
  const ref = String(varRef ?? "").trim();
  if (!ref.startsWith("$")) return false;
  const crossMatch = ref.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
  let targetVar = null;
  if (crossMatch) {
    const targetNodeId = parseInt(crossMatch[1], 10);
    const targetNode = (appState.model?.nodes || []).find((n) => n.index === targetNodeId);
    if (targetNode) {
      targetVar = (targetNode.variables || []).find((v) => v.name === crossMatch[2]);
    }
  } else if (node) {
    targetVar = (node.variables || []).find((v) => v.name === ref);
  }
  if (!targetVar) return false;
  if (targetVar.type !== "int" || String(targetVar.value ?? "").trim() !== "0") {
    targetVar.type = "int";
    targetVar.value = "0";
    return true;
  }
  return false;
}

function renderVariablesCardHtml(node) {
  const lockedTimestampVars = getTimestampVarNamesSet(node);
  const rowsHtml = node.variables
    .map((v, i) => {
      const isLockedTs = lockedTimestampVars.has(v.name);
      const displayVal = isLockedTs ? "0" : v.value;
      let valueCellHtml = `
        <input type="text" class="input input-sm input-mono var-val" data-idx="${i}" value="${escapeHtml(displayVal)}" placeholder="value" ${isLockedTs ? 'readonly title="Timestamp variable for serial/counter must remain 0"' : ""} />
      `;

      if (!isLockedTs && v.type === "array") {
        const items = parseArrayTokens(v.value);
        const chipsHtml = items
          .map(
            (item, itemIdx) => `
            <span class="array-chip">
              <span>${escapeHtml(item)}</span>
              <span class="array-chip-del" data-vidx="${i}" data-tidx="${itemIdx}" title="Remove from array">✕</span>
            </span>
          `
          )
          .join("");

        valueCellHtml = `
          <div class="array-val-cell">
            <input type="text" class="input input-sm input-mono var-val" data-idx="${i}" value="${escapeHtml(v.value)}" placeholder="[$c1, $3$c1] or [0, 1, 2]" />
            <div class="array-picker-bar">
              <select class="select select-sm input-mono var-arr-picker" data-idx="${i}">
                ${buildScriptVarOptionsHtml(node, v.name)}
              </select>
              <button type="button" class="btn btn-xs btn-primary var-arr-add" data-idx="${i}">＋ Add to Array</button>
            </div>
            ${chipsHtml ? `<div class="array-chips-wrap">${chipsHtml}</div>` : ""}
          </div>
        `;
      }

      return `
      <tr>
        <td class="col-var-global">
          <input type="checkbox" class="var-global" data-idx="${i}" ${v.isGlobal ? "checked" : ""} />
        </td>
        <td class="col-var-type">
          <select class="select select-sm input-mono var-type type-select-${escapeHtml(isLockedTs ? "int" : v.type)}" data-idx="${i}" ${isLockedTs ? 'disabled title="Timestamp variable for serial/counter must remain int = 0"' : ""}>
            <option value="int" ${(isLockedTs || v.type === "int") ? "selected" : ""}>int</option>
            <option value="float" ${(!isLockedTs && v.type === "float") ? "selected" : ""}>float</option>
            <option value="string" ${(!isLockedTs && v.type === "string") ? "selected" : ""}>string</option>
            <option value="array" ${(!isLockedTs && v.type === "array") ? "selected" : ""}>array</option>
            <option value="fun" ${(!isLockedTs && v.type === "fun") ? "selected" : ""}>fun</option>
          </select>
        </td>
        <td class="col-var-name">
          <input type="text" class="input input-sm input-mono var-name" data-idx="${i}" value="${escapeHtml(v.name)}" placeholder="$varName" />
        </td>
        <td class="col-var-val">
          ${valueCellHtml}
        </td>
        <td class="col-var-del">
          <button class="btn-icon danger var-del" data-idx="${i}" title="Remove variable">✕</button>
        </td>
      </tr>
    `;
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;variables&gt;</span>
          <span class="card-title">Node Variables (${node.variables.length})</span>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;">
          <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddVarPresetSensor" data-tooltip="Add Sensor Variables ($e1, $res01)" aria-label="Add Sensor Variables"><span data-fn-icon="sensor_preset">🌡</span></button>
          <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddVarPresetSwitch" data-tooltip="Add Switch Variables ($c, $f)" aria-label="Add Switch Variables"><span data-fn-icon="switch_el">⇄</span></button>
          <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddArrayVariable" data-tooltip="Add Array Variable" aria-label="Add Array Variable"><span data-fn-icon="array_var">▦</span></button>
          <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddVariable" data-tooltip="Add Variable" aria-label="Add Variable"><span data-fn-icon="variable">＋</span></button>
        </div>
      </div>
      <div class="card-body">
        ${
          node.variables.length === 0
            ? `<div class="empty-state">No variables defined in this node. Click "＋ Add Variable" to add one.</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table variables-table">
              <thead>
                <tr>
                  <th class="col-var-global">Global</th>
                  <th class="col-var-type">Type</th>
                  <th class="col-var-name">Name (<code>$</code>)</th>
                  <th class="col-var-val">Initial Value / Array Elements</th>
                  <th class="col-var-del"></th>
                </tr>
              </thead>
              <tbody>${rowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>
  `;
}

function renderSensorsCardHtml(node) {
  const rowsHtml = node.sensors
    .map((s, i) => {
      const isSignal = s.senType === "signal";
      return `
      <tr>
        <td style="width:105px;">
          <select class="select select-sm input-mono sen-type" data-idx="${i}">
            <option value="sensor" ${!isSignal ? "selected" : ""}>sensor</option>
            <option value="signal" ${isSignal ? "selected" : ""}>signal</option>
          </select>
        </td>
        <td class="col-sen-name">
          <input type="text" class="input input-sm sen-name" data-idx="${i}" value="${escapeHtml(s.name)}" placeholder="${isSignal ? "doorCode" : "temp"}" />
        </td>
        <td class="col-sen-idx">
          <input type="number" min="0" class="input input-sm input-mono sen-index" data-idx="${i}" value="${escapeHtml(s.index)}" title="0-based index for this type on the physical unit (S for sensor, SI for signal)" />
        </td>
        <td class="col-sen-epoch">
          ${
            isSignal
              ? `<span style="font-size:11px;color:var(--text-muted);font-family:var(--font-mono);">— (Node → AAU only, ≤10 chars)</span>`
              : `<input type="text" list="nodeVarsWithNullList" class="input input-sm input-mono sen-epoch" data-idx="${i}" value="${escapeHtml(s.epoch)}" placeholder="$e1 or NULL" />`
          }
        </td>
        <td class="col-sen-readings">
          <input type="text" list="nodeVarsList" class="input input-sm input-mono sen-readings" data-idx="${i}" value="${escapeHtml(s.readings)}" placeholder="${isSignal ? "$sig01" : "$res01"}" />
        </td>
        <td class="col-sen-del">
          <button class="btn-icon danger sen-del" data-idx="${i}" title="Delete ${isSignal ? "signal" : "sensor"}">✕</button>
        </td>
      </tr>
    `;
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;sensors&gt;</span>
          <span class="card-title">Sensors &amp; Signals (${node.sensors.length})</span>
          <span class="card-subtitle">sensor("name", channelIndex, epochVar|NULL, readingsVar) · signal("name", channelIndex, stringVar)</span>
        </div>
        <div style="display:flex;align-items:center;gap:12px;flex-wrap:wrap;">
          <label class="checkbox-label" style="font-size:11.5px;font-weight:600;color:var(--text-muted);" title="Automatically create missing variables in <variables> when adding or editing sensors/signals">
            <input type="checkbox" id="chkAutoVarsSensors" ${appState.autoAddVarsSensors ? "checked" : ""} />
            <span>Add necessary variables</span>
          </label>
          <div style="display:flex;gap:6px;">
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddSensor" data-tooltip="Add Sensor" aria-label="Add Sensor"><span data-fn-icon="sensor">🌡</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddSignal" data-tooltip="Add Signal" aria-label="Add Signal"><span data-fn-icon="signal">📡</span></button>
          </div>
        </div>
      </div>
      <div class="card-body">
        ${
          node.sensors.length === 0
            ? `<div class="empty-state">No sensors or signals in this node.</div>`
            : `
          <div class="items-table-wrap">
            <table class="items-table sensors-table">
              <thead>
                <tr>
                  <th style="width:105px;">Kind</th>
                  <th class="col-sen-name">Name</th>
                  <th class="col-sen-idx" title="0-based index for this type on the physical unit (S for sensor, SI for signal)">Channel Index</th>
                  <th class="col-sen-epoch">Epoch Variable (or <code>NULL</code>)</th>
                  <th class="col-sen-readings">Target Variable</th>
                  <th class="col-sen-del"></th>
                </tr>
              </thead>
              <tbody>${rowsHtml}</tbody>
            </table>
          </div>
        `
        }
      </div>
    </div>
  `;
}

function renderElementsCardHtml(node) {
  const itemsHtml = node.elements
    .map((el, i) => {
      if (el.elType === "switch" || el.elType === "trigger") {
        return `
          <div class="subcard">
            <div class="subcard-top">
              <span class="subcard-badge badge-${escapeHtml(el.elType)}">${escapeHtml(el.elType)}(...)</span>
              <button class="btn-icon danger el-del" data-idx="${i}" title="Delete element">✕</button>
            </div>
            <div class="grid-4">
              <div class="field-group">
                <label class="field-label">Element Name</label>
                <input type="text" class="input input-sm el-name" data-idx="${i}" value="${escapeHtml(el.name)}" />
              </div>
              <div class="field-group">
                <label class="field-label" title="0-based index for this element type on the physical unit (C for switch, T for trigger)">Channel Index</label>
                <input type="number" min="0" class="input input-sm input-mono el-index" data-idx="${i}" value="${escapeHtml(el.index)}" title="0-based index for this element type on the physical unit (C for switch, T for trigger)" />
              </div>
              <div class="field-group">
                <label class="field-label">Programmable Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-value" data-idx="${i}" value="${escapeHtml(el.value)}" placeholder="$c1" />
              </div>
              <div class="field-group">
                <label class="field-label">Force Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-force" data-idx="${i}" value="${escapeHtml(el.force)}" placeholder="$f1" />
              </div>
            </div>
          </div>
        `;
      } else {
        return `
          <div class="subcard">
            <div class="subcard-top">
              <span class="subcard-badge badge-list">list(...)</span>
              <button class="btn-icon danger el-del" data-idx="${i}" title="Delete element">✕</button>
            </div>
            <div class="grid-6">
              <div class="field-group">
                <label class="field-label">List Name</label>
                <input type="text" class="input input-sm el-name" data-idx="${i}" value="${escapeHtml(el.name)}" />
              </div>
              <div class="field-group">
                <label class="field-label" title="0-based index for this element type on the physical unit (T for list)">Channel Index</label>
                <input type="number" min="0" class="input input-sm input-mono el-index" data-idx="${i}" value="${escapeHtml(el.index)}" title="0-based index for this element type on the physical unit (T for list)" />
              </div>
              <div class="field-group">
                <label class="field-label">Values Array Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-listValues" data-idx="${i}" value="${escapeHtml(el.listValues)}" placeholder="$lv" />
              </div>
              <div class="field-group">
                <label class="field-label">Names Array Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-listNames" data-idx="${i}" value="${escapeHtml(el.listNames)}" placeholder="$ln" />
              </div>
              <div class="field-group">
                <label class="field-label">State Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-state" data-idx="${i}" value="${escapeHtml(el.state)}" placeholder="$l1" />
              </div>
              <div class="field-group">
                <label class="field-label">Force Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono el-force" data-idx="${i}" value="${escapeHtml(el.force)}" placeholder="$lf1" />
              </div>
            </div>
          </div>
        `;
      }
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;elements&gt;</span>
          <span class="card-title">Elements (${node.elements.length})</span>
          <span class="card-subtitle">Switches, Triggers &amp; Mode Lists</span>
        </div>
        <div style="display:flex;align-items:center;gap:12px;flex-wrap:wrap;">
          <label class="checkbox-label" style="font-size:11.5px;font-weight:600;color:var(--text-muted);" title="Automatically create missing variables in <variables> when adding or editing elements">
            <input type="checkbox" id="chkAutoVarsElements" ${appState.autoAddVarsElements ? "checked" : ""} />
            <span>Add necessary variables</span>
          </label>
          <div style="display:flex;gap:6px;">
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddSwitch" data-tooltip="Add Switch" aria-label="Add Switch"><span data-fn-icon="switch_el">⇄</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddTrigger" data-tooltip="Add Trigger" aria-label="Add Trigger"><span data-fn-icon="bolt">⚡</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddList" data-tooltip="Add List" aria-label="Add List"><span data-fn-icon="list_el">☰</span></button>
          </div>
        </div>
      </div>
      <div class="card-body">
        ${
          node.elements.length === 0
            ? `<div class="empty-state">No elements in this node. Add a Switch, Trigger, or List above.</div>`
            : `<div class="subcard-list">${itemsHtml}</div>`
        }
      </div>
    </div>
  `;
}

function renderProgramsCardHtml(node) {
  const itemsHtml = node.programs
    .map((p, i) => {
      if (p.progType === "valCondition") {
        const condRows = (p.conditions || [])
          .map(
            (c, ci) => `
            <div class="stmt-row">
              <input type="text" list="nodeVarsList" class="input input-sm input-mono vc-cond-left" data-pidx="${i}" data-cidx="${ci}" value="${escapeHtml(c.left)}" placeholder="$var" />
              <select class="select select-sm input-mono vc-cond-op" data-pidx="${i}" data-cidx="${ci}">
                <option value="==" ${c.op === "==" ? "selected" : ""}>==</option>
                <option value="<" ${c.op === "<" ? "selected" : ""}>&lt;</option>
                <option value=">" ${c.op === ">" ? "selected" : ""}>&gt;</option>
                <option value="<=" ${c.op === "<=" ? "selected" : ""}>&lt;=</option>
                <option value=">=" ${c.op === ">=" ? "selected" : ""}>&gt;=</option>
              </select>
              <input type="text" list="nodeVarsList" class="input input-sm input-mono vc-cond-right" data-pidx="${i}" data-cidx="${ci}" value="${escapeHtml(c.right)}" placeholder="val or $var" />
              <button class="btn-icon danger vc-cond-del" data-pidx="${i}" data-cidx="${ci}" title="Remove condition" ${(p.conditions || []).length <= 1 ? "disabled" : ""}>✕</button>
            </div>
          `
          )
          .join("");

        const resRows = (p.results || [])
          .map(
            (r, ri) => `
            <div class="stmt-row">
              <input type="text" list="nodeVarsList" class="input input-sm input-mono vc-res-left" data-pidx="${i}" data-ridx="${ri}" value="${escapeHtml(r.left)}" placeholder="$var" />
              <select class="select select-sm input-mono vc-res-op" data-pidx="${i}" data-ridx="${ri}">
                <option value="=" ${r.op === "=" ? "selected" : ""}>=</option>
                <option value="<" ${r.op === "<" ? "selected" : ""}>&lt;</option>
                <option value=">" ${r.op === ">" ? "selected" : ""}>&gt;</option>
              </select>
              <input type="text" list="nodeVarsList" class="input input-sm input-mono vc-res-right" data-pidx="${i}" data-ridx="${ri}" value="${escapeHtml(r.right)}" placeholder="val or $var" />
              <button class="btn-icon danger vc-res-del" data-pidx="${i}" data-ridx="${ri}" title="Remove result" ${(p.results || []).length <= 1 ? "disabled" : ""}>✕</button>
            </div>
          `
          )
          .join("");

        return `
          <div class="subcard">
            <div class="subcard-top">
              <div style="display:flex;align-items:center;gap:10px;flex:1;">
                <span class="subcard-badge badge-valCondition">valCondition</span>
                <input type="text" class="input input-sm prog-vc-name" data-idx="${i}" style="max-width:200px;" value="${escapeHtml(p.name)}" placeholder="Condition Name" />
                <span style="font-size:11px;color:var(--text-muted)">Assign to fun (optional):</span>
                <input type="text" list="nodeFunVarsList" class="input input-sm input-mono prog-vc-fun" data-idx="${i}" style="max-width:140px;" value="${escapeHtml(p.funName || "")}" placeholder="$funVar" />
              </div>
              <button class="btn-icon danger prog-del" data-idx="${i}" title="Delete program">✕</button>
            </div>
            <div class="cond-res-split">
              <div class="stmt-box">
                <div class="stmt-box-header">
                  <span>IF ALL CONDITIONS TRUE</span>
                  <button class="btn btn-xs btn-secondary vc-add-cond" data-pidx="${i}">＋ Condition</button>
                </div>
                ${condRows}
              </div>
              <div class="stmt-box">
                <div class="stmt-box-header">
                  <span>THEN EXECUTE RESULTS</span>
                  <button class="btn btn-xs btn-secondary vc-add-res" data-pidx="${i}">＋ Result</button>
                </div>
                ${resRows}
              </div>
            </div>
          </div>
        `;
      } else if (p.progType === "phase") {
        const stmts = Array.isArray(p.statements) ? p.statements : [];
        const phaseRows = stmts
          .map((st, si) => {
            const isWait = st.op === "wait";
            const moveBtns = `
              <button type="button" class="btn-icon ph-stmt-up" data-pidx="${i}" data-sidx="${si}" title="Move step up" ${si === 0 ? "disabled" : ""}>↑</button>
              <button type="button" class="btn-icon ph-stmt-down" data-pidx="${i}" data-sidx="${si}" title="Move step down" ${si === stmts.length - 1 ? "disabled" : ""}>↓</button>
              <button type="button" class="btn-icon danger ph-stmt-del" data-pidx="${i}" data-sidx="${si}" title="Remove step" ${stmts.length <= 1 ? "disabled" : ""}>✕</button>
            `;
            if (isWait) {
              return `
                <div class="phase-stmt-row">
                  <span class="phase-step-num">#${si + 1}</span>
                  <span class="input input-sm input-mono" style="display:flex;align-items:center;justify-content:center;font-weight:700;color:#bc8cff;background:rgba(163,113,247,0.12);border-color:rgba(163,113,247,0.35);">wait(...)</span>
                  <span style="text-align:center;font-size:11px;font-weight:700;color:var(--text-muted);">sec</span>
                  <input type="text" list="nodeVarsList" class="input input-sm input-mono ph-wait-dur" data-pidx="${i}" data-sidx="${si}" value="${escapeHtml(st.right)}" placeholder="2.5 or $delay" />
                  ${moveBtns}
                </div>
              `;
            }
            return `
              <div class="phase-stmt-row">
                <span class="phase-step-num">#${si + 1}</span>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono ph-stmt-left" data-pidx="${i}" data-sidx="${si}" value="${escapeHtml(st.left)}" placeholder="$a or $2$c1" />
                <span style="text-align:center;font-family:var(--font-mono);font-weight:700;color:var(--text-muted);">=</span>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono ph-stmt-right" data-pidx="${i}" data-sidx="${si}" value="${escapeHtml(st.right)}" placeholder="10 or $var" />
                ${moveBtns}
              </div>
            `;
          })
          .join("");

        return `
          <div class="subcard">
            <div class="subcard-top">
              <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
                <span class="subcard-badge badge-phase">phase</span>
                <span style="font-size:11px;color:var(--text-muted)">Functional var (starts at 1, resets to 0):</span>
                <input type="text" list="nodeFunVarsList" class="input input-sm input-mono prog-ph-fun" data-idx="${i}" style="max-width:140px;" value="${escapeHtml(p.funName || "")}" placeholder="$ff" />
              </div>
              <button class="btn-icon danger prog-del" data-idx="${i}" title="Delete program">✕</button>
            </div>
            <div class="stmt-box">
              <div class="stmt-box-header" style="flex-wrap:wrap;gap:6px;">
                <span>SEQUENTIAL STATEMENTS &amp; WAITS (EXECUTED LINE BY LINE)</span>
                <div style="display:flex;gap:6px;">
                  <button type="button" class="btn btn-xs btn-secondary ph-add-stmt" data-pidx="${i}">＋ Statement</button>
                  <button type="button" class="btn btn-xs btn-secondary ph-add-wait" data-pidx="${i}">⏱ ＋ Wait (s)</button>
                </div>
              </div>
              ${phaseRows || '<div class="empty-state" style="padding:8px;">No steps yet — add a statement or wait(seconds).</div>'}
            </div>
          </div>
        `;
      } else if (p.progType === "serial") {
        return `
          <div class="subcard">
            <div class="subcard-top">
              <div style="display:flex;align-items:center;gap:10px;">
                <span class="subcard-badge badge-serial">serial</span>
                <span style="font-size:11px;color:var(--text-muted)">Assign to fun (optional):</span>
                <input type="text" list="nodeFunVarsList" class="input input-sm input-mono prog-ser-fun" data-idx="${i}" style="max-width:140px;" value="${escapeHtml(p.funName || "")}" placeholder="$funVar" />
              </div>
              <button class="btn-icon danger prog-del" data-idx="${i}" title="Delete program">✕</button>
            </div>
            <div class="grid-5">
              <div class="field-group">
                <label class="field-label">Program Name</label>
                <input type="text" class="input input-sm prog-ser-name" data-idx="${i}" value="${escapeHtml(p.name)}" placeholder="entire row" />
              </div>
              <div class="field-group">
                <label class="field-label">Switches Array Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-ser-switches" data-idx="${i}" value="${escapeHtml(p.switches)}" placeholder="$listOfSwitches" />
              </div>
              <div class="field-group">
                <label class="field-label">Epoch Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-ser-epoch" data-idx="${i}" value="${escapeHtml(p.epoch)}" placeholder="$switchEp" />
              </div>
              <div class="field-group">
                <label class="field-label">Timestamp Var (int = 0)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-ser-time" data-idx="${i}" value="${escapeHtml(p.time)}" placeholder="$time" title="Initial value is locked to 0" />
              </div>
              <div class="field-group">
                <label class="field-label">Last Index Var</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-ser-last" data-idx="${i}" value="${escapeHtml(p.lastIndex)}" placeholder="$lastIndex" />
              </div>
            </div>
          </div>
        `;
      } else if (p.progType === "counter") {
        const dirVal = Number(p.direction) === 0 ? 0 : 1;
        return `
          <div class="subcard">
            <div class="subcard-top">
              <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
                <span class="subcard-badge badge-counter">counter</span>
                <span style="font-size:11px;color:var(--text-muted)">Assign to fun (optional):</span>
                <input type="text" list="nodeFunVarsList" class="input input-sm input-mono prog-cnt-fun" data-idx="${i}" style="max-width:140px;" value="${escapeHtml(p.funName || "")}" placeholder="$funVar" />
                <span style="font-size:11px;color:var(--text-muted)">Affects switch variables (control/force) or <code>fun</code> variables</span>
              </div>
              <button class="btn-icon danger prog-del" data-idx="${i}" title="Delete program">✕</button>
            </div>
            <div class="grid-5">
              <div class="field-group">
                <label class="field-label">Program Name</label>
                <input type="text" class="input input-sm prog-cnt-name" data-idx="${i}" value="${escapeHtml(p.name)}" placeholder="autoOff" />
              </div>
              <div class="field-group">
                <label class="field-label">Direction (<code>1</code> or <code>0</code>)</label>
                <select class="select select-sm input-mono prog-cnt-dir" data-idx="${i}">
                  <option value="1" ${dirVal === 1 ? "selected" : ""}>1 (1 → 0 / Turn Off)</option>
                  <option value="0" ${dirVal === 0 ? "selected" : ""}>0 (0 → 1 / Turn On)</option>
                </select>
              </div>
              <div class="field-group">
                <label class="field-label">Epoch Var (Seconds)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-cnt-epoch" data-idx="${i}" value="${escapeHtml(p.epoch)}" placeholder="$epoch" />
              </div>
              <div class="field-group">
                <label class="field-label">Target Var (Switch / <code>fun</code>)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-cnt-target" data-idx="${i}" value="${escapeHtml(p.targetVar)}" placeholder="$c1, $f1, or $fun" />
              </div>
              <div class="field-group">
                <label class="field-label">Tick Var (ms, int = 0)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-cnt-tick" data-idx="${i}" value="${escapeHtml(p.tick)}" placeholder="$tick" title="Initial value is locked to 0" />
              </div>
            </div>
          </div>
        `;
      } else {
        const localVarOpts = node.variables
          .filter((v) => v.type !== "fun")
          .map(
            (v) =>
              `<option value="${escapeHtml(v.name)}">${escapeHtml(v.name)} (${v.isGlobal ? "global " : "local "}${escapeHtml(v.type)})</option>`
          )
          .join("");

        const remoteGlobalOpts = appState.model.nodes
          .filter((other) => other.index !== node.index)
          .flatMap((other) =>
            other.variables
              .filter((v) => v.isGlobal)
              .map((v) => {
                const ref = `$${other.index}${v.name}`;
                return `<option value="${escapeHtml(ref)}">${escapeHtml(ref)} — Node #${escapeHtml(other.index)} (${escapeHtml(other.name)}, global ${escapeHtml(v.type)})</option>`;
              })
          )
          .join("");

        const targets = p.targets || [];
        const cleanFun = (p.functionVar || "$lightsON").replace(/^\$/, "") || "lightsON";
        const onProgName = p.onProgName || `${cleanFun} on`;
        const offProgName = p.offProgName || `${cleanFun} off`;

        const targetRowsHtml = targets
          .map(
            (t, ti) => `
            <div class="timelim-target-row">
              <input type="text" list="nodeVarsList" class="input input-sm input-mono tl-target-var" data-pidx="${i}" data-tidx="${ti}" value="${escapeHtml(t.variable)}" placeholder="$c1 or $2$c1" />
              <input type="text" list="nodeVarsList" class="input input-sm input-mono tl-target-on" data-pidx="${i}" data-tidx="${ti}" value="${escapeHtml(t.onValue ?? "1")}" placeholder="1" />
              <input type="text" list="nodeVarsList" class="input input-sm input-mono tl-target-off" data-pidx="${i}" data-tidx="${ti}" value="${escapeHtml(t.offValue ?? "0")}" placeholder="0" />
              <button class="btn-icon danger tl-target-del" data-pidx="${i}" data-tidx="${ti}" title="Remove variable from timeLim">✕</button>
            </div>
          `
          )
          .join("");

        return `
          <div class="subcard">
            <div class="subcard-top">
              <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
                <span class="subcard-badge badge-timeLim">timeLim</span>
                <span style="font-size:11px;color:var(--text-muted)">Controls <code>${escapeHtml(p.functionVar || "$fun")}</code> (1 between start &amp; end, 0 otherwise) + auto-syncs ON/OFF <code>valCondition</code>s</span>
              </div>
              <button class="btn-icon danger prog-del" data-idx="${i}" title="Delete program">✕</button>
            </div>
            <div class="grid-5">
              <div class="field-group">
                <label class="field-label">Target Function Var (<code>fun</code>)</label>
                <input type="text" list="nodeFunVarsList" class="input input-sm input-mono prog-tl-fun" data-idx="${i}" value="${escapeHtml(p.functionVar)}" placeholder="$lightsON" />
              </div>
              <div class="field-group">
                <label class="field-label">Start Time Var (<code>string</code>)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-tl-start" data-idx="${i}" value="${escapeHtml(p.startVar)}" placeholder="$start" />
              </div>
              <div class="field-group">
                <label class="field-label">End Time Var (<code>string</code>)</label>
                <input type="text" list="nodeVarsList" class="input input-sm input-mono prog-tl-end" data-idx="${i}" value="${escapeHtml(p.endVar)}" placeholder="$end" />
              </div>
              <div class="field-group">
                <label class="field-label">ON valCondition Name (<code>== 1</code>)</label>
                <input type="text" class="input input-sm prog-tl-onname" data-idx="${i}" value="${escapeHtml(onProgName)}" placeholder="light on" />
              </div>
              <div class="field-group">
                <label class="field-label">OFF valCondition Name (<code>== 0</code>)</label>
                <input type="text" class="input input-sm prog-tl-offname" data-idx="${i}" value="${escapeHtml(offProgName)}" placeholder="light off" />
              </div>
            </div>

            <div class="stmt-box">
              <div class="timelim-picker-bar">
                <span style="font-size:11px;font-weight:700;color:var(--text-muted);margin-right:auto;">
                  AFFECTED VARIABLES (SYNCS 2 <code>valCondition</code> PROGRAMS FOR <code>${escapeHtml(p.functionVar || "$fun")} == 1</code> &amp; <code>== 0</code>)
                </span>
                <select class="select select-sm input-mono tl-var-picker" data-pidx="${i}">
                  <optgroup label="Node #${escapeHtml(node.index)} Variables (Local &amp; Global)">
                    ${localVarOpts || `<option value="$c1">$c1</option>`}
                  </optgroup>
                  ${
                    remoteGlobalOpts
                      ? `<optgroup label="Global Variables From Other Nodes">${remoteGlobalOpts}</optgroup>`
                      : ""
                  }
                </select>
                <button class="btn btn-xs btn-primary tl-add-picked-var" data-pidx="${i}">＋ Add Variable</button>
              </div>

              ${
                targets.length === 0
                  ? `<div class="empty-state" style="padding:10px;">No controlled variables added yet. Select a local or global variable above and click "＋ Add Variable" to generate the ON/OFF <code>valCondition</code> programs.</div>`
                  : `
                <div class="timelim-target-header">
                  <span>Variable (Local or <code>$node$var</code>)</span>
                  <span>Value when <code>${escapeHtml(p.functionVar || "$fun")} == 1</code> (ON)</span>
                  <span>Value when <code>${escapeHtml(p.functionVar || "$fun")} == 0</code> (OFF)</span>
                  <span></span>
                </div>
                ${targetRowsHtml}
              `
              }
            </div>
          </div>
        `;
      }
    })
    .join("");

  return `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;programs&gt;</span>
          <span class="card-title">Automation Programs (${node.programs.length})</span>
          <span class="card-subtitle">valCondition, phase, serial, counter &amp; timeLim</span>
        </div>
        <div style="display:flex;align-items:center;gap:12px;flex-wrap:wrap;">
          <label class="checkbox-label" style="font-size:11.5px;font-weight:600;color:var(--text-muted);" title="Automatically create missing variables in <variables> when adding or editing programs">
            <input type="checkbox" id="chkAutoVarsPrograms" ${appState.autoAddVarsPrograms ? "checked" : ""} />
            <span>Add necessary variables</span>
          </label>
          <div style="display:flex;gap:6px;">
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddValCondition" data-tooltip="Add Value Condition (valCondition)" aria-label="Add Value Condition"><span data-fn-icon="condition">⎇</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddPhase" data-tooltip="Add Phase Routine (phase)" aria-label="Add Phase Routine"><span style="font-weight:700;">▶</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddSerial" data-tooltip="Add Serial Program (serial)" aria-label="Add Serial Program"><span data-fn-icon="serial_prog">☷</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddCounter" data-tooltip="Add Counter Program (counter)" aria-label="Add Counter Program"><span data-fn-icon="counter_prog">#</span></button>
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" id="btnAddTimeLim" data-tooltip="Add Time Limit Program (timeLim)" aria-label="Add Time Limit Program"><span data-fn-icon="timer_prog">⏱</span></button>
          </div>
        </div>
      </div>
      <div class="card-body">
        ${
          node.programs.length === 0
            ? `<div class="empty-state">No automation programs in this node.</div>`
            : `<div class="subcard-list">${itemsHtml}</div>`
        }
      </div>
    </div>
  `;
}

// Bind Events Inside Workspace
function bindWorkspaceEvents(node) {
  // Section tabs
  document.querySelectorAll(".section-tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      appState.activeSectionTab = btn.dataset.sec;
      renderWorkspace();
    });
  });

  // Quick Variable Modal Button
  const btnQuickVar = document.getElementById("btnQuickAddVarModal");
  if (btnQuickVar) {
    btnQuickVar.addEventListener("click", () => openQuickVarModal());
  }

  // Duplicate & Delete Node
  const btnDup = document.getElementById("btnDuplicateNode");
  if (btnDup) {
    btnDup.addEventListener("click", () => {
      const clone = JSON.parse(JSON.stringify(node));
      const maxId = appState.model.nodes.reduce((m, n) => Math.max(m, Number(n.index) || 0), 0);
      clone.index = maxId + 1;
      clone.name = `${node.name} Copy`;
      clone.topic = `${clone.index}f`;
      appState.model.nodes.push(clone);
      appState.selectedNodeIdx = appState.model.nodes.length - 1;
      markDirtyAndSync();
      showToast(`Duplicated as Node #${clone.index}`);
    });
  }

  const btnDel = document.getElementById("btnDeleteNode");
  if (btnDel) {
    btnDel.addEventListener("click", () => {
      appState.model.nodes.splice(appState.selectedNodeIdx, 1);
      appState.selectedNodeIdx = Math.max(0, appState.selectedNodeIdx - 1);
      markDirtyAndSync();
      showToast(`Deleted Node #${node.index}`);
    });
  }

  // Header & Meta fields
  const inpNodeIndex = document.getElementById("inpNodeIndex");
  if (inpNodeIndex) {
    inpNodeIndex.addEventListener("input", (e) => {
      node.index = parseInt(e.target.value, 10) || 1;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const inpNodeName = document.getElementById("inpNodeName");
  if (inpNodeName) {
    inpNodeName.addEventListener("input", (e) => {
      node.name = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const inpNodeTopic = document.getElementById("inpNodeTopic");
  if (inpNodeTopic) {
    inpNodeTopic.addEventListener("input", (e) => {
      node.topic = e.target.value.replace(/\s+/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  }

  const selNodeType = document.getElementById("selNodeType");
  if (selNodeType) {
    selNodeType.addEventListener("change", (e) => {
      node.type = e.target.value;
      if (node.type !== "MASTER") node.hasMetaBlock = true;
      if (node.type === "DELEGATE") {
        if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3 };
        if (!node.meta.epoh || node.meta.epoh <= 0) node.meta.epoh = 3;
        if (!Array.isArray(node.delegateReading)) node.delegateReading = [];
        if (!Array.isArray(node.delegateWriting)) node.delegateWriting = [];
        if (node.delegateReading.length === 0) {
          const available = collectAllReadableDelegateVariables(node);
          if (available.length > 0) {
            node.delegateReading.push(available[0].ref);
          }
        }
      }
      markDirtyAndSync();
    });
  }

  const inpMetaEpoh = document.getElementById("inpMetaEpoh");
  if (inpMetaEpoh) {
    inpMetaEpoh.addEventListener("input", (e) => {
      const val = parseInt(e.target.value, 10);
      if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "" };
      node.meta.epoh = !isNaN(val) && val > 0 ? val : 1;
      node.hasMetaBlock = true;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const ensureDelegateUsersArray = () => {
    if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", users: [] };
    if (!Array.isArray(node.meta.users)) node.meta.users = [];
    const legU = String(node.meta.username ?? "").trim();
    if (legU && !node.meta.users.some((r) => r?.username === legU)) {
      node.meta.users.unshift({ username: legU, password: String(node.meta.password ?? "").trim() });
    }
    node.meta.username = "";
    node.meta.password = "";
  };

  document.getElementById("btnAddDelegateExtraUser")?.addEventListener("click", () => {
    ensureDelegateUsersArray();
    node.meta.users.push({ username: "", password: "" });
    node.hasMetaBlock = true;
    markDirtyAndSync();
  });
  document.querySelectorAll(".inp-del-extra-user").forEach((el) => {
    el.addEventListener("input", () => {
      ensureDelegateUsersArray();
      const idx = Number(el.dataset.uidx);
      if (node.meta.users[idx]) {
        node.meta.users[idx].username = el.value.trim();
        syncWithoutFullWorkspaceRerender();
      }
    });
  });
  document.querySelectorAll(".inp-del-extra-pass").forEach((el) => {
    el.addEventListener("input", () => {
      ensureDelegateUsersArray();
      const idx = Number(el.dataset.uidx);
      if (node.meta.users[idx]) {
        node.meta.users[idx].password = el.value.trim();
        syncWithoutFullWorkspaceRerender();
      }
    });
  });
  document.querySelectorAll(".btn-hash-del-extra").forEach((btn) => {
    btn.addEventListener("click", () => {
      const idx = Number(btn.dataset.uidx);
      openDelegateHashDialog(async (plain) => {
        ensureDelegateUsersArray();
        const hash = await sha256Hex(plain);
        if (node.meta.users[idx]) {
          node.meta.users[idx].password = hash;
          const pInp = document.querySelector(`.inp-del-extra-pass[data-uidx="${idx}"]`);
          if (pInp) pInp.value = hash;
          syncWithoutFullWorkspaceRerender();
          showToast("Password converted to SHA-256 hash");
        }
      });
    });
  });
  document.querySelectorAll(".btn-rm-del-extra").forEach((btn) => {
    btn.addEventListener("click", () => {
      ensureDelegateUsersArray();
      const idx = Number(btn.dataset.uidx);
      node.meta.users.splice(idx, 1);
      markDirtyAndSync();
    });
  });

  const btnHashStreamPass = document.getElementById("btnHashStreamPass");
  if (btnHashStreamPass) {
    btnHashStreamPass.addEventListener("click", () => {
      openDelegateHashDialog(async (plain) => {
        const hash = await sha256Hex(plain);
        if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", streamUser: "", streamControls: [] };
        node.meta.password = hash;
        node.hasMetaBlock = true;
        const inp = document.getElementById("inpMetaStreamPass");
        if (inp) inp.value = hash;
        syncWithoutFullWorkspaceRerender();
        showToast("Stream password converted to SHA-256 hash");
      });
    });
  }

  const inpMetaStreamUser = document.getElementById("inpMetaStreamUser");
  if (inpMetaStreamUser) {
    inpMetaStreamUser.addEventListener("input", (e) => {
      if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", streamUser: "", streamControls: [] };
      node.meta.streamUser = e.target.value.trim();
      node.hasMetaBlock = true;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const inpMetaStreamPass = document.getElementById("inpMetaStreamPass");
  if (inpMetaStreamPass) {
    inpMetaStreamPass.addEventListener("input", (e) => {
      if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", streamUser: "", streamControls: [] };
      node.meta.password = e.target.value.trim();
      node.hasMetaBlock = true;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const btnAddStreamControl = document.getElementById("btnAddStreamControl");
  if (btnAddStreamControl) {
    btnAddStreamControl.addEventListener("click", () => {
      if (!node.meta) node.meta = { master: null, slaves: [], epoh: 3, username: "", password: "", streamUser: "", streamControls: [] };
      if (!Array.isArray(node.meta.streamControls)) node.meta.streamControls = [];
      const n = node.meta.streamControls.length + 1;
      node.meta.streamControls.push({ varName: `$streamControl${n}`, mode: "once", extension: ".jpg" });
      node.hasMetaBlock = true;
      markDirtyAndSync();
    });
  }

  document.querySelectorAll(".stream-ctrl-var").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!node.meta?.streamControls?.[idx]) return;
      let val = e.target.value.trim();
      if (val && !val.startsWith("$")) val = "$" + val;
      node.meta.streamControls[idx].varName = val;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".stream-ctrl-mode").forEach((sel) => {
    sel.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!node.meta?.streamControls?.[idx]) return;
      node.meta.streamControls[idx].mode = e.target.value;
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".stream-ctrl-ext").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!node.meta?.streamControls?.[idx]) return;
      node.meta.streamControls[idx].extension = e.target.value.trim() || ".bin";
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".stream-ctrl-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      if (Array.isArray(node.meta?.streamControls)) {
        node.meta.streamControls.splice(idx, 1);
        markDirtyAndSync();
      }
    });
  });

  const btnAddDelegateReading = document.getElementById("btnAddDelegateReading");
  if (btnAddDelegateReading) {
    btnAddDelegateReading.addEventListener("click", () => {
      const picker = document.getElementById("selDelegateAddReading");
      if (!picker || !picker.value) return;
      if (!Array.isArray(node.delegateReading)) node.delegateReading = [];
      if (node.delegateReading.includes(picker.value)) {
        showToast(`${picker.value} is already in <reading>`);
        return;
      }
      node.delegateReading.push(picker.value);
      markDirtyAndSync();
      showToast(`Added ${picker.value} to <reading>`);
    });
  }

  const btnAddDelegateReadingGroup = document.getElementById("btnAddDelegateReadingGroup");
  if (btnAddDelegateReadingGroup) {
    btnAddDelegateReadingGroup.addEventListener("click", () => {
      if (!Array.isArray(node.delegateReading)) node.delegateReading = [];
      const picker = document.getElementById("selDelegateAddReading");
      const firstRef = picker && picker.value ? picker.value : "";
      const initRefs = firstRef ? [firstRef] : [];
      node.delegateReading.push({
        type: "array",
        ref: `[${initRefs.join(", ")}]`,
        refs: initRefs,
        unit: "",
        label: "Sensor Group",
      });
      markDirtyAndSync();
      showToast("Added sensor group to <reading>");
    });
  }

  document.querySelectorAll(".delegate-reading-group-input").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateReading) || !node.delegateReading[idx] || typeof node.delegateReading[idx] !== "object") return;
      const raw = e.target.value;
      const stripped = raw.replace(/^\[|\]$/g, "");
      const refs = stripped.split(",").map((s) => s.trim()).filter(Boolean);
      node.delegateReading[idx].ref = raw.trim();
      node.delegateReading[idx].refs = refs;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-reading-group-unit").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateReading) || !node.delegateReading[idx] || typeof node.delegateReading[idx] !== "object") return;
      node.delegateReading[idx].unit = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-reading-group-label").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateReading) || !node.delegateReading[idx] || typeof node.delegateReading[idx] !== "object") return;
      node.delegateReading[idx].label = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-reading-select").forEach((sel) => {
    sel.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const newVal = e.target.value;
      if (!Array.isArray(node.delegateReading)) node.delegateReading = [];
      const dupIdx = node.delegateReading.indexOf(newVal);
      if (dupIdx !== -1 && dupIdx !== idx) {
        showToast(`${newVal} is already in <reading>`);
        renderWorkspace();
        return;
      }
      node.delegateReading[idx] = newVal;
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".delegate-reading-unit").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const ref = e.target.dataset.ref;
      if (!ref) return;
      if (!node.delegateReadingMeta) node.delegateReadingMeta = {};
      if (!node.delegateReadingMeta[ref]) node.delegateReadingMeta[ref] = { unit: "", label: "" };
      node.delegateReadingMeta[ref].unit = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-reading-label").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const ref = e.target.dataset.ref;
      if (!ref) return;
      if (!node.delegateReadingMeta) node.delegateReadingMeta = {};
      if (!node.delegateReadingMeta[ref]) node.delegateReadingMeta[ref] = { unit: "", label: "" };
      node.delegateReadingMeta[ref].label = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-reading-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      if (Array.isArray(node.delegateReading)) {
        node.delegateReading.splice(idx, 1);
        markDirtyAndSync();
      }
    });
  });

  const btnAddDelegateWriting = document.getElementById("btnAddDelegateWriting");
  if (btnAddDelegateWriting) {
    btnAddDelegateWriting.addEventListener("click", () => {
      const picker = document.getElementById("selDelegateAddWriting");
      if (!picker || !picker.value) return;
      if (!Array.isArray(node.delegateWriting)) node.delegateWriting = [];
      if (node.delegateWriting.some((w) => w.ref === picker.value)) {
        showToast(`${picker.value} is already in <writing>`);
        return;
      }
      const readableVars = collectAllReadableDelegateVariables(node);
      const info = readableVars.find((v) => v.ref === picker.value);
      const isSync = Array.isArray(node.meta?.syncGroups) && node.meta.syncGroups.some((sg) => sg.name === picker.value);
      const inferredType = isSync ? "array" : info ? info.type : "string";
      node.delegateWriting.push({ type: inferredType, ref: picker.value });
      markDirtyAndSync();
      showToast(`Added ${inferredType} ${picker.value} to <writing>`);
    });
  }

  const btnAddDelegateSyncGroup = document.getElementById("btnAddDelegateSyncGroup");
  if (btnAddDelegateSyncGroup) {
    btnAddDelegateSyncGroup.addEventListener("click", () => {
      if (!node.meta || typeof node.meta !== "object") node.meta = {};
      if (!Array.isArray(node.meta.syncGroups)) node.meta.syncGroups = [];
      let nextNum = node.meta.syncGroups.length + 1;
      while (node.meta.syncGroups.some((g) => g.name === `$group_${nextNum}`)) nextNum++;
      const picker = document.getElementById("selDelegateAddWriting");
      const firstRef = picker && picker.value && /^\$[0-9]+\$/.test(picker.value) ? picker.value : "$1$rf";
      node.meta.syncGroups.push({ name: `$group_${nextNum}`, refs: [firstRef], label: "" });
      markDirtyAndSync();
    });
  }

  document.querySelectorAll(".delegate-sync-name").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.meta?.syncGroups) || !node.meta.syncGroups[idx]) return;
      let val = e.target.value.trim().replace(/\s+/g, "");
      if (val && !val.startsWith("$")) val = "$" + val;
      node.meta.syncGroups[idx].name = val;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-sync-refs").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.meta?.syncGroups) || !node.meta.syncGroups[idx]) return;
      const stripped = e.target.value.trim().replace(/^\[|\]$/g, "");
      node.meta.syncGroups[idx].refs = stripped.split(",").map((s) => s.trim()).filter(Boolean);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-sync-label").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.meta?.syncGroups) || !node.meta.syncGroups[idx]) return;
      node.meta.syncGroups[idx].label = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-sync-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      if (Array.isArray(node.meta?.syncGroups)) {
        node.meta.syncGroups.splice(idx, 1);
        markDirtyAndSync();
      }
    });
  });

  const btnAddDelegateWritingGroup = document.getElementById("btnAddDelegateWritingGroup");
  if (btnAddDelegateWritingGroup) {
    btnAddDelegateWritingGroup.addEventListener("click", () => {
      if (!Array.isArray(node.delegateWriting)) node.delegateWriting = [];
      const picker = document.getElementById("selDelegateAddWriting");
      const firstRef = picker && picker.value ? picker.value : "";
      const initRefs = firstRef ? [firstRef] : [];
      node.delegateWriting.push({ type: "array", ref: `[${initRefs.join(", ")}]`, refs: initRefs, unit: "", label: "Control Group" });
      markDirtyAndSync();
    });
  }

  document.querySelectorAll(".delegate-arr-add-btn").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const scope = e.currentTarget.dataset.scope;
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      const sel = document.querySelector(`.delegate-arr-picker[data-scope="${scope}"][data-idx="${idx}"]`);
      const val = sel ? sel.value.trim() : "";
      if (!val) return;
      if (scope === "writing") {
        const item = node.delegateWriting?.[idx];
        if (!item) return;
        const refs = Array.isArray(item.refs) ? [...item.refs] : String(item.ref || "").slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        if (refs.includes(val)) {
          showToast(`${val} is already in this array`);
          return;
        }
        refs.push(val);
        item.type = "array";
        item.refs = refs;
        item.ref = `[${refs.join(", ")}]`;
      } else if (scope === "reading") {
        const item = node.delegateReading?.[idx];
        if (!item || typeof item !== "object") return;
        const refs = Array.isArray(item.refs) ? [...item.refs] : String(item.ref || "").slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        if (refs.includes(val)) {
          showToast(`${val} is already in this sensor group`);
          return;
        }
        refs.push(val);
        item.refs = refs;
        item.ref = `[${refs.join(", ")}]`;
      } else if (scope === "sync") {
        const sg = node.meta?.syncGroups?.[idx];
        if (!sg) return;
        const refs = Array.isArray(sg.refs) ? [...sg.refs] : [];
        if (refs.includes(val)) {
          showToast(`${val} is already in ${sg.name}`);
          return;
        }
        refs.push(val);
        sg.refs = refs;
      }
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".delegate-arr-chip-del").forEach((delBtn) => {
    delBtn.addEventListener("click", (e) => {
      const scope = e.currentTarget.dataset.scope;
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      const mIdx = parseInt(e.currentTarget.dataset.midx, 10);
      if (scope === "writing") {
        const item = node.delegateWriting?.[idx];
        if (!item) return;
        const refs = Array.isArray(item.refs) ? [...item.refs] : String(item.ref || "").slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        refs.splice(mIdx, 1);
        item.refs = refs;
        item.ref = `[${refs.join(", ")}]`;
      } else if (scope === "reading") {
        const item = node.delegateReading?.[idx];
        if (!item || typeof item !== "object") return;
        const refs = Array.isArray(item.refs) ? [...item.refs] : String(item.ref || "").slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        refs.splice(mIdx, 1);
        item.refs = refs;
        item.ref = `[${refs.join(", ")}]`;
      } else if (scope === "sync") {
        const sg = node.meta?.syncGroups?.[idx];
        if (!sg || !Array.isArray(sg.refs)) return;
        sg.refs.splice(mIdx, 1);
      }
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".delegate-writing-group-input").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateWriting) || !node.delegateWriting[idx]) return;
      const raw = e.target.value;
      const stripped = raw.replace(/^\[|\]$/g, "");
      const refs = stripped.split(",").map((s) => s.trim()).filter(Boolean);
      node.delegateWriting[idx].ref = raw.trim();
      node.delegateWriting[idx].refs = refs;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-writing-type-select").forEach((sel) => {
    sel.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateWriting) || !node.delegateWriting[idx]) return;
      const nextType = e.target.value;
      const curItem = node.delegateWriting[idx];
      const curRef = String(curItem.ref || "").trim();
      const isCurrentlyBracketArray = curRef.startsWith("[");
      const isSyncGroupName = Array.isArray(node.meta?.syncGroups) && node.meta.syncGroups.some((sg) => sg.name === curRef);
      if (nextType === "array" && !isCurrentlyBracketArray && !isSyncGroupName) {
        const initRefs = curRef ? [curRef] : [];
        curItem.type = "array";
        curItem.refs = initRefs;
        curItem.ref = `[${initRefs.join(", ")}]`;
      } else if (nextType !== "array" && isCurrentlyBracketArray) {
        const refs = Array.isArray(curItem.refs) && curItem.refs.length > 0
          ? curItem.refs
          : curRef.slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
        curItem.type = nextType;
        curItem.ref = refs[0] || "$1$f1";
        delete curItem.refs;
      } else {
        curItem.type = nextType;
      }
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".delegate-writing-select").forEach((sel) => {
    sel.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const newVal = e.target.value;
      if (!Array.isArray(node.delegateWriting)) node.delegateWriting = [];
      const dupIdx = node.delegateWriting.findIndex((w) => w.ref === newVal);
      if (dupIdx !== -1 && dupIdx !== idx) {
        showToast(`${newVal} is already in <writing>`);
        renderWorkspace();
        return;
      }
      const readableVars = collectAllReadableDelegateVariables(node);
      const info = readableVars.find((v) => v.ref === newVal);
      node.delegateWriting[idx] = {
        type: info ? info.type : node.delegateWriting[idx]?.type || "string",
        ref: newVal,
      };
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".delegate-writing-unit").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateWriting) || !node.delegateWriting[idx]) return;
      node.delegateWriting[idx].unit = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-writing-label").forEach((inp) => {
    inp.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (!Array.isArray(node.delegateWriting) || !node.delegateWriting[idx]) return;
      node.delegateWriting[idx].label = e.target.value.replace(/"/g, "");
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".delegate-writing-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      if (Array.isArray(node.delegateWriting)) {
        node.delegateWriting.splice(idx, 1);
        markDirtyAndSync();
      }
    });
  });

  const inpMetaMaster = document.getElementById("inpMetaMaster");
  if (inpMetaMaster) {
    inpMetaMaster.addEventListener("input", (e) => {
      const val = e.target.value.trim();
      node.meta.master = val === "" ? null : parseInt(val, 10);
      node.hasMetaBlock = true;
      syncWithoutFullWorkspaceRerender();
    });
  }

  const inpMetaMainEpoch = document.getElementById("inpMetaMainEpoch");
  if (inpMetaMainEpoch) {
    inpMetaMainEpoch.addEventListener("input", (e) => {
      const val = e.target.value.trim();
      if (val === "") {
        node.meta.mainEpoch = null;
      } else {
        const num = parseFloat(val);
        node.meta.mainEpoch = !isNaN(num) ? num : val;
        node.hasMetaBlock = true;
      }
      syncWithoutFullWorkspaceRerender();
    });
  }

  const inpMetaSlaves = document.getElementById("inpMetaSlaves");
  if (inpMetaSlaves) {
    inpMetaSlaves.addEventListener("input", (e) => {
      const nums = e.target.value.match(/[0-9]+/g);
      node.meta.slaves = nums ? nums.map((n) => parseInt(n, 10)) : [];
      node.hasMetaBlock = true;
      syncWithoutFullWorkspaceRerender();
    });
  }

  document.querySelectorAll(".slave-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      const targetId = parseInt(chip.dataset.slaveId, 10);
      const list = node.meta.slaves || [];
      const idx = list.indexOf(targetId);
      if (idx === -1) {
        list.push(targetId);
      } else {
        list.splice(idx, 1);
      }
      node.meta.slaves = list;
      node.hasMetaBlock = true;
      markDirtyAndSync();
    });
  });

  // Variables Events
  const btnAddVariable = document.getElementById("btnAddVariable");
  if (btnAddVariable) {
    btnAddVariable.addEventListener("click", () => {
      const nextNum = node.variables.length + 1;
      node.variables.push({
        isGlobal: false,
        type: "int",
        name: `$var${nextNum}`,
        value: "0",
      });
      markDirtyAndSync();
    });
  }

  const btnAddArrayVariable = document.getElementById("btnAddArrayVariable");
  if (btnAddArrayVariable) {
    btnAddArrayVariable.addEventListener("click", () => {
      const arrCount = node.variables.filter((v) => v.type === "array").length + 1;
      node.variables.push({
        isGlobal: false,
        type: "array",
        name: `$arr${arrCount}`,
        value: "[]",
      });
      markDirtyAndSync();
      showToast(`Created array variable $arr${arrCount} — pick variables from its dropdown`);
    });
  }

  const btnAddVarPresetSensor = document.getElementById("btnAddVarPresetSensor");
  if (btnAddVarPresetSensor) {
    btnAddVarPresetSensor.addEventListener("click", () => {
      ensureVariable(node, "$e1", "int", "10", true);
      const resIdx = node.variables.filter((v) => v.name.startsWith("$res")).length + 1;
      const resName = `$res0${resIdx}`;
      ensureVariable(node, resName, "float", "0.0", true);
      markDirtyAndSync();
      showToast(`Added sensor variables $e1 & ${resName}`);
    });
  }

  const btnAddVarPresetSwitch = document.getElementById("btnAddVarPresetSwitch");
  if (btnAddVarPresetSwitch) {
    btnAddVarPresetSwitch.addEventListener("click", () => {
      const swIdx = node.variables.filter((v) => /^\$c[0-9]+$/.test(v.name)).length + 1;
      ensureVariable(node, `$c${swIdx}`, "int", "0", true);
      ensureVariable(node, `$f${swIdx}`, "string", "", false);
      markDirtyAndSync();
      showToast(`Added switch variables $c${swIdx} & $f${swIdx}`);
    });
  }

  document.querySelectorAll(".var-global").forEach((el) => {
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      node.variables[idx].isGlobal = e.target.checked;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".var-type").forEach((el) => {
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (getTimestampVarNamesSet(node).has(node.variables[idx].name)) {
        node.variables[idx].type = "int";
        node.variables[idx].value = "0";
        e.target.value = "int";
        markDirtyAndSync();
        showToast(`Timestamp variable ${node.variables[idx].name} must remain int = 0`);
        return;
      }
      const newType = e.target.value;
      node.variables[idx].type = newType;
      if (newType === "array" && !String(node.variables[idx].value).trim().startsWith("[")) {
        node.variables[idx].value = "[]";
      }
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".var-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      let val = e.target.value.trim();
      if (val && !val.startsWith("$")) val = "$" + val;
      node.variables[idx].name = val;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".var-val").forEach((el) => {
    el.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (getTimestampVarNamesSet(node).has(node.variables[idx].name)) {
        node.variables[idx].type = "int";
        node.variables[idx].value = "0";
        e.target.value = "0";
        syncWithoutFullWorkspaceRerender();
        return;
      }
      node.variables[idx].value = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      if (getTimestampVarNamesSet(node).has(node.variables[idx].name)) {
        node.variables[idx].type = "int";
        node.variables[idx].value = "0";
        e.target.value = "0";
        markDirtyAndSync();
        showToast(`Timestamp variable ${node.variables[idx].name} is locked to 0`);
        return;
      }
      if (node.variables[idx].type === "array") {
        markDirtyAndSync();
      }
    });
  });

  document.querySelectorAll(".var-arr-add").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      const picker = document.querySelector(`.var-arr-picker[data-idx="${idx}"]`);
      if (!picker || !picker.value) return;
      node.variables[idx].value = appendTokenToArrayString(node.variables[idx].value, picker.value);
      markDirtyAndSync();
      showToast(`Added ${picker.value} to ${node.variables[idx].name}`);
    });
  });

  document.querySelectorAll(".array-chip-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const vidx = parseInt(e.currentTarget.dataset.vidx, 10);
      const tidx = parseInt(e.currentTarget.dataset.tidx, 10);
      const items = parseArrayTokens(node.variables[vidx].value);
      items.splice(tidx, 1);
      node.variables[vidx].value = `[${items.join(", ")}]`;
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".var-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      node.variables.splice(idx, 1);
      markDirtyAndSync();
    });
  });

  // Sensors & Signals Events
  const chkAutoVarsSensors = document.getElementById("chkAutoVarsSensors");
  if (chkAutoVarsSensors) {
    chkAutoVarsSensors.addEventListener("change", (e) => {
      appState.autoAddVarsSensors = e.target.checked;
      if (appState.autoAddVarsSensors) {
        let added = 0;
        for (const s of node.sensors) {
          if (s.senType === "signal") {
            if (s.readings && ensureVariable(node, s.readings, "string", "", true)) added++;
          } else {
            if (s.epoch && s.epoch !== "NULL" && ensureVariable(node, s.epoch, "int", "10", true)) added++;
            if (s.readings && ensureVariable(node, s.readings, "float", "0.0", true)) added++;
          }
        }
        if (added > 0) {
          markDirtyAndSync();
          showToast(`Auto-created ${added} missing sensor/signal variable${added > 1 ? "s" : ""}`);
        }
      }
    });
  }

  const btnAddSensor = document.getElementById("btnAddSensor");
  if (btnAddSensor) {
    btnAddSensor.addEventListener("click", () => {
      const hwIdx = node.sensors.filter((s) => s.senType !== "signal").length;
      const resName = `$res0${hwIdx + 1}`;
      if (appState.autoAddVarsSensors) {
        ensureVariable(node, "$e1", "int", "10", true);
        ensureVariable(node, resName, "float", "0.0", true);
      }
      node.sensors.push({
        senType: "sensor",
        name: hwIdx === 0 ? "temp" : `sensor${hwIdx}`,
        index: hwIdx,
        epoch: "$e1",
        readings: resName,
      });
      markDirtyAndSync();
    });
  }

  const btnAddSignal = document.getElementById("btnAddSignal");
  if (btnAddSignal) {
    btnAddSignal.addEventListener("click", () => {
      const sigIdx = node.sensors.filter((s) => s.senType === "signal").length;
      const sigVarName = `$sig0${sigIdx + 1}`;
      if (appState.autoAddVarsSensors) {
        ensureVariable(node, sigVarName, "string", "", true);
      }
      node.sensors.push({
        senType: "signal",
        name: sigIdx === 0 ? "signal0" : `signal${sigIdx}`,
        index: sigIdx,
        epoch: "NULL",
        readings: sigVarName,
      });
      markDirtyAndSync();
    });
  }

  document.querySelectorAll(".sen-type").forEach((el) => {
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const nextKind = e.target.value === "signal" ? "signal" : "sensor";
      node.sensors[idx].senType = nextKind;
      if (nextKind === "signal") {
        node.sensors[idx].epoch = "NULL";
      } else if (!node.sensors[idx].epoch || node.sensors[idx].epoch === "NULL") {
        node.sensors[idx].epoch = "$e1";
      }
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".sen-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.sensors[parseInt(e.target.dataset.idx, 10)].name = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".sen-index").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.sensors[parseInt(e.target.dataset.idx, 10)].index = parseInt(e.target.value, 10) || 0;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".sen-epoch").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.sensors[parseInt(e.target.dataset.idx, 10)].epoch = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsSensors && val && val !== "NULL") {
        if (ensureVariable(node, val, "int", "10", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".sen-readings").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.sensors[parseInt(e.target.dataset.idx, 10)].readings = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const val = e.target.value.trim();
      const isSig = node.sensors[idx] && node.sensors[idx].senType === "signal";
      if (appState.autoAddVarsSensors && val) {
        if (ensureVariable(node, val, isSig ? "string" : "float", isSig ? "" : "0.0", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".sen-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      node.sensors.splice(parseInt(e.currentTarget.dataset.idx, 10), 1);
      markDirtyAndSync();
    });
  });

  // Elements Events
  const chkAutoVarsElements = document.getElementById("chkAutoVarsElements");
  if (chkAutoVarsElements) {
    chkAutoVarsElements.addEventListener("change", (e) => {
      appState.autoAddVarsElements = e.target.checked;
      if (appState.autoAddVarsElements) {
        let added = 0;
        for (const el of node.elements) {
          if (el.elType === "switch") {
            if (ensureVariable(node, el.value, "int", "0", true)) added++;
            if (ensureVariable(node, el.force, "string", "", false)) added++;
          } else if (el.elType === "trigger") {
            if (ensureVariable(node, el.value, "string", "0", false)) added++;
            if (ensureVariable(node, el.force, "string", "", false)) added++;
          } else if (el.elType === "list") {
            if (ensureVariable(node, el.listValues, "array", "[0, 1, 2]", false)) added++;
            if (ensureVariable(node, el.listNames, "array", '["off", "cooling", "heating"]', false)) added++;
            if (ensureVariable(node, el.state, "int", "0", false)) added++;
            if (ensureVariable(node, el.force, "string", "", false)) added++;
          }
        }
        if (added > 0) {
          markDirtyAndSync();
          showToast(`Auto-created ${added} missing element variable${added > 1 ? "s" : ""}`);
        }
      }
    });
  }

  const btnAddSwitch = document.getElementById("btnAddSwitch");
  if (btnAddSwitch) {
    btnAddSwitch.addEventListener("click", () => {
      const swCount = node.elements.filter((e) => e.elType === "switch").length;
      const cVar = `$c${swCount + 1}`;
      const fVar = `$f${swCount + 1}`;
      if (appState.autoAddVarsElements) {
        ensureVariable(node, cVar, "int", "0", true);
        ensureVariable(node, fVar, "string", "", false);
      }
      node.elements.push({
        elType: "switch",
        name: `switch${swCount}`,
        index: swCount,
        value: cVar,
        force: fVar,
      });
      markDirtyAndSync();
    });
  }

  const btnAddTrigger = document.getElementById("btnAddTrigger");
  if (btnAddTrigger) {
    btnAddTrigger.addEventListener("click", () => {
      const trCount = node.elements.filter((e) => e.elType === "trigger").length;
      const tVar = `$t${trCount + 1}`;
      const ftVar = `$ft${trCount + 1}`;
      if (appState.autoAddVarsElements) {
        ensureVariable(node, tVar, "string", "0", false);
        ensureVariable(node, ftVar, "string", "", false);
      }
      node.elements.push({
        elType: "trigger",
        name: `trigger${trCount}`,
        index: trCount,
        value: tVar,
        force: ftVar,
      });
      markDirtyAndSync();
    });
  }

  const btnAddList = document.getElementById("btnAddList");
  if (btnAddList) {
    btnAddList.addEventListener("click", () => {
      const lCount = node.elements.filter((e) => e.elType === "list").length;
      const suffix = lCount + 1;
      if (appState.autoAddVarsElements) {
        ensureVariable(node, `$lv${suffix}`, "array", "[0, 1, 2]", false);
        ensureVariable(node, `$ln${suffix}`, "array", '["off", "cooling", "heating"]', false);
        ensureVariable(node, `$l${suffix}`, "int", "0", false);
        ensureVariable(node, `$lf${suffix}`, "string", "", false);
      }
      node.elements.push({
        elType: "list",
        name: `list${lCount}`,
        index: lCount,
        listValues: `$lv${suffix}`,
        listNames: `$ln${suffix}`,
        state: `$l${suffix}`,
        force: `$lf${suffix}`,
      });
      markDirtyAndSync();
    });
  }

  document.querySelectorAll(".el-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].name = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".el-index").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].index = parseInt(e.target.value, 10) || 0;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".el-value").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].value = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const elem = node.elements[idx];
      const val = e.target.value.trim();
      if (appState.autoAddVarsElements && val) {
        const isSw = elem.elType === "switch";
        if (ensureVariable(node, val, isSw ? "int" : "string", "0", isSw)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".el-force").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].force = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsElements && val) {
        if (ensureVariable(node, val, "string", "", false)) {
          markDirtyAndSync();
          showToast(`Auto-added force variable ${val} (string = "")`);
        }
      }
    });
  });

  document.querySelectorAll(".el-listValues").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].listValues = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsElements && val) {
        if (ensureVariable(node, val, "array", "[0, 1, 2]", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".el-listNames").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].listNames = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsElements && val) {
        if (ensureVariable(node, val, "array", '["off", "cooling", "heating"]', false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".el-state").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.elements[parseInt(e.target.dataset.idx, 10)].state = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsElements && val) {
        if (ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".el-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      node.elements.splice(parseInt(e.currentTarget.dataset.idx, 10), 1);
      markDirtyAndSync();
    });
  });

  // Programs Events
  const chkAutoVarsPrograms = document.getElementById("chkAutoVarsPrograms");
  if (chkAutoVarsPrograms) {
    chkAutoVarsPrograms.addEventListener("change", (e) => {
      appState.autoAddVarsPrograms = e.target.checked;
      if (appState.autoAddVarsPrograms) {
        let added = 0;
        for (const p of node.programs) {
          if (p.funName && ensureVariable(node, p.funName, "fun", "0", false)) added++;
          if (p.progType === "valCondition") {
            for (const c of p.conditions || []) {
              if (c.left && c.left.startsWith("$") && ensureVariable(node, c.left, "int", "0", true)) added++;
              if (c.right && c.right.startsWith("$") && ensureVariable(node, c.right, "int", "0", false)) added++;
            }
            for (const r of p.results || []) {
              if (r.left && r.left.startsWith("$") && ensureVariable(node, r.left, "int", "0", true)) added++;
              if (r.right && r.right.startsWith("$") && ensureVariable(node, r.right, "int", "0", false)) added++;
            }
          } else if (p.progType === "phase") {
            for (const st of p.statements || []) {
              if (st.op === "wait") {
                if (st.right && String(st.right).startsWith("$") && ensureVariable(node, st.right, "float", "1.0", false)) added++;
              } else {
                if (st.left && String(st.left).startsWith("$") && ensureVariable(node, st.left, "int", "0", true)) added++;
                if (st.right && String(st.right).startsWith("$") && ensureVariable(node, st.right, "int", "0", false)) added++;
              }
            }
          } else if (p.progType === "serial") {
            if (p.switches && ensureVariable(node, p.switches, "array", "[$c1]", false)) added++;
            if (p.epoch && ensureVariable(node, p.epoch, "int", "10", false)) added++;
            if (p.time && ensureVariable(node, p.time, "int", "0", false)) added++;
            if (p.lastIndex && ensureVariable(node, p.lastIndex, "int", "0", false)) added++;
          } else if (p.progType === "counter") {
            if (p.epoch && String(p.epoch).startsWith("$") && ensureVariable(node, p.epoch, "int", "10", false)) added++;
            if (p.targetVar && ensureVariable(node, p.targetVar, "int", "0", true)) added++;
            if (p.tick && ensureVariable(node, p.tick, "int", "0", false)) added++;
          } else if (p.progType === "timeLim") {
            if (p.functionVar && ensureVariable(node, p.functionVar, "fun", "0", false)) added++;
            if (p.startVar && ensureVariable(node, p.startVar, "string", "19:20", false)) added++;
            if (p.endVar && ensureVariable(node, p.endVar, "string", "6:00", false)) added++;
            for (const t of p.targets || []) {
              if (t.variable && ensureVariable(node, t.variable, "int", "0", true)) added++;
            }
          }
        }
        if (added > 0) {
          markDirtyAndSync();
          showToast(`Auto-created ${added} missing program variable${added > 1 ? "s" : ""}`);
        }
      }
    });
  }

  const btnAddValCondition = document.getElementById("btnAddValCondition");
  if (btnAddValCondition) {
    btnAddValCondition.addEventListener("click", () => {
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, "$c1", "int", "0", true);
      }
      node.programs.push({
        progType: "valCondition",
        funName: "",
        name: `condition ${node.programs.length + 1}`,
        conditions: [{ left: "$c1", op: "==", right: "0" }],
        results: [{ left: "$c1", op: "=", right: "1" }],
      });
      markDirtyAndSync();
    });
  }

  const btnAddPhase = document.getElementById("btnAddPhase");
  if (btnAddPhase) {
    btnAddPhase.addEventListener("click", () => {
      const existingPhases = node.programs.filter((p) => p.progType === "phase");
      let idx = existingPhases.length + 1;
      let funVar = idx === 1 ? "$ff" : `$ff${idx}`;
      const usedFun = new Set([
        ...existingPhases.map((p) => p.funName),
        ...(node.variables || []).map((v) => v.name),
      ]);
      while (usedFun.has(funVar) && existingPhases.some((p) => p.funName === funVar)) {
        idx++;
        funVar = `$ff${idx}`;
      }
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, funVar, "fun", "0", false);
        ensureVariable(node, "$a", "int", "0", false);
        ensureVariable(node, "$b", "int", "0", false);
      }
      node.programs.push({
        progType: "phase",
        funName: funVar,
        statements: [
          { left: "$a", op: "=", right: "1" },
          { left: "wait", op: "wait", right: "2.5" },
          { left: "$b", op: "=", right: "10" },
        ],
      });
      markDirtyAndSync();
    });
  }

  const btnAddSerial = document.getElementById("btnAddSerial");
  if (btnAddSerial) {
    btnAddSerial.addEventListener("click", () => {
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, "$c1", "int", "0", true);
        ensureVariable(node, "$listOfSwitches", "array", "[$c1]", false);
        ensureVariable(node, "$switchEp", "int", "10", false);
        ensureVariable(node, "$time", "int", "0", false);
        ensureVariable(node, "$lastIndex", "int", "0", false);
      }
      node.programs.push({
        progType: "serial",
        funName: "",
        name: "serial row",
        switches: "$listOfSwitches",
        epoch: "$switchEp",
        time: "$time",
        lastIndex: "$lastIndex",
      });
      markDirtyAndSync();
    });
  }

  const btnAddCounter = document.getElementById("btnAddCounter");
  if (btnAddCounter) {
    btnAddCounter.addEventListener("click", () => {
      const cntIdx = node.programs.filter((p) => p.progType === "counter").length + 1;
      const tickVarName = cntIdx === 1 ? "$tick" : `$tick${cntIdx}`;
      const epochVarName = cntIdx === 1 ? "$cntEp" : `$cntEp${cntIdx}`;
      const firstSw = (node.elements || []).find((el) => el.elType === "switch");
      const defaultTarget = firstSw ? firstSw.value : "$c1";
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, defaultTarget, "int", "0", true);
        ensureVariable(node, epochVarName, "int", "10", false);
        ensureVariable(node, tickVarName, "int", "0", false);
      }
      node.programs.push({
        progType: "counter",
        funName: "",
        name: `counter ${cntIdx}`,
        direction: 1,
        epoch: epochVarName,
        targetVar: defaultTarget,
        tick: tickVarName,
      });
      markDirtyAndSync();
    });
  }

  const btnAddTimeLim = document.getElementById("btnAddTimeLim");
  if (btnAddTimeLim) {
    btnAddTimeLim.addEventListener("click", () => {
      const existingTimeLims = node.programs.filter((p) => p.progType === "timeLim").length;
      const funVarName = existingTimeLims === 0 ? "$lightsON" : `$lightsON${existingTimeLims + 1}`;
      const cleanName = funVarName.replace(/^\$/, "");

      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, funVarName, "fun", "0", false);
        ensureVariable(node, "$start", "string", "19:20", false);
        ensureVariable(node, "$end", "string", "6:00", false);
        ensureVariable(node, "$c1", "int", "0", true);
      }

      const newTl = {
        progType: "timeLim",
        functionVar: funVarName,
        startVar: "$start",
        endVar: "$end",
        onProgName: existingTimeLims === 0 ? "light on" : `${cleanName} on`,
        offProgName: existingTimeLims === 0 ? "light off" : `${cleanName} off`,
        targets: [{ variable: "$c1", onValue: "1", offValue: "0" }],
      };

      node.programs.push(newTl);
      syncTimeLimValConditions(node, newTl);
      markDirtyAndSync();
      showToast(`Created timeLim(${funVarName}) + 2 linked valCondition programs`);
    });
  }

  document.querySelectorAll(".prog-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      const idx = parseInt(e.currentTarget.dataset.idx, 10);
      const targetProg = node.programs[idx];
      if (targetProg && targetProg.progType === "timeLim") {
        targetProg.targets = [];
        syncTimeLimValConditions(node, targetProg);
        const newIdx = node.programs.indexOf(targetProg);
        if (newIdx !== -1) node.programs.splice(newIdx, 1);
      } else {
        node.programs.splice(idx, 1);
        hydrateTimeLimTargetsFromPrograms(node.programs);
      }
      markDirtyAndSync();
    });
  });

  // valCondition inputs
  document.querySelectorAll(".prog-vc-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].name = e.target.value;
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".prog-vc-fun").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].funName = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "fun", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added fun variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".vc-add-cond").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, "$c1", "int", "0", true);
      }
      node.programs[pidx].conditions.push({ left: "$c1", op: "==", right: "1" });
      hydrateTimeLimTargetsFromPrograms(node.programs);
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".vc-add-res").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, "$c1", "int", "0", true);
      }
      node.programs[pidx].results.push({ left: "$c1", op: "=", right: "1" });
      hydrateTimeLimTargetsFromPrograms(node.programs);
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".vc-cond-left").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, cidx } = e.target.dataset;
      node.programs[pidx].conditions[cidx].left = e.target.value.trim();
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".vc-cond-op").forEach((el) => {
    el.addEventListener("change", (e) => {
      const { pidx, cidx } = e.target.dataset;
      node.programs[pidx].conditions[cidx].op = e.target.value;
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".vc-cond-right").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, cidx } = e.target.dataset;
      node.programs[pidx].conditions[cidx].right = e.target.value.trim();
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".vc-cond-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      const { pidx, cidx } = e.currentTarget.dataset;
      if (node.programs[pidx].conditions.length > 1) {
        node.programs[pidx].conditions.splice(parseInt(cidx, 10), 1);
        hydrateTimeLimTargetsFromPrograms(node.programs);
        markDirtyAndSync();
      }
    });
  });

  document.querySelectorAll(".vc-res-left").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, ridx } = e.target.dataset;
      node.programs[pidx].results[ridx].left = e.target.value.trim();
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".vc-res-op").forEach((el) => {
    el.addEventListener("change", (e) => {
      const { pidx, ridx } = e.target.dataset;
      node.programs[pidx].results[ridx].op = e.target.value;
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".vc-res-right").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, ridx } = e.target.dataset;
      node.programs[pidx].results[ridx].right = e.target.value.trim();
      hydrateTimeLimTargetsFromPrograms(node.programs);
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".vc-res-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      const { pidx, ridx } = e.currentTarget.dataset;
      if (node.programs[pidx].results.length > 1) {
        node.programs[pidx].results.splice(parseInt(ridx, 10), 1);
        hydrateTimeLimTargetsFromPrograms(node.programs);
        markDirtyAndSync();
      }
    });
  });

  // Serial inputs
  document.querySelectorAll(".prog-ser-fun").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].funName = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "fun", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added fun variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-ser-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].name = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".prog-ser-switches").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].switches = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "array", "[$c1]", false)) {
          markDirtyAndSync();
          showToast(`Auto-added array variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-ser-epoch").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].epoch = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "int", "10", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  const bindTimestampProgramVar = (selector, progField) => {
    document.querySelectorAll(selector).forEach((el) => {
      el.addEventListener("input", (e) => {
        node.programs[parseInt(e.target.dataset.idx, 10)][progField] = e.target.value.trim();
        syncWithoutFullWorkspaceRerender();
      });
      el.addEventListener("change", (e) => {
        const val = e.target.value.trim();
        if (!val || !val.startsWith("$")) return;
        if (appState.autoAddVarsPrograms && ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val} (int = 0)`);
        } else if (enforceTimestampVarZero(node, val)) {
          markDirtyAndSync();
          showToast(`Locked timestamp variable ${val} to int = 0`);
        } else {
          markDirtyAndSync();
        }
      });
    });
  };
  bindTimestampProgramVar(".prog-ser-time", "time");

  document.querySelectorAll(".prog-ser-last").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].lastIndex = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  // Counter inputs
  document.querySelectorAll(".prog-ph-fun").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].funName = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "fun", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added fun variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".ph-add-stmt").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      if (appState.autoAddVarsPrograms) {
        ensureVariable(node, "$c1", "int", "0", true);
      }
      node.programs[pidx].statements.push({ left: "$c1", op: "=", right: "1" });
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".ph-add-wait").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      node.programs[pidx].statements.push({ left: "wait", op: "wait", right: "2.5" });
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".ph-wait-dur").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, sidx } = e.target.dataset;
      node.programs[pidx].statements[sidx].right = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "float", "1.0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".ph-stmt-left").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, sidx } = e.target.dataset;
      node.programs[pidx].statements[sidx].left = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".ph-stmt-right").forEach((el) => {
    el.addEventListener("input", (e) => {
      const { pidx, sidx } = e.target.dataset;
      node.programs[pidx].statements[sidx].right = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".ph-stmt-up").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      const sidx = parseInt(e.currentTarget.dataset.sidx, 10);
      const arr = node.programs[pidx]?.statements;
      if (Array.isArray(arr) && sidx > 0) {
        [arr[sidx - 1], arr[sidx]] = [arr[sidx], arr[sidx - 1]];
        markDirtyAndSync();
      }
    });
  });

  document.querySelectorAll(".ph-stmt-down").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      const sidx = parseInt(e.currentTarget.dataset.sidx, 10);
      const arr = node.programs[pidx]?.statements;
      if (Array.isArray(arr) && sidx >= 0 && sidx < arr.length - 1) {
        [arr[sidx], arr[sidx + 1]] = [arr[sidx + 1], arr[sidx]];
        markDirtyAndSync();
      }
    });
  });

  document.querySelectorAll(".ph-stmt-del").forEach((el) => {
    el.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      const sidx = parseInt(e.currentTarget.dataset.sidx, 10);
      const arr = node.programs[pidx]?.statements;
      if (Array.isArray(arr) && arr.length > 1) {
        arr.splice(sidx, 1);
        markDirtyAndSync();
      }
    });
  });

  document.querySelectorAll(".prog-cnt-fun").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].funName = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "fun", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added fun variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-cnt-name").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].name = e.target.value;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".prog-cnt-dir").forEach((el) => {
    el.addEventListener("change", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].direction = parseInt(e.target.value, 10) === 0 ? 0 : 1;
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".prog-cnt-epoch").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].epoch = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "10", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-cnt-target").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].targetVar = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val && val.startsWith("$")) {
        if (ensureVariable(node, val, "int", "0", true)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  bindTimestampProgramVar(".prog-cnt-tick", "tick");

  // timeLim inputs & linked valConditions
  document.querySelectorAll(".prog-tl-fun").forEach((el) => {
    el.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const tlProg = node.programs[idx];
      const oldFun = tlProg.functionVar;
      let newFun = e.target.value.trim();
      if (newFun && !newFun.startsWith("$")) newFun = "$" + newFun;
      tlProg.functionVar = newFun;
      syncTimeLimValConditions(node, tlProg, oldFun);
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "fun", "0", false)) {
          markDirtyAndSync();
          showToast(`Auto-added fun variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-tl-start").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].startVar = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "string", "19:20", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-tl-end").forEach((el) => {
    el.addEventListener("input", (e) => {
      node.programs[parseInt(e.target.dataset.idx, 10)].endVar = e.target.value.trim();
      syncWithoutFullWorkspaceRerender();
    });
    el.addEventListener("change", (e) => {
      const val = e.target.value.trim();
      if (appState.autoAddVarsPrograms && val) {
        if (ensureVariable(node, val, "string", "6:00", false)) {
          markDirtyAndSync();
          showToast(`Auto-added variable ${val}`);
        }
      }
    });
  });

  document.querySelectorAll(".prog-tl-onname").forEach((el) => {
    el.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const tlProg = node.programs[idx];
      tlProg.onProgName = e.target.value;
      syncTimeLimValConditions(node, tlProg);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".prog-tl-offname").forEach((el) => {
    el.addEventListener("input", (e) => {
      const idx = parseInt(e.target.dataset.idx, 10);
      const tlProg = node.programs[idx];
      tlProg.offProgName = e.target.value;
      syncTimeLimValConditions(node, tlProg);
      syncWithoutFullWorkspaceRerender();
    });
  });

  document.querySelectorAll(".tl-add-picked-var").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const pidx = parseInt(e.currentTarget.dataset.pidx, 10);
      const tlProg = node.programs[pidx];
      const picker = document.querySelector(`.tl-var-picker[data-pidx="${pidx}"]`);
      const pickedVar = picker ? picker.value : "$c1";
      if (!tlProg.targets) tlProg.targets = [];
      if (tlProg.targets.some((t) => t.variable === pickedVar)) {
        showToast(`${pickedVar} is already in this timeLim's controlled variables`);
        return;
      }
      tlProg.targets.push({ variable: pickedVar, onValue: "1", offValue: "0" });
      syncTimeLimValConditions(node, tlProg);
      markDirtyAndSync();
      showToast(`Added ${pickedVar} to timeLim (${tlProg.functionVar}) ON/OFF valConditions`);
    });
  });

  document.querySelectorAll(".tl-target-var").forEach((el) => {
    el.addEventListener("change", (e) => {
      const { pidx, tidx } = e.target.dataset;
      const tlProg = node.programs[parseInt(pidx, 10)];
      let val = e.target.value.trim();
      if (val && !val.startsWith("$")) val = "$" + val;
      tlProg.targets[parseInt(tidx, 10)].variable = val;
      syncTimeLimValConditions(node, tlProg);
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".tl-target-on").forEach((el) => {
    el.addEventListener("change", (e) => {
      const { pidx, tidx } = e.target.dataset;
      const tlProg = node.programs[parseInt(pidx, 10)];
      tlProg.targets[parseInt(tidx, 10)].onValue = e.target.value.trim();
      syncTimeLimValConditions(node, tlProg);
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".tl-target-off").forEach((el) => {
    el.addEventListener("change", (e) => {
      const { pidx, tidx } = e.target.dataset;
      const tlProg = node.programs[parseInt(pidx, 10)];
      tlProg.targets[parseInt(tidx, 10)].offValue = e.target.value.trim();
      syncTimeLimValConditions(node, tlProg);
      markDirtyAndSync();
    });
  });

  document.querySelectorAll(".tl-target-del").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      const { pidx, tidx } = e.currentTarget.dataset;
      const tlProg = node.programs[parseInt(pidx, 10)];
      tlProg.targets.splice(parseInt(tidx, 10), 1);
      syncTimeLimValConditions(node, tlProg);
      markDirtyAndSync();
    });
  });
}

// Updates sidebar, topology, code, and diagnostics without destroying input focus in center workspace
function syncWithoutFullWorkspaceRerender() {
  appState.isDirty = true;
  elStatusDot.className = "status-dot dirty";
  renderSidebarNodes();
  renderTopology();
  const code = serializeFnScript(appState.model);
  appState.currentCode = code;
  if (elCodeTextarea) {
    elCodeTextarea.value = code;
    updateCodeLineNumbers();
  }
  localStorage.setItem(STORAGE_KEY, code);
  localStorage.setItem(STORAGE_FILENAME_KEY, appState.fileName);
  localStorage.setItem(STORAGE_DIRTY_KEY, "1");
  renderDiagnostics();
}

function ensureVariable(node, name, type, defaultValue, isGlobal = false) {
  let cleanName = String(name ?? "").trim();
  if (!cleanName || cleanName === "NULL") return false;
  if (!cleanName.startsWith("$")) cleanName = "$" + cleanName;
  // Cross-node global references ($2$c1) belong to another node
  if (/^\$[0-9]+\$/.test(cleanName)) return false;

  const exists = node.variables.some((v) => v.name === cleanName);
  if (!exists) {
    node.variables.push({
      isGlobal: isGlobal,
      type,
      name: cleanName,
      value: defaultValue,
    });
    return true;
  }
  return false;
}

function addNewNode() {
  const maxId = appState.model.nodes.reduce((m, n) => Math.max(m, Number(n.index) || 0), 0);
  const nextId = maxId + 1;
  appState.model.nodes.push({
    index: nextId,
    name: `Node ${nextId}`,
    topic: `${nextId}f`,
    type: "MASTER",
    hasMetaBlock: false,
    meta: { master: null, slaves: [] },
    variables: [
      { isGlobal: true, type: "int", name: "$e1", value: "10" },
      { isGlobal: true, type: "float", name: "$res01", value: "0.0" },
      { isGlobal: true, type: "int", name: "$c1", value: "0" },
      { isGlobal: false, type: "string", name: "$f1", value: "" },
    ],
    sensors: [{ name: "temp", index: 0, epoch: "$e1", readings: "$res01" }],
    elements: [{ elType: "switch", name: "light0", index: 0, value: "$c1", force: "$f1" }],
    programs: [],
  });
  appState.selectedNodeIdx = appState.model.nodes.length - 1;
  markDirtyAndSync();
  showToast(`Added Node #${nextId}`);
}

// Diagnostics & Validation
function getCurrentCodeText() {
  if (elCodeTextarea) return elCodeTextarea.value;
  if (typeof appState.currentCode === "string" && appState.currentCode.length > 0) {
    return appState.currentCode;
  }
  return serializeFnScript(appState.model);
}

function getCurrentScriptValidation() {
  const codeText = getCurrentCodeText();
  const syntaxDiags =
    typeof validateFnTextSyntax === "function" && (elCodeTextarea || appState.currentCode)
      ? validateFnTextSyntax(codeText)
      : [];

  let modelToValidate = appState.model;
  const serializedModel = serializeFnScript(appState.model);
  if (codeText.trim() !== serializedModel.trim()) {
    try {
      const parsedFromCode = parseFnScript(codeText);
      if (parsedFromCode && Array.isArray(parsedFromCode.nodes)) {
        modelToValidate = parsedFromCode;
      }
    } catch (_) {
      // Syntax diagnostics above already capture parse failures
    }
  }

  const modelDiags = validateFnModel(modelToValidate);
  const diags = syntaxDiags.length > 0 ? [...syntaxDiags, ...modelDiags] : modelDiags;
  const errors = diags.filter((d) => d.severity === "error").length;
  const warns = diags.filter((d) => d.severity === "warn").length;
  return { diags, errors, warns, valid: errors === 0 };
}

function updateSaveButtonsState(valid, errorCount) {
  const btnSaveDirect = document.getElementById("btnSaveDirect");
  const btnDownloadFile = document.getElementById("btnDownloadFile");
  const btnConfirmSaveScript = document.getElementById("btnConfirmSaveScript");
  const blockedTitle = `Cannot save: ${errorCount} validation error(s). Fix errors in Diagnostics first.`;

  if (btnSaveDirect) {
    btnSaveDirect.disabled = !valid;
    btnSaveDirect.title = valid ? "Save script to AAU/script/ on server" : blockedTitle;
  }
  if (btnDownloadFile) {
    btnDownloadFile.disabled = !valid;
    btnDownloadFile.title = valid ? "Download script.fn file" : blockedTitle;
  }
  if (btnConfirmSaveScript) {
    btnConfirmSaveScript.disabled = !valid;
    btnConfirmSaveScript.title = valid ? "Save .fn script" : blockedTitle;
  }
}

function updateAutoCorrectDiagButton(diags) {
  const btnAuto = document.getElementById("btnAutoCorrectDiag");
  if (!btnAuto || typeof getFnAutoCorrections !== "function") return;
  const fixes = getFnAutoCorrections(appState.model);
  if (fixes.length > 0 && diags.length > 0) {
    btnAuto.classList.remove("hidden");
    btnAuto.disabled = false;
    btnAuto.textContent = `✨ Auto-Correct (${fixes.length})`;
    btnAuto.title = fixes.slice(0, 6).join("\n") + (fixes.length > 6 ? `\n…and ${fixes.length - 6} more` : "");
  } else {
    btnAuto.classList.add("hidden");
    btnAuto.disabled = true;
    btnAuto.title = "";
  }
}

function applyStudioAutoCorrect() {
  if (typeof autoCorrectFnModel !== "function") return;
  let targetModel = appState.model;
  const codeText = getCurrentCodeText();
  const serializedModel = serializeFnScript(appState.model);
  if (codeText.trim() !== serializedModel.trim()) {
    try {
      const parsedFromCode = parseFnScript(codeText);
      if (parsedFromCode && Array.isArray(parsedFromCode.nodes) && parsedFromCode.nodes.length > 0) {
        targetModel = parsedFromCode;
      }
    } catch (_) {}
  }

  const { changes } = autoCorrectFnModel(targetModel);
  if (!changes || changes.length === 0) {
    showToast("No auto-correctable issues found.");
    updateAutoCorrectDiagButton(getCurrentScriptValidation().diags);
    return;
  }

  appState.model = targetModel;
  const formatted = serializeFnScript(targetModel);
  if (elCodeTextarea) {
    elCodeTextarea.value = formatted;
    updateCodeLineNumbers();
  }
  appState.currentCode = formatted;
  localStorage.setItem(STORAGE_KEY, formatted);
  localStorage.setItem(STORAGE_DIRTY_KEY, "1");
  markDirtyAndSync();
  showToast(`Auto-corrected ${changes.length} issue(s): ${changes.slice(0, 3).join("; ")}${changes.length > 3 ? ` (+${changes.length - 3} more)` : ""}`);
}

function renderDiagnostics() {
  const { diags, errors, warns, valid } = getCurrentScriptValidation();
  elDiagCount.textContent = diags.length;
  updateSaveButtonsState(valid, errors);
  updateAutoCorrectDiagButton(diags);

  if (errors > 0) {
    elValidationBadge.className = "validation-pill error";
    elValidationBadge.textContent = `✕ ${errors} Error${errors > 1 ? "s" : ""}${warns > 0 ? `, ${warns} Warn` : ""}`;
  } else if (warns > 0) {
    elValidationBadge.className = "validation-pill warn";
    elValidationBadge.textContent = `⚠ ${warns} Warning${warns > 1 ? "s" : ""}`;
  } else {
    elValidationBadge.className = "validation-pill valid";
    elValidationBadge.textContent = "✓ Valid .fn";
  }

  if (diags.length === 0) {
    elDiagnosticsList.innerHTML = `
      <div class="empty-state" style="color:var(--success);border-color:rgba(63,185,80,0.3);">
        ✓ All nodes, variables, sensors, elements, and programs pass AAU .fn validation checks.
      </div>
    `;
    return;
  }

  elDiagnosticsList.innerHTML = diags
    .map((d) => {
      const hasNodeBtn = d.nodeIndex !== "-" && !isNaN(Number(d.nodeIndex));
      const locLabel = hasNodeBtn ? `Node #${escapeHtml(d.nodeIndex)}` : "Script";
      return `
      <div class="diag-item ${d.severity}">
        <div class="diag-item-header">
          <span>${d.severity === "error" ? "✕ Error" : "⚠ Warning"} — ${locLabel} (${escapeHtml(d.section)})</span>
          ${hasNodeBtn ? `<button class="btn btn-xs btn-secondary diag-jump" data-node-id="${escapeHtml(d.nodeIndex)}">Inspect Node</button>` : ""}
        </div>
        <div style="color:var(--text-muted);">${escapeHtml(d.message)}</div>
      </div>
    `;
    })
    .join("");

  document.querySelectorAll(".diag-jump").forEach((btn) => {
    btn.addEventListener("click", () => {
      const targetId = parseInt(btn.dataset.nodeId, 10);
      const foundIdx = appState.model.nodes.findIndex((n) => Number(n.index) === targetId);
      if (foundIdx !== -1) {
        const diagModal = document.getElementById("diagnosticsModal");
        if (diagModal) diagModal.classList.add("hidden");
        appState.selectedNodeIdx = foundIdx;
        renderAll(false);
      }
    });
  });
}

// Topbar & File I/O Events
function bindTopbarEvents() {
  document.getElementById("btnAddNode").addEventListener("click", () => addNewNode());

  elNodeSearchInput.addEventListener("input", (e) => {
    appState.nodeFilter = e.target.value;
    renderSidebarNodes();
  });

  document.getElementById("btnNewScript").addEventListener("click", () => {
    appState.fileName = "new_script.fn";
    appState.fileHandle = null;
    appState.model = { nodes: [] };
    addNewNode();
    appState.baselineModel = JSON.parse(JSON.stringify(appState.model));
    appState.isDirty = false;
    renderAll(true);
    showToast("Started a fresh .fn script");
  });

  document.getElementById("btnLoadSample").addEventListener("click", () => {
    appState.fileName = "script.fn";
    appState.fileHandle = null;
    appState.model = parseFnScript(SAMPLE_FN_SCRIPT);
    appState.baselineModel = JSON.parse(JSON.stringify(appState.model));
    appState.selectedNodeIdx = 0;
    appState.isDirty = false;
    renderAll(true);
    showToast("Loaded sample AAU/script/script.fn");
  });

  function loadFnFileIntoStudio(fileName, text, fileHandle = null, toastMessage = null) {
    if (!isFnFileName(fileName)) {
      showToast("Only .fn files can be loaded into FN Script Studio");
      return false;
    }
    appState.fileHandle = fileHandle;
    appState.fileName = fileName;
    appState.model = parseFnScript(text);
    appState.baselineModel = JSON.parse(JSON.stringify(appState.model));
    appState.selectedNodeIdx = 0;
    appState.isDirty = false;
    renderAll(true);
    showToast(toastMessage || `Opened ${fileName}`);
    return true;
  }

  function ensureScriptValidForSave() {
    const validation = getCurrentScriptValidation();
    if (!validation.valid) {
      renderDiagnostics();
      switchCodeTab("diagnostics");
      showToast(`Cannot save: ${validation.errors} validation error(s). Check Diagnostics.`);
      return false;
    }
    return true;
  }

  // Open .fn file (File System Access API with fallback to <input type="file">)
  document.getElementById("btnOpenFile").addEventListener("click", async () => {
    if (window.showOpenFilePicker) {
      try {
        const [handle] = await window.showOpenFilePicker({
          types: [
            {
              description: "Forge Node Script (.fn)",
              accept: { "text/plain": [".fn"] },
            },
          ],
          excludeAcceptAllOption: true,
          multiple: false,
        });
        const file = await handle.getFile();
        if (!isFnFileName(file.name)) {
          showToast("Only .fn files can be loaded into FN Script Studio");
          return;
        }
        const text = await file.text();
        loadFnFileIntoStudio(file.name, text, handle, `Opened ${file.name}`);
        return;
      } catch (err) {
        if (err.name === "AbortError") return;
      }
    }
    elFileInput.click();
  });

  elFileInput.addEventListener("change", async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    try {
      if (!isFnFileName(file.name)) {
        showToast("Only .fn files can be loaded into FN Script Studio");
        return;
      }
      const text = await file.text();
      loadFnFileIntoStudio(file.name, text, null, `Loaded ${file.name}`);
    } finally {
      elFileInput.value = "";
    }
  });

  // Save script directly into AAU/script/ on the server (persisted in Docker volume)
  const saveScriptModal = document.getElementById("saveScriptModal");
  const inpSaveScriptName = document.getElementById("inpSaveScriptName");
  const chkSaveScriptDefault = document.getElementById("chkSaveScriptDefault");
  const saveServerFileList = document.getElementById("saveServerFileList");
  const openServerModal = document.getElementById("openServerModal");
  const openServerFileList = document.getElementById("openServerFileList");
  const chkOpenServerSetDefault = document.getElementById("chkOpenServerSetDefault");
  const defaultOpenScriptHint = document.getElementById("defaultOpenScriptHint");

  async function saveDefaultScript(fileName) {
    const res = await fetch("/api/working-fn/default", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ fileName }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      throw new Error(data.error || "Failed to set default script");
    }
    appState.defaultScript = data.defaultScript || fileName;
    updateDefaultScriptButton();
    return data;
  }

  async function fetchServerScriptsList() {
    const res = await fetch("/api/files/scripts/list", { cache: "no-store" });
    if (!res.ok) throw new Error("Failed to list scripts in AAU/script/");
    const data = await res.json();
    const files = Array.isArray(data.files) ? data.files : [];
    return files.filter(isFnFileName);
  }

  function renderServerFileButtons(container, files, emptyText, onSelect) {
    container.innerHTML = "";
    if (!files.length) {
      const empty = document.createElement("div");
      empty.textContent = emptyText;
      empty.style.cssText = "font-size:12px;color:var(--text-muted);padding:6px 2px;";
      container.appendChild(empty);
      return;
    }
    for (const name of files) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "btn btn-secondary btn-sm";
      btn.textContent = name === appState.defaultScript ? `${name} (default)` : name;
      btn.style.cssText = "justify-content:flex-start;font-family:var(--font-mono);text-align:left;";
      btn.addEventListener("click", () => onSelect(name));
      container.appendChild(btn);
    }
  }

  function closeSaveScriptModal() {
    saveScriptModal.classList.add("hidden");
  }

  async function openSaveScriptModal(precheckDefault = false) {
    if (!ensureScriptValidForSave()) return;
    inpSaveScriptName.value = isFnFileName(appState.fileName) ? appState.fileName : "script.fn";
    if (chkSaveScriptDefault) {
      chkSaveScriptDefault.checked = Boolean(
        precheckDefault || (appState.defaultScript && appState.fileName === appState.defaultScript)
      );
    }
    saveScriptModal.classList.remove("hidden");
    inpSaveScriptName.focus();
    inpSaveScriptName.select();
    try {
      const files = await fetchServerScriptsList();
      renderServerFileButtons(saveServerFileList, files, "No .fn scripts in AAU/script/ yet.", (name) => {
        inpSaveScriptName.value = name;
      });
    } catch (_) {
      renderServerFileButtons(saveServerFileList, [], "Could not load existing files.", () => {});
    }
  }

  document.getElementById("btnCloseSaveScript").addEventListener("click", closeSaveScriptModal);
  document.getElementById("btnCancelSaveScript").addEventListener("click", closeSaveScriptModal);

  document.getElementById("btnSaveDirect").addEventListener("click", () => openSaveScriptModal(false));

  const btnSetDefaultScript = document.getElementById("btnSetDefaultScript");
  if (btnSetDefaultScript) {
    btnSetDefaultScript.addEventListener("click", async () => {
      if (!ensureScriptValidForSave()) return;
      try {
        const files = await fetchServerScriptsList();
        const activeName = isFnFileName(appState.fileName) ? appState.fileName.trim() : "";
        if (activeName && files.includes(activeName) && !appState.isDirty) {
          const defData = await saveDefaultScript(activeName);
          if (defData.localAauRestarted) {
            showToast(`Set "${activeName}" as default and automatically restarted Local AAU`);
          } else if (defData.remoteAauRestartRequired) {
            showToast(`Set "${activeName}" as default`);
            openRemoteAauRestartModal(getCurrentCodeText(), activeName, []);
          } else {
            showToast(`Set "${activeName}" as default script (AAU/script/default-script.conf)`);
          }
          return;
        }
      } catch (_) {}
      await openSaveScriptModal(true);
    });
  }

  document.getElementById("btnConfirmSaveScript").addEventListener("click", async () => {
    if (!ensureScriptValidForSave()) return;
    let fileName = inpSaveScriptName.value.trim();
    if (!fileName) {
      showToast("Filename cannot be empty");
      return;
    }
    if (!isFnFileName(fileName)) {
      if (fileName.includes(".")) {
        showToast("Only .fn script files can be saved");
        return;
      }
      fileName += ".fn";
    }

    const code = getCurrentCodeText().trim() !== serializeFnScript(appState.model).trim()
      ? getCurrentCodeText()
      : serializeFnScript(appState.model);
    try {
      let oldModelForDiff = appState.baselineModel;
      try {
        const dlRes = await fetch(`/api/files/scripts/download?name=${encodeURIComponent(fileName)}`, {
          cache: "no-store",
        });
        if (dlRes.ok) {
          const prevDiskText = await dlRes.text();
          if (prevDiskText && prevDiskText.trim().length > 0) {
            oldModelForDiff = parseFnScript(prevDiskText);
          }
        }
      } catch (_) {}

      const newParsedModel = parseFnScript(code);
      const detectedChanges =
        typeof computeFnModelDiff === "function" && oldModelForDiff
          ? computeFnModelDiff(oldModelForDiff, newParsedModel)
          : [];

      const oldCommNames = new Set(
        (oldModelForDiff?.nodes || [])
          .filter((n) => n.type !== "STREAM")
          .map((n) => String(n.topic || "").trim())
          .filter(Boolean)
      );
      const newCommNames = new Set(
        (newParsedModel?.nodes || [])
          .filter((n) => n.type !== "STREAM")
          .map((n) => String(n.topic || "").trim())
          .filter(Boolean)
      );
      const addedNodes = (newParsedModel?.nodes || []).filter((n) => {
        const comm = String(n.topic || "").trim();
        return comm.length > 0 && n.type !== "STREAM" && !oldCommNames.has(comm);
      });
      const deletedNodes = (oldModelForDiff?.nodes || []).filter((n) => {
        const comm = String(n.topic || "").trim();
        return comm.length > 0 && n.type !== "STREAM" && comm !== "admin" && !newCommNames.has(comm);
      });

      const shouldSetDefault = Boolean(chkSaveScriptDefault && chkSaveScriptDefault.checked);
      const res = await fetch("/api/files/scripts/save", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ fileName, content: code, skipAauRestart: shouldSetDefault }),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to save script");
      }
      const savedName = data.fileName || fileName;
      appState.fileName = savedName;
      appState.model = newParsedModel;
      appState.baselineModel = JSON.parse(JSON.stringify(newParsedModel));
      appState.isDirty = false;
      let aauSaveOutcome = data;
      if (shouldSetDefault) {
        aauSaveOutcome = await saveDefaultScript(savedName);
      }
      refreshStudioStreamerStatus();
      closeSaveScriptModal();
      renderAll(false);
      localStorage.setItem(STORAGE_KEY, code);
      localStorage.setItem(STORAGE_FILENAME_KEY, savedName);
      localStorage.setItem(STORAGE_DIRTY_KEY, "0");

      const localRestarted = Boolean(aauSaveOutcome?.localAauRestarted);
      const remoteRestartRequired = Boolean(aauSaveOutcome?.remoteAauRestartRequired);
      const isRemoteAau = Boolean(aauSaveOutcome?.remoteAau);

      if (localRestarted) {
        showToast(
          shouldSetDefault
            ? `Saved ${savedName}, set as default, and automatically restarted Local AAU`
            : `Saved ${savedName} and automatically restarted Local AAU`
        );
      } else {
        showToast(
          shouldSetDefault
            ? `Saved ${savedName} to AAU/script/ and set as default`
            : `Saved ${savedName} to AAU/script/`
        );
      }

      const effectiveLiveChanges = (!localRestarted && !remoteRestartRequired) ? detectedChanges : [];
      const pendingRemoteRestart = remoteRestartRequired
        ? { scriptContent: code, fileName: savedName, detectedChanges }
        : null;

      let handledDeferredDiff = false;
      try {
        const mqttRes = await fetch("/api/mqtt/status", { cache: "no-store" });
        if (mqttRes.ok) {
          const mqttStatus = await mqttRes.json();
          if (mqttStatus.remoteMqtt && !mqttStatus.localMqttRunning) {
            if (addedNodes.length > 0 || deletedNodes.length > 0) {
              const parts = [];
              if (addedNodes.length > 0) {
                parts.push(`added: ${addedNodes.map((n) => n.topic).join(", ")}`);
              }
              if (deletedNodes.length > 0) {
                parts.push(`removed: ${deletedNodes.map((n) => n.topic).join(", ")}`);
              }
              showToast(
                `Node(s) changed (${parts.join("; ")}). Remote MQTT is active — please update the user list on your remote MQTT server.`
              );
            }
          } else if (mqttStatus.localConfigExists || mqttStatus.localMqttRunning) {
            const existingUsers = parseMqttUserNamesFromDetails(
              mqttStatus.localConfigDetails?.users || ""
            );
            const nodesNeedingMqtt = addedNodes.filter((n) => {
              const comm = String(n.topic || "").trim();
              return comm.length > 0 && !existingUsers.has(comm);
            });
            const nodesToDeleteFromMqtt = deletedNodes.filter((n) =>
              existingUsers.has(String(n.topic || "").trim())
            );
            if (nodesNeedingMqtt.length > 0 || nodesToDeleteFromMqtt.length > 0) {
              appState.pendingRemoteAauRestart = pendingRemoteRestart;
              appState.pendingLocalAauRestartAfterMqttSync = !isRemoteAau && Boolean(aauSaveOutcome?.localAauRunning);
              openMqttSyncUsersModal(nodesNeedingMqtt, nodesToDeleteFromMqtt, effectiveLiveChanges);
              handledDeferredDiff = true;
            }
          }
        }
      } catch (_) {}
      if (!handledDeferredDiff) {
        if (pendingRemoteRestart) {
          openRemoteAauRestartModal(pendingRemoteRestart.scriptContent, pendingRemoteRestart.fileName, pendingRemoteRestart.detectedChanges);
        } else if (effectiveLiveChanges.length > 0) {
          openAauLiveDiffModal(effectiveLiveChanges);
        }
      }
    } catch (err) {
      showToast(err.message || "Failed to save script");
    }
  });

  function closeOpenServerModal() {
    openServerModal.classList.add("hidden");
  }

  document.getElementById("btnCloseOpenServer").addEventListener("click", closeOpenServerModal);
  document.getElementById("btnCancelOpenServer").addEventListener("click", closeOpenServerModal);

  document.getElementById("btnOpenServer").addEventListener("click", async () => {
    openServerModal.classList.remove("hidden");
    if (chkOpenServerSetDefault) chkOpenServerSetDefault.checked = false;
    openServerFileList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">Loading…</div>';
    try {
      const [files, defRes] = await Promise.all([
        fetchServerScriptsList(),
        fetch("/api/working-fn/default", { cache: "no-store" }).catch(() => null),
      ]);
      if (defRes && defRes.ok) {
        const defData = await defRes.json();
        appState.defaultScript = defData.defaultScript || "";
        updateDefaultScriptButton();
      }
      if (defaultOpenScriptHint) {
        defaultOpenScriptHint.textContent = appState.defaultScript
          ? `Default: ${appState.defaultScript}`
          : "No default set";
      }
      renderServerFileButtons(openServerFileList, files, "No .fn scripts found in AAU/script/.", async (name) => {
        if (!isFnFileName(name)) {
          showToast("Only .fn files can be loaded into FN Script Studio");
          return;
        }
        try {
          const res = await fetch(`/api/files/scripts/download?name=${encodeURIComponent(name)}`, { cache: "no-store" });
          if (!res.ok) throw new Error(`Failed to load ${name}`);
          const text = await res.text();
          const shouldSetDefault = chkOpenServerSetDefault && chkOpenServerSetDefault.checked;
          if (shouldSetDefault) {
            await saveDefaultScript(name);
          }
          if (loadFnFileIntoStudio(name, text, null, shouldSetDefault ? `Opened ${name} and set as default` : `Opened ${name} from AAU/script/`)) {
            closeOpenServerModal();
          }
        } catch (err) {
          showToast(err.message || "Failed to open script");
        }
      });
    } catch (err) {
      renderServerFileButtons(openServerFileList, [], err.message || "Failed to list AAU/script/", () => {});
    }
  });

  // Download .fn file
  document.getElementById("btnDownloadFile").addEventListener("click", () => {
    if (!ensureScriptValidForSave()) return;
    const code = getCurrentCodeText().trim() !== serializeFnScript(appState.model).trim()
      ? getCurrentCodeText()
      : serializeFnScript(appState.model);
    downloadFnFile(code, appState.fileName || "script.fn");
  });

  // Click validation badge to inspect Diagnostics
  elValidationBadge.addEventListener("click", () => {
    switchCodeTab("diagnostics");
  });

  // Drag & Drop .fn file anywhere
  window.addEventListener("dragover", (e) => e.preventDefault());
  window.addEventListener("drop", async (e) => {
    e.preventDefault();
    if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
      const file = e.dataTransfer.files[0];
      if (!isFnFileName(file.name)) {
        showToast("Only .fn files can be loaded into FN Script Studio");
        return;
      }
      const text = await file.text();
      loadFnFileIntoStudio(file.name, text, null, `Opened dropped file: ${file.name}`);
    }
  });
}

function downloadFnFile(content, filename) {
  const blob = new Blob([content], { type: "text/plain;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = isFnFileName(filename) ? filename : `${filename}.fn`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
  appState.isDirty = false;
  renderAll(false);
  showToast(`Downloaded ${a.download}`);
}

// Code Panel / Diagnostics Modal Events & Sync
function bindCodePanelEvents() {
  const diagModal = document.getElementById("diagnosticsModal");
  if (diagModal) {
    const closeDiag = () => diagModal.classList.add("hidden");
    const btnCloseDiag = document.getElementById("btnCloseDiagnosticsModal");
    const btnFooterDiag = document.getElementById("btnFooterCloseDiagnostics");
    const btnAutoCorrectDiag = document.getElementById("btnAutoCorrectDiag");
    if (btnCloseDiag) btnCloseDiag.addEventListener("click", closeDiag);
    if (btnFooterDiag) btnFooterDiag.addEventListener("click", closeDiag);
    if (btnAutoCorrectDiag) btnAutoCorrectDiag.addEventListener("click", applyStudioAutoCorrect);
    diagModal.addEventListener("click", (e) => {
      if (e.target === diagModal) closeDiag();
    });
  }

  document.querySelectorAll(".code-tab").forEach((tab) => {
    tab.addEventListener("click", () => {
      switchCodeTab(tab.dataset.codeTab);
    });
  });

  if (!elCodeTextarea) return;

  elCodeTextarea.addEventListener("scroll", () => {
    if (elLineNumbers) elLineNumbers.scrollTop = elCodeTextarea.scrollTop;
  });

  elCodeTextarea.addEventListener("input", () => {
    updateCodeLineNumbers();
    appState.isDirty = true;
    elStatusDot.className = "status-dot dirty";

    if (elChkAutoSyncCode && elChkAutoSyncCode.checked) {
      try {
        const parsed = parseFnScript(elCodeTextarea.value);
        if (parsed && parsed.nodes.length > 0) {
          appState.model = parsed;
          renderAll(false);
          localStorage.setItem(STORAGE_KEY, elCodeTextarea.value);
          localStorage.setItem(STORAGE_DIRTY_KEY, "1");
          return;
        }
      } catch (_) {
        // Fall through to update diagnostics & disable save buttons
      }
    }
    renderDiagnostics();
  });

  const btnApplyCode = document.getElementById("btnApplyCode");
  if (btnApplyCode) {
    btnApplyCode.addEventListener("click", () => {
      const syntaxDiags = typeof validateFnTextSyntax === "function" ? validateFnTextSyntax(elCodeTextarea.value) : [];
      if (syntaxDiags.some((d) => d.severity === "error")) {
        renderDiagnostics();
        switchCodeTab("diagnostics");
        showToast("Cannot sync: code has syntax error(s). Check Diagnostics.");
        return;
      }
      const parsed = parseFnScript(elCodeTextarea.value);
      appState.model = parsed;
      renderAll(true);
      showToast("Synced .fn code to visual editor");
    });
  }

  const btnCopyCode = document.getElementById("btnCopyCode");
  if (btnCopyCode) {
    btnCopyCode.addEventListener("click", async () => {
      await navigator.clipboard.writeText(elCodeTextarea.value);
      showToast("Copied .fn script to clipboard");
    });
  }
}

function switchCodeTab(tabName) {
  const diagModal = document.getElementById("diagnosticsModal");
  if (tabName === "diagnostics" && diagModal && !document.getElementById("tabDiagnosticsContent")) {
    diagModal.classList.remove("hidden");
    return;
  }
  document.querySelectorAll(".code-tab").forEach((t) => {
    t.classList.toggle("active", t.dataset.codeTab === tabName);
  });
  const codeTabEl = document.getElementById("tabCodeContent");
  const diagTabEl = document.getElementById("tabDiagnosticsContent");
  if (codeTabEl) codeTabEl.classList.toggle("active", tabName === "code");
  if (diagTabEl) diagTabEl.classList.toggle("active", tabName === "diagnostics");
}

function updateCodeLineNumbers() {
  if (!elCodeTextarea || !elLineNumbers || !elCodeStats) return;
  const lines = elCodeTextarea.value.split("\n").length;
  const nums = [];
  for (let i = 1; i <= lines; i++) nums.push(i);
  elLineNumbers.textContent = nums.join("\n");
  elCodeStats.textContent = `${lines} lines · ${elCodeTextarea.value.length} chars`;
}

// Quick Variable Modal
function bindQuickVarModalEvents() {
  const modal = document.getElementById("quickVarModal");
  const close = () => modal.classList.add("hidden");

  document.getElementById("btnCloseQuickVar").addEventListener("click", close);
  document.getElementById("btnCancelQuickVar").addEventListener("click", close);

  document.getElementById("qvType").addEventListener("change", (e) => {
    const gSel = document.getElementById("qvGlobal");
    const vInp = document.getElementById("qvValue");
    const arrRow = document.getElementById("qvArrayPickerRow");
    const arrSel = document.getElementById("qvArrayVarSelect");
    const node = appState.model.nodes[appState.selectedNodeIdx];

    if (e.target.value === "array") {
      arrRow.classList.remove("hidden");
      if (node && arrSel) {
        arrSel.innerHTML = buildScriptVarOptionsHtml(node);
      }
    } else {
      arrRow.classList.add("hidden");
    }

    if (e.target.value === "fun") {
      gSel.value = "false";
      gSel.disabled = true;
      vInp.value = "0";
    } else {
      gSel.disabled = false;
      if (e.target.value === "float") vInp.value = "0.0";
      else if (e.target.value === "array") vInp.value = "[]";
      else if (e.target.value === "string") vInp.value = "";
      else vInp.value = "0";
    }
  });

  const btnQvAddArrayVar = document.getElementById("btnQvAddArrayVar");
  if (btnQvAddArrayVar) {
    btnQvAddArrayVar.addEventListener("click", () => {
      const arrSel = document.getElementById("qvArrayVarSelect");
      const vInp = document.getElementById("qvValue");
      if (!arrSel || !arrSel.value || !vInp) return;
      vInp.value = appendTokenToArrayString(vInp.value, arrSel.value);
    });
  }

  document.getElementById("btnConfirmQuickVar").addEventListener("click", () => {
    const node = appState.model.nodes[appState.selectedNodeIdx];
    if (!node) return;
    let name = document.getElementById("qvName").value.trim();
    if (!name) return;
    if (!name.startsWith("$")) name = "$" + name;
    let type = document.getElementById("qvType").value;
    const isGlobal = document.getElementById("qvGlobal").value === "true";
    let value = document.getElementById("qvValue").value;

    const lockedForTimestamp = getTimestampVarNamesSet(node).has(name);
    if (lockedForTimestamp && (type !== "int" || String(value).trim() !== "0")) {
      type = "int";
      value = "0";
      showToast(`Timestamp variable ${name} forced to int = 0`);
    }

    node.variables.push({ isGlobal, type, name, value });
    close();
    markDirtyAndSync();
    showToast(`Created variable ${name} in Node #${node.index}`);
  });
}

function openQuickVarModal() {
  const modal = document.getElementById("quickVarModal");
  document.getElementById("qvName").value = "$newVar";
  document.getElementById("qvType").value = "int";
  document.getElementById("qvGlobal").value = "false";
  document.getElementById("qvGlobal").disabled = false;
  document.getElementById("qvValue").value = "0";
  document.getElementById("qvArrayPickerRow").classList.add("hidden");
  modal.classList.remove("hidden");
  document.getElementById("qvName").focus();
}

function openAauLiveDiffModal(changes) {
  const modal = document.getElementById("aauLiveDiffModal");
  const countLbl = document.getElementById("aauLiveDiffCountLabel");
  const listEl = document.getElementById("aauLiveDiffList");
  const btnConfirm = document.getElementById("btnConfirmAauLiveDiff");
  if (!modal || !listEl || !Array.isArray(changes) || changes.length === 0) return;

  appState.pendingLiveChanges = changes;
  if (countLbl) {
    countLbl.textContent = `${changes.length} change${changes.length === 1 ? "" : "s"}`;
  }
  if (btnConfirm) {
    btnConfirm.disabled = false;
    btnConfirm.textContent = `⚡ Write ${changes.length} Change${changes.length === 1 ? "" : "s"} to AAU Now`;
  }

  listEl.innerHTML = changes
    .map(
      (c, i) => `
      <div style="background:var(--bg-card);border:1px solid var(--border);border-radius:6px;padding:8px 10px;display:flex;flex-direction:column;gap:4px;">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
          <span style="font-size:12px;font-weight:600;color:var(--text-main);">${i + 1}. ${escapeHtml(c.summary)}</span>
          <span class="node-idx-badge">${escapeHtml(c.category)}</span>
        </div>
        <div style="font-family:var(--font-mono);font-size:11px;color:var(--primary);word-break:break-all;">
          admin → <code>${escapeHtml(c.command)}</code>
        </div>
      </div>
    `
    )
    .join("");

  modal.classList.remove("hidden");
}

function bindAauLiveDiffModalEvents() {
  const modal = document.getElementById("aauLiveDiffModal");
  if (!modal) return;
  const close = () => {
    modal.classList.add("hidden");
    appState.pendingLiveChanges = [];
  };

  const btnClose = document.getElementById("btnCloseAauLiveDiff");
  const btnSkip = document.getElementById("btnSkipAauLiveDiff");
  const btnConfirm = document.getElementById("btnConfirmAauLiveDiff");

  if (btnClose) btnClose.addEventListener("click", close);
  if (btnSkip) btnSkip.addEventListener("click", close);

  if (btnConfirm) {
    btnConfirm.addEventListener("click", async () => {
      const changes = appState.pendingLiveChanges || [];
      if (changes.length === 0) {
        close();
        return;
      }
      btnConfirm.disabled = true;
      btnConfirm.textContent = "⏳ Writing to AAU…";
      try {
        const res = await fetch("/api/files/scripts/apply-live-changes", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            commands: changes.map((c) => c.command),
          }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) {
          throw new Error(data.error || "Failed to send changes to AAU");
        }
        close();
        if (data.aauResponded) {
          showToast(`⚡ Applied ${data.appliedCount}/${data.totalCount} change(s) live to running AAU!`);
        } else {
          showToast(`Published ${data.totalCount} change(s) to admin topic (AAU did not reply within 2s)`);
        }
      } catch (err) {
        btnConfirm.disabled = false;
        btnConfirm.textContent = `⚡ Write ${changes.length} Change${changes.length === 1 ? "" : "s"} to AAU Now`;
        showToast(err.message || "Error writing changes to AAU");
      }
    });
  }
}

window.openAauLiveDiffModal = openAauLiveDiffModal;

function parseMqttUserNamesFromDetails(usersRaw) {
  const names = new Set();
  if (!usersRaw || typeof usersRaw !== "string") return names;
  let trimmed = usersRaw.trim();
  if (trimmed.startsWith("[")) trimmed = trimmed.slice(1);
  if (trimmed.endsWith("]")) trimmed = trimmed.slice(0, -1);
  for (const part of trimmed.split(",")) {
    const seg = part.trim();
    const eq = seg.indexOf("=");
    if (eq > 0) {
      const u = seg.slice(0, eq).trim();
      if (u) names.add(u);
    }
  }
  return names;
}

function openMqttSyncUsersModal(nodesToSync, nodesToDelete = [], deferredLiveChanges = []) {
  const modal = document.getElementById("mqttSyncUsersModal");
  const listEl = document.getElementById("mqttSyncUsersList");
  const btnConfirm = document.getElementById("btnConfirmMqttSyncUsers");
  const hasAdds = Array.isArray(nodesToSync) && nodesToSync.length > 0;
  const hasDeletes = Array.isArray(nodesToDelete) && nodesToDelete.length > 0;
  if (!modal || !listEl || (!hasAdds && !hasDeletes)) {
    if (Array.isArray(deferredLiveChanges) && deferredLiveChanges.length > 0) {
      openAauLiveDiffModal(deferredLiveChanges);
    }
    return;
  }

  appState.pendingMqttSyncNodes = nodesToSync || [];
  appState.pendingMqttDeleteNodes = nodesToDelete || [];
  appState.pendingDeferredLiveChanges = Array.isArray(deferredLiveChanges) ? deferredLiveChanges : [];
  if (btnConfirm) {
    btnConfirm.disabled = false;
    btnConfirm.textContent = "🔄 Update & Restart Local MQTT";
  }

  const addHtml = (nodesToSync || [])
    .map(
      (n, idx) => `
      <div style="background:var(--bg-card);border:1px solid var(--border);border-radius:6px;padding:10px 12px;display:flex;flex-direction:column;gap:6px;">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
          <span style="font-size:12.5px;font-weight:600;color:var(--text-main);">+ Node #${escapeHtml(n.index)} · ${escapeHtml(n.name || n.topic)}</span>
          <span class="node-idx-badge">${escapeHtml(n.type)}</span>
        </div>
        <div style="font-size:11.5px;color:var(--text-muted);">
          MQTT Username: <code style="color:var(--primary);">${escapeHtml(n.topic)}</code>
        </div>
        <input
          type="password"
          class="input input-mono input-sm mqtt-sync-pwd-input"
          data-username="${escapeHtml(n.topic)}"
          id="mqttSyncPwd_${idx}"
          placeholder="Enter MQTT password for ${escapeHtml(n.topic)}"
          autocomplete="new-password"
        />
      </div>
    `
    )
    .join("");

  const deleteHtml = (nodesToDelete || [])
    .map(
      (n) => `
      <div style="background:rgba(248,81,73,0.08);border:1px solid rgba(248,81,73,0.35);border-radius:6px;padding:10px 12px;display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <div>
          <div style="font-size:12.5px;font-weight:600;color:var(--danger);">− Remove Node #${escapeHtml(n.index)} · ${escapeHtml(n.name || n.topic)}</div>
          <div style="font-size:11.5px;color:var(--text-muted);">MQTT User <code>${escapeHtml(n.topic)}</code> will be removed from local Mosquitto</div>
        </div>
        <span class="node-idx-badge">${escapeHtml(n.type)}</span>
      </div>
    `
    )
    .join("");

  listEl.innerHTML = addHtml + deleteHtml;

  modal.classList.remove("hidden");
  const firstInput = listEl.querySelector(".mqtt-sync-pwd-input");
  if (firstInput) firstInput.focus();
}

function bindMqttSyncUsersModalEvents() {
  const modal = document.getElementById("mqttSyncUsersModal");
  if (!modal) return;
  const closeAndContinue = async (mqttWasUpdated = false) => {
    modal.classList.add("hidden");
    const deferred = appState.pendingDeferredLiveChanges || [];
    const deferredRemoteRestart = appState.pendingRemoteAauRestart || null;
    const restartLocalAfterMqtt = Boolean(appState.pendingLocalAauRestartAfterMqttSync);
    appState.pendingMqttSyncNodes = [];
    appState.pendingMqttDeleteNodes = [];
    appState.pendingDeferredLiveChanges = [];
    appState.pendingRemoteAauRestart = null;
    appState.pendingLocalAauRestartAfterMqttSync = false;
    if (mqttWasUpdated && restartLocalAfterMqtt) {
      try {
        const rRes = await fetch("/api/aau/restart", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({}),
        });
        const rData = await rRes.json().catch(() => ({}));
        if (rRes.ok && rData.restarted) {
          showToast("Local AAU restarted to reconnect with updated MQTT users");
        }
      } catch (_) {}
    }
    if (deferredRemoteRestart) {
      openRemoteAauRestartModal(
        deferredRemoteRestart.scriptContent,
        deferredRemoteRestart.fileName,
        deferredRemoteRestart.detectedChanges
      );
    } else if (deferred.length > 0) {
      openAauLiveDiffModal(deferred);
    }
  };

  const btnClose = document.getElementById("btnCloseMqttSyncUsers");
  const btnSkip = document.getElementById("btnSkipMqttSyncUsers");
  const btnConfirm = document.getElementById("btnConfirmMqttSyncUsers");

  if (btnClose) btnClose.addEventListener("click", () => closeAndContinue(false));
  if (btnSkip) btnSkip.addEventListener("click", () => closeAndContinue(false));

  if (btnConfirm) {
    btnConfirm.addEventListener("click", async () => {
      const inputs = Array.from(modal.querySelectorAll(".mqtt-sync-pwd-input"));
      const newUsers = [];
      for (const inp of inputs) {
        const username = (inp.dataset.username || "").trim();
        const password = inp.value;
        if (!password) {
          showToast(`Please enter an MQTT password for ${username}`);
          inp.focus();
          return;
        }
        newUsers.push({ username, password });
      }
      const deleteUsers = (appState.pendingMqttDeleteNodes || [])
        .map((n) => String(n.topic || "").trim())
        .filter(Boolean);

      btnConfirm.disabled = true;
      btnConfirm.textContent = "⏳ Updating & Restarting MQTT…";
      try {
        const res = await fetch("/api/mqtt/local-sync-users", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ newUsers, deleteUsers }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) {
          throw new Error(data.error || "Failed to update local MQTT users");
        }
        showToast(
          `Local MQTT updated (${data.totalUsers} users) and server restarted!`
        );
        await closeAndContinue(true);
      } catch (err) {
        btnConfirm.disabled = false;
        btnConfirm.textContent = "🔄 Update & Restart Local MQTT";
        showToast(err.message || "Failed to sync local MQTT users");
      }
    });
  }
}

function openRemoteAauRestartModal(scriptContent, fileName, detectedChanges = []) {
  const modal = document.getElementById("remoteAauRestartModal");
  const detailEl = document.getElementById("remoteAauRestartDetail");
  const btnApprove = document.getElementById("btnApproveRemoteAauRestart");
  if (!modal) return;

  appState.pendingRemoteRestartPayload = {
    scriptContent: typeof scriptContent === "string" ? scriptContent : "",
    fileName: fileName || "working.fn",
    detectedChanges: Array.isArray(detectedChanges) ? detectedChanges : [],
  };

  if (detailEl) {
    const fnLabel = escapeHtml(fileName || "working.fn");
    detailEl.innerHTML = `Saved <code>${fnLabel}</code>. Approve restarting Remote AAU so the updated script and delegate configuration are pushed over the MQTT <code>admin</code> topic and reloaded immediately.`;
  }
  if (btnApprove) {
    btnApprove.disabled = false;
    btnApprove.textContent = "🔄 Approve & Restart Remote AAU";
  }
  modal.classList.remove("hidden");
}

function bindRemoteAauRestartModalEvents() {
  const modal = document.getElementById("remoteAauRestartModal");
  if (!modal) return;

  const closeModal = () => {
    modal.classList.add("hidden");
    appState.pendingRemoteRestartPayload = null;
  };

  const btnClose = document.getElementById("btnCloseRemoteAauRestart");
  const btnCancel = document.getElementById("btnCancelRemoteAauRestart");
  const btnApprove = document.getElementById("btnApproveRemoteAauRestart");

  if (btnClose) btnClose.addEventListener("click", () => {
    closeModal();
    showToast("Remember to restart Remote AAU before changes take effect", true);
  });
  if (btnCancel) btnCancel.addEventListener("click", () => {
    closeModal();
    showToast("Changes saved only — Remote AAU must be restarted to take effect", true);
  });

  if (btnApprove) {
    btnApprove.addEventListener("click", async () => {
      const payload = appState.pendingRemoteRestartPayload || {};
      btnApprove.disabled = true;
      btnApprove.textContent = "⏳ Restarting Remote AAU…";
      try {
        const res = await fetch("/api/aau/restart", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            syncScript: true,
            scriptContent: payload.scriptContent || "",
          }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) {
          throw new Error(data.error || "Failed to send restart command to Remote AAU");
        }
        closeModal();
        if (data.restarted || data.aauResponded) {
          showToast("Remote AAU approved and restarted with updated script!");
        } else {
          showToast("Restart command published to Remote AAU (no reply received within timeout)", true);
        }
      } catch (err) {
        btnApprove.disabled = false;
        btnApprove.textContent = "🔄 Approve & Restart Remote AAU";
        showToast(err.message || "Error restarting Remote AAU", true);
      }
    });
  }
}

async function sha256Hex(message) {
  const utf8 = new TextEncoder().encode(String(message ?? ""));
  if (window.crypto && window.crypto.subtle && typeof window.crypto.subtle.digest === "function") {
    try {
      const hashBuf = await window.crypto.subtle.digest("SHA-256", utf8);
      return Array.from(new Uint8Array(hashBuf))
        .map((b) => b.toString(16).padStart(2, "0"))
        .join("");
    } catch (_) {}
  }
  // Pure-JS SHA-256 fallback for non-HTTPS contexts
  const K = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
  ];
  const H = [
    0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
    0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
  ];
  const len = utf8.length;
  const totalLen = Math.ceil((len + 9) / 64) * 64;
  const padded = new Uint8Array(totalLen);
  padded.set(utf8);
  padded[len] = 0x80;
  const bitLen = len * 8;
  const view = new DataView(padded.buffer);
  view.setUint32(totalLen - 8, Math.floor(bitLen / 0x100000000), false);
  view.setUint32(totalLen - 4, bitLen >>> 0, false);

  const rotr = (x, n) => (x >>> n) | (x << (32 - n));
  const w = new Uint32Array(64);
  for (let offset = 0; offset < totalLen; offset += 64) {
    for (let i = 0; i < 16; i++) w[i] = view.getUint32(offset + i * 4, false);
    for (let i = 16; i < 64; i++) {
      const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
    }
    let [a, b, c, d, e, f, g, h] = H;
    for (let i = 0; i < 64; i++) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
      const ch = (e & f) ^ (~e & g);
      const temp1 = (h + S1 + ch + K[i] + w[i]) >>> 0;
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const temp2 = (S0 + maj) >>> 0;
      h = g; g = f; f = e; e = (d + temp1) >>> 0;
      d = c; c = b; b = a; a = (temp1 + temp2) >>> 0;
    }
    H[0] = (H[0] + a) >>> 0; H[1] = (H[1] + b) >>> 0;
    H[2] = (H[2] + c) >>> 0; H[3] = (H[3] + d) >>> 0;
    H[4] = (H[4] + e) >>> 0; H[5] = (H[5] + f) >>> 0;
    H[6] = (H[6] + g) >>> 0; H[7] = (H[7] + h) >>> 0;
  }
  return H.map((x) => x.toString(16).padStart(8, "0")).join("");
}

function openDelegateHashDialog(onApply) {
  const backdrop = document.createElement("div");
  backdrop.className = "modal-backdrop";
  backdrop.style.zIndex = "300";

  const modal = document.createElement("div");
  modal.className = "modal";
  modal.style.width = "420px";
  modal.style.maxWidth = "94vw";
  modal.innerHTML = `
    <div class="modal-header">
      <h3>🔒 Generate SHA-256 Password Hash</h3>
      <button type="button" class="btn-icon" id="btnCloseHashDlg">✕</button>
    </div>
    <div class="modal-body" style="display:flex;flex-direction:column;gap:10px;">
      <p style="margin:0;font-size:12px;color:var(--text-muted);line-height:1.45;">
        Enter the plain-text password for this Delegate user. Only the SHA-256 hash will be stored in the <code>.fn</code> script.
      </p>
      <div class="field-group">
        <label class="field-label" for="inpPlainDelegatePass">Plain-text Password</label>
        <input type="password" id="inpPlainDelegatePass" class="input input-sm" placeholder="Enter password..." autocomplete="new-password" />
      </div>
      <div class="field-group">
        <label class="field-label" for="inpPlainDelegatePassConfirm">Confirm Password</label>
        <input type="password" id="inpPlainDelegatePassConfirm" class="input input-sm" placeholder="Confirm password..." autocomplete="new-password" />
      </div>
      <div id="hashDlgErr" style="display:none;font-size:11.5px;color:var(--danger);"></div>
    </div>
    <div class="modal-footer" style="display:flex;justify-content:flex-end;gap:8px;">
      <button type="button" class="btn btn-secondary btn-sm" id="btnCancelHashDlg">Cancel</button>
      <button type="button" class="btn btn-primary btn-sm" id="btnApplyHashDlg">Convert to SHA-256</button>
    </div>
  `;
  backdrop.appendChild(modal);
  document.body.appendChild(backdrop);

  const inp1 = modal.querySelector("#inpPlainDelegatePass");
  const inp2 = modal.querySelector("#inpPlainDelegatePassConfirm");
  const errEl = modal.querySelector("#hashDlgErr");
  const close = () => backdrop.remove();

  modal.querySelector("#btnCloseHashDlg").addEventListener("click", close);
  modal.querySelector("#btnCancelHashDlg").addEventListener("click", close);
  backdrop.addEventListener("click", (e) => {
    if (e.target === backdrop) close();
  });

  modal.querySelector("#btnApplyHashDlg").addEventListener("click", async () => {
    const p1 = inp1.value;
    const p2 = inp2.value;
    if (!p1) {
      errEl.textContent = "Password cannot be empty.";
      errEl.style.display = "block";
      return;
    }
    if (p1 !== p2) {
      errEl.textContent = "Passwords do not match.";
      errEl.style.display = "block";
      return;
    }
    await onApply(p1);
    close();
  });

  setTimeout(() => inp1.focus(), 30);
}

// Start
initApp();
