/**
 * Forge Node — 2D Visualization Studio Controller
 */
(function () {
  const { KIND_DEFAULTS, getWidgetPages, createLiveMqttStore, render2dCanvas } = window.ForgeNodeViz2d;

  const leftWidgetsList = document.getElementById("leftWidgetsList");
  const btnNewWidget = document.getElementById("btnNewWidget");
  const btnSaveWidget = document.getElementById("btnSaveWidget");
  const btnDeleteWidget = document.getElementById("btnDeleteWidget");
  const chkShowOnDashboard = document.getElementById("chkShowOnDashboard");
  const selWidgetDisplaySize = document.getElementById("selWidgetDisplaySize");
  const btnToggleMode = document.getElementById("btnToggleMode");
  const btnRefreshLiveVars = document.getElementById("btnRefreshLiveVars");
  const viz2dMqttPill = document.getElementById("viz2dMqttPill");
  const viz2dMqttLabel = document.getElementById("viz2dMqttLabel");

  const inpWidgetName = document.getElementById("inpWidgetName");
  const inpWidgetDesc = document.getElementById("inpWidgetDesc");
  const inpWidgetUsername = document.getElementById("inpWidgetUsername");
  const inpWidgetPasswordHash = document.getElementById("inpWidgetPasswordHash");
  const btnOpenWidgetPassModal = document.getElementById("btnOpenWidgetPassModal");
  const btnClearWidgetAuth = document.getElementById("btnClearWidgetAuth");
  const widgetAuthHint = document.getElementById("widgetAuthHint");
  const vizExtraUsersList = document.getElementById("vizExtraUsersList");
  const btnAddVizExtraUser = document.getElementById("btnAddVizExtraUser");
  let pendingPassUserIdx = -1;
  const widgetPassModalBackdrop = document.getElementById("widgetPassModalBackdrop");
  const btnCloseWidgetPassModal = document.getElementById("btnCloseWidgetPassModal");
  const btnCancelWidgetPass = document.getElementById("btnCancelWidgetPass");
  const btnSaveWidgetPass = document.getElementById("btnSaveWidgetPass");
  const btnToggleModalPass = document.getElementById("btnToggleModalPass");
  const inpModalPlainPass = document.getElementById("inpModalPlainPass");
  const inpModalConfirmPass = document.getElementById("inpModalConfirmPass");
  const modalPassError = document.getElementById("modalPassError");
  const widgetSetsList = document.getElementById("widgetSetsList");
  const btnAddSet = document.getElementById("btnAddSet");
  const inpSetName = document.getElementById("inpSetName");
  const btnDeleteSet = document.getElementById("btnDeleteSet");
  const selGroupWidget = document.getElementById("selGroupWidget");
  const btnGroupWidget = document.getElementById("btnGroupWidget");
  const inpWidgetImageUrl = document.getElementById("inpWidgetImageUrl");
  const fileBgImage = document.getElementById("fileBgImage");
  const btnUploadBgImage = document.getElementById("btnUploadBgImage");
  const dirtyBadge = document.getElementById("dirtyBadge");

  const armedLabel = document.getElementById("armedLabel");
  const btnAddAtCenter = document.getElementById("btnAddAtCenter");
  const inpScriptFilter = document.getElementById("inpScriptFilter");
  const scriptBrowserList = document.getElementById("scriptBrowserList");
  const scriptNodesCount = document.getElementById("scriptNodesCount");

  const centerDropZone = document.getElementById("centerDropZone");
  const canvasHost = document.getElementById("canvasHost");
  const canvasHint = document.getElementById("canvasHint");
  const chkShowGrid = document.getElementById("chkShowGrid");

  const inspectorKindBadge = document.getElementById("inspectorKindBadge");
  const inspectorEmpty = document.getElementById("inspectorEmpty");
  const inspectorFields = document.getElementById("inspectorFields");
  const insKind = document.getElementById("insKind");
  const insLabel = document.getElementById("insLabel");
  const insDescription = document.getElementById("insDescription");
  const grpItemDesc = document.getElementById("grpItemDesc");
  const insShowNodeMeta = document.getElementById("insShowNodeMeta");
  const grpShowNodeMeta = document.getElementById("grpShowNodeMeta");
  const insNodeSelect = document.getElementById("insNodeSelect");
  const insNodeIndex = document.getElementById("insNodeIndex");
  const grpNodeRow = document.getElementById("grpNodeRow");
  const grpSourceSelect = document.getElementById("grpSourceSelect");
  const lblSourceSelect = document.getElementById("lblSourceSelect");
  const insSourceSelect = document.getElementById("insSourceSelect");
  const grpMembersSection = document.getElementById("grpMembersSection");
  const grpMemberKindRow = document.getElementById("grpMemberKindRow");
  const insMemberKind = document.getElementById("insMemberKind");
  const lblMembersHeader = document.getElementById("lblMembersHeader");
  const membersListHost = document.getElementById("membersListHost");
  const insAddMemberKindRow = document.getElementById("insAddMemberKindRow");
  const insAddArrayKind = document.getElementById("insAddArrayKind");
  const insAddMemberNode = document.getElementById("insAddMemberNode");
  const insAddMemberSource = document.getElementById("insAddMemberSource");
  const btnAddMember = document.getElementById("btnAddMember");
  const grpAddGroupToArray = document.getElementById("grpAddGroupToArray");
  const insExistingGroupSelect = document.getElementById("insExistingGroupSelect");
  const btnLinkExistingGroup = document.getElementById("btnLinkExistingGroup");
  const inpNewNestedGroupName = document.getElementById("inpNewNestedGroupName");
  const selNewNestedGroupKind = document.getElementById("selNewNestedGroupKind");
  const btnAddNestedGroup = document.getElementById("btnAddNestedGroup");
  const lblReadingVar = document.getElementById("lblReadingVar");
  const insReadingVar = document.getElementById("insReadingVar");
  const insForceVar = document.getElementById("insForceVar");
  const insOnValue = document.getElementById("insOnValue");
  const insOffValue = document.getElementById("insOffValue");
  const insUnit = document.getElementById("insUnit");
  const insSize = document.getElementById("insSize");
  const insWritable = document.getElementById("insWritable");
  const insIcon = document.getElementById("insIcon");
  const insColor = document.getElementById("insColor");
  const insX = document.getElementById("insX");
  const insY = document.getElementById("insY");
  const nodeVarsDatalist = document.getElementById("nodeVarsDatalist");
  const grpReadingVar = document.getElementById("grpReadingVar");
  const grpForceVar = document.getElementById("grpForceVar");
  const grpSwitchVals = document.getElementById("grpSwitchVals");
  const grpUnit = document.getElementById("grpUnit");
  const grpWritable = document.getElementById("grpWritable");
  const btnDuplicateItem = document.getElementById("btnDuplicateItem");
  const btnDeleteItem = document.getElementById("btnDeleteItem");
  const placedItemsCount = document.getElementById("placedItemsCount");
  const placedItemsList = document.getElementById("placedItemsList");

  let widgets = [];
  let currentWidget = createEmptyWidget();
  let currentPageIndex = 0;
  let selectedItemId = null;
  let editorMode = "edit"; // "edit" | "live"
  let isDirty = false;
  let isDraggingPin = false;
  let armedTemplate = { kind: "sensor" };

  function showToast(msg, isError = false) {
    const container = document.getElementById("toastContainer");
    const toast = document.createElement("div");
    toast.className = isError ? "toast toast-error" : "toast";
    toast.textContent = msg;
    container.appendChild(toast);
    setTimeout(() => toast.remove(), isError ? 5000 : 2800);
  }

  function makePageId() {
    return "page_" + Math.random().toString(36).slice(2, 10);
  }

  function makeItemId() {
    return "item_" + Math.random().toString(36).slice(2, 10) + Date.now().toString(36).slice(-4);
  }

  function sha256FallbackHex(asciiStr) {
    const utf8 = unescape(encodeURIComponent(String(asciiStr)));
    const words = [];
    for (let i = 0; i < utf8.length; i++) {
      words[i >> 2] |= (utf8.charCodeAt(i) & 0xff) << (24 - (i % 4) * 8);
    }
    const bitLen = utf8.length * 8;
    words[bitLen >> 5] |= 0x80 << (24 - (bitLen % 32));
    words[(((bitLen + 64) >> 9) << 4) + 15] = bitLen;

    const H = [
      0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
      0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];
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
    const rotr = (n, x) => (x >>> n) | (x << (32 - n));
    const W = new Array(64);
    for (let i = 0; i < words.length; i += 16) {
      let [a, b, c, d, e, f, g, h] = H;
      for (let t = 0; t < 64; t++) {
        if (t < 16) {
          W[t] = words[i + t] | 0;
        } else {
          const s0 = rotr(7, W[t - 15]) ^ rotr(18, W[t - 15]) ^ (W[t - 15] >>> 3);
          const s1 = rotr(17, W[t - 2]) ^ rotr(19, W[t - 2]) ^ (W[t - 2] >>> 10);
          W[t] = (W[t - 16] + s0 + W[t - 7] + s1) | 0;
        }
        const S1 = rotr(6, e) ^ rotr(11, e) ^ rotr(25, e);
        const ch = (e & f) ^ ((~e) & g);
        const t1 = (h + S1 + ch + K[t] + W[t]) | 0;
        const S0 = rotr(2, a) ^ rotr(13, a) ^ rotr(22, a);
        const maj = (a & b) ^ (a & c) ^ (b & c);
        const t2 = (S0 + maj) | 0;
        h = g; g = f; f = e; e = (d + t1) | 0;
        d = c; c = b; b = a; a = (t1 + t2) | 0;
      }
      H[0] = (H[0] + a) | 0; H[1] = (H[1] + b) | 0; H[2] = (H[2] + c) | 0; H[3] = (H[3] + d) | 0;
      H[4] = (H[4] + e) | 0; H[5] = (H[5] + f) | 0; H[6] = (H[6] + g) | 0; H[7] = (H[7] + h) | 0;
    }
    return H.map((x) => (x >>> 0).toString(16).padStart(8, "0")).join("");
  }

  async function sha256Hex(plain) {
    if (window.crypto && window.crypto.subtle && typeof TextEncoder !== "undefined") {
      try {
        const bytes = new TextEncoder().encode(String(plain));
        const digest = await window.crypto.subtle.digest("SHA-256", bytes);
        return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, "0")).join("");
      } catch (_) {}
    }
    return sha256FallbackHex(plain);
  }

  function createEmptyWidget() {
    return {
      id: null,
      name: "New 2D Blueprint",
      description: "",
      username: "",
      passwordHash: "",
      users: [],
      passwordHashMasked: "",
      hasPassword: false,
      clearPassword: false,
      imageUrl: "",
      pinnedToDashboard: true,
      displaySize: "full",
      items: [],
      pages: [
        {
          id: makePageId(),
          name: "Set 1",
          imageUrl: "",
          items: [],
        },
      ],
    };
  }

  function ensurePagesNormalized(w) {
    const pages = getWidgetPages(w);
    w.pages = pages.map((p, idx) => ({
      id: p.id || makePageId(),
      name: p.name || `Set ${idx + 1}`,
      imageUrl: p.imageUrl || "",
      items: Array.isArray(p.items) ? p.items : [],
    }));
    currentPageIndex = Math.max(0, Math.min(w.pages.length - 1, currentPageIndex));
    w.imageUrl = w.pages[0].imageUrl;
    w.items = w.pages[0].items;
  }

  function getActivePage() {
    ensurePagesNormalized(currentWidget);
    return currentWidget.pages[currentPageIndex];
  }

  function markDirty(val = true) {
    isDirty = val;
    if (dirtyBadge) dirtyBadge.style.display = val ? "inline" : "none";
  }

  const liveStore = createLiveMqttStore({
    onUpdate: () => {
      updateMqttUi();
      renderScriptBrowser();
      if (!isDraggingPin) {
        renderCanvasOnly();
      }
    },
    onToast: (msg, err) => showToast(msg, err),
  });

  function updateMqttUi() {
    const st = liveStore.getStatus();
    viz2dMqttPill.classList.toggle("connected", st.mqttConnected);
    viz2dMqttPill.classList.toggle("disconnected", !st.mqttConnected);
    if (st.mqttConnected) {
      viz2dMqttLabel.textContent = "MQTT: Connected";
    } else if (st.bridgeRunning) {
      viz2dMqttLabel.textContent = st.mqttConfigured ? "MQTT: Click to Connect" : "MQTT: Not Configured";
    } else {
      viz2dMqttLabel.textContent = "MQTT: Bridge Stopped";
    }
  }

  function updateTopButtons() {
    btnToggleMode.innerHTML = editorMode === "edit"
      ? "<span>👁 Live Preview</span>"
      : "<span>✏️ Edit Layout</span>";
    canvasHint.textContent = editorMode === "edit"
      ? "Edit Mode: Click anywhere on the image to place the armed item, or drag existing pins to move them."
      : "Live Preview Mode: Click switches or controls to test live MQTT interaction.";
    if (chkShowOnDashboard) chkShowOnDashboard.checked = Boolean(currentWidget.pinnedToDashboard);
    if (selWidgetDisplaySize) selWidgetDisplaySize.value = currentWidget.displaySize === "half" ? "half" : "full";
    btnDeleteWidget.disabled = !currentWidget.id;
  }

  async function updateSavedWidgetDashboardState(widgetId, pinned, displaySize) {
    try {
      const res = await fetch(`/api/visualizations/2d/${encodeURIComponent(widgetId)}/pin`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ pinned, displaySize }),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to update dashboard display");
      }
      widgets = Array.isArray(data.widgets) ? data.widgets : widgets;
      if (currentWidget.id === widgetId && data.widget) {
        currentWidget.pinnedToDashboard = Boolean(data.widget.pinnedToDashboard);
        currentWidget.displaySize = data.widget.displaySize === "half" ? "half" : "full";
        updateTopButtons();
      }
      renderLeftWidgetsList();
      showToast("Updated Main Dashboard display settings");
    } catch (e) {
      showToast(e.message || "Failed to update dashboard display", true);
    }
  }

  function renderLeftWidgetsList() {
    if (!leftWidgetsList) return;
    leftWidgetsList.innerHTML = "";

    if (!currentWidget.id) {
      const draftRow = document.createElement("div");
      draftRow.className = "viz2d-widget-nav-row active";
      draftRow.innerHTML = `
        <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;">
          <span style="font-size:12px;font-weight:700;">${escapeHtml(currentWidget.name || "New 2D Blueprint")}</span>
          <span style="font-size:10px;color:var(--warning);font-weight:700;">New (Unsaved)</span>
        </div>
      `;
      leftWidgetsList.appendChild(draftRow);
    }

    if (widgets.length === 0 && currentWidget.id) {
      leftWidgetsList.innerHTML = '<div style="font-size:11.5px;color:var(--text-muted);">No saved 2D widgets yet.</div>';
    } else {
      for (const w of widgets) {
        const isSelected = currentWidget.id === w.id;
        const pinned = Boolean(w.pinnedToDashboard);
        const sizeVal = w.displaySize === "half" ? "half" : "full";
        const pages = getWidgetPages(w);
        const totalItems = pages.reduce((acc, p) => acc + (p.items || []).length, 0);
        const row = document.createElement("div");
        row.className = "viz2d-widget-nav-row" + (isSelected ? " active" : "");

        row.innerHTML = `
          <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;">
            <span style="font-size:12px;font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(w.name)}</span>
            <span style="font-size:10px;font-family:var(--font-mono);color:var(--text-muted);">${pages.length > 1 ? `${pages.length} sets · ` : ""}${totalItems} item(s)</span>
          </div>
          <div class="viz2d-widget-nav-controls">
            <label class="checkbox-label" style="font-size:11px;gap:4px;">
              <input type="checkbox" class="chk-row-pin" ${pinned ? "checked" : ""} />
              <span>Dashboard</span>
            </label>
            <select class="select select-xs sel-row-size" style="padding:1px 4px;font-size:11px;height:22px;">
              <option value="full" ${sizeVal === "full" ? "selected" : ""}>Full Size</option>
              <option value="half" ${sizeVal === "half" ? "selected" : ""}>Half Size</option>
            </select>
          </div>
        `;

        row.addEventListener("click", (e) => {
          if (e.target.closest(".chk-row-pin") || e.target.closest(".sel-row-size")) return;
          loadWidgetIntoForm(w);
          const url = new URL(window.location.href);
          url.searchParams.set("id", w.id);
          url.searchParams.delete("new");
          history.replaceState({}, "", url.toString());
        });

        const chkPin = row.querySelector(".chk-row-pin");
        const selSz = row.querySelector(".sel-row-size");
        chkPin.addEventListener("change", () => {
          updateSavedWidgetDashboardState(w.id, chkPin.checked, selSz.value);
        });
        selSz.addEventListener("change", () => {
          updateSavedWidgetDashboardState(w.id, chkPin.checked, selSz.value);
        });

        leftWidgetsList.appendChild(row);
      }
    }

    // Update "Group widget" dropdown
    if (selGroupWidget) {
      selGroupWidget.innerHTML = "";
      const others = widgets.filter((w) => w.id !== currentWidget.id);
      if (others.length === 0) {
        const opt = document.createElement("option");
        opt.value = "";
        opt.textContent = "No other widget to group";
        selGroupWidget.appendChild(opt);
        selGroupWidget.disabled = true;
        if (btnGroupWidget) btnGroupWidget.disabled = true;
      } else {
        selGroupWidget.disabled = false;
        if (btnGroupWidget) btnGroupWidget.disabled = false;
        const placeholder = document.createElement("option");
        placeholder.value = "";
        placeholder.textContent = "Group another widget into this...";
        selGroupWidget.appendChild(placeholder);
        for (const w of others) {
          const opt = document.createElement("option");
          opt.value = w.id;
          opt.textContent = w.name;
          selGroupWidget.appendChild(opt);
        }
      }
    }
  }

  function renderSetsUi() {
    ensurePagesNormalized(currentWidget);
    const pages = currentWidget.pages;
    const activePage = getActivePage();

    if (widgetSetsList) {
      widgetSetsList.innerHTML = "";
      pages.forEach((p, idx) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "viz2d-page-btn" + (idx === currentPageIndex ? " active" : "");
        btn.textContent = p.name || `Set ${idx + 1}`;
        btn.addEventListener("click", () => switchToPage(idx));
        widgetSetsList.appendChild(btn);
      });
    }

    if (inpSetName) inpSetName.value = activePage.name || "";
    if (inpWidgetImageUrl) inpWidgetImageUrl.value = activePage.imageUrl || "";
    if (btnDeleteSet) btnDeleteSet.disabled = pages.length <= 1;
  }

  function switchToPage(idx) {
    ensurePagesNormalized(currentWidget);
    currentPageIndex = Math.max(0, Math.min(currentWidget.pages.length - 1, idx));
    const activePage = getActivePage();
    selectedItemId = activePage.items[0]?.id || null;
    renderSetsUi();
    renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  }

  function updateAuthHintUi() {
    if (!widgetAuthHint) return;
    const u = (inpWidgetUsername && inpWidgetUsername.value || "").trim();
    const hasPendingHash = Boolean(currentWidget && currentWidget.passwordHash);
    const hasSavedHash = Boolean(currentWidget && currentWidget.hasPassword && !currentWidget.clearPassword);
    const hasAnyPass = hasPendingHash || hasSavedHash;
    if (btnOpenWidgetPassModal) {
      btnOpenWidgetPassModal.textContent = hasAnyPass ? "🔑 Change Password" : "🔐 Set Password";
    }
    if (inpWidgetPasswordHash) {
      if (hasPendingHash) {
        inpWidgetPasswordHash.value = currentWidget.passwordHash;
      } else if (hasSavedHash) {
        inpWidgetPasswordHash.value = currentWidget.passwordHashMasked
          ? `${currentWidget.passwordHashMasked} (SHA-256)`
          : "SHA-256 hash stored";
      } else {
        inpWidgetPasswordHash.value = "";
      }
    }
    const extraUsers = Array.isArray(currentWidget && currentWidget.users) ? currentWidget.users : [];
    const activeExtra = extraUsers.filter((eu) => (eu.username || "").trim() && (eu.passwordHash || eu.hasPassword)).length;
    if (!u && !hasAnyPass && activeExtra === 0) {
      widgetAuthHint.textContent = "Blank username or password: Android login disabled.";
      widgetAuthHint.style.color = "var(--text-muted)";
    } else if (activeExtra > 0) {
      widgetAuthHint.textContent = `Multi-user enabled (${(u && hasAnyPass ? 1 : 0) + activeExtra} user(s)).`;
      widgetAuthHint.style.color = "var(--success, #2ea043)";
    } else if (u && hasPendingHash) {
      widgetAuthHint.textContent = `SHA-256 hash ready for "${u}".`;
      widgetAuthHint.style.color = "var(--success, #2ea043)";
    } else if (u && hasSavedHash) {
      widgetAuthHint.textContent = `Android login enabled for "${u}" (SHA-256 hashed).`;
      widgetAuthHint.style.color = "var(--success, #2ea043)";
    } else if (!u && hasAnyPass) {
      widgetAuthHint.textContent = "Username is blank: enter a Username so Android can log in.";
      widgetAuthHint.style.color = "var(--warning, #d29922)";
    } else {
      widgetAuthHint.textContent = "Password is blank: click Set Password to enable Android login.";
      widgetAuthHint.style.color = "var(--warning, #d29922)";
    }
  }

  function loadWidgetIntoForm(w) {
    currentWidget = JSON.parse(JSON.stringify(w));
    currentWidget.username = currentWidget.username || "";
    currentWidget.hasPassword = Boolean(currentWidget.hasPassword);
    currentWidget.passwordHashMasked = currentWidget.passwordHashMasked || "";
    currentWidget.passwordHash = "";
    currentWidget.clearPassword = false;
    currentWidget.users = Array.isArray(currentWidget.users)
      ? currentWidget.users.map((eu) => ({
          username: eu.username || "",
          hasPassword: Boolean(eu.hasPassword),
          passwordHashMasked: eu.passwordHashMasked || "",
          passwordHash: "",
        }))
      : [];
    delete currentWidget.password;
    currentPageIndex = 0;
    ensurePagesNormalized(currentWidget);
    currentWidget.displaySize = currentWidget.displaySize === "half" ? "half" : "full";
    const activePage = getActivePage();
    selectedItemId = activePage.items[0]?.id || null;
    inpWidgetName.value = currentWidget.name || "";
    inpWidgetDesc.value = currentWidget.description || "";
    if (inpWidgetUsername) inpWidgetUsername.value = currentWidget.username;
    renderVizExtraUsers();
    updateAuthHintUi();
    markDirty(false);
    renderLeftWidgetsList();
    renderSetsUi();
    updateTopButtons();
    renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  }

  async function fetchWidgetsAndInit() {
    const res = await fetch("/api/visualizations/2d", { cache: "no-store" })
      .then((r) => (r.ok ? r.json() : null))
      .catch(() => null);
    widgets = res && Array.isArray(res.widgets) ? res.widgets : [];

    const params = new URLSearchParams(window.location.search);
    const reqId = params.get("id");
    if (reqId) {
      const found = widgets.find((w) => w.id === reqId);
      if (found) {
        loadWidgetIntoForm(found);
        return;
      }
    }
    if (widgets.length > 0 && !reqId && params.get("new") !== "1") {
      loadWidgetIntoForm(widgets[0]);
    } else {
      loadWidgetIntoForm(createEmptyWidget());
    }
  }

  function setArmedTemplate(tpl) {
    armedTemplate = { ...tpl };
    document.querySelectorAll("[data-arm-kind]").forEach((btn) => {
      btn.classList.toggle("armed", btn.getAttribute("data-arm-kind") === tpl.kind);
    });
    const desc = tpl.label ? `${tpl.kind}: ${tpl.label}` : tpl.kind;
    armedLabel.textContent = `Armed: ${desc}`;
  }

  function createItemFromArmed(xPct, yPct) {
    const activePage = getActivePage();
    const tpl = armedTemplate || { kind: "sensor" };
    const def = KIND_DEFAULTS[tpl.kind] || KIND_DEFAULTS.sensor;
    const nodes = liveStore.getNodes();
    const defaultNodeIdx = tpl.nodeIndex != null ? Number(tpl.nodeIndex) : (nodes[0]?.index ?? 1);
    const item = {
      id: makeItemId(),
      kind: tpl.kind || "sensor",
      label: tpl.label !== undefined ? tpl.label : defaultLabelForKind(tpl.kind),
      description: tpl.description || "",
      showNodeMeta: tpl.showNodeMeta !== undefined ? Boolean(tpl.showNodeMeta) : true,
      nodeIndex: defaultNodeIdx,
      readingVar: tpl.readingVar || "",
      forceVar: tpl.forceVar || "",
      elementType: tpl.elementType || "",
      onValue: tpl.onValue || "1",
      offValue: tpl.offValue || "0",
      unit: tpl.unit || "",
      icon: tpl.icon || def.icon,
      color: tpl.color || def.color,
      size: "md",
      writable: Boolean(tpl.writable),
      memberKind: tpl.memberKind || (tpl.kind === "group" ? "switch" : ""),
      members: Array.isArray(tpl.members)
        ? JSON.parse(JSON.stringify(tpl.members))
        : ((tpl.kind === "group" || tpl.kind === "array") ? [] : undefined),
      x: xPct,
      y: yPct,
    };
    activePage.items.push(item);
    currentWidget.items = currentWidget.pages[0].items;
    selectedItemId = item.id;
    markDirty(true);
    renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  }

  function defaultLabelForKind(kind) {
    switch (kind) {
      case "signal": return "Signal";
      case "switch": return "Light Switch";
      case "trigger": return "Trigger";
      case "list": return "List";
      case "variable": return "Variable";
      case "element": return "Element";
      case "node": return "Node";
      case "group": return "Sync Group";
      case "array": return "Element Array";
      default: return "Sensor";
    }
  }

  function renderScriptBrowser() {
    const nodes = liveStore.getNodes();
    scriptNodesCount.textContent = `${nodes.length} node(s)`;
    const q = (inpScriptFilter.value || "").trim().toLowerCase();
    scriptBrowserList.innerHTML = "";

    if (nodes.length === 0) {
      scriptBrowserList.innerHTML = '<div style="font-size:11.5px;color:var(--text-muted);">No nodes found in AAU/script/working.fn. You can still place items and type variable names manually in the inspector.</div>';
      return;
    }

    for (const n of nodes) {
      const nodeText = `#${n.index} ${n.name} ${n.topic} ${n.type}`.toLowerCase();
      const sensors = (n.sensors || []).filter((s) => !q || nodeText.includes(q) || `${s.name} ${s.readings}`.toLowerCase().includes(q));
      const elements = (n.elements || []).filter((e) => !q || nodeText.includes(q) || `${e.name} ${e.value || e.state || ""} ${e.force || ""}`.toLowerCase().includes(q));
      const vars = (n.variables || []).filter((v) => !q || nodeText.includes(q) || v.name.toLowerCase().includes(q));

      if (q && !nodeText.includes(q) && sensors.length === 0 && elements.length === 0 && vars.length === 0) {
        continue;
      }

      const card = document.createElement("div");
      card.className = "viz2d-script-node";

      const head = document.createElement("div");
      head.className = "viz2d-script-node-head";
      head.innerHTML = `<span>#${n.index} ${escapeHtml(n.name)} <code style="font-size:10px;color:var(--text-muted);">[${n.type}]</code></span>`;
      const placeNodeBtn = document.createElement("button");
      placeNodeBtn.type = "button";
      placeNodeBtn.className = "viz2d-script-chip";
      placeNodeBtn.textContent = "+ Node";
      placeNodeBtn.title = `Place Node #${n.index} marker on canvas`;
      placeNodeBtn.addEventListener("click", () => {
        setArmedTemplate({
          kind: "node",
          label: n.name,
          nodeIndex: n.index,
          icon: "📡",
          color: "#1b9aaa",
        });
        if (getActivePage().imageUrl) createItemFromArmed(50, 50);
      });
      head.appendChild(placeNodeBtn);
      card.appendChild(head);

      const chips = document.createElement("div");
      chips.className = "viz2d-script-chips";

      for (const s of sensors) {
        const isSig = s.senType === "signal";
        const b = document.createElement("button");
        b.type = "button";
        b.className = "viz2d-script-chip";
        b.textContent = `${isSig ? "📶" : "🌡"} ${s.name} (${s.readings})`;
        b.title = `Place ${isSig ? "signal" : "sensor"} "${s.name}" (reading: ${s.readings})`;
        b.addEventListener("click", () => {
          const lowerName = (s.name || "").toLowerCase();
          const autoUnit = !isSig ? (lowerName.includes("temp") ? "°C" : (lowerName.includes("moist") || lowerName.includes("hum") ? "%" : "")) : "";
          const autoIcon = isSig ? "📶" : (lowerName.includes("moist") || lowerName.includes("hum") ? "💧" : "🌡️");
          setArmedTemplate({
            kind: isSig ? "signal" : "sensor",
            label: s.name,
            nodeIndex: n.index,
            readingVar: s.readings,
            unit: autoUnit,
            icon: autoIcon,
          });
          if (getActivePage().imageUrl) createItemFromArmed(50, 50);
        });
        chips.appendChild(b);
      }

      for (const el of elements) {
        const elType = el.elType || "element";
        const isSwitch = elType === "switch";
        const isTrigger = elType === "trigger";
        const isList = elType === "list";
        const readVar = isList ? el.state : el.value;
        const ico = isSwitch ? "💡" : (isTrigger ? "🎯" : (isList ? "📋" : "⚡"));
        const targetKind = isSwitch ? "switch" : (isTrigger ? "trigger" : (isList ? "list" : "element"));
        const b = document.createElement("button");
        b.type = "button";
        b.className = "viz2d-script-chip";
        b.textContent = `${ico} ${el.name} (${readVar}/${el.force})`;
        b.title = `Place ${elType} "${el.name}" (control: ${readVar}, force: ${el.force})`;
        b.addEventListener("click", () => {
          setArmedTemplate({
            kind: targetKind,
            elementType: elType,
            label: el.name,
            nodeIndex: n.index,
            readingVar: readVar,
            forceVar: el.force,
            onValue: "1",
            offValue: "0",
            icon: ico,
          });
          if (getActivePage().imageUrl) createItemFromArmed(50, 50);
        });
        chips.appendChild(b);
      }

      for (const v of vars) {
        if (v.type === "array") continue;
        const b = document.createElement("button");
        b.type = "button";
        b.className = "viz2d-script-chip";
        b.textContent = `𝑥 ${v.name}`;
        b.title = `Place variable ${v.name} (${v.type})`;
        b.addEventListener("click", () => {
          setArmedTemplate({
            kind: "variable",
            label: v.name,
            nodeIndex: n.index,
            readingVar: v.name,
            icon: "𝑥",
          });
          if (getActivePage().imageUrl) createItemFromArmed(50, 50);
        });
        chips.appendChild(b);
      }

      card.appendChild(chips);
      scriptBrowserList.appendChild(card);
    }
  }

  function renderPlacedList() {
    const items = getActivePage().items || [];
    placedItemsCount.textContent = String(items.length);
    placedItemsList.innerHTML = "";
    if (items.length === 0) {
      placedItemsList.innerHTML = '<div style="font-size:11.5px;color:var(--text-muted);">No items placed on this set yet.</div>';
      return;
    }
    for (const item of items) {
      const def = KIND_DEFAULTS[item.kind] || KIND_DEFAULTS.sensor;
      const row = document.createElement("div");
      row.className = "viz2d-placed-row" + (item.id === selectedItemId ? " selected" : "");
      const hasLabel = String(item.label ?? "").trim() !== "";
      const listLabel = hasLabel ? escapeHtml(item.label) : `<span style="color:var(--text-muted);font-style:italic;">(no text)</span>`;
      const metaRight = (item.kind === "group" || item.kind === "array")
        ? `${Array.isArray(item.members) ? item.members.length : 0} ${item.kind === "group" ? (item.memberKind || "switch") : "item"}(s)`
        : `#${item.nodeIndex} ${escapeHtml(item.readingVar || item.kind)}`;
      row.innerHTML = `
        <span style="display:flex;align-items:center;gap:6px;min-width:0;">
          <span>${escapeHtml(item.icon || def.icon)}</span>
          <span style="font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${listLabel}</span>
        </span>
        <span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text-muted);">${metaRight}</span>
      `;
      row.addEventListener("click", () => {
        selectedItemId = item.id;
        renderInspector();
        renderPlacedList();
        renderCanvasOnly();
      });
      placedItemsList.appendChild(row);
    }
  }

  function populateNodeVarsDatalist(nodeIndex) {
    nodeVarsDatalist.innerHTML = "";
    const node = liveStore.getNode(nodeIndex);
    if (!node) return;
    for (const v of node.variables || []) {
      const opt = document.createElement("option");
      opt.value = v.name;
      nodeVarsDatalist.appendChild(opt);
    }
  }

  function getSourceEntriesForNodeAndKind(node, k) {
    if (!node) return { title: "Source (from Node)", emptyText: "— Select a script node first —", options: [] };
    if (k === "sensor") {
      const sensors = (Array.isArray(node.sensors) ? node.sensors : []).filter((s) => s.senType !== "signal");
      return {
        title: "Select Sensor (from Node)",
        emptyText: sensors.length ? `— Choose sensor (${sensors.length} available) —` : "— No sensors on this node —",
        options: sensors.map((s, idx) => ({
          value: `sen:${idx}`,
          label: `${s.name || "Sensor"} (#${s.index} · ${s.readings || "—"})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === s.readings),
          raw: s,
        })),
      };
    }
    if (k === "signal") {
      const signals = (Array.isArray(node.sensors) ? node.sensors : []).filter((s) => s.senType === "signal");
      return {
        title: "Select Signal (from Node)",
        emptyText: signals.length ? `— Choose signal (${signals.length} available) —` : "— No signals on this node —",
        options: signals.map((s, idx) => ({
          value: `sig:${idx}`,
          label: `${s.name || "Signal"} (#${s.index} · ${s.readings || "—"})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === s.readings),
          raw: s,
        })),
      };
    }
    if (k === "switch") {
      const switches = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "switch");
      return {
        title: "Select Switch (from Node)",
        emptyText: switches.length ? `— Choose switch (${switches.length} available) —` : "— No switches on this node —",
        options: switches.map((el, idx) => ({
          value: `sw:${idx}`,
          label: `${el.name || "Switch"} (#${el.index} · ${el.value || "—"} / ${el.force || "—"})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === el.value && (!it.forceVar || it.forceVar === (el.force || ""))),
          raw: el,
        })),
      };
    }
    if (k === "trigger") {
      const triggers = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "trigger");
      return {
        title: "Select Trigger (from Node)",
        emptyText: triggers.length ? `— Choose trigger (${triggers.length} available) —` : "— No triggers on this node —",
        options: triggers.map((el, idx) => ({
          value: `trg:${idx}`,
          label: `${el.name || "Trigger"} (#${el.index} · ${el.value || "—"} / ${el.force || "—"})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === el.value && (!it.forceVar || it.forceVar === (el.force || ""))),
          raw: el,
        })),
      };
    }
    if (k === "list") {
      const lists = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "list");
      return {
        title: "Select List (from Node)",
        emptyText: lists.length ? `— Choose list (${lists.length} available) —` : "— No lists on this node —",
        options: lists.map((el, idx) => ({
          value: `lst:${idx}`,
          label: `${el.name || "List"} (#${el.index} · ${el.state || "—"} / ${el.force || "—"})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === el.state && (!it.forceVar || it.forceVar === (el.force || ""))),
          raw: el,
        })),
      };
    }
    if (k === "element") {
      const others = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType !== "switch");
      return {
        title: "Select Element (from Node)",
        emptyText: others.length ? `— Choose element (${others.length} available) —` : "— No triggers/lists on this node —",
        options: others.map((el, idx) => {
          const readVar = el.elType === "list" ? (el.state || "") : (el.value || "");
          return {
            value: `el:${idx}`,
            label: `${el.name || el.elType} [${el.elType}] (#${el.index} · ${readVar || "—"} / ${el.force || "—"})`,
            match: (it) => Boolean(it.readingVar && it.readingVar === readVar),
            raw: el,
          };
        }),
      };
    }
    if (k === "variable") {
      const vars = (Array.isArray(node.variables) ? node.variables : []).filter((v) => v.type !== "array");
      return {
        title: "Select Variable (from Node)",
        emptyText: vars.length ? `— Choose variable (${vars.length} available) —` : "— No variables on this node —",
        options: vars.map((v, idx) => ({
          value: `var:${idx}`,
          label: `${v.name} (${v.type})`,
          match: (it) => Boolean(it.readingVar && it.readingVar === v.name),
          raw: v,
        })),
      };
    }
    return { title: "Source (from Node)", emptyText: "— None —", options: [] };
  }

  function extractPatchFromSourceValue(node, sourceVal) {
    if (!node || !sourceVal) return null;
    const colon = sourceVal.indexOf(":");
    if (colon < 0) return null;
    const kindKey = sourceVal.slice(0, colon);
    const idx = parseInt(sourceVal.slice(colon + 1), 10);
    if (isNaN(idx)) return null;

    if (kindKey === "sen") {
      const s = (Array.isArray(node.sensors) ? node.sensors : []).filter((x) => x.senType !== "signal")[idx];
      if (!s) return null;
      const lowerName = (s.name || "").toLowerCase();
      let unit = "";
      if (lowerName.includes("temp")) unit = "°C";
      else if (lowerName.includes("moist") || lowerName.includes("hum")) unit = "%";
      return { kind: "sensor", label: s.name || "Sensor", readingVar: s.readings || "", forceVar: "", unit };
    }
    if (kindKey === "sig") {
      const s = (Array.isArray(node.sensors) ? node.sensors : []).filter((x) => x.senType === "signal")[idx];
      if (!s) return null;
      return { kind: "signal", label: s.name || "Signal", readingVar: s.readings || "", forceVar: "" };
    }
    if (kindKey === "sw") {
      const el = (Array.isArray(node.elements) ? node.elements : []).filter((x) => x.elType === "switch")[idx];
      if (!el) return null;
      return { kind: "switch", label: el.name || "Switch", readingVar: el.value || "", forceVar: el.force || "", elementType: "switch", onValue: "1", offValue: "0" };
    }
    if (kindKey === "trg") {
      const el = (Array.isArray(node.elements) ? node.elements : []).filter((x) => x.elType === "trigger")[idx];
      if (!el) return null;
      return { kind: "trigger", label: el.name || "Trigger", readingVar: el.value || "", forceVar: el.force || "", elementType: "trigger" };
    }
    if (kindKey === "lst") {
      const el = (Array.isArray(node.elements) ? node.elements : []).filter((x) => x.elType === "list")[idx];
      if (!el) return null;
      return { kind: "list", label: el.name || "List", readingVar: el.state || "", forceVar: el.force || "", elementType: "list" };
    }
    if (kindKey === "el") {
      const el = (Array.isArray(node.elements) ? node.elements : []).filter((x) => x.elType !== "switch")[idx];
      if (!el) return null;
      return { kind: "element", label: el.name || el.elType || "Element", readingVar: el.elType === "list" ? (el.state || "") : (el.value || ""), forceVar: el.force || "", elementType: el.elType || "" };
    }
    if (kindKey === "var") {
      const v = (Array.isArray(node.variables) ? node.variables : []).filter((x) => x.type !== "array")[idx];
      if (!v) return null;
      return { kind: "variable", label: v.name || "Variable", readingVar: v.name || "", writable: true };
    }
    return null;
  }

  function populateSourceSelectElement(selectEl, node, k, matchItem) {
    if (!selectEl) return;
    const spec = getSourceEntriesForNodeAndKind(node, k);
    selectEl.innerHTML = "";
    const placeholder = document.createElement("option");
    placeholder.value = "";
    placeholder.textContent = spec.emptyText;
    selectEl.appendChild(placeholder);
    for (const o of spec.options) {
      const opt = document.createElement("option");
      opt.value = o.value;
      opt.textContent = o.label;
      if (matchItem && o.match(matchItem)) opt.selected = true;
      selectEl.appendChild(opt);
    }
    return spec;
  }

  function populateSourceSelectForItem(item) {
    if (!grpSourceSelect || !insSourceSelect || !item) return;
    const k = item.kind || "sensor";
    if (k === "node" || k === "group" || k === "array") {
      grpSourceSelect.style.display = "none";
      insSourceSelect.innerHTML = "";
      return;
    }

    grpSourceSelect.style.display = "flex";
    const node = liveStore.getNode(item.nodeIndex);
    const spec = populateSourceSelectElement(insSourceSelect, node, k, item);
    if (lblSourceSelect && spec) lblSourceSelect.textContent = spec.title;
  }

  function populateNodeSelectOptions(selectEl, selectedIdx) {
    if (!selectEl) return;
    selectEl.innerHTML = "";
    const nodes = liveStore.getNodes();
    if (!nodes.length) {
      const opt = document.createElement("option");
      opt.value = "";
      opt.textContent = "No nodes";
      selectEl.appendChild(opt);
      return;
    }
    for (const n of nodes) {
      const opt = document.createElement("option");
      opt.value = String(n.index);
      opt.textContent = `#${n.index} ${n.name}`;
      if (selectedIdx != null && Number(n.index) === Number(selectedIdx)) opt.selected = true;
      selectEl.appendChild(opt);
    }
  }

  function refreshAddMemberPickerSources(item) {
    if (!insAddMemberNode || !insAddMemberSource || !item) return;
    const targetKind = item.kind === "group"
      ? (item.memberKind || "switch")
      : (insAddArrayKind ? insAddArrayKind.value : "switch");
    const nodeIdx = Number(insAddMemberNode.value);
    const node = liveStore.getNode(nodeIdx);
    populateSourceSelectElement(insAddMemberSource, node, targetKind, null);
  }

  function createMemberFromPicker(nodeIndexStr, sourceVal) {
    const nodeIdx = Number(nodeIndexStr);
    const node = liveStore.getNode(nodeIdx);
    const patch = extractPatchFromSourceValue(node, sourceVal);
    if (!patch) return null;
    const def = KIND_DEFAULTS[patch.kind] || KIND_DEFAULTS.sensor;
    return {
      id: makeItemId(),
      kind: patch.kind,
      label: patch.label || defaultLabelForKind(patch.kind),
      nodeIndex: nodeIdx,
      readingVar: patch.readingVar || "",
      forceVar: patch.forceVar || "",
      elementType: patch.elementType || "",
      onValue: patch.onValue || "1",
      offValue: patch.offValue || "0",
      unit: patch.unit || "",
      icon: def.icon,
      color: def.color,
      size: "md",
      writable: Boolean(patch.writable),
    };
  }

  function renderMemberRowCard(sub, idx, siblingsArr, parentKind) {
    const card = document.createElement("div");
    card.style.cssText = "border:1px solid var(--border);border-radius:5px;padding:5px 6px;background:var(--bg-card);display:flex;flex-direction:column;gap:4px;";

    if (sub.kind === "group") {
      if (!Array.isArray(sub.members)) sub.members = [];
      sub.memberKind = sub.memberKind || "switch";

      const head = document.createElement("div");
      head.style.cssText = "display:flex;align-items:center;gap:4px;";
      const iconSpan = document.createElement("span");
      iconSpan.textContent = KIND_DEFAULTS.group.icon;
      const nameInput = document.createElement("input");
      nameInput.type = "text";
      nameInput.className = "input input-sm";
      nameInput.style.cssText = "flex:1;min-width:0;font-weight:600;padding:2px 6px;height:24px;";
      nameInput.value = sub.label || "";
      nameInput.placeholder = "Group name";
      nameInput.addEventListener("input", () => {
        sub.label = nameInput.value;
        markDirty(true);
        renderCanvasOnly();
      });

      const kindBadge = document.createElement("span");
      kindBadge.style.cssText = "font-size:10px;color:var(--text-muted);font-family:var(--font-mono);white-space:nowrap;";
      kindBadge.textContent = `${sub.memberKind}(${sub.members.length})`;

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "btn btn-secondary btn-sm";
      delBtn.style.cssText = "padding:1px 6px;height:22px;font-size:11px;color:#ef4444;";
      delBtn.textContent = "✕";
      delBtn.title = "Remove group from array";
      delBtn.addEventListener("click", () => {
        siblingsArr.splice(idx, 1);
        markDirty(true);
        renderInspector();
        renderPlacedList();
        renderCanvasOnly();
      });
      head.append(iconSpan, nameInput, kindBadge, delBtn);
      card.appendChild(head);

      const nestedList = document.createElement("div");
      nestedList.style.cssText = "padding-left:10px;display:flex;flex-direction:column;gap:3px;";
      sub.members.forEach((leaf, leafIdx) => {
        nestedList.appendChild(renderMemberRowCard(leaf, leafIdx, sub.members, "group"));
      });
      card.appendChild(nestedList);

      const inlineAdd = document.createElement("div");
      inlineAdd.style.cssText = "display:flex;gap:3px;padding-left:10px;margin-top:2px;";
      const nSel = document.createElement("select");
      nSel.className = "select select-sm";
      nSel.style.cssText = "flex:0.85;min-width:0;height:24px;font-size:11px;";
      populateNodeSelectOptions(nSel, liveStore.getNodes()[0]?.index);
      const sSel = document.createElement("select");
      sSel.className = "select select-sm";
      sSel.style.cssText = "flex:1.15;min-width:0;height:24px;font-size:11px;";
      const syncNestedSrc = () => populateSourceSelectElement(sSel, liveStore.getNode(Number(nSel.value)), sub.memberKind, null);
      nSel.addEventListener("change", syncNestedSrc);
      syncNestedSrc();
      const addNestedBtn = document.createElement("button");
      addNestedBtn.type = "button";
      addNestedBtn.className = "btn btn-secondary btn-sm";
      addNestedBtn.style.cssText = "padding:1px 6px;height:24px;font-size:11px;";
      addNestedBtn.textContent = "＋";
      addNestedBtn.title = `Add ${sub.memberKind} to group`;
      addNestedBtn.addEventListener("click", () => {
        const nextLeaf = createMemberFromPicker(nSel.value, sSel.value);
        if (!nextLeaf) {
          showToast("Choose a script source first", true);
          return;
        }
        sub.members.push(nextLeaf);
        markDirty(true);
        renderInspector();
        renderPlacedList();
        renderCanvasOnly();
      });
      inlineAdd.append(nSel, sSel, addNestedBtn);
      card.appendChild(inlineAdd);
      return card;
    }

    const row = document.createElement("div");
    row.style.cssText = "display:flex;align-items:center;gap:4px;";
    const def = KIND_DEFAULTS[sub.kind] || KIND_DEFAULTS.sensor;
    const iconSpan = document.createElement("span");
    iconSpan.textContent = sub.icon || def.icon;
    const nameInput = document.createElement("input");
    nameInput.type = "text";
    nameInput.className = "input input-sm";
    nameInput.style.cssText = "flex:1;min-width:0;padding:2px 6px;height:24px;font-size:11.5px;";
    nameInput.value = sub.label || "";
    nameInput.placeholder = defaultLabelForKind(sub.kind);
    nameInput.addEventListener("input", () => {
      sub.label = nameInput.value;
      markDirty(true);
      renderCanvasOnly();
    });

    const delBtn = document.createElement("button");
    delBtn.type = "button";
    delBtn.className = "btn btn-secondary btn-sm";
    delBtn.style.cssText = "padding:1px 6px;height:22px;font-size:11px;color:#ef4444;";
    delBtn.textContent = "✕";
    delBtn.title = "Remove member";
    delBtn.addEventListener("click", () => {
      siblingsArr.splice(idx, 1);
      markDirty(true);
      renderInspector();
      renderPlacedList();
      renderCanvasOnly();
    });

    row.append(iconSpan, nameInput, delBtn);
    card.appendChild(row);

    const varInfo = document.createElement("div");
    varInfo.style.cssText = "font-family:var(--font-mono);font-size:10px;color:var(--text-muted);padding-left:20px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;";
    varInfo.textContent = `#${sub.nodeIndex} [${sub.kind}] ${sub.readingVar || "—"}${sub.forceVar ? " / " + sub.forceVar : ""}`;
    card.appendChild(varInfo);
    return card;
  }

  function renderMembersSection(item) {
    if (!grpMembersSection || !item) return;
    const isGroup = item.kind === "group";
    const isArray = item.kind === "array";
    if (!isGroup && !isArray) {
      grpMembersSection.style.display = "none";
      return;
    }
    if (!Array.isArray(item.members)) item.members = [];
    if (isGroup && !item.memberKind) item.memberKind = "switch";

    grpMembersSection.style.display = "flex";
    if (grpMemberKindRow) grpMemberKindRow.style.display = isGroup ? "flex" : "none";
    if (insMemberKind && isGroup) insMemberKind.value = item.memberKind || "switch";
    if (insAddMemberKindRow) insAddMemberKindRow.style.display = isArray ? "flex" : "none";
    if (grpAddGroupToArray) grpAddGroupToArray.style.display = isArray ? "flex" : "none";

    if (lblMembersHeader) {
      lblMembersHeader.textContent = isGroup
        ? `Synchronized Members (${item.members.length})`
        : `Array Elements (${item.members.length})`;
    }

    if (membersListHost) {
      membersListHost.innerHTML = "";
      if (item.members.length === 0) {
        const empty = document.createElement("div");
        empty.style.cssText = "font-size:11px;color:var(--text-muted);font-style:italic;";
        empty.textContent = isGroup
          ? "No members yet — add elements below so changing this group updates all of them together."
          : "No elements yet — add independent elements or nested Sync Groups below.";
        membersListHost.appendChild(empty);
      } else {
        item.members.forEach((sub, idx) => {
          membersListHost.appendChild(renderMemberRowCard(sub, idx, item.members, item.kind));
        });
      }
    }

    const prevNodeVal = insAddMemberNode ? insAddMemberNode.value : "";
    populateNodeSelectOptions(insAddMemberNode, prevNodeVal !== "" ? Number(prevNodeVal) : liveStore.getNodes()[0]?.index);
    refreshAddMemberPickerSources(item);

    if (isArray && insExistingGroupSelect) {
      insExistingGroupSelect.innerHTML = "";
      const pages = getWidgetPages(currentWidget);
      const existingGroups = [];
      for (const pg of pages) {
        for (const it of (pg.items || [])) {
          if (it.kind === "group" && it.id !== item.id) {
            existingGroups.push({ pageName: pg.name, item: it });
          }
        }
      }
      const blank = document.createElement("option");
      blank.value = "";
      blank.textContent = existingGroups.length
        ? `— Copy existing Group (${existingGroups.length}) —`
        : "— No standalone Sync Groups in widget —";
      insExistingGroupSelect.appendChild(blank);
      existingGroups.forEach((entry, idx) => {
        const opt = document.createElement("option");
        opt.value = entry.item.id;
        const mCount = Array.isArray(entry.item.members) ? entry.item.members.length : 0;
        opt.textContent = `${entry.item.label || "Sync Group"} [${entry.item.memberKind || "switch"} · ${mCount}]`;
        insExistingGroupSelect.appendChild(opt);
      });
    }
  }

  function renderInspector() {
    const item = (getActivePage().items || []).find((i) => i.id === selectedItemId) || null;
    if (!item) {
      inspectorKindBadge.textContent = "None";
      inspectorEmpty.classList.remove("hidden");
      inspectorFields.classList.add("hidden");
      inspectorFields.style.display = "none";
      return;
    }

    inspectorKindBadge.textContent = String(item.kind || "sensor").toUpperCase();
    inspectorEmpty.classList.add("hidden");
    inspectorFields.classList.remove("hidden");
    inspectorFields.style.display = "flex";

    insKind.value = item.kind || "sensor";
    insLabel.value = item.label ?? "";
    if (insDescription) insDescription.value = item.description ?? "";
    if (insShowNodeMeta) insShowNodeMeta.checked = item.showNodeMeta !== false;

    insNodeSelect.innerHTML = '<option value="">Manual / Custom</option>';
    for (const n of liveStore.getNodes()) {
      const opt = document.createElement("option");
      opt.value = String(n.index);
      opt.textContent = `#${n.index} ${n.name}`;
      if (Number(item.nodeIndex) === Number(n.index)) opt.selected = true;
      insNodeSelect.appendChild(opt);
    }
    insNodeIndex.value = item.nodeIndex ?? 1;
    populateNodeVarsDatalist(item.nodeIndex);
    populateSourceSelectForItem(item);

    insReadingVar.value = item.readingVar || "";
    insForceVar.value = item.forceVar || "";
    insOnValue.value = item.onValue ?? "1";
    insOffValue.value = item.offValue ?? "0";
    insUnit.value = item.unit || "";
    insSize.value = item.size || "md";
    insWritable.checked = Boolean(item.writable);
    insIcon.value = item.icon || (KIND_DEFAULTS[item.kind]?.icon || "📍");
    insColor.value = /^#[0-9a-fA-F]{6}$/.test(item.color || "")
      ? item.color
      : (KIND_DEFAULTS[item.kind]?.color || "#2f81f7");
    insX.value = item.x ?? 50;
    insY.value = item.y ?? 50;

    const k = item.kind || "sensor";
    const isContainer = k === "group" || k === "array";
    if (lblReadingVar) {
      if (k === "signal") lblReadingVar.textContent = "Signal Reading Variable";
      else if (k === "switch" || k === "trigger" || k === "list" || k === "element") lblReadingVar.textContent = "Control / Reading Variable";
      else lblReadingVar.textContent = "Reading Variable";
    }
    if (grpNodeRow) grpNodeRow.style.display = isContainer ? "none" : "grid";
    if (grpItemDesc) grpItemDesc.style.display = k === "node" ? "flex" : "none";
    if (grpShowNodeMeta) grpShowNodeMeta.style.display = k === "node" ? "block" : "none";
    grpReadingVar.style.display = (k === "node" || isContainer) ? "none" : "flex";
    grpForceVar.style.display = (k === "switch" || k === "trigger" || k === "list" || k === "element" || k === "variable") ? "flex" : "none";
    grpSwitchVals.style.display = k === "switch" ? "grid" : "none";
    grpUnit.style.display = (k === "sensor" || k === "signal" || k === "variable") ? "flex" : "none";
    grpWritable.style.display = k === "variable" ? "block" : "none";
    renderMembersSection(item);
  }

  function updateSelectedItem(patch, reRenderInspector = false) {
    const item = (getActivePage().items || []).find((i) => i.id === selectedItemId);
    if (!item) return;
    Object.assign(item, patch);
    markDirty(true);
    if (reRenderInspector) renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  }

  function renderCanvasOnly() {
    const activePage = getActivePage();
    render2dCanvas({
      container: canvasHost,
      widget: currentWidget,
      pageIndex: currentPageIndex,
      liveStore,
      mode: editorMode,
      showGrid: chkShowGrid.checked,
      selectedItemId,
      studioSize: true,
      onDragStateChange: (dragging) => {
        isDraggingPin = dragging;
      },
      onPageChange: (nextIdx) => {
        switchToPage(nextIdx);
      },
      onSelectItem: (id) => {
        selectedItemId = id;
        renderInspector();
        renderPlacedList();
        document.querySelectorAll("#canvasHost .viz2d-pin").forEach((p, idx) => {
          const item = activePage.items[idx];
          if (item) p.classList.toggle("selected", item.id === id);
        });
      },
      onMoveItem: (id, xPct, yPct, committed) => {
        const item = activePage.items.find((i) => i.id === id);
        if (!item) return;
        item.x = xPct;
        item.y = yPct;
        if (id === selectedItemId) {
          insX.value = xPct;
          insY.value = yPct;
        }
        if (committed) {
          markDirty(true);
        }
      },
      onCanvasClick: (xPct, yPct) => {
        createItemFromArmed(xPct, yPct);
      },
      onWriteVar: (item, targetVar, curVal) => {
        const next = prompt(`Write value for ${item.label || targetVar} (${targetVar} on Node #${item.nodeIndex}):`, curVal);
        if (next !== null && next.trim() !== "") {
          liveStore.writeVar(item.nodeIndex, targetVar, next.trim());
        }
      },
    });
  }

  async function uploadImageFile(file) {
    if (!file) return;
    const fd = new FormData();
    fd.append("file", file);
    try {
      const res = await fetch("/api/visualizations/2d/upload-image", {
        method: "POST",
        body: fd,
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Image upload failed");
      }
      const activePage = getActivePage();
      activePage.imageUrl = data.imageUrl;
      currentWidget.imageUrl = currentWidget.pages[0].imageUrl;
      inpWidgetImageUrl.value = data.imageUrl;
      markDirty(true);
      renderCanvasOnly();
      showToast(`Uploaded ${data.originalName || "image"}`);
    } catch (e) {
      showToast(e.message || "Image upload failed", true);
    }
  }

  async function saveCurrentWidget() {
    ensurePagesNormalized(currentWidget);
    currentWidget.name = (inpWidgetName.value || "").trim() || "2D Blueprint";
    currentWidget.description = (inpWidgetDesc.value || "").trim();
    currentWidget.username = inpWidgetUsername ? inpWidgetUsername.value.trim() : "";
    delete currentWidget.password;
    currentWidget.imageUrl = currentWidget.pages[0].imageUrl || "";
    currentWidget.items = currentWidget.pages[0].items || [];

    try {
      const res = await fetch("/api/visualizations/2d", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(currentWidget),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to save widget");
      }
      widgets = data.widgets || widgets;
      const keepPageIdx = currentPageIndex;
      loadWidgetIntoForm(data.widget);
      switchToPage(keepPageIdx);
      const url = new URL(window.location.href);
      url.searchParams.set("id", data.widget.id);
      url.searchParams.delete("new");
      history.replaceState({}, "", url.toString());
      showToast(`Saved "${data.widget.name}"`);
    } catch (e) {
      showToast(e.message || "Failed to save widget", true);
    }
  }

  async function deleteCurrentWidget() {
    if (!currentWidget.id) return;
    if (!confirm(`Delete 2D widget "${currentWidget.name}"?`)) return;
    try {
      const res = await fetch(`/api/visualizations/2d/${encodeURIComponent(currentWidget.id)}`, {
        method: "DELETE",
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to delete widget");
      }
      widgets = data.widgets || [];
      showToast(`Deleted "${currentWidget.name}"`);
      if (widgets.length > 0) {
        loadWidgetIntoForm(widgets[0]);
      } else {
        loadWidgetIntoForm(createEmptyWidget());
      }
    } catch (e) {
      showToast(e.message || "Failed to delete widget", true);
    }
  }

  function escapeHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  // Event bindings
  document.querySelectorAll("[data-arm-kind]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const kind = btn.getAttribute("data-arm-kind");
      setArmedTemplate({ kind });
    });
  });

  btnAddAtCenter.addEventListener("click", () => {
    if (!getActivePage().imageUrl) {
      showToast("Upload or enter a background image first", true);
      return;
    }
    createItemFromArmed(50, 50);
  });

  btnUploadBgImage.addEventListener("click", () => fileBgImage.click());
  fileBgImage.addEventListener("change", () => {
    if (fileBgImage.files && fileBgImage.files[0]) {
      uploadImageFile(fileBgImage.files[0]);
      fileBgImage.value = "";
    }
  });

  centerDropZone.addEventListener("dragover", (e) => {
    if (e.dataTransfer && Array.from(e.dataTransfer.types).includes("Files")) {
      e.preventDefault();
      centerDropZone.classList.add("viz2d-drop-active");
    }
  });
  centerDropZone.addEventListener("dragleave", () => centerDropZone.classList.remove("viz2d-drop-active"));
  centerDropZone.addEventListener("drop", (e) => {
    centerDropZone.classList.remove("viz2d-drop-active");
    if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0]) {
      e.preventDefault();
      uploadImageFile(e.dataTransfer.files[0]);
    }
  });

  inpWidgetName.addEventListener("input", () => {
    currentWidget.name = inpWidgetName.value;
    markDirty(true);
  });
  inpWidgetDesc.addEventListener("input", () => {
    currentWidget.description = inpWidgetDesc.value;
    markDirty(true);
  });
  function openWidgetPasswordModal() {
    if (!widgetPassModalBackdrop) return;
    if (inpModalPlainPass) {
      inpModalPlainPass.value = "";
      inpModalPlainPass.type = "password";
    }
    if (inpModalConfirmPass) {
      inpModalConfirmPass.value = "";
      inpModalConfirmPass.type = "password";
    }
    if (btnToggleModalPass) btnToggleModalPass.textContent = "Show";
    if (modalPassError) {
      modalPassError.style.display = "none";
      modalPassError.textContent = "";
    }
    widgetPassModalBackdrop.classList.remove("hidden");
    if (inpModalPlainPass) setTimeout(() => inpModalPlainPass.focus(), 20);
  }

  function closeWidgetPasswordModal() {
    if (inpModalPlainPass) inpModalPlainPass.value = "";
    if (inpModalConfirmPass) inpModalConfirmPass.value = "";
    if (widgetPassModalBackdrop) widgetPassModalBackdrop.classList.add("hidden");
  }

  if (inpWidgetUsername) {
    inpWidgetUsername.addEventListener("input", () => {
      currentWidget.username = inpWidgetUsername.value.trim();
      updateAuthHintUi();
      markDirty(true);
    });
  }
  function renderVizExtraUsers() {
    if (!vizExtraUsersList) return;
    const users = Array.isArray(currentWidget.users) ? currentWidget.users : [];
    if (users.length === 0) {
      vizExtraUsersList.innerHTML = `<div style="font-size:10.5px;color:var(--text-muted);">No additional users.</div>`;
      return;
    }
    vizExtraUsersList.innerHTML = users
      .map((eu, idx) => {
        const passState = eu.passwordHash ? "SHA-256 ready" : eu.hasPassword ? "Hash stored" : "Needs pass";
        return `
          <div style="display:flex;gap:4px;align-items:center;">
            <input type="text" class="input input-sm inp-viz-eu-name" data-idx="${idx}" value="${escapeHtml(eu.username || "")}" placeholder="username" style="flex:1;min-width:0;" />
            <button type="button" class="btn btn-secondary btn-xs btn-viz-eu-pass" data-idx="${idx}" title="${passState}">🔐 ${eu.passwordHash || eu.hasPassword ? "Pass ✓" : "Pass"}</button>
            <button type="button" class="btn btn-danger btn-xs btn-viz-eu-rm" data-idx="${idx}" title="Remove">✕</button>
          </div>
        `;
      })
      .join("");
    vizExtraUsersList.querySelectorAll(".inp-viz-eu-name").forEach((inp) => {
      inp.addEventListener("input", () => {
        const i = Number(inp.dataset.idx);
        if (currentWidget.users[i]) {
          currentWidget.users[i].username = inp.value.trim();
          updateAuthHintUi();
          markDirty(true);
        }
      });
    });
    vizExtraUsersList.querySelectorAll(".btn-viz-eu-pass").forEach((btn) => {
      btn.addEventListener("click", () => {
        pendingPassUserIdx = Number(btn.dataset.idx);
        openWidgetPasswordModal();
      });
    });
    vizExtraUsersList.querySelectorAll(".btn-viz-eu-rm").forEach((btn) => {
      btn.addEventListener("click", () => {
        currentWidget.users.splice(Number(btn.dataset.idx), 1);
        renderVizExtraUsers();
        updateAuthHintUi();
        markDirty(true);
      });
    });
  }

  if (btnAddVizExtraUser) {
    btnAddVizExtraUser.addEventListener("click", () => {
      if (!Array.isArray(currentWidget.users)) currentWidget.users = [];
      currentWidget.users.push({ username: "", passwordHash: "", hasPassword: false });
      renderVizExtraUsers();
      markDirty(true);
    });
  }

  if (btnOpenWidgetPassModal) {
    btnOpenWidgetPassModal.addEventListener("click", () => {
      pendingPassUserIdx = -1;
      openWidgetPasswordModal();
    });
  }
  if (btnCloseWidgetPassModal) {
    btnCloseWidgetPassModal.addEventListener("click", closeWidgetPasswordModal);
  }
  if (btnCancelWidgetPass) {
    btnCancelWidgetPass.addEventListener("click", closeWidgetPasswordModal);
  }
  if (widgetPassModalBackdrop) {
    widgetPassModalBackdrop.addEventListener("click", (e) => {
      if (e.target === widgetPassModalBackdrop) closeWidgetPasswordModal();
    });
  }
  if (btnToggleModalPass) {
    btnToggleModalPass.addEventListener("click", () => {
      const nextType = inpModalPlainPass && inpModalPlainPass.type === "password" ? "text" : "password";
      if (inpModalPlainPass) inpModalPlainPass.type = nextType;
      if (inpModalConfirmPass) inpModalConfirmPass.type = nextType;
      btnToggleModalPass.textContent = nextType === "text" ? "Hide" : "Show";
    });
  }
  if (btnSaveWidgetPass) {
    btnSaveWidgetPass.addEventListener("click", async () => {
      const p1 = inpModalPlainPass ? inpModalPlainPass.value : "";
      const p2 = inpModalConfirmPass ? inpModalConfirmPass.value : "";
      if (!p1) {
        if (modalPassError) {
          modalPassError.textContent = "Please enter a password.";
          modalPassError.style.display = "block";
        }
        return;
      }
      if (p1 !== p2) {
        if (modalPassError) {
          modalPassError.textContent = "Passwords do not match.";
          modalPassError.style.display = "block";
        }
        return;
      }
      const hex = await sha256Hex(p1);
      if (pendingPassUserIdx >= 0 && currentWidget.users && currentWidget.users[pendingPassUserIdx]) {
        currentWidget.users[pendingPassUserIdx].passwordHash = hex;
        currentWidget.users[pendingPassUserIdx].hasPassword = true;
        pendingPassUserIdx = -1;
        closeWidgetPasswordModal();
        renderVizExtraUsers();
        updateAuthHintUi();
        markDirty(true);
        showToast("User password hashed (SHA-256) — click Save to persist");
        return;
      }
      currentWidget.passwordHash = hex;
      currentWidget.hasPassword = true;
      currentWidget.clearPassword = false;
      closeWidgetPasswordModal();
      updateAuthHintUi();
      markDirty(true);
      await saveCurrentWidget();
      showToast("Password hashed (SHA-256) and saved");
    });
  }
  if (btnClearWidgetAuth) {
    btnClearWidgetAuth.addEventListener("click", () => {
      if (inpWidgetUsername) inpWidgetUsername.value = "";
      currentWidget.username = "";
      currentWidget.passwordHash = "";
      currentWidget.passwordHashMasked = "";
      currentWidget.hasPassword = false;
      currentWidget.clearPassword = true;
      updateAuthHintUi();
      markDirty(true);
    });
  }
  inpWidgetImageUrl.addEventListener("change", () => {
    const activePage = getActivePage();
    activePage.imageUrl = inpWidgetImageUrl.value.trim();
    currentWidget.imageUrl = currentWidget.pages[0].imageUrl;
    markDirty(true);
    renderCanvasOnly();
  });

  if (btnAddSet) {
    btnAddSet.addEventListener("click", () => {
      ensurePagesNormalized(currentWidget);
      const nextNum = currentWidget.pages.length + 1;
      currentWidget.pages.push({
        id: makePageId(),
        name: `Set ${nextNum}`,
        imageUrl: "",
        items: [],
      });
      markDirty(true);
      switchToPage(currentWidget.pages.length - 1);
    });
  }

  if (inpSetName) {
    inpSetName.addEventListener("input", () => {
      const activePage = getActivePage();
      activePage.name = inpSetName.value;
      markDirty(true);
      const btns = widgetSetsList ? widgetSetsList.querySelectorAll(".viz2d-page-btn") : [];
      if (btns[currentPageIndex]) {
        btns[currentPageIndex].textContent = activePage.name.trim() || `Set ${currentPageIndex + 1}`;
      }
      renderCanvasOnly();
    });
  }

  if (btnDeleteSet) {
    btnDeleteSet.addEventListener("click", () => {
      ensurePagesNormalized(currentWidget);
      if (currentWidget.pages.length <= 1) return;
      const activePage = getActivePage();
      if (!confirm(`Remove set "${activePage.name}" from this widget?`)) return;
      currentWidget.pages.splice(currentPageIndex, 1);
      markDirty(true);
      switchToPage(Math.max(0, currentPageIndex - 1));
    });
  }

  if (btnGroupWidget) {
    btnGroupWidget.addEventListener("click", () => {
      const srcId = selGroupWidget ? selGroupWidget.value : "";
      if (!srcId) return;
      const srcWidget = widgets.find((w) => w.id === srcId);
      if (!srcWidget) return;
      const srcPages = getWidgetPages(srcWidget);
      ensurePagesNormalized(currentWidget);
      const firstNewIdx = currentWidget.pages.length;
      for (const sp of srcPages) {
        const clonedItems = (sp.items || []).map((it) => ({
          ...JSON.parse(JSON.stringify(it)),
          id: makeItemId(),
        }));
        currentWidget.pages.push({
          id: makePageId(),
          name: srcPages.length === 1 ? (srcWidget.name || sp.name || "Imported Set") : `${srcWidget.name} — ${sp.name}`,
          imageUrl: sp.imageUrl || "",
          items: clonedItems,
        });
      }
      markDirty(true);
      switchToPage(firstNewIdx);
      showToast(`Grouped "${srcWidget.name}" into "${currentWidget.name}"`);
    });
  }

  chkShowGrid.addEventListener("change", renderCanvasOnly);
  inpScriptFilter.addEventListener("input", renderScriptBrowser);

  btnNewWidget.addEventListener("click", () => {
    loadWidgetIntoForm(createEmptyWidget());
    const url = new URL(window.location.href);
    url.searchParams.delete("id");
    url.searchParams.set("new", "1");
    history.replaceState({}, "", url.toString());
  });

  btnSaveWidget.addEventListener("click", saveCurrentWidget);
  btnDeleteWidget.addEventListener("click", deleteCurrentWidget);

  if (chkShowOnDashboard) {
    chkShowOnDashboard.addEventListener("change", () => {
      currentWidget.pinnedToDashboard = chkShowOnDashboard.checked;
      if (currentWidget.id) {
        updateSavedWidgetDashboardState(currentWidget.id, currentWidget.pinnedToDashboard, currentWidget.displaySize);
      } else {
        markDirty(true);
      }
    });
  }

  if (selWidgetDisplaySize) {
    selWidgetDisplaySize.addEventListener("change", () => {
      currentWidget.displaySize = selWidgetDisplaySize.value === "half" ? "half" : "full";
      if (currentWidget.id) {
        updateSavedWidgetDashboardState(currentWidget.id, currentWidget.pinnedToDashboard, currentWidget.displaySize);
      } else {
        markDirty(true);
      }
    });
  }

  btnToggleMode.addEventListener("click", () => {
    editorMode = editorMode === "edit" ? "live" : "edit";
    updateTopButtons();
    renderCanvasOnly();
  });

  viz2dMqttPill.addEventListener("click", () => liveStore.startBridgeAndConnect());
  function collectNodeIndicesRecursive(items, outSet) {
    for (const it of items || []) {
      if (!it) continue;
      if (it.kind !== "group" && it.kind !== "array" && it.nodeIndex != null) {
        outSet.add(Number(it.nodeIndex));
      }
      if (Array.isArray(it.members)) {
        collectNodeIndicesRecursive(it.members, outSet);
      }
    }
  }

  btnRefreshLiveVars.addEventListener("click", () => {
    const idxs = new Set();
    collectNodeIndicesRecursive(getActivePage().items || [], idxs);
    liveStore.refreshReferencedNodes(Array.from(idxs));
  });

  // Inspector bindings
  insKind.addEventListener("change", () => {
    const nextKind = insKind.value;
    const activePage = getActivePage();
    const cur = (activePage.items || []).find((i) => i.id === selectedItemId);
    const patch = { kind: nextKind };
    if (nextKind === "group" || nextKind === "array") {
      patch.members = Array.isArray(cur?.members) ? cur.members : [];
      if (nextKind === "group") patch.memberKind = cur?.memberKind || "switch";
      const curDefIcon = cur && KIND_DEFAULTS[cur.kind]?.icon;
      const curDefColor = cur && KIND_DEFAULTS[cur.kind]?.color;
      if (!cur?.icon || cur.icon === curDefIcon) patch.icon = KIND_DEFAULTS[nextKind]?.icon || cur?.icon;
      if (!cur?.color || cur.color === curDefColor) patch.color = KIND_DEFAULTS[nextKind]?.color || cur?.color;
      if (!cur?.label || cur.label === defaultLabelForKind(cur.kind)) patch.label = defaultLabelForKind(nextKind);
    }
    updateSelectedItem(patch, true);
  });

  if (insMemberKind) {
    insMemberKind.addEventListener("change", () => {
      updateSelectedItem({ memberKind: insMemberKind.value || "switch" }, true);
    });
  }
  if (insAddArrayKind) {
    insAddArrayKind.addEventListener("change", () => {
      const cur = (getActivePage().items || []).find((i) => i.id === selectedItemId);
      if (cur) refreshAddMemberPickerSources(cur);
    });
  }
  if (insAddMemberNode) {
    insAddMemberNode.addEventListener("change", () => {
      const cur = (getActivePage().items || []).find((i) => i.id === selectedItemId);
      if (cur) refreshAddMemberPickerSources(cur);
    });
  }
  if (btnAddMember) {
    btnAddMember.addEventListener("click", () => {
      const cur = (getActivePage().items || []).find((i) => i.id === selectedItemId);
      if (!cur) return;
      if (!Array.isArray(cur.members)) cur.members = [];
      const member = createMemberFromPicker(insAddMemberNode?.value, insAddMemberSource?.value);
      if (!member) {
        showToast("Select a valid source from the node first", true);
        return;
      }
      cur.members.push(member);
      markDirty(true);
      renderInspector();
      renderPlacedList();
      renderCanvasOnly();
    });
  }
  if (btnLinkExistingGroup) {
    btnLinkExistingGroup.addEventListener("click", () => {
      const cur = (getActivePage().items || []).find((i) => i.id === selectedItemId);
      if (!cur || cur.kind !== "array") return;
      const srcId = insExistingGroupSelect?.value || "";
      if (!srcId) return;
      let srcGroup = null;
      for (const pg of getWidgetPages(currentWidget)) {
        const found = (pg.items || []).find((it) => it.id === srcId && it.kind === "group");
        if (found) {
          srcGroup = found;
          break;
        }
      }
      if (!srcGroup) return;
      if (!Array.isArray(cur.members)) cur.members = [];
      const clonedMembers = (srcGroup.members || []).map((m) => ({
        ...JSON.parse(JSON.stringify(m)),
        id: makeItemId(),
      }));
      cur.members.push({
        id: makeItemId(),
        kind: "group",
        label: srcGroup.label || "Sync Group",
        memberKind: srcGroup.memberKind || "switch",
        icon: srcGroup.icon || KIND_DEFAULTS.group.icon,
        color: srcGroup.color || KIND_DEFAULTS.group.color,
        members: clonedMembers,
      });
      markDirty(true);
      renderInspector();
      renderPlacedList();
      renderCanvasOnly();
    });
  }
  if (btnAddNestedGroup) {
    btnAddNestedGroup.addEventListener("click", () => {
      const cur = (getActivePage().items || []).find((i) => i.id === selectedItemId);
      if (!cur || cur.kind !== "array") return;
      if (!Array.isArray(cur.members)) cur.members = [];
      const gName = (inpNewNestedGroupName?.value || "").trim() || `Group ${cur.members.length + 1}`;
      const gKind = selNewNestedGroupKind?.value || "switch";
      cur.members.push({
        id: makeItemId(),
        kind: "group",
        label: gName,
        memberKind: gKind,
        icon: KIND_DEFAULTS.group.icon,
        color: KIND_DEFAULTS.group.color,
        members: [],
      });
      if (inpNewNestedGroupName) inpNewNestedGroupName.value = "";
      markDirty(true);
      renderInspector();
      renderPlacedList();
      renderCanvasOnly();
    });
  }
  insLabel.addEventListener("input", () => updateSelectedItem({ label: insLabel.value }));
  if (insDescription) insDescription.addEventListener("input", () => updateSelectedItem({ description: insDescription.value }));
  if (insShowNodeMeta) insShowNodeMeta.addEventListener("change", () => updateSelectedItem({ showNodeMeta: insShowNodeMeta.checked }));
  insNodeSelect.addEventListener("change", () => {
    if (insNodeSelect.value !== "") {
      const idx = parseInt(insNodeSelect.value, 10);
      insNodeIndex.value = idx;
      updateSelectedItem({ nodeIndex: idx }, true);
    }
  });
  insNodeIndex.addEventListener("input", () => {
    const idx = parseInt(insNodeIndex.value, 10);
    if (!isNaN(idx)) {
      populateNodeVarsDatalist(idx);
      const activePage = getActivePage();
      const item = (activePage.items || []).find((i) => i.id === selectedItemId);
      if (item) {
        item.nodeIndex = idx;
        for (const opt of insNodeSelect.options) {
          opt.selected = opt.value !== "" && Number(opt.value) === idx;
        }
        populateSourceSelectForItem(item);
        markDirty(true);
        renderPlacedList();
        renderCanvasOnly();
      }
    }
  });
  if (insSourceSelect) {
    insSourceSelect.addEventListener("change", () => {
      const val = insSourceSelect.value || "";
      const activePage = getActivePage();
      const item = (activePage.items || []).find((i) => i.id === selectedItemId);
      if (!item || !val) return;
      const node = liveStore.getNode(item.nodeIndex);
      if (!node) return;

      const colon = val.indexOf(":");
      if (colon < 0) return;
      const kindKey = val.slice(0, colon);
      const idx = parseInt(val.slice(colon + 1), 10);
      if (isNaN(idx)) return;

      const curLabel = String(item.label ?? "");
      const defLabel = defaultLabelForKind(item.kind);
      const canAutoLabel = curLabel === defLabel || (item._autoSourceLabel && curLabel === item._autoSourceLabel);

      if (kindKey === "sen") {
        const sensors = (Array.isArray(node.sensors) ? node.sensors : []).filter((s) => s.senType !== "signal");
        const s = sensors[idx];
        if (!s) return;
        const lowerName = (s.name || "").toLowerCase();
        const patch = {
          readingVar: s.readings || "",
          forceVar: "",
        };
        if (canAutoLabel && s.name) {
          patch.label = s.name;
          patch._autoSourceLabel = s.name;
        }
        if (!item.unit) {
          if (lowerName.includes("temp")) patch.unit = "°C";
          else if (lowerName.includes("moist") || lowerName.includes("hum")) patch.unit = "%";
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "sig") {
        const signals = (Array.isArray(node.sensors) ? node.sensors : []).filter((s) => s.senType === "signal");
        const s = signals[idx];
        if (!s) return;
        const patch = {
          readingVar: s.readings || "",
          forceVar: "",
        };
        if (canAutoLabel && s.name) {
          patch.label = s.name;
          patch._autoSourceLabel = s.name;
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "sw") {
        const switches = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "switch");
        const el = switches[idx];
        if (!el) return;
        const patch = {
          readingVar: el.value || "",
          forceVar: el.force || "",
          elementType: "switch",
        };
        if (canAutoLabel && el.name) {
          patch.label = el.name;
          patch._autoSourceLabel = el.name;
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "trg") {
        const triggers = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "trigger");
        const el = triggers[idx];
        if (!el) return;
        const patch = {
          readingVar: el.value || "",
          forceVar: el.force || "",
          elementType: "trigger",
        };
        if (canAutoLabel && el.name) {
          patch.label = el.name;
          patch._autoSourceLabel = el.name;
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "lst") {
        const lists = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType === "list");
        const el = lists[idx];
        if (!el) return;
        const patch = {
          readingVar: el.state || "",
          forceVar: el.force || "",
          elementType: "list",
        };
        if (canAutoLabel && el.name) {
          patch.label = el.name;
          patch._autoSourceLabel = el.name;
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "el") {
        const others = (Array.isArray(node.elements) ? node.elements : []).filter((e) => e.elType !== "switch");
        const el = others[idx];
        if (!el) return;
        const readVar = el.elType === "list" ? (el.state || "") : (el.value || "");
        const patch = {
          readingVar: readVar,
          forceVar: el.force || "",
          elementType: el.elType || "",
        };
        if (canAutoLabel && el.name) {
          patch.label = el.name;
          patch._autoSourceLabel = el.name;
        }
        updateSelectedItem(patch, true);
      } else if (kindKey === "var") {
        const vars = (Array.isArray(node.variables) ? node.variables : []).filter((v) => v.type !== "array");
        const v = vars[idx];
        if (!v) return;
        const patch = {
          readingVar: v.name || "",
        };
        if (canAutoLabel && v.name) {
          patch.label = v.name;
          patch._autoSourceLabel = v.name;
        }
        updateSelectedItem(patch, true);
      }
    });
  }
  insReadingVar.addEventListener("input", () => updateSelectedItem({ readingVar: insReadingVar.value.trim() }));
  insForceVar.addEventListener("input", () => updateSelectedItem({ forceVar: insForceVar.value.trim() }));
  insOnValue.addEventListener("input", () => updateSelectedItem({ onValue: insOnValue.value }));
  insOffValue.addEventListener("input", () => updateSelectedItem({ offValue: insOffValue.value }));
  insUnit.addEventListener("input", () => updateSelectedItem({ unit: insUnit.value }));
  insSize.addEventListener("change", () => updateSelectedItem({ size: insSize.value }));
  insWritable.addEventListener("change", () => updateSelectedItem({ writable: insWritable.checked }));
  insIcon.addEventListener("input", () => updateSelectedItem({ icon: insIcon.value }));
  insColor.addEventListener("input", () => updateSelectedItem({ color: insColor.value }));
  insX.addEventListener("input", () => {
    const v = parseFloat(insX.value);
    if (!isNaN(v)) updateSelectedItem({ x: Math.max(0, Math.min(100, v)) });
  });
  insY.addEventListener("input", () => {
    const v = parseFloat(insY.value);
    if (!isNaN(v)) updateSelectedItem({ y: Math.max(0, Math.min(100, v)) });
  });

  document.querySelectorAll("[data-icon-pick]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const ico = btn.getAttribute("data-icon-pick");
      insIcon.value = ico;
      updateSelectedItem({ icon: ico });
    });
  });

  btnDuplicateItem.addEventListener("click", () => {
    const activePage = getActivePage();
    const item = (activePage.items || []).find((i) => i.id === selectedItemId);
    if (!item) return;
    const copy = {
      ...JSON.parse(JSON.stringify(item)),
      id: makeItemId(),
      x: Math.min(95, Number(item.x || 50) + 4),
      y: Math.min(95, Number(item.y || 50) + 4),
    };
    activePage.items.push(copy);
    selectedItemId = copy.id;
    markDirty(true);
    renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  });

  btnDeleteItem.addEventListener("click", () => {
    if (!selectedItemId) return;
    const activePage = getActivePage();
    activePage.items = (activePage.items || []).filter((i) => i.id !== selectedItemId);
    currentWidget.items = currentWidget.pages[0].items;
    selectedItemId = activePage.items[0]?.id || null;
    markDirty(true);
    renderInspector();
    renderPlacedList();
    renderCanvasOnly();
  });

  (async function init() {
    await liveStore.start();
    await fetchWidgetsAndInit();
    renderScriptBrowser();
    updateMqttUi();
  })();
})();
