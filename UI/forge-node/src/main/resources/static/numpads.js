(function () {
  const state = {
    numpads: [],
    phases: [],
    delegates: [],
    viz2dWidgets: [],
    dashboards: [],
    activeId: null,
    isNew: false,
    previewPin: "",
  };

  function esc(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function showToast(msg, isError = false) {
    const host = document.getElementById("toastContainer");
    if (!host) return;
    const div = document.createElement("div");
    div.className = "toast";
    if (isError) div.style.borderColor = "var(--danger)";
    div.textContent = msg;
    host.appendChild(div);
    setTimeout(() => div.remove(), 3200);
  }

  async function apiJson(url, opts = {}) {
    const res = await fetch(url, Object.assign({ credentials: "same-origin" }, opts));
    const data = await res.json().catch(() => ({}));
    if (res.status === 401 && !url.includes("/public/")) {
      window.location.href = "/login.html";
      throw new Error("Unauthorized");
    }
    return { ok: res.ok, status: res.status, data };
  }

  function targetTypeLabel(t) {
    if (t === "phase") return "Phase Routine";
    if (t === "delegate") return "Delegate";
    if (t === "viz2d") return "2D Visual";
    if (t === "dashboard") return "User Dashboard";
    return t || "Target";
  }

  function renderSidebar() {
    document.getElementById("npCount").textContent = String(state.numpads.length);
    const list = document.getElementById("npList");
    if (state.numpads.length === 0) {
      list.innerHTML = `<div style="font-size:12px;color:var(--text-muted);padding:8px;">No numpads created yet.</div>`;
      return;
    }
    list.innerHTML = state.numpads.map((np) => {
      const active = !state.isNew && np.id === state.activeId;
      return `
        <div class="np-item ${active ? "active" : ""}" data-id="${esc(np.id)}">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;">
            <strong style="font-size:13.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">🔢 ${esc(np.name)}</strong>
            <span class="np-badge ${esc(np.targetType)}">${esc(targetTypeLabel(np.targetType))}</span>
          </div>
          <div style="font-size:11.5px;color:var(--text-muted);overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">
            ${esc(np.targetLabel || "")}
          </div>
        </div>
      `;
    }).join("");

    list.querySelectorAll(".np-item").forEach((el) => {
      el.addEventListener("click", () => {
        const found = state.numpads.find((n) => n.id === el.dataset.id);
        if (found) selectNumpad(found);
      });
    });
  }

  function populateTargetDropdown(targetType, selectedKey = "") {
    const sel = document.getElementById("npTargetSelect");
    const lbl = document.getElementById("npTargetLabel");
    const hint = document.getElementById("npTargetHint");
    sel.innerHTML = "";

    let items = [];
    if (targetType === "phase") {
      lbl.textContent = "Target Phase (from working.fn)";
      hint.textContent = "Correct PIN executes writeVar(nodeIndex, $phaseVar, 1) to run the phase routine.";
      items = state.phases.map((p) => ({
        value: `${p.nodeIndex}:${p.varName}`,
        text: p.label,
      }));
    } else if (targetType === "delegate") {
      lbl.textContent = "Target Delegate Node";
      hint.textContent = "Correct PIN unlocks this delegate and overrides delegate user credentials.";
      items = state.delegates.map((d) => ({
        value: String(d.index),
        text: `Node #${d.index} · ${d.name} (${d.topic})`,
      }));
    } else if (targetType === "viz2d") {
      lbl.textContent = "Target 2D Visual Widget";
      hint.textContent = "Correct PIN unlocks this 2D Visual and overrides its user credentials.";
      items = state.viz2dWidgets.map((v) => ({
        value: v.id,
        text: `${v.name} (${v.id})`,
      }));
    } else if (targetType === "dashboard") {
      lbl.textContent = "Target User Dashboard";
      hint.textContent = "Correct PIN unlocks /u/<slug> and overrides User Dashboard login credentials on both web and DelegateAndroid.";
      items = state.dashboards.map((d) => ({
        value: d.id,
        text: `${d.title || d.slug} (/u/${d.slug})`,
      }));
    }

    if (items.length === 0) {
      const opt = document.createElement("option");
      opt.value = "";
      opt.textContent = `(No ${targetTypeLabel(targetType)} available)`;
      sel.appendChild(opt);
    } else {
      for (const it of items) {
        const opt = document.createElement("option");
        opt.value = it.value;
        opt.textContent = it.text;
        sel.appendChild(opt);
      }
      if (selectedKey && items.some((it) => it.value === selectedKey)) {
        sel.value = selectedKey;
      }
    }
  }

  function refreshPreview() {
    const name = document.getElementById("npName").value.trim() || "Keypad";
    const desc = document.getElementById("npDescription").value.trim() || "Enter numerical password";
    const tType = document.getElementById("npTargetType").value;
    document.getElementById("npPreviewTitle").textContent = name;
    document.getElementById("npPreviewDesc").textContent = desc;
    const badge = document.getElementById("npPreviewTargetBadge");
    badge.textContent = targetTypeLabel(tType);
    badge.className = `np-badge ${tType}`;

    const dots = document.getElementById("npPreviewDots");
    dots.textContent = state.previewPin
      ? "• ".repeat(state.previewPin.length).trim()
      : "Enter PIN";
    dots.style.color = state.previewPin ? "var(--text-main)" : "var(--text-muted)";
  }

  function openNewNumpad() {
    state.activeId = null;
    state.isNew = true;
    state.previewPin = "";
    document.getElementById("npEmptyState").classList.add("hidden");
    document.getElementById("npWorkspace").classList.remove("hidden");
    document.getElementById("npEditorHeading").textContent = "New Numerical Numpad";
    document.getElementById("npEditorMeta").textContent = "Choose PIN, error message & target";
    document.getElementById("btnDeleteNumpad").classList.add("hidden");

    document.getElementById("npName").value = "";
    document.getElementById("npDescription").value = "";
    document.getElementById("npPin").value = "";
    document.getElementById("npPin").placeholder = "e.g. 1234";
    document.getElementById("npPinStateBadge").textContent = "(required)";
    document.getElementById("npTargetType").value = "phase";
    document.getElementById("npErrorMessage").value = "Incorrect numerical password";
    document.getElementById("npSuccessMessage").value = "";
    document.getElementById("npTestFeedback").classList.add("hidden");

    populateTargetDropdown("phase");
    refreshPreview();
    renderSidebar();
  }

  function selectNumpad(np) {
    state.activeId = np.id;
    state.isNew = false;
    state.previewPin = "";
    document.getElementById("npEmptyState").classList.add("hidden");
    document.getElementById("npWorkspace").classList.remove("hidden");
    document.getElementById("npEditorHeading").textContent = np.name || "Edit Numpad";
    document.getElementById("npEditorMeta").textContent = `ID: ${np.id}`;
    document.getElementById("btnDeleteNumpad").classList.remove("hidden");

    document.getElementById("npName").value = np.name || "";
    document.getElementById("npDescription").value = np.description || "";
    document.getElementById("npPin").value = "";
    document.getElementById("npPin").placeholder = np.hasPin ? "Leave blank to keep existing PIN" : "Enter numeric PIN";
    document.getElementById("npPinStateBadge").textContent = np.hasPin ? "(PIN configured)" : "(required)";
    const tType = np.targetType || "phase";
    document.getElementById("npTargetType").value = tType;
    document.getElementById("npErrorMessage").value = np.errorMessage || "Incorrect numerical password";
    document.getElementById("npSuccessMessage").value = np.successMessage || "";
    document.getElementById("npTestFeedback").classList.add("hidden");

    let selKey = "";
    if (tType === "phase" && np.phaseNodeIndex && np.phaseVar) {
      selKey = `${np.phaseNodeIndex}:${np.phaseVar}`;
    } else if (tType === "delegate" && np.delegateIndex) {
      selKey = String(np.delegateIndex);
    } else if (tType === "viz2d" && np.vizWidgetId) {
      selKey = String(np.vizWidgetId);
    } else if (tType === "dashboard" && np.dashboardId) {
      selKey = String(np.dashboardId);
    }
    populateTargetDropdown(tType, selKey);
    refreshPreview();
    renderSidebar();
  }

  async function loadAll() {
    const { ok, data } = await apiJson("/api/numpads");
    if (!ok || !data.ok) {
      showToast(data.error || "Failed to load numpads", true);
      return;
    }
    state.numpads = data.numpads || [];
    state.phases = data.phases || [];
    state.delegates = data.delegates || [];
    state.viz2dWidgets = data.viz2dWidgets || [];
    state.dashboards = data.dashboards || [];

    if (state.activeId) {
      const match = state.numpads.find((n) => n.id === state.activeId);
      if (match) {
        selectNumpad(match);
        return;
      }
    }
    if (state.numpads.length > 0 && !state.isNew) {
      selectNumpad(state.numpads[0]);
    } else {
      renderSidebar();
    }
  }

  async function saveCurrentNumpad() {
    const name = document.getElementById("npName").value.trim();
    const description = document.getElementById("npDescription").value.trim();
    const pin = document.getElementById("npPin").value.trim();
    const targetType = document.getElementById("npTargetType").value;
    const targetVal = document.getElementById("npTargetSelect").value;
    const errorMessage = document.getElementById("npErrorMessage").value.trim();
    const successMessage = document.getElementById("npSuccessMessage").value.trim();

    if (!name) {
      showToast("Numpad name is required", true);
      return;
    }
    if (pin && !/^[0-9]{1,32}$/.test(pin)) {
      showToast("Numerical password must contain digits only (0-9)", true);
      return;
    }
    if (!targetVal) {
      showToast(`Please select a ${targetTypeLabel(targetType)} target`, true);
      return;
    }

    const payload = {
      id: state.isNew ? "" : state.activeId,
      name,
      description,
      pin,
      targetType,
      errorMessage,
      successMessage,
    };
    if (targetType === "phase") {
      const sep = targetVal.indexOf(":");
      payload.phaseNodeIndex = Number(targetVal.slice(0, sep));
      payload.phaseVar = targetVal.slice(sep + 1);
    } else if (targetType === "delegate") {
      payload.delegateIndex = Number(targetVal);
    } else if (targetType === "viz2d") {
      payload.vizWidgetId = targetVal;
    } else if (targetType === "dashboard") {
      payload.dashboardId = targetVal;
    }

    const { ok, data } = await apiJson("/api/numpads", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    if (!ok || !data.ok) {
      showToast(data.error || "Save failed", true);
      return;
    }
    state.numpads = data.numpads || [];
    state.isNew = false;
    state.activeId = data.numpad?.id || state.activeId;
    if (data.numpad) selectNumpad(data.numpad);
    showToast("Numpad saved");
  }

  async function deleteCurrentNumpad() {
    if (state.isNew || !state.activeId) return;
    const { ok, data } = await apiJson(`/api/numpads/${encodeURIComponent(state.activeId)}`, {
      method: "DELETE",
    });
    if (!ok || !data.ok) {
      showToast(data.error || "Delete failed", true);
      return;
    }
    state.numpads = data.numpads || [];
    state.activeId = null;
    if (state.numpads.length > 0) {
      selectNumpad(state.numpads[0]);
    } else {
      document.getElementById("npWorkspace").classList.add("hidden");
      document.getElementById("npEmptyState").classList.remove("hidden");
      renderSidebar();
    }
    showToast("Numpad deleted");
  }

  async function testUnlockPreview() {
    const fb = document.getElementById("npTestFeedback");
    fb.classList.remove("hidden");
    if (state.isNew || !state.activeId) {
      fb.style.color = "#d97706";
      fb.textContent = "Save the numpad first to test server-side PIN verification.";
      return;
    }
    if (!state.previewPin) {
      fb.style.color = "#d97706";
      fb.textContent = "Enter digits on the keypad first.";
      return;
    }
    const { ok, data } = await apiJson(`/api/numpads/public/${encodeURIComponent(state.activeId)}/unlock`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ pin: state.previewPin }),
    });
    state.previewPin = "";
    refreshPreview();
    if (!ok || !data.ok) {
      fb.style.color = "var(--danger)";
      fb.textContent = data.error || "Incorrect numerical password";
    } else {
      fb.style.color = "#2ea043";
      fb.textContent = data.message || "Unlocked!";
    }
  }

  document.getElementById("btnNewNumpad").addEventListener("click", openNewNumpad);
  document.getElementById("btnEmptyCreateNumpad").addEventListener("click", openNewNumpad);
  document.getElementById("btnSaveNumpad").addEventListener("click", saveCurrentNumpad);
  document.getElementById("btnDeleteNumpad").addEventListener("click", deleteCurrentNumpad);
  document.getElementById("btnTogglePinVis").addEventListener("click", () => {
    const inp = document.getElementById("npPin");
    inp.type = inp.type === "password" ? "text" : "password";
  });
  document.getElementById("npTargetType").addEventListener("change", (e) => {
    populateTargetDropdown(e.target.value);
    refreshPreview();
  });
  document.getElementById("npName").addEventListener("input", refreshPreview);
  document.getElementById("npDescription").addEventListener("input", refreshPreview);

  document.getElementById("npPreviewKeys").addEventListener("click", (e) => {
    const btn = e.target.closest(".np-key");
    if (!btn) return;
    if (btn.dataset.digit !== undefined) {
      if (state.previewPin.length < 24) {
        state.previewPin += btn.dataset.digit;
      }
    } else if (btn.dataset.action === "clear") {
      state.previewPin = "";
    } else if (btn.dataset.action === "back") {
      state.previewPin = state.previewPin.slice(0, -1);
    }
    refreshPreview();
  });
  document.getElementById("btnTestNumpadUnlock").addEventListener("click", testUnlockPreview);

  loadAll();
})();
