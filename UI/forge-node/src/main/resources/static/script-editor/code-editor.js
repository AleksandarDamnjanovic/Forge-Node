/**
 * Forge Node .fn Script Editor — Full Language Intelligence, Live Validation & AAU Sync
 */
(function () {
  const STORAGE_KEY = "forge_node_studio_script_v1";
  const STORAGE_FILENAME_KEY = "forge_node_studio_filename_v1";
  const STORAGE_DIRTY_KEY = "forge_node_studio_dirty_v1";

  const state = {
    fileName: "script.fn",
    defaultScript: "",
    fileHandle: null,
    isDirty: false,
    model: { nodes: [] },
    baselineModel: null,
    nodeFilter: "",
    pendingLiveChanges: [],
    pendingMqttSyncNodes: [],
    pendingMqttDeleteNodes: [],
    pendingDeferredLiveChanges: [],
    pendingRemoteAauRestart: null,
    pendingLocalAauRestartAfterMqttSync: false,
    pendingRemoteRestartPayload: null,
    acItems: [],
    acIndex: 0,
    acStartPos: 0,
  };

  const elEditor = document.getElementById("codeTextarea");
  const elHighlight = document.getElementById("codeHighlightLayer");
  const elLineNumbers = document.getElementById("lineNumbers");
  const elCodeStats = document.getElementById("codeStats");
  const elCursorPos = document.getElementById("cursorPosLabel");
  const elCurrentFileName = document.getElementById("currentFileName");
  const elStatusDot = document.getElementById("statusDot");
  const elValidationBadge = document.getElementById("validationBadge");
  const elNodeCount = document.getElementById("nodeCount");
  const elOutlineList = document.getElementById("nodeOutlineList");
  const elNodeSearchInput = document.getElementById("nodeSearchInput");
  const elDiagCount = document.getElementById("diagCount");
  const elDiagnosticsList = document.getElementById("diagnosticsList");
  const elChkAutoSync = document.getElementById("chkAutoSyncCode");
  const elFileInput = document.getElementById("fileInput");
  const elAcPopup = document.getElementById("fnAutocompletePopup");

  function escapeHtml(str) {
    return String(str ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function isFnFileName(name) {
    return typeof name === "string" && name.trim().toLowerCase().endsWith(".fn");
  }

  function showToast(msg, isError = false) {
    const container = document.getElementById("toastContainer");
    if (!container) return;
    const toast = document.createElement("div");
    toast.className = isError ? "toast toast-error" : "toast";
    toast.textContent = msg;
    container.appendChild(toast);
    setTimeout(() => toast.remove(), 2800);
  }

  /* ------------------------------------------------------------------------
     Syntax Highlighting (.fn Language)
     ------------------------------------------------------------------------ */
  const FN_TOKEN_RE =
    /(\/\/[^\n]*|#[^\n]*)|("(?:\\.|[^"\\])*")|(<\/?(?:meta|variables|sensors|elements|programs|reading|writing)>)|(\[(?:MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\])|(\$(?:[0-9]+\$)?[A-Za-z_][A-Za-z0-9_]*)|\b(global|int|float|string|array|fun|NULL|once|continuous|master|slaves|main_epoch|epoh|username|user|password)\b|\b(sensor|signal|switch|trigger|list|valCondition|phase|wait|serial|counter|timeLim)\b|\b([0-9]+(?:\.[0-9]+)?)\b/g;

  function highlightFnCode(code) {
    let out = "";
    let last = 0;
    FN_TOKEN_RE.lastIndex = 0;
    let m;
    while ((m = FN_TOKEN_RE.exec(code)) !== null) {
      if (m.index > last) {
        out += escapeHtml(code.slice(last, m.index));
      }
      const full = m[0];
      let cls = "";
      if (m[1]) cls = "fn-tok-comment";
      else if (m[2]) cls = "fn-tok-str";
      else if (m[3]) cls = "fn-tok-tag";
      else if (m[4]) cls = "fn-tok-role";
      else if (m[5]) cls = "fn-tok-var";
      else if (m[6]) cls = "fn-tok-kw";
      else if (m[7]) cls = "fn-tok-fn";
      else if (m[8]) cls = "fn-tok-num";

      out += cls ? `<span class="${cls}">${escapeHtml(full)}</span>` : escapeHtml(full);
      last = FN_TOKEN_RE.lastIndex;
    }
    if (last < code.length) {
      out += escapeHtml(code.slice(last));
    }
    // Keep trailing newline aligned with textarea
    if (code.endsWith("\n")) out += "\n";
    return out;
  }

  function updateEditorVisuals() {
    const code = elEditor.value;
    elHighlight.innerHTML = highlightFnCode(code);
    const lines = code.split("\n").length;
    const nums = [];
    for (let i = 1; i <= lines; i++) nums.push(i);
    elLineNumbers.textContent = nums.join("\n");
    elCodeStats.textContent = `${lines} lines · ${code.length} chars`;
    syncScroll();
    updateCursorLabel();
  }

  function syncScroll() {
    elHighlight.scrollTop = elEditor.scrollTop;
    elHighlight.scrollLeft = elEditor.scrollLeft;
    elLineNumbers.scrollTop = elEditor.scrollTop;
  }

  function updateCursorLabel() {
    const pos = elEditor.selectionStart || 0;
    const before = elEditor.value.slice(0, pos);
    const lines = before.split("\n");
    const ln = lines.length;
    const col = lines[lines.length - 1].length + 1;
    if (elCursorPos) elCursorPos.textContent = `Ln ${ln}, Col ${col}`;
  }

  /* ------------------------------------------------------------------------
     Parsing, Validation, Outline & Studio Sync
     ------------------------------------------------------------------------ */
  function getValidationState() {
    const code = elEditor.value;
    const syntaxDiags = typeof validateFnTextSyntax === "function" ? validateFnTextSyntax(code) : [];
    let parsed = state.model;
    try {
      const p = parseFnScript(code);
      if (p && Array.isArray(p.nodes)) {
        parsed = p;
        state.model = p;
      }
    } catch (_) {}
    const modelDiags = typeof validateFnModel === "function" ? validateFnModel(parsed) : [];
    const diags = syntaxDiags.length > 0 ? [...syntaxDiags, ...modelDiags] : modelDiags;
    const errors = diags.filter((d) => d.severity === "error").length;
    const warns = diags.filter((d) => d.severity === "warn").length;
    return { diags, errors, warns, valid: errors === 0, model: parsed };
  }

  function findNodeLine(nodeIndex) {
    const lines = elEditor.value.split("\n");
    const re = new RegExp(`^\\s*${nodeIndex}\\s*\\(`);
    for (let i = 0; i < lines.length; i++) {
      if (re.test(lines[i])) return i + 1;
    }
    return 1;
  }

  function jumpToLine(lineNumber) {
    const lines = elEditor.value.split("\n");
    const target = Math.max(1, Math.min(lines.length, Number(lineNumber) || 1));
    let offset = 0;
    for (let i = 0; i < target - 1; i++) {
      offset += lines[i].length + 1;
    }
    elEditor.focus();
    elEditor.setSelectionRange(offset, offset + (lines[target - 1] || "").length);
    const lineHeight = 20.8;
    elEditor.scrollTop = Math.max(0, (target - 4) * lineHeight);
    syncScroll();
    updateCursorLabel();
  }

  function renderOutlineAndDiagnostics() {
    const { diags, errors, warns, valid, model } = getValidationState();
    const nodes = model?.nodes || [];

    elCurrentFileName.textContent = state.fileName;
    elStatusDot.className = "status-dot" + (state.isDirty ? " dirty" : "");
    updateDefaultScriptButton();
    updateSaveButtonsState(valid, errors);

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

    // Outline
    elNodeCount.textContent = nodes.length;
    elOutlineList.innerHTML = "";
    const q = state.nodeFilter.trim().toLowerCase();
    nodes.forEach((n) => {
      const hay = `${n.index} ${n.name} ${n.topic} ${n.type}`.toLowerCase();
      if (q && !hay.includes(q)) return;
      const item = document.createElement("div");
      item.className = "node-item";
      const counts =
        n.type === "STREAM"
          ? `${(n.meta?.streamControls || []).length} stream ctrl`
          : n.type === "DELEGATE"
          ? `${(n.delegateReading || []).length}r · ${(n.delegateWriting || []).length}w`
          : `${(n.variables || []).length}v · ${(n.sensors || []).length}s · ${(n.elements || []).length}e · ${(n.programs || []).length}p`;
      item.innerHTML = `
        <div class="node-item-top">
          <div class="node-id-name">
            <span class="node-idx-badge">#${escapeHtml(n.index)}</span>
            <span>${escapeHtml(n.name)}</span>
          </div>
          <span class="role-badge role-${escapeHtml(n.type)}">${escapeHtml(n.type)}</span>
        </div>
        <div class="node-item-meta">
          <span>topic: "${escapeHtml(n.topic)}"</span>
          <span>${counts}</span>
        </div>
      `;
      item.addEventListener("click", () => jumpToLine(findNodeLine(n.index)));
      elOutlineList.appendChild(item);
    });

    // Diagnostics
    const fixCount = typeof getFnAutoCorrections === "function" ? getFnAutoCorrections(model).length : 0;
    const syncAutoBtn = (btn) => {
      if (!btn) return;
      if (fixCount > 0 && diags.length > 0) {
        btn.classList.remove("hidden");
        btn.disabled = false;
        btn.textContent = `✨ Auto-Correct (${fixCount})`;
      } else {
        btn.classList.add("hidden");
        btn.disabled = true;
      }
    };
    syncAutoBtn(document.getElementById("btnAutoCorrectCodeDiag"));
    syncAutoBtn(document.getElementById("btnAutoCorrectDiag"));

    const modalDiagCount = document.getElementById("modalDiagCount");
    const modalDiagnosticsList = document.getElementById("modalDiagnosticsList");
    elDiagCount.textContent = diags.length;
    if (modalDiagCount) modalDiagCount.textContent = diags.length;

    const emptyHtml = `
      <div class="empty-state" style="color:var(--success);border-color:rgba(63,185,80,0.3);padding:12px;">
        ✓ All syntax &amp; AAU .fn semantic checks passed.
      </div>
    `;
    const diagsHtml = diags
      .map((d) => {
        const hasNode = d.nodeIndex !== "-" && !isNaN(Number(d.nodeIndex));
        const loc = hasNode ? `Node #${escapeHtml(d.nodeIndex)}` : "Script";
        return `
          <div class="diag-item ${d.severity}">
            <div class="diag-item-header">
              <span>${d.severity === "error" ? "✕ Error" : "⚠ Warning"} — ${loc} (${escapeHtml(d.section)})</span>
              ${hasNode ? `<button type="button" class="btn btn-xs btn-secondary diag-jump" data-node-id="${escapeHtml(d.nodeIndex)}">Jump</button>` : ""}
            </div>
            <div style="color:var(--text-muted);">${escapeHtml(d.message)}</div>
          </div>
        `;
      })
      .join("");

    elDiagnosticsList.innerHTML = diags.length === 0 ? emptyHtml : diagsHtml;
    if (modalDiagnosticsList) {
      modalDiagnosticsList.innerHTML = diags.length === 0 ? emptyHtml : diagsHtml;
    }

    elDiagnosticsList.querySelectorAll(".diag-jump").forEach((btn) => {
      btn.addEventListener("click", () => jumpToLine(findNodeLine(btn.dataset.nodeId)));
    });
    if (modalDiagnosticsList) {
      modalDiagnosticsList.querySelectorAll(".diag-jump").forEach((btn) => {
        btn.addEventListener("click", () => {
          document.getElementById("diagnosticsModal")?.classList.add("hidden");
          jumpToLine(findNodeLine(btn.dataset.nodeId));
        });
      });
    }
  }

  function applyCodeAutoCorrect() {
    if (typeof autoCorrectFnModel !== "function") return;
    let parsed;
    try {
      parsed = parseFnScript(elEditor.value);
    } catch (_) {
      parsed = state.model;
    }
    if (!parsed || !Array.isArray(parsed.nodes) || parsed.nodes.length === 0) {
      showToast("Cannot auto-correct: no valid node blocks parsed", true);
      return;
    }
    const { model: corrected, changes } = autoCorrectFnModel(parsed);
    if (!changes || changes.length === 0) {
      showToast("No auto-correctable issues found.");
      renderOutlineAndDiagnostics();
      return;
    }
    elEditor.value = serializeFnScript(corrected);
    state.model = corrected;
    state.isDirty = true;
    updateEditorVisuals();
    renderOutlineAndDiagnostics();
    syncDraftToLocalStorage();
    showToast(`Auto-corrected ${changes.length} issue(s): ${changes.slice(0, 3).join("; ")}${changes.length > 3 ? ` (+${changes.length - 3} more)` : ""}`);
  }

  function updateSaveButtonsState(valid, errorCount) {
    const btnSaveDirect = document.getElementById("btnSaveDirect");
    const btnDownloadFile = document.getElementById("btnDownloadFile");
    const btnConfirmSaveScript = document.getElementById("btnConfirmSaveScript");
    const blocked = `Cannot save: ${errorCount} validation error(s).`;
    if (btnSaveDirect) {
      btnSaveDirect.disabled = !valid;
      btnSaveDirect.setAttribute("data-tooltip", valid ? "Save Script to AAU/script/ (Ctrl+S)" : blocked);
    }
    if (btnDownloadFile) {
      btnDownloadFile.disabled = !valid;
      btnDownloadFile.setAttribute("data-tooltip", valid ? "Download .fn Script" : blocked);
    }
    if (btnConfirmSaveScript) {
      btnConfirmSaveScript.disabled = !valid;
    }
  }

  function updateDefaultScriptButton() {
    const btn = document.getElementById("btnSetDefaultScript");
    const lbl = document.getElementById("setDefaultScriptBtnLabel");
    if (!btn || !lbl) return;
    const isDefault = Boolean(state.defaultScript && state.fileName === state.defaultScript && !state.isDirty);
    lbl.textContent = isDefault ? "Default Script" : "Set Default";
    btn.classList.toggle("btn-default-active", isDefault);
    const tip = isDefault
      ? `Default Script: ${state.defaultScript} (AAU/script/default-script.conf)`
      : state.defaultScript
      ? `Set as Default Script (current default: ${state.defaultScript})`
      : "Set as Default Script (AAU/script/default-script.conf)";
    btn.setAttribute("data-tooltip", tip);
    btn.setAttribute("aria-label", tip);
  }

  function syncDraftToLocalStorage() {
    if (elChkAutoSync && !elChkAutoSync.checked) return;
    localStorage.setItem(STORAGE_KEY, elEditor.value);
    localStorage.setItem(STORAGE_FILENAME_KEY, state.fileName);
    localStorage.setItem(STORAGE_DIRTY_KEY, state.isDirty ? "1" : "0");
  }

  /* ------------------------------------------------------------------------
     .fn IntelliSense / Autocomplete
     ------------------------------------------------------------------------ */
  function getNodeAtCursor(pos) {
    const before = elEditor.value.slice(0, pos);
    const matches = [...before.matchAll(/(?:^|\n)\s*([0-9]+)\s*\(\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*\[\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\s*\]\s*\)\s*\{/g)];
    if (!matches.length) return null;
    const last = matches[matches.length - 1];
    const id = parseInt(last[1], 10);
    return (state.model?.nodes || []).find((n) => Number(n.index) === id) || null;
  }

  function getNextNodeId() {
    let maxId = 0;
    for (const n of state.model?.nodes || []) {
      const idx = parseInt(n.index, 10);
      if (!isNaN(idx) && idx > maxId) maxId = idx;
    }
    return maxId + 1;
  }

  function buildStaticCompletions() {
    const nextId = getNextNodeId();
    return [
      { label: "<meta>", insert: "<meta>\n    \n</meta>", kind: "tag", meta: "Node metadata block" },
      { label: "<variables>", insert: "<variables>\n    \n</variables>", kind: "tag", meta: "Variables block" },
      { label: "<sensors>", insert: "<sensors>\n    \n</sensors>", kind: "tag", meta: "Sensors & signals" },
      { label: "<elements>", insert: "<elements>\n    \n</elements>", kind: "tag", meta: "Switches, triggers, lists" },
      { label: "<programs>", insert: "<programs>\n    \n</programs>", kind: "tag", meta: "Automation programs" },
      { label: "<reading>", insert: "<reading>\n    \n</reading>", kind: "tag", meta: "Delegate reading" },
      { label: "<writing>", insert: "<writing>\n    \n</writing>", kind: "tag", meta: "Delegate writing" },
      { label: "global int", insert: "global int $var = 0", kind: "var", meta: "Global integer" },
      { label: "global float", insert: "global float $var = 0.0", kind: "var", meta: "Global float" },
      { label: "int", insert: "int $var = 0", kind: "var", meta: "Local integer" },
      { label: "float", insert: "float $var = 0.0", kind: "var", meta: "Local float" },
      { label: "string", insert: 'string $var = ""', kind: "var", meta: "String variable" },
      { label: "array", insert: "array $arr = []", kind: "var", meta: "Array variable" },
      { label: "fun", insert: "fun $fn = 0", kind: "var", meta: "Program function flag" },
      { label: "sensor(...)", insert: 'sensor("temp", 0, $e1, $res01)', kind: "fn", meta: "Channel sensor" },
      { label: "signal(...)", insert: 'signal("sig", 0, $sig01)', kind: "fn", meta: "String signal" },
      { label: "switch(...)", insert: 'switch("light0", 0, $c1, $f1)', kind: "fn", meta: "Binary switch" },
      { label: "trigger(...)", insert: 'trigger("Trig", 0, $t1, $ft1)', kind: "fn", meta: "Action trigger" },
      { label: "list(...)", insert: 'list("mode", 0, $lv, $ln, $l1, $lf1)', kind: "fn", meta: "Discrete mode list" },
      {
        label: "valCondition(...)",
        insert: 'valCondition(\n    "rule_name",\n    $var == 1,\n    $c1 = 1\n);',
        kind: "prog",
        meta: "Conditional rule",
      },
      { label: "serial(...)", insert: 'serial("seq", $switches, $epoch, $time, $lastIndex);', kind: "prog", meta: "Sequential runner" },
      { label: "counter(...)", insert: 'counter("cnt", 1, $epoch, $target, $tick);', kind: "prog", meta: "Up/Down counter" },
      { label: "timeLim(...)", insert: "timeLim($funVar, $startVar, $endVar);", kind: "prog", meta: "Time window gate" },
      { label: "phase(...)", insert: "$ff = phase(\n    $a = 1\n    wait(2.5)\n    $b = 10\n);", kind: "prog", meta: "Sequential routine with wait" },
      { label: "wait(...)", insert: "wait(2.5)", kind: "fn", meta: "Delay in seconds (inside phase)" },
      { label: "main_epoch", insert: "main_epoch = 0.02", kind: "meta", meta: "Sub-second node epoch" },
      {
        label: `node [MASTER] #${nextId}`,
        insert: `${nextId}("Master_${nextId}", "${nextId}f", [MASTER]){\n\n    <meta>\n        slaves = []\n    </meta>\n\n    <variables>\n        global int $e1 = 10\n        global float $res01 = 0.0\n    </variables>\n\n    <sensors>\n        sensor("temp", 0, $e1, $res01)\n    </sensors>\n\n    <elements>\n    </elements>\n\n    <programs>\n    </programs>\n\n}`,
        kind: "node",
        meta: "Full MASTER block",
      },
      {
        label: `node [SLAVE] #${nextId}`,
        insert: `${nextId}("Slave_${nextId}", "${nextId}f", [SLAVE]){\n\n    <meta>\n        master = 1\n    </meta>\n\n    <variables>\n        global int $c1 = 0\n        string $f1 = ""\n    </variables>\n\n    <sensors>\n    </sensors>\n\n    <elements>\n        switch("switch0", 0, $c1, $f1)\n    </elements>\n\n    <programs>\n    </programs>\n\n}`,
        kind: "node",
        meta: "Full SLAVE block",
      },
      {
        label: `node [DELEGATE] #${nextId}`,
        insert: `${nextId}("Delegate_${nextId}", "del_${nextId}", [DELEGATE]){\n    <meta>\n        epoh=3\n        user "admin1" ""\n    </meta>\n    <reading>\n    </reading>\n    <writing>\n    </writing>\n}`,
        kind: "node",
        meta: "Full DELEGATE block",
      },
      {
        label: `node [STREAM] #${nextId}`,
        insert: `${nextId}("Camera_${nextId}", "cam_${nextId}", [STREAM]){\n    <meta>\n        user="stream1"\n        $camControl once .jpg\n    </meta>\n}`,
        kind: "node",
        meta: "Full STREAM block",
      },
    ];
  }

  function buildDynamicVarCompletions(pos) {
    const items = [];
    const curNode = getNodeAtCursor(pos);
    const seen = new Set();
    if (curNode) {
      for (const v of curNode.variables || []) {
        const nm = v.name.startsWith("$") ? v.name : `$${v.name}`;
        if (seen.has(nm)) continue;
        seen.add(nm);
        items.push({
          label: nm,
          insert: nm,
          kind: "local",
          meta: `${v.isGlobal ? "global " : ""}${v.type} = ${v.value}`,
        });
      }
    }
    for (const n of state.model?.nodes || []) {
      for (const v of n.variables || []) {
        if (!v.isGlobal) continue;
        const clean = v.name.startsWith("$") ? v.name.slice(1) : v.name;
        const ref = `$${n.index}$${clean}`;
        if (seen.has(ref)) continue;
        seen.add(ref);
        items.push({
          label: ref,
          insert: ref,
          kind: "global",
          meta: `Node #${n.index} ${v.type} = ${v.value}`,
        });
      }
    }
    return items;
  }

  function getCaretCoordinates() {
    const pos = elEditor.selectionStart || 0;
    const mirror = document.createElement("div");
    const cs = getComputedStyle(elEditor);
    [
      "fontFamily",
      "fontSize",
      "fontWeight",
      "lineHeight",
      "letterSpacing",
      "paddingTop",
      "paddingRight",
      "paddingBottom",
      "paddingLeft",
      "tabSize",
      "whiteSpace",
      "boxSizing",
    ].forEach((prop) => {
      mirror.style[prop] = cs[prop];
    });
    mirror.style.position = "fixed";
    mirror.style.visibility = "hidden";
    mirror.style.top = "0";
    mirror.style.left = "-9999px";
    mirror.style.width = `${elEditor.clientWidth}px`;
    mirror.textContent = elEditor.value.slice(0, pos);
    const span = document.createElement("span");
    span.textContent = "\u200b";
    mirror.appendChild(span);
    document.body.appendChild(mirror);
    const rect = elEditor.getBoundingClientRect();
    const spanRect = span.getBoundingClientRect();
    const mirrorRect = mirror.getBoundingClientRect();
    const top = rect.top + (spanRect.top - mirrorRect.top) - elEditor.scrollTop + 22;
    const left = rect.left + (spanRect.left - mirrorRect.left) - elEditor.scrollLeft;
    document.body.removeChild(mirror);
    return {
      top: Math.min(window.innerHeight - 270, Math.max(60, top)),
      left: Math.min(window.innerWidth - 320, Math.max(16, left)),
    };
  }

  function hideAutocomplete() {
    elAcPopup.classList.add("hidden");
    state.acItems = [];
  }

  function showAutocomplete(force = false) {
    const pos = elEditor.selectionStart || 0;
    const before = elEditor.value.slice(0, pos);
    const m = before.match(/(<\/?[A-Za-z_]*|\$[0-9]*\$?[A-Za-z0-9_]*|[A-Za-z_][A-Za-z0-9_]*)$/);
    const prefix = m ? m[1] : "";
    if (!force && prefix.length === 0) {
      hideAutocomplete();
      return;
    }
    if (!force && prefix.length < 1) {
      hideAutocomplete();
      return;
    }

    const all = [...buildDynamicVarCompletions(pos), ...buildStaticCompletions()];
    const pLower = prefix.toLowerCase();
    const filtered = prefix
      ? all.filter((it) => it.label.toLowerCase().includes(pLower))
      : all;

    if (filtered.length === 0) {
      hideAutocomplete();
      return;
    }

    state.acItems = filtered.slice(0, 14);
    state.acIndex = 0;
    state.acStartPos = pos - prefix.length;

    renderAutocompleteList();
    const coords = getCaretCoordinates();
    elAcPopup.style.top = `${coords.top}px`;
    elAcPopup.style.left = `${coords.left}px`;
    elAcPopup.classList.remove("hidden");
  }

  function renderAutocompleteList() {
    elAcPopup.innerHTML = state.acItems
      .map(
        (it, idx) => `
        <button type="button" class="fn-ac-item ${idx === state.acIndex ? "active" : ""}" data-ac-idx="${idx}">
          <span class="fn-ac-label">${escapeHtml(it.label)}</span>
          <span style="display:inline-flex;align-items:center;gap:6px;">
            <span class="fn-ac-meta">${escapeHtml(it.meta || "")}</span>
            <span class="fn-ac-kind">${escapeHtml(it.kind)}</span>
          </span>
        </button>
      `
      )
      .join("");

    elAcPopup.querySelectorAll(".fn-ac-item").forEach((btn) => {
      btn.addEventListener("mousedown", (e) => {
        e.preventDefault();
        applyAutocompleteItem(parseInt(btn.dataset.acIdx, 10));
      });
    });
  }

  function applyAutocompleteItem(idx) {
    const item = state.acItems[idx];
    if (!item) return;
    const pos = elEditor.selectionStart || 0;
    const val = elEditor.value;
    const before = val.slice(0, state.acStartPos);
    const after = val.slice(pos);
    elEditor.value = before + item.insert + after;
    const nextPos = before.length + item.insert.length;
    elEditor.focus();
    elEditor.setSelectionRange(nextPos, nextPos);
    hideAutocomplete();
    onEditorChanged();
  }

  /* ------------------------------------------------------------------------
     Editor Input, Indentation, Formatting & Shortcuts
     ------------------------------------------------------------------------ */
  function onEditorChanged() {
    state.isDirty = true;
    updateEditorVisuals();
    renderOutlineAndDiagnostics();
    syncDraftToLocalStorage();
  }

  function formatScript() {
    const { valid } = getValidationState();
    try {
      const parsed = parseFnScript(elEditor.value);
      if (!parsed || !Array.isArray(parsed.nodes) || parsed.nodes.length === 0) {
        showToast("Cannot format: no valid node blocks parsed", true);
        return;
      }
      const formatted = serializeFnScript(parsed);
      elEditor.value = formatted;
      state.isDirty = true;
      updateEditorVisuals();
      renderOutlineAndDiagnostics();
      syncDraftToLocalStorage();
      showToast(valid ? "Formatted .fn script" : "Formatted parsed blocks (check Diagnostics)");
    } catch (err) {
      showToast(err.message || "Failed to format .fn script", true);
    }
  }

  function insertNodeSnippet() {
    const nextId = getNextNodeId();
    const snippet = `\n\n${nextId}("Node_${nextId}", "${nextId}f", [SLAVE]){\n\n    <meta>\n        master = 1\n    </meta>\n\n    <variables>\n        global int $c1 = 0\n        string $f1 = ""\n    </variables>\n\n    <sensors>\n    </sensors>\n\n    <elements>\n        switch("switch0", 0, $c1, $f1)\n    </elements>\n\n    <programs>\n    </programs>\n\n}`;
    const trimmed = elEditor.value.trimEnd();
    elEditor.value = (trimmed ? trimmed + snippet : snippet.trimStart()) + "\n";
    state.isDirty = true;
    updateEditorVisuals();
    renderOutlineAndDiagnostics();
    syncDraftToLocalStorage();
    jumpToLine(findNodeLine(nextId));
    showToast(`Inserted Node #${nextId}`);
  }

  function bindEditorEvents() {
    elEditor.addEventListener("scroll", syncScroll);
    elEditor.addEventListener("click", () => {
      updateCursorLabel();
      hideAutocomplete();
    });
    elEditor.addEventListener("keyup", (e) => {
      if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End"].includes(e.key)) {
        updateCursorLabel();
      }
    });
    elEditor.addEventListener("input", () => {
      onEditorChanged();
      showAutocomplete(false);
    });

    elEditor.addEventListener("keydown", (e) => {
      // Autocomplete navigation
      if (!elAcPopup.classList.contains("hidden")) {
        if (e.key === "ArrowDown") {
          e.preventDefault();
          state.acIndex = (state.acIndex + 1) % state.acItems.length;
          renderAutocompleteList();
          return;
        }
        if (e.key === "ArrowUp") {
          e.preventDefault();
          state.acIndex = (state.acIndex - 1 + state.acItems.length) % state.acItems.length;
          renderAutocompleteList();
          return;
        }
        if (e.key === "Enter" || e.key === "Tab") {
          e.preventDefault();
          applyAutocompleteItem(state.acIndex);
          return;
        }
        if (e.key === "Escape") {
          e.preventDefault();
          hideAutocomplete();
          return;
        }
      }

      // Ctrl+Space -> IntelliSense
      if (e.ctrlKey && e.code === "Space") {
        e.preventDefault();
        showAutocomplete(true);
        return;
      }

      // Ctrl+S / Cmd+S -> Save modal
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") {
        e.preventDefault();
        document.getElementById("btnSaveDirect")?.click();
        return;
      }

      // Ctrl+Shift+F -> Format
      if ((e.ctrlKey || e.metaKey) && e.shiftKey && e.key.toLowerCase() === "f") {
        e.preventDefault();
        formatScript();
        return;
      }

      // Tab / Shift+Tab indentation
      if (e.key === "Tab") {
        e.preventDefault();
        const start = elEditor.selectionStart;
        const end = elEditor.selectionEnd;
        const val = elEditor.value;
        if (start === end && !e.shiftKey) {
          elEditor.value = val.slice(0, start) + "    " + val.slice(end);
          elEditor.setSelectionRange(start + 4, start + 4);
        } else {
          const lineStart = val.lastIndexOf("\n", start - 1) + 1;
          const lineEndIdx = val.indexOf("\n", end);
          const blockEnd = lineEndIdx === -1 ? val.length : lineEndIdx;
          const lines = val.slice(lineStart, blockEnd).split("\n");
          const updated = lines.map((ln) =>
            e.shiftKey ? ln.replace(/^ {1,4}/, "") : "    " + ln
          );
          const replacement = updated.join("\n");
          elEditor.value = val.slice(0, lineStart) + replacement + val.slice(blockEnd);
          elEditor.setSelectionRange(lineStart, lineStart + replacement.length);
        }
        onEditorChanged();
        return;
      }

      // Enter -> preserve indentation
      if (e.key === "Enter") {
        const start = elEditor.selectionStart;
        const end = elEditor.selectionEnd;
        const val = elEditor.value;
        const lineStart = val.lastIndexOf("\n", start - 1) + 1;
        const curLine = val.slice(lineStart, start);
        const indentMatch = curLine.match(/^(\s*)/);
        let indent = indentMatch ? indentMatch[1] : "";
        if (curLine.trimEnd().endsWith("{") || /^<(meta|variables|sensors|elements|programs|reading|writing)>$/.test(curLine.trim())) {
          indent += "    ";
        }
        e.preventDefault();
        elEditor.value = val.slice(0, start) + "\n" + indent + val.slice(end);
        const nextPos = start + 1 + indent.length;
        elEditor.setSelectionRange(nextPos, nextPos);
        onEditorChanged();
      }
    });
  }

  /* ------------------------------------------------------------------------
     Server Save / Load / Sync / AAU & MQTT Modals
     ------------------------------------------------------------------------ */
  async function saveDefaultScript(fileName) {
    const res = await fetch("/api/working-fn/default", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ fileName }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "Failed to set default script");
    state.defaultScript = data.defaultScript || fileName;
    updateDefaultScriptButton();
    return data;
  }

  async function fetchServerScriptsList() {
    const res = await fetch("/api/files/scripts/list", { cache: "no-store" });
    if (!res.ok) throw new Error("Failed to list scripts in AAU/script/");
    const data = await res.json();
    return (Array.isArray(data.files) ? data.files : []).filter(isFnFileName);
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
      btn.textContent = name === state.defaultScript ? `${name} (default)` : name;
      btn.style.cssText = "justify-content:flex-start;font-family:var(--font-mono);text-align:left;";
      btn.addEventListener("click", () => onSelect(name));
      container.appendChild(btn);
    }
  }

  function loadScriptText(fileName, text, fileHandle = null, toastMsg = null) {
    if (!isFnFileName(fileName)) {
      showToast("Only .fn files are supported", true);
      return false;
    }
    state.fileName = fileName;
    state.fileHandle = fileHandle;
    state.isDirty = false;
    elEditor.value = text;
    try {
      state.model = parseFnScript(text);
      state.baselineModel = JSON.parse(JSON.stringify(state.model));
    } catch (_) {
      state.model = { nodes: [] };
      state.baselineModel = null;
    }
    updateEditorVisuals();
    renderOutlineAndDiagnostics();
    localStorage.setItem(STORAGE_KEY, text);
    localStorage.setItem(STORAGE_FILENAME_KEY, fileName);
    localStorage.setItem(STORAGE_DIRTY_KEY, "0");
    if (toastMsg) showToast(toastMsg);
    return true;
  }

  function ensureValidForSave() {
    const v = getValidationState();
    if (!v.valid) {
      renderOutlineAndDiagnostics();
      showToast(`Cannot save: ${v.errors} validation error(s). Check Diagnostics.`, true);
      return false;
    }
    return true;
  }

  function bindTopbarAndModals() {
    document.getElementById("btnInsertNodeSnippet").addEventListener("click", insertNodeSnippet);
    elNodeSearchInput.addEventListener("input", (e) => {
      state.nodeFilter = e.target.value;
      renderOutlineAndDiagnostics();
    });

    const diagModal = document.getElementById("diagnosticsModal");
    if (elValidationBadge && diagModal) {
      elValidationBadge.title = "Click to inspect validation details & Auto-Correct";
      elValidationBadge.addEventListener("click", () => {
        renderOutlineAndDiagnostics();
        diagModal.classList.remove("hidden");
      });
      const closeDiag = () => diagModal.classList.add("hidden");
      document.getElementById("btnCloseDiagnosticsModal")?.addEventListener("click", closeDiag);
      document.getElementById("btnFooterCloseDiagnostics")?.addEventListener("click", closeDiag);
      diagModal.addEventListener("click", (e) => {
        if (e.target === diagModal) closeDiag();
      });
    }
    document.getElementById("btnAutoCorrectCodeDiag")?.addEventListener("click", applyCodeAutoCorrect);
    document.getElementById("btnAutoCorrectDiag")?.addEventListener("click", applyCodeAutoCorrect);

    document.getElementById("btnFormatCode").addEventListener("click", formatScript);
    document.getElementById("btnSyncStudio").addEventListener("click", () => {
      const v = getValidationState();
      localStorage.setItem(STORAGE_KEY, elEditor.value);
      localStorage.setItem(STORAGE_FILENAME_KEY, state.fileName);
      localStorage.setItem(STORAGE_DIRTY_KEY, state.isDirty ? "1" : "0");
      renderOutlineAndDiagnostics();
      showToast(v.valid ? "Validated & synchronized with Visual GUI Studio" : `Synced draft (${v.errors} error(s) in Diagnostics)`, !v.valid);
    });
    document.getElementById("btnCopyCode").addEventListener("click", async () => {
      await navigator.clipboard.writeText(elEditor.value);
      showToast("Copied .fn script to clipboard");
    });

    document.getElementById("btnNewScript").addEventListener("click", () => {
      const starter = `1("Node_1", "1f", [MASTER]){\n\n    <meta>\n        slaves = []\n    </meta>\n\n    <variables>\n        global int $e1 = 10\n        global float $res01 = 0.0\n        global int $c1 = 0\n        string $f1 = ""\n    </variables>\n\n    <sensors>\n        sensor("temp", 0, $e1, $res01)\n    </sensors>\n\n    <elements>\n        switch("light0", 0, $c1, $f1)\n    </elements>\n\n    <programs>\n    </programs>\n\n}\n`;
      loadScriptText("new_script.fn", starter, null, "Started a fresh .fn script");
    });

    document.getElementById("btnLoadSample").addEventListener("click", () => {
      loadScriptText("script.fn", SAMPLE_FN_SCRIPT, null, "Loaded sample AAU/script/script.fn");
    });

    document.getElementById("btnOpenFile").addEventListener("click", async () => {
      if (window.showOpenFilePicker) {
        try {
          const [handle] = await window.showOpenFilePicker({
            types: [{ description: "Forge Node Script (.fn)", accept: { "text/plain": [".fn"] } }],
            excludeAcceptAllOption: true,
            multiple: false,
          });
          const file = await handle.getFile();
          const text = await file.text();
          loadScriptText(file.name, text, handle, `Opened ${file.name}`);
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
        const text = await file.text();
        loadScriptText(file.name, text, null, `Loaded ${file.name}`);
      } finally {
        elFileInput.value = "";
      }
    });

    document.getElementById("btnDownloadFile").addEventListener("click", () => {
      if (!ensureValidForSave()) return;
      const blob = new Blob([elEditor.value], { type: "text/plain;charset=utf-8" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = isFnFileName(state.fileName) ? state.fileName : `${state.fileName || "script"}.fn`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      showToast(`Downloaded ${a.download}`);
    });

    // Save Modal
    const saveModal = document.getElementById("saveScriptModal");
    const inpSaveName = document.getElementById("inpSaveScriptName");
    const chkSaveDefault = document.getElementById("chkSaveScriptDefault");
    const saveFileList = document.getElementById("saveServerFileList");
    const closeSave = () => saveModal.classList.add("hidden");

    async function openSaveModal(precheckDefault = false) {
      if (!ensureValidForSave()) return;
      inpSaveName.value = isFnFileName(state.fileName) ? state.fileName : "script.fn";
      chkSaveDefault.checked = Boolean(precheckDefault || (state.defaultScript && state.fileName === state.defaultScript));
      saveModal.classList.remove("hidden");
      inpSaveName.focus();
      inpSaveName.select();
      try {
        const files = await fetchServerScriptsList();
        renderServerFileButtons(saveFileList, files, "No .fn scripts in AAU/script/ yet.", (name) => {
          inpSaveName.value = name;
        });
      } catch (_) {
        renderServerFileButtons(saveFileList, [], "Could not load existing files.", () => {});
      }
    }

    document.getElementById("btnCloseSaveScript").addEventListener("click", closeSave);
    document.getElementById("btnCancelSaveScript").addEventListener("click", closeSave);
    document.getElementById("btnSaveDirect").addEventListener("click", () => openSaveModal(false));

    document.getElementById("btnSetDefaultScript").addEventListener("click", async () => {
      if (!ensureValidForSave()) return;
      try {
        const files = await fetchServerScriptsList();
        const activeName = isFnFileName(state.fileName) ? state.fileName.trim() : "";
        if (activeName && files.includes(activeName) && !state.isDirty) {
          const defData = await saveDefaultScript(activeName);
          if (defData.localAauRestarted) {
            showToast(`Set "${activeName}" as default and automatically restarted Local AAU`);
          } else if (defData.remoteAauRestartRequired) {
            showToast(`Set "${activeName}" as default`);
            openRemoteAauRestartModal(elEditor.value, activeName, []);
          } else {
            showToast(`Set "${activeName}" as default script (AAU/script/default-script.conf)`);
          }
          return;
        }
      } catch (_) {}
      await openSaveModal(true);
    });

    document.getElementById("btnConfirmSaveScript").addEventListener("click", async () => {
      if (!ensureValidForSave()) return;
      let fileName = inpSaveName.value.trim();
      if (!fileName) {
        showToast("Filename cannot be empty", true);
        return;
      }
      if (!isFnFileName(fileName)) {
        if (fileName.includes(".")) {
          showToast("Only .fn script files can be saved", true);
          return;
        }
        fileName += ".fn";
      }

      const code = elEditor.value;
      try {
        let oldModelForDiff = state.baselineModel;
        try {
          const dlRes = await fetch(`/api/files/scripts/download?name=${encodeURIComponent(fileName)}`, { cache: "no-store" });
          if (dlRes.ok) {
            const prev = await dlRes.text();
            if (prev && prev.trim()) oldModelForDiff = parseFnScript(prev);
          }
        } catch (_) {}

        const newParsedModel = parseFnScript(code);
        const detectedChanges =
          typeof computeFnModelDiff === "function" && oldModelForDiff ? computeFnModelDiff(oldModelForDiff, newParsedModel) : [];

        const oldComm = new Set((oldModelForDiff?.nodes || []).filter((n) => n.type !== "STREAM").map((n) => String(n.topic || "").trim()).filter(Boolean));
        const newComm = new Set((newParsedModel?.nodes || []).filter((n) => n.type !== "STREAM").map((n) => String(n.topic || "").trim()).filter(Boolean));
        const addedNodes = (newParsedModel?.nodes || []).filter((n) => {
          const comm = String(n.topic || "").trim();
          return comm && n.type !== "STREAM" && !oldComm.has(comm);
        });
        const deletedNodes = (oldModelForDiff?.nodes || []).filter((n) => {
          const comm = String(n.topic || "").trim();
          return comm && n.type !== "STREAM" && comm !== "admin" && !newComm.has(comm);
        });

        const shouldSetDefault = Boolean(chkSaveDefault && chkSaveDefault.checked);
        const res = await fetch("/api/files/scripts/save", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ fileName, content: code, skipAauRestart: shouldSetDefault }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) throw new Error(data.error || "Failed to save script");

        const savedName = data.fileName || fileName;
        state.fileName = savedName;
        state.model = newParsedModel;
        state.baselineModel = JSON.parse(JSON.stringify(newParsedModel));
        state.isDirty = false;
        let aauSaveOutcome = data;
        if (shouldSetDefault) aauSaveOutcome = await saveDefaultScript(savedName);

        closeSave();
        renderOutlineAndDiagnostics();
        localStorage.setItem(STORAGE_KEY, code);
        localStorage.setItem(STORAGE_FILENAME_KEY, savedName);
        localStorage.setItem(STORAGE_DIRTY_KEY, "0");

        const localRestarted = Boolean(aauSaveOutcome?.localAauRestarted);
        const remoteRestartRequired = Boolean(aauSaveOutcome?.remoteAauRestartRequired);
        const isRemoteAau = Boolean(aauSaveOutcome?.remoteAau);

        showToast(
          localRestarted
            ? `Saved ${savedName} and automatically restarted Local AAU`
            : shouldSetDefault
            ? `Saved ${savedName} to AAU/script/ and set as default`
            : `Saved ${savedName} to AAU/script/`
        );

        const effectiveLiveChanges = !localRestarted && !remoteRestartRequired ? detectedChanges : [];
        const pendingRemoteRestart = remoteRestartRequired ? { scriptContent: code, fileName: savedName, detectedChanges } : null;

        let handledDeferred = false;
        try {
          const mqttRes = await fetch("/api/mqtt/status", { cache: "no-store" });
          if (mqttRes.ok) {
            const mqttStatus = await mqttRes.json();
            if (mqttStatus.remoteMqtt && !mqttStatus.localMqttRunning) {
              if (addedNodes.length > 0 || deletedNodes.length > 0) {
                showToast("Nodes changed — please update users on your remote MQTT server.");
              }
            } else if (mqttStatus.localConfigExists || mqttStatus.localMqttRunning) {
              const existingUsers = parseMqttUserNamesFromDetails(mqttStatus.localConfigDetails?.users || "");
              const nodesNeedingMqtt = addedNodes.filter((n) => !existingUsers.has(String(n.topic || "").trim()));
              const nodesToDeleteFromMqtt = deletedNodes.filter((n) => existingUsers.has(String(n.topic || "").trim()));
              if (nodesNeedingMqtt.length > 0 || nodesToDeleteFromMqtt.length > 0) {
                state.pendingRemoteAauRestart = pendingRemoteRestart;
                state.pendingLocalAauRestartAfterMqttSync = !isRemoteAau && Boolean(aauSaveOutcome?.localAauRunning);
                openMqttSyncUsersModal(nodesNeedingMqtt, nodesToDeleteFromMqtt, effectiveLiveChanges);
                handledDeferred = true;
              }
            }
          }
        } catch (_) {}

        if (!handledDeferred) {
          if (pendingRemoteRestart) {
            openRemoteAauRestartModal(pendingRemoteRestart.scriptContent, pendingRemoteRestart.fileName, pendingRemoteRestart.detectedChanges);
          } else if (effectiveLiveChanges.length > 0) {
            openAauLiveDiffModal(effectiveLiveChanges);
          }
        }
      } catch (err) {
        showToast(err.message || "Failed to save script", true);
      }
    });

    // Open Server Modal
    const openServerModal = document.getElementById("openServerModal");
    const openServerList = document.getElementById("openServerFileList");
    const chkOpenDefault = document.getElementById("chkOpenServerSetDefault");
    const defaultHint = document.getElementById("defaultOpenScriptHint");
    const closeOpen = () => openServerModal.classList.add("hidden");

    document.getElementById("btnCloseOpenServer").addEventListener("click", closeOpen);
    document.getElementById("btnCancelOpenServer").addEventListener("click", closeOpen);
    document.getElementById("btnOpenServer").addEventListener("click", async () => {
      openServerModal.classList.remove("hidden");
      chkOpenDefault.checked = false;
      openServerList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">Loading…</div>';
      try {
        const [files, defRes] = await Promise.all([
          fetchServerScriptsList(),
          fetch("/api/working-fn/default", { cache: "no-store" }).catch(() => null),
        ]);
        if (defRes && defRes.ok) {
          const defData = await defRes.json();
          state.defaultScript = defData.defaultScript || "";
          updateDefaultScriptButton();
        }
        defaultHint.textContent = state.defaultScript ? `Default: ${state.defaultScript}` : "No default set";
        renderServerFileButtons(openServerList, files, "No .fn scripts found in AAU/script/.", async (name) => {
          try {
            const res = await fetch(`/api/files/scripts/download?name=${encodeURIComponent(name)}`, { cache: "no-store" });
            if (!res.ok) throw new Error(`Failed to load ${name}`);
            const text = await res.text();
            const shouldSetDefault = chkOpenDefault.checked;
            if (shouldSetDefault) await saveDefaultScript(name);
            if (loadScriptText(name, text, null, shouldSetDefault ? `Opened ${name} and set as default` : `Opened ${name} from AAU/script/`)) {
              closeOpen();
            }
          } catch (err) {
            showToast(err.message || "Failed to open script", true);
          }
        });
      } catch (err) {
        renderServerFileButtons(openServerList, [], err.message || "Failed to list AAU/script/", () => {});
      }
    });

    bindLiveDiffModal();
    bindMqttUsersModal();
    bindRemoteRestartModal();
  }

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

  function openAauLiveDiffModal(changes) {
    const modal = document.getElementById("aauLiveDiffModal");
    const countLbl = document.getElementById("aauLiveDiffCountLabel");
    const listEl = document.getElementById("aauLiveDiffList");
    const btnConfirm = document.getElementById("btnConfirmAauLiveDiff");
    if (!modal || !listEl || !changes?.length) return;
    state.pendingLiveChanges = changes;
    countLbl.textContent = `${changes.length} change${changes.length === 1 ? "" : "s"}`;
    btnConfirm.disabled = false;
    btnConfirm.textContent = `⚡ Write ${changes.length} Change${changes.length === 1 ? "" : "s"} to AAU Now`;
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
      </div>`
      )
      .join("");
    modal.classList.remove("hidden");
  }

  function bindLiveDiffModal() {
    const modal = document.getElementById("aauLiveDiffModal");
    if (!modal) return;
    const close = () => {
      modal.classList.add("hidden");
      state.pendingLiveChanges = [];
    };
    document.getElementById("btnCloseAauLiveDiff")?.addEventListener("click", close);
    document.getElementById("btnSkipAauLiveDiff")?.addEventListener("click", close);
    document.getElementById("btnConfirmAauLiveDiff")?.addEventListener("click", async () => {
      const changes = state.pendingLiveChanges || [];
      if (!changes.length) return close();
      const btn = document.getElementById("btnConfirmAauLiveDiff");
      btn.disabled = true;
      btn.textContent = "⏳ Writing to AAU…";
      try {
        const res = await fetch("/api/files/scripts/apply-live-changes", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ commands: changes.map((c) => c.command) }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) throw new Error(data.error || "Failed to send changes to AAU");
        close();
        showToast(data.aauResponded ? `⚡ Applied ${data.appliedCount}/${data.totalCount} change(s) live to AAU!` : `Published ${data.totalCount} change(s) to admin topic`);
      } catch (err) {
        btn.disabled = false;
        btn.textContent = `⚡ Write ${changes.length} Change(s) to AAU Now`;
        showToast(err.message || "Error writing changes to AAU", true);
      }
    });
  }

  function openMqttSyncUsersModal(nodesToSync, nodesToDelete = [], deferredLiveChanges = []) {
    const modal = document.getElementById("mqttSyncUsersModal");
    const listEl = document.getElementById("mqttSyncUsersList");
    const btnConfirm = document.getElementById("btnConfirmMqttSyncUsers");
    if (!modal || !listEl || (!nodesToSync?.length && !nodesToDelete?.length)) {
      if (deferredLiveChanges?.length) openAauLiveDiffModal(deferredLiveChanges);
      return;
    }
    state.pendingMqttSyncNodes = nodesToSync || [];
    state.pendingMqttDeleteNodes = nodesToDelete || [];
    state.pendingDeferredLiveChanges = deferredLiveChanges || [];
    btnConfirm.disabled = false;
    btnConfirm.textContent = "🔄 Update & Restart Local MQTT";
    const addHtml = (nodesToSync || [])
      .map(
        (n, idx) => `
      <div style="background:var(--bg-card);border:1px solid var(--border);border-radius:6px;padding:10px 12px;display:flex;flex-direction:column;gap:6px;">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
          <span style="font-size:12.5px;font-weight:600;color:var(--text-main);">+ Node #${escapeHtml(n.index)} · ${escapeHtml(n.name || n.topic)}</span>
          <span class="node-idx-badge">${escapeHtml(n.type)}</span>
        </div>
        <div style="font-size:11.5px;color:var(--text-muted);">MQTT Username: <code style="color:var(--primary);">${escapeHtml(n.topic)}</code></div>
        <input type="password" class="input input-mono input-sm mqtt-sync-pwd-input" data-username="${escapeHtml(n.topic)}" id="mqttSyncPwd_${idx}" placeholder="Enter MQTT password for ${escapeHtml(n.topic)}" autocomplete="new-password" />
      </div>`
      )
      .join("");
    const delHtml = (nodesToDelete || [])
      .map(
        (n) => `
      <div style="background:rgba(248,81,73,0.08);border:1px solid rgba(248,81,73,0.35);border-radius:6px;padding:10px 12px;display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <div>
          <div style="font-size:12.5px;font-weight:600;color:var(--danger);">− Remove Node #${escapeHtml(n.index)} · ${escapeHtml(n.name || n.topic)}</div>
          <div style="font-size:11.5px;color:var(--text-muted);">MQTT User <code>${escapeHtml(n.topic)}</code> will be removed</div>
        </div>
        <span class="node-idx-badge">${escapeHtml(n.type)}</span>
      </div>`
      )
      .join("");
    listEl.innerHTML = addHtml + delHtml;
    modal.classList.remove("hidden");
  }

  function bindMqttUsersModal() {
    const modal = document.getElementById("mqttSyncUsersModal");
    if (!modal) return;
    const closeAndContinue = async (mqttUpdated = false) => {
      modal.classList.add("hidden");
      const deferred = state.pendingDeferredLiveChanges || [];
      const remoteRestart = state.pendingRemoteAauRestart || null;
      const restartLocal = Boolean(state.pendingLocalAauRestartAfterMqttSync);
      state.pendingMqttSyncNodes = [];
      state.pendingMqttDeleteNodes = [];
      state.pendingDeferredLiveChanges = [];
      state.pendingRemoteAauRestart = null;
      state.pendingLocalAauRestartAfterMqttSync = false;
      if (mqttUpdated && restartLocal) {
        try {
          await fetch("/api/aau/restart", { method: "POST", headers: { "Content-Type": "application/json" }, body: "{}" });
        } catch (_) {}
      }
      if (remoteRestart) {
        openRemoteAauRestartModal(remoteRestart.scriptContent, remoteRestart.fileName, remoteRestart.detectedChanges);
      } else if (deferred.length) {
        openAauLiveDiffModal(deferred);
      }
    };
    document.getElementById("btnCloseMqttSyncUsers")?.addEventListener("click", () => closeAndContinue(false));
    document.getElementById("btnSkipMqttSyncUsers")?.addEventListener("click", () => closeAndContinue(false));
    document.getElementById("btnConfirmMqttSyncUsers")?.addEventListener("click", async () => {
      const inputs = Array.from(modal.querySelectorAll(".mqtt-sync-pwd-input"));
      const newUsers = [];
      for (const inp of inputs) {
        if (!inp.value) {
          showToast(`Please enter an MQTT password for ${inp.dataset.username}`, true);
          inp.focus();
          return;
        }
        newUsers.push({ username: inp.dataset.username, password: inp.value });
      }
      const deleteUsers = (state.pendingMqttDeleteNodes || []).map((n) => String(n.topic || "").trim()).filter(Boolean);
      const btn = document.getElementById("btnConfirmMqttSyncUsers");
      btn.disabled = true;
      btn.textContent = "⏳ Updating MQTT…";
      try {
        const res = await fetch("/api/mqtt/local-sync-users", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ newUsers, deleteUsers }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) throw new Error(data.error || "Failed to update local MQTT users");
        showToast(`Local MQTT updated (${data.totalUsers} users) and restarted!`);
        await closeAndContinue(true);
      } catch (err) {
        btn.disabled = false;
        btn.textContent = "🔄 Update & Restart Local MQTT";
        showToast(err.message || "Failed to sync local MQTT users", true);
      }
    });
  }

  function openRemoteAauRestartModal(scriptContent, fileName, detectedChanges = []) {
    const modal = document.getElementById("remoteAauRestartModal");
    const detailEl = document.getElementById("remoteAauRestartDetail");
    const btnApprove = document.getElementById("btnApproveRemoteAauRestart");
    if (!modal) return;
    state.pendingRemoteRestartPayload = { scriptContent: scriptContent || "", fileName: fileName || "working.fn", detectedChanges };
    if (detailEl) {
      detailEl.innerHTML = `Saved <code>${escapeHtml(fileName || "working.fn")}</code>. Approve restarting Remote AAU to push and reload immediately.`;
    }
    if (btnApprove) {
      btnApprove.disabled = false;
      btnApprove.textContent = "🔄 Approve & Restart Remote AAU";
    }
    modal.classList.remove("hidden");
  }

  function bindRemoteRestartModal() {
    const modal = document.getElementById("remoteAauRestartModal");
    if (!modal) return;
    const close = () => {
      modal.classList.add("hidden");
      state.pendingRemoteRestartPayload = null;
    };
    document.getElementById("btnCloseRemoteAauRestart")?.addEventListener("click", close);
    document.getElementById("btnCancelRemoteAauRestart")?.addEventListener("click", close);
    document.getElementById("btnApproveRemoteAauRestart")?.addEventListener("click", async () => {
      const payload = state.pendingRemoteRestartPayload || {};
      const btn = document.getElementById("btnApproveRemoteAauRestart");
      btn.disabled = true;
      btn.textContent = "⏳ Restarting Remote AAU…";
      try {
        const res = await fetch("/api/aau/restart", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ syncScript: true, scriptContent: payload.scriptContent || "" }),
        });
        const data = await res.json();
        if (!res.ok || !data.ok) throw new Error(data.error || "Failed to restart Remote AAU");
        close();
        showToast("Remote AAU approved and restarted with updated script!");
      } catch (err) {
        btn.disabled = false;
        btn.textContent = "🔄 Approve & Restart Remote AAU";
        showToast(err.message || "Error restarting Remote AAU", true);
      }
    });
  }

  function applyStreamerStatus(data) {
    const pill = document.getElementById("studioStreamerPill");
    const lbl = document.getElementById("studioStreamerLabel");
    if (!pill || !lbl || !data) return;
    const connected = Boolean(data.connected);
    pill.classList.toggle("connected", connected);
    pill.classList.toggle("disconnected", !connected);
    lbl.innerHTML = `<span data-fn-icon="camera">🎥</span> Streamer: ${connected ? "Connected" : "Disconnected"}`;
  }

  async function refreshStreamerStatus() {
    const pill = document.getElementById("studioStreamerPill");
    const lbl = document.getElementById("studioStreamerLabel");
    if (!pill || !lbl) return;
    try {
      const res = await fetch("/api/streamer/status", { cache: "no-store" });
      if (!res.ok) return;
      const data = await res.json();
      applyStreamerStatus(data);
    } catch (_) {}
  }

  let codeHubEventSource = null;
  let codeHubReconnectTimer = null;

  function closeCodeHubStream() {
    if (codeHubReconnectTimer) {
      clearTimeout(codeHubReconnectTimer);
      codeHubReconnectTimer = null;
    }
    if (codeHubEventSource) {
      try {
        codeHubEventSource.close();
      } catch (_) {}
      codeHubEventSource = null;
    }
  }

  function connectCodeHubStream() {
    if (codeHubEventSource || typeof EventSource !== "function" || document.hidden) return;
    let es;
    try {
      es = new EventSource("/api/system/hub/stream?includeResources=0&includeConfig=0");
    } catch (_) {
      refreshStreamerStatus();
      return;
    }
    codeHubEventSource = es;
    const onHub = (e) => {
      if (codeHubEventSource !== es) return;
      try {
        const payload = JSON.parse(e.data || "{}");
        if (payload && payload.streamer) {
          applyStreamerStatus(payload.streamer);
        }
      } catch (_) {}
    };
    es.addEventListener("snapshot", onHub);
    es.addEventListener("status", onHub);
    es.onerror = () => {
      if (codeHubEventSource !== es) return;
      if (es.readyState === EventSource.CLOSED) {
        closeCodeHubStream();
        if (!document.hidden && !codeHubReconnectTimer) {
          codeHubReconnectTimer = setTimeout(() => {
            codeHubReconnectTimer = null;
            if (!document.hidden) connectCodeHubStream();
          }, 5000);
        }
      }
    };
  }

  async function init() {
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
          state.defaultScript = String(data.defaultScript).trim();
          if (!initialDirty && data.content && data.content.trim().length > 0) {
            initialScript = data.content;
            initialFileName = state.defaultScript;
          }
        }
      }
    } catch (_) {}

    state.fileName = initialFileName;
    state.isDirty = initialDirty;
    elEditor.value = initialScript;
    try {
      state.model = parseFnScript(initialScript);
      state.baselineModel = JSON.parse(JSON.stringify(state.model));
    } catch (_) {
      state.model = { nodes: [] };
      state.baselineModel = null;
    }

    bindEditorEvents();
    bindTopbarAndModals();
    updateEditorVisuals();
    renderOutlineAndDiagnostics();
    if (typeof EventSource === "function") {
      connectCodeHubStream();
      window.addEventListener("pageshow", () => {
        if (!document.hidden) connectCodeHubStream();
      });
      document.addEventListener("visibilitychange", () => {
        if (document.hidden) {
          closeCodeHubStream();
        } else {
          connectCodeHubStream();
        }
      });
      window.addEventListener("beforeunload", closeCodeHubStream);
    } else {
      await refreshStreamerStatus();
      setInterval(() => {
        if (!document.hidden) refreshStreamerStatus();
      }, 4000);
    }
  }

  init();
})();
