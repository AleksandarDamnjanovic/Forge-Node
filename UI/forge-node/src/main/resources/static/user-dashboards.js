(function () {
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

  function slugify(raw) {
    return String(raw || "")
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9_-]+/g, "-")
      .replace(/^-+|-+$/g, "")
      .slice(0, 64);
  }

  const state = {
    dashboards: [],
    delegates: [],
    viz2dWidgets: [],
    images: [],
    viz2dImages: [],
    scriptElements: [],
    analyticsCatalog: { adminUsername: "admin", users: [], targets: [], elements: [] },
    activeId: null,
    draft: null,
    slugTouched: false,
    editingWidgetIdx: -1,
    dragWidgetIdx: -1,
    pendingUploadTargetSelectId: null,
    pendingUploadForBackground: false,
  };

  const WIDGET_META = {
    delegate: { icon: "🎛️", label: "Delegate Panel", defaultSpan: 6 },
    viz2d: { icon: "🖼️", label: "2D Visual", defaultSpan: 6 },
    nodemap: { icon: "🕸️", label: "Node Map", defaultSpan: 12 },
    analytics: { icon: "📈", label: "Analytics Plot", defaultSpan: 6 },
    analytics_table: { icon: "📋", label: "Analytic Table", defaultSpan: 12 },
    system_resources: { icon: "🖥️", label: "System Resources", defaultSpan: 6 },
    single_element: { icon: "🧩", label: "Single Element", defaultSpan: 2 },
    clock: { icon: "🕒", label: "Clock", defaultSpan: 4 },
    image: { icon: "📷", label: "Image", defaultSpan: 6 },
  };

  function defaultAnalyticsPlot(trackMode = "user") {
    return {
      title: "",
      trackMode,
      subject: "",
      isAdminFilter: false,
      ipAddress: "",
      elementFilter: "",
      elementFilters: [],
      elementLabels: {},
      elementRates: {},
      calcMode: "cumulative_total",
      calcUnit: "kWh",
      xAxisTitle: "",
      yAxisTitle: "",
      targetFilter: "",
      chartType: trackMode === "element" ? "step" : "bar",
      window: "24h",
      bucket: "auto",
      category: "",
      plotGroupBy: "auto",
      plotMetric: "count",
      showPoints: true,
      curveStyle: "auto",
      strokeWidth: 2.2,
      barOrientation: "auto",
      barMode: "stacked",
      showValues: false,
      legendPosition: "auto",
      theme: "ggplot2",
    };
  }

  function defaultWidgetConfig(type) {
    if (type === "delegate") {
      const firstDel = state.delegates[0];
      return { delegateIndex: firstDel ? firstDel.index : -1, compact: false };
    }
    if (type === "viz2d") {
      const firstViz = state.viz2dWidgets[0];
      return { vizWidgetId: firstViz ? firstViz.id : "" };
    }
    if (type === "nodemap") {
      return { interactive: false, showLegend: true };
    }
    if (type === "analytics") {
      const base = defaultAnalyticsPlot("user");
      return Object.assign({}, base, {
        autoRefresh: true,
        plotsLayout: "stack",
        plots: [defaultAnalyticsPlot("user")],
      });
    }
    if (type === "analytics_table") {
      return {
        tableMode: "user_activity",
        window: "24h",
        userFilter: "",
        isAdminFilter: false,
        ipAddress: "",
        targetFilter: "",
        activityScope: "all",
        elementKind: "all",
        elementFilter: "",
        category: "",
        search: "",
        rowLimit: 25,
        autoRefresh: true,
        showIpColumn: false,
        showSearch: true,
        compactRows: false,
      };
    }
    if (type === "system_resources") {
      return {
        showCpu: true,
        showRam: true,
        showDisk: true,
        showNetwork: true,
        showNetworkBreakdown: true,
        alwaysShowNetworkTable: false,
        showSparkDetails: true,
        layout: "cards",
        refreshIntervalSec: 3,
        autoRefresh: true,
      };
    }
    if (type === "single_element") {
      const firstEl = state.scriptElements[0];
      return firstEl
        ? {
            nodeIndex: Number(firstEl.nodeIndex) || 0,
            elementKind: firstEl.elementKind || "switch",
            readingVar: firstEl.readingVar || "",
            forceVar: firstEl.forceVar || "",
            label: firstEl.label || "",
            unit: "",
            onValue: "1",
            offValue: "0",
          }
        : {
            nodeIndex: 0,
            elementKind: "switch",
            readingVar: "",
            forceVar: "",
            label: "",
            unit: "",
            onValue: "1",
            offValue: "0",
          };
    }
    if (type === "clock") {
      return { clockStyle: "digital", format24h: true, showSeconds: true, showDate: true, timeZone: "" };
    }
    return {
      imageSource: "ud",
      filename: state.images[0] ? state.images[0].filename : "",
      fit: "cover",
      imageRole: "custom",
      imageWidthPx: 0,
      imageHeightPx: 180,
      caption: "",
    };
  }

  const BRIGHT_DEFAULT_GRADIENTS = [
    "linear-gradient(135deg, #f1f5f9 0%, #e9eff7 52%, #eef2ff 100%)",
    "linear-gradient(135deg, #e0f2fe 0%, #f0f9ff 50%, #e0e7ff 100%)",
    "linear-gradient(135deg, #dcfce7 0%, #ecfeff 55%, #f0fdf4 100%)",
    "linear-gradient(135deg, #ffedd5 0%, #fef3c7 50%, #fce7f3 100%)",
    "linear-gradient(135deg, #f3e8ff 0%, #eef2ff 55%, #e0f2fe 100%)",
    "linear-gradient(135deg, #cffafe 0%, #e0f2fe 50%, #f8fafc 100%)",
    "linear-gradient(135deg, #ffe4e6 0%, #fce7f3 50%, #f5f3ff 100%)",
    "linear-gradient(135deg, #fef9c3 0%, #fef3c7 50%, #ecfccb 100%)",
    "linear-gradient(135deg, #f8fafc 0%, #e2e8f0 55%, #eef2ff 100%)",
    "linear-gradient(135deg, #d1fae5 0%, #e0f2fe 50%, #fef9c3 100%)",
  ];

  const STYLE_PRESETS = {
    light: {
      label: "Clean Frost Light",
      accentColor: "#2f81f7",
      bgType: "gradient",
      bgColor: "#f1f5f9",
      bgGradient: BRIGHT_DEFAULT_GRADIENTS[0],
      bgOverlayOpacity: 0.0,
      cardBgOpacity: 0.96,
    },
    cyber_dark: {
      label: "Cyber Glass Dark",
      accentColor: "#38bdf8",
      bgType: "gradient",
      bgColor: "#060b16",
      bgGradient: "linear-gradient(135deg, #060b16 0%, #0d162c 55%, #111c36 100%)",
      bgOverlayOpacity: 0.15,
      cardBgOpacity: 0.78,
    },
    obsidian: {
      label: "Obsidian HUD Dark",
      accentColor: "#22d3ee",
      bgType: "gradient",
      bgColor: "#050a14",
      bgGradient: "linear-gradient(135deg, #050a14 0%, #0a1526 50%, #0d1e30 100%)",
      bgOverlayOpacity: 0.15,
      cardBgOpacity: 0.84,
    },
    cobalt: {
      label: "Deep Cobalt Glow",
      accentColor: "#60a5fa",
      bgType: "gradient",
      bgColor: "#070d1b",
      bgGradient: "linear-gradient(135deg, #070d1b 0%, #0d1b38 50%, #10244a 100%)",
      bgOverlayOpacity: 0.15,
      cardBgOpacity: 0.78,
    },
    slate: {
      label: "Slate Charcoal",
      accentColor: "#38bdf8",
      bgType: "gradient",
      bgColor: "#0f172a",
      bgGradient: "linear-gradient(135deg, #0f172a 0%, #1e293b 100%)",
      bgOverlayOpacity: 0.15,
      cardBgOpacity: 0.88,
    },
  };

  function normalizeStyleKey(raw) {
    const k = String(raw || "light").toLowerCase();
    if (k === "dark") return "cyber_dark";
    if (k === "midnight") return "cobalt";
    return STYLE_PRESETS[k] ? k : "light";
  }

  function applyStylePresetToDraft(styleKey) {
    if (!state.draft) return;
    const key = normalizeStyleKey(styleKey);
    const p = STYLE_PRESETS[key] || STYLE_PRESETS.light;
    const t = state.draft.theme || (state.draft.theme = {});
    t.mode = key;
    t.accentColor = p.accentColor;
    t.bgType = p.bgType;
    t.bgColor = p.bgColor;
    t.bgGradient = p.bgGradient;
    t.bgOverlayOpacity = p.bgOverlayOpacity;
    t.cardBgOpacity = p.cardBgOpacity;
  }

  async function loadStudioData() {
    const res = await fetch("/api/user-dashboards", { cache: "no-store" });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      throw new Error(data.error || "Failed to load dashboards");
    }
    state.dashboards = data.dashboards || [];
    state.delegates = data.delegates || [];
    state.viz2dWidgets = data.viz2dWidgets || [];
    state.images = data.images || [];
    state.viz2dImages = data.viz2dImages || [];
    state.scriptElements = data.scriptElements || [];
    state.analyticsCatalog = data.analyticsCatalog || { adminUsername: "admin", users: [], targets: [], elements: [] };
  }

  function renderDashboardList() {
    document.getElementById("dashCount").textContent = state.dashboards.length;
    const host = document.getElementById("dashList");
    if (state.dashboards.length === 0) {
      host.innerHTML = `<div class="empty-state" style="padding:14px;font-size:12px;">No user dashboards yet.</div>`;
      return;
    }
    host.innerHTML = state.dashboards
      .map((d) => {
        const active = d.id === state.activeId ? " active" : "";
        const lockText = d.requiresAuth ? `🔒 ${esc(d.username)}` : "🌐 Anonymous";
        return `
          <div class="ud-dash-item${active}" data-id="${esc(d.id)}">
            <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;">
              <strong style="font-size:13.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(d.title || d.slug)}</strong>
              <span class="node-idx-badge">${(d.widgets || []).length}w</span>
            </div>
            <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;font-size:11px;color:var(--text-muted);">
              <code>${esc(d.url)}</code>
              <span>${lockText}</span>
            </div>
          </div>
        `;
      })
      .join("");

    host.querySelectorAll(".ud-dash-item").forEach((el) => {
      el.addEventListener("click", () => selectDashboard(el.dataset.id));
    });
  }

  function selectDashboard(id) {
    const found = state.dashboards.find((d) => d.id === id);
    if (!found) {
      state.activeId = null;
      state.draft = null;
      document.getElementById("emptyStudioBanner").classList.remove("hidden");
      document.getElementById("editorContainer").classList.add("hidden");
      renderDashboardList();
      return;
    }
    state.activeId = found.id;
    state.draft = JSON.parse(JSON.stringify(found));
    state.draft.password = "";
    state.draft.clearCredentials = false;
    state.draft.users = Array.isArray(state.draft.users)
      ? state.draft.users.map((u) => ({ username: u.username || "", password: "", hasPassword: Boolean(u.hasPassword) }))
      : [];
    state.slugTouched = true;
    document.getElementById("emptyStudioBanner").classList.add("hidden");
    document.getElementById("editorContainer").classList.remove("hidden");
    renderDashboardList();
    syncFormFromDraft();
    renderLayoutPreview();
  }

  function startNewDashboard() {
    const n = state.dashboards.length + 1;
    const slug = `user${n}`;
    state.activeId = null;
    state.slugTouched = false;
    state.draft = {
      id: "",
      slug,
      title: `User ${n} Dashboard`,
      subtitle: "",
      username: "",
      password: "",
      hasPassword: false,
      users: [],
      requiresAuth: false,
      clearCredentials: false,
      theme: {
        mode: "light",
        accentColor: "#2f81f7",
        bgType: "gradient",
        bgColor: "#f1f5f9",
        bgGradient: BRIGHT_DEFAULT_GRADIENTS[(n - 1) % BRIGHT_DEFAULT_GRADIENTS.length],
        bgImage: "",
        bgImageSource: "ud",
        bgOverlayOpacity: 0.0,
        cardBgOpacity: 0.96,
        cardRadius: 14,
        showHeader: true,
        avatarImage: "",
        fontFamily: "system",
        fontSizePx: 14,
        fontColor: "",
        showBannerClock: false,
        bannerClockStyle: "digital",
        bannerClock24h: true,
        bannerClockSeconds: true,
        bannerClockDate: true,
        bannerClockTz: "",
        showAiAssistant: false,
        aiAllowControl: true,
      },
      widgets: [],
    };
    document.getElementById("emptyStudioBanner").classList.add("hidden");
    document.getElementById("editorContainer").classList.remove("hidden");
    renderDashboardList();
    syncFormFromDraft();
    renderLayoutPreview();
  }

  function renderDashExtraUsers() {
    const host = document.getElementById("dashExtraUsersList");
    if (!host || !state.draft) return;
    const users = Array.isArray(state.draft.users) ? state.draft.users : [];
    if (users.length === 0) {
      host.innerHTML = `<div style="font-size:11.5px;color:var(--text-muted);">No additional users.</div>`;
      return;
    }
    host.innerHTML = users
      .map((u, idx) => `
        <div style="display:grid;grid-template-columns:1fr 1fr auto;gap:6px;align-items:center;">
          <input type="text" class="input input-sm inp-ud-eu-name" data-idx="${idx}" value="${esc(u.username || "")}" placeholder="Username" autocomplete="off" />
          <input type="password" class="input input-sm inp-ud-eu-pass" data-idx="${idx}" value="${esc(u.password || "")}" placeholder="${u.hasPassword ? "Leave blank to keep current" : "Password"}" autocomplete="new-password" />
          <button type="button" class="btn btn-xs btn-danger btn-ud-eu-rm" data-idx="${idx}">✕</button>
        </div>
      `)
      .join("");
    host.querySelectorAll(".inp-ud-eu-name").forEach((inp) => {
      inp.addEventListener("input", () => {
        const i = Number(inp.dataset.idx);
        if (state.draft?.users?.[i]) state.draft.users[i].username = inp.value.trim();
      });
    });
    host.querySelectorAll(".inp-ud-eu-pass").forEach((inp) => {
      inp.addEventListener("input", () => {
        const i = Number(inp.dataset.idx);
        if (state.draft?.users?.[i]) state.draft.users[i].password = inp.value;
      });
    });
    host.querySelectorAll(".btn-ud-eu-rm").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.draft?.users?.splice(Number(btn.dataset.idx), 1);
        renderDashExtraUsers();
      });
    });
  }

  function populateImageSelect(selectId, currentVal) {
    const sel = document.getElementById(selectId);
    if (!sel) return;
    sel.innerHTML = [`<option value="">— None —</option>`]
      .concat(state.images.map((im) => `<option value="${esc(im.filename)}">${esc(im.filename)}</option>`))
      .join("");
    sel.value = currentVal || "";
  }

  function updateBgSummaryLabel() {
    const el = document.getElementById("lblBgSummary");
    if (!el || !state.draft) return;
    const t = state.draft.theme || {};
    const styleKey = normalizeStyleKey(t.mode);
    const styleLabel = STYLE_PRESETS[styleKey]?.label || styleKey;
    const bgType = t.bgType || "gradient";
    if (bgType === "image" && t.bgImage) {
      const srcTxt = t.bgImageSource === "viz2d" ? "Imported 2D Image" : "Uploaded Image";
      el.textContent = `${styleLabel} · ${srcTxt} (${t.bgImage})`;
    } else if (bgType === "solid") {
      el.textContent = `${styleLabel} · Solid Color (${t.bgColor || "#f1f5f9"})`;
    } else {
      el.textContent = `${styleLabel} · Gradient`;
    }
  }

  function renderBgPickerModal() {
    if (!state.draft) return;
    const t = state.draft.theme || {};
    const bgType = t.bgType || "gradient";
    document.getElementById("inpBgGradient").value = t.bgGradient || BRIGHT_DEFAULT_GRADIENTS[0];
    document.getElementById("inpBgColor").value = t.bgColor || "#eef3fb";

    document.querySelectorAll("#bgGradientGrid .ud-grad-chip").forEach((chip) => {
      chip.classList.toggle("active", bgType === "gradient" && chip.dataset.grad === t.bgGradient);
    });

    const grid = document.getElementById("bgImageThumbGrid");
    if (!grid) return;
    const allImgs = [
      ...state.images.map((im) => ({ filename: im.filename, source: "ud", url: im.url, badge: "Dashboard Image" })),
      ...state.viz2dImages.map((im) => ({ filename: im.filename, source: "viz2d", url: im.url, badge: "2D Imported" })),
    ];
    if (allImgs.length === 0) {
      grid.innerHTML = `<div style="grid-column:1/-1;font-size:12px;color:var(--text-muted);padding:14px;text-align:center;border:1px dashed var(--border);border-radius:8px;">No uploaded or imported images yet. Click <strong>⬆ Import / Upload Image</strong> above to add one.</div>`;
      return;
    }
    const curSrc = t.bgImageSource === "viz2d" ? "viz2d" : "ud";
    grid.innerHTML = allImgs
      .map((im) => {
        const isActive = bgType === "image" && t.bgImage === im.filename && curSrc === im.source;
        return `
          <div class="ud-bg-img-card${isActive ? " active" : ""}" data-fn="${esc(im.filename)}" data-src="${esc(im.source)}">
            <img src="${esc(im.url)}" alt="${esc(im.filename)}" />
            <div style="font-size:11px;font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;" title="${esc(im.filename)}">${esc(im.filename)}</div>
            <div style="font-size:10px;color:var(--text-muted);">${esc(im.badge)}</div>
          </div>
        `;
      })
      .join("");

    grid.querySelectorAll(".ud-bg-img-card").forEach((card) => {
      card.addEventListener("click", () => {
        if (!state.draft) return;
        state.draft.theme.bgType = "image";
        state.draft.theme.bgImage = card.dataset.fn;
        state.draft.theme.bgImageSource = card.dataset.src === "viz2d" ? "viz2d" : "ud";
        updateBgSummaryLabel();
        renderBgPickerModal();
        renderLayoutPreview();
      });
    });
  }

  function openBgPickerModal() {
    if (!state.draft) return;
    renderBgPickerModal();
    document.getElementById("bgPickerModal").classList.remove("hidden");
  }

  function syncFormFromDraft() {
    const d = state.draft;
    if (!d) return;
    const t = d.theme || {};
    document.getElementById("editorHeading").textContent = d.title || "User Dashboard";
    const urlPath = `/u/${d.slug || "user"}`;
    document.getElementById("lblLiveUrl").textContent = urlPath;
    document.getElementById("lnkOpenLive").href = urlPath;

    const hasUser = Boolean((d.username || "").trim());
    const extraCount = (d.users || []).filter((u) => (u.username || "").trim() && ((u.password || "").trim() || u.hasPassword)).length;
    const authProtected = (hasUser && (Boolean((d.password || "").trim()) || Boolean(d.hasPassword))) || extraCount > 0;
    const totalAuthUsers = (hasUser && (Boolean((d.password || "").trim()) || Boolean(d.hasPassword)) ? 1 : 0) + extraCount;
    const pill = document.getElementById("lblAuthStatusPill");
    pill.textContent = authProtected ? `🔒 Protected (${totalAuthUsers} user${totalAuthUsers > 1 ? "s" : ""})` : "🌐 Anonymous Access";
    renderDashExtraUsers();

    document.getElementById("inpDashTitle").value = d.title || "";
    document.getElementById("inpDashSubtitle").value = d.subtitle || "";
    document.getElementById("inpDashSlug").value = d.slug || "";
    document.getElementById("inpDashUsername").value = d.username || "";
    document.getElementById("inpDashPassword").value = d.password || "";
    document.getElementById("lblPassHint").textContent = d.hasPassword ? "(leave blank to keep current)" : "";

    const styleKey = normalizeStyleKey(t.mode);
    document.getElementById("selThemeMode").value = styleKey;
    document.querySelectorAll("#stylePresetGrid .ud-style-card").forEach((c) => {
      c.classList.toggle("active", c.dataset.style === styleKey);
    });
    document.getElementById("inpAccentColor").value = t.accentColor || "#2f81f7";
    document.getElementById("inpBgColor").value = t.bgColor || "#f1f5f9";
    document.getElementById("inpBgGradient").value = t.bgGradient || BRIGHT_DEFAULT_GRADIENTS[0];

    populateImageSelect("selAvatarImage", t.avatarImage);

    const rawOv = t.bgOverlayOpacity !== undefined && t.bgOverlayOpacity !== null ? Number(t.bgOverlayOpacity) : 0;
    const ovPct = Math.round(rawOv * 100);
    document.getElementById("rngBgOverlay").value = ovPct;
    document.getElementById("lblBgOverlayVal").textContent = `${ovPct}%`;

    const cardPct = Math.round((t.cardBgOpacity !== undefined ? Number(t.cardBgOpacity) : 0.92) * 100);
    document.getElementById("rngCardOpacity").value = cardPct;
    document.getElementById("lblCardOpacityVal").textContent = `${cardPct}%`;

    const rad = t.cardRadius !== undefined ? Number(t.cardRadius) : 14;
    document.getElementById("rngCardRadius").value = rad;
    document.getElementById("lblCardRadiusVal").textContent = `${rad}px`;

    document.getElementById("chkShowHeader").checked = t.showHeader !== false;

    const showClk = Boolean(t.showBannerClock);
    document.getElementById("chkShowBannerClock").checked = showClk;
    document.getElementById("bannerClockConfigBox").classList.toggle("hidden", !showClk);
    document.getElementById("selBannerClock24h").value = t.bannerClock24h === false ? "false" : "true";
    document.getElementById("selBannerClockStyle").value = t.bannerClockStyle || "digital";
    document.getElementById("inpBannerClockTz").value = t.bannerClockTz || "";
    document.getElementById("chkBannerClockSec").checked = t.bannerClockSeconds !== false;
    document.getElementById("chkBannerClockDate").checked = t.bannerClockDate !== false;

    const showAi = Boolean(t.showAiAssistant);
    document.getElementById("chkShowAiAssistant").checked = showAi;
    document.getElementById("aiPermissionBox")?.classList.toggle("hidden", !showAi);
    const chkAiCtrl = document.getElementById("chkAiAllowControl");
    if (chkAiCtrl) chkAiCtrl.checked = t.aiAllowControl !== false;

    document.getElementById("selFontFamily").value = t.fontFamily || "system";
    const fSize = Number(t.fontSizePx) > 0 ? Number(t.fontSizePx) : 14;
    document.getElementById("rngFontSizePx").value = fSize;
    document.getElementById("lblFontSizeVal").textContent = `${fSize}px`;
    const fCol = t.fontColor || "";
    document.getElementById("inpFontColor").value = fCol || ((t.mode || "light") === "light" ? "#151b26" : "#e6edf3");
    document.getElementById("lblFontColorVal").textContent = fCol ? fCol.toUpperCase() : "Auto (Theme)";

    updateBgSummaryLabel();
  }

  function describeWidgetSummary(w) {
    const cfg = w.config || {};
    if (w.type === "delegate") {
      const del = state.delegates.find((d) => Number(d.index) === Number(cfg.delegateIndex));
      return del ? `Delegate #${del.index}: ${del.name} (${(del.items || []).length} items)` : "Select a DELEGATE node";
    }
    if (w.type === "viz2d") {
      const vw = state.viz2dWidgets.find((v) => v.id === cfg.vizWidgetId);
      return vw ? `2D Visual: ${vw.name}` : "Select a saved 2D Visual";
    }
    if (w.type === "nodemap") {
      return `Live Node Map (${cfg.interactive ? "Interactive" : "Overview"})`;
    }
    if (w.type === "analytics") {
      const plots = Array.isArray(cfg.plots) && cfg.plots.length > 0 ? cfg.plots : [cfg];
      if (plots.length > 1) {
        const layLbl = cfg.plotsLayout === "grid" ? "Side-by-Side" : "Stacked";
        const types = plots.map((p) => (p.chartType || "bar").toUpperCase()).join(" + ");
        return `${plots.length} Plots (${layLbl}) · ${types}`;
      }
      const p0 = plots[0] || cfg;
      const mode = p0.trackMode || (p0.chartRole === "elements" ? "element" : "user");
      let scopeDesc = "System";
      if (mode === "user") {
        scopeDesc = p0.subject ? `User: ${p0.subject}` : "All Users";
      } else if (mode === "element" || mode === "calculated") {
        const elList = Array.isArray(p0.elementFilters) && p0.elementFilters.length > 0
          ? p0.elementFilters
          : (p0.elementFilter ? [p0.elementFilter] : []);
        const prefix = mode === "calculated"
          ? `Calc${p0.calcUnit ? ` (${p0.calcUnit})` : ""}`
          : "Element";
        scopeDesc = elList.length === 1
          ? `${prefix}: ${elList[0]}`
          : (elList.length > 1 ? `${prefix}: ${elList.length} Elements` : `${prefix}: All Elements`);
      } else if (mode === "target") {
        const tgt = (state.analyticsCatalog?.targets || []).find((t) => t.value === p0.targetFilter);
        scopeDesc = tgt ? tgt.label : (p0.targetFilter || "Select target");
      }
      return `${scopeDesc} · ${(p0.chartType || "bar").toUpperCase()} · ${p0.window || "24h"}`;
    }
    if (w.type === "analytics_table") {
      const m = cfg.tableMode || "user_activity";
      const modeLbl = m === "delegate_logins"
        ? "Delegate Activations & Logins"
        : m === "element_changes"
          ? `Element Changes (${cfg.elementFilter || (cfg.elementKind && cfg.elementKind !== "all" ? cfg.elementKind : "All")})`
          : m === "system_events"
            ? `System Events${cfg.category ? ` (${cfg.category})` : ""}`
            : `User Activity${cfg.userFilter ? `: ${cfg.userFilter}` : ""}`;
      return `${modeLbl} · ${cfg.rowLimit || 25} rows · ${cfg.window || "24h"}`;
    }
    if (w.type === "system_resources") {
      const parts = [];
      if (cfg.showCpu !== false) parts.push("CPU");
      if (cfg.showRam !== false) parts.push("RAM");
      if (cfg.showDisk !== false) parts.push("Disk");
      if (cfg.showNetwork !== false) parts.push("Network");
      const list = parts.length ? parts.join(" · ") : "CPU · RAM · Disk · Network";
      return `Spark ${list} · ${cfg.autoRefresh !== false ? `${cfg.refreshIntervalSec || 3}s live` : "manual"}`;
    }
    if (w.type === "single_element") {
      const kind = String(cfg.elementKind || "switch").toUpperCase();
      const lbl = cfg.label || cfg.readingVar || "Select element";
      return cfg.nodeIndex ? `Node #${cfg.nodeIndex} · ${kind} · ${lbl}` : "Select a script element";
    }
    if (w.type === "clock") {
      return `Clock (${cfg.clockStyle || "digital"}, ${cfg.format24h !== false ? "24h" : "12h"})`;
    }
    if (w.type === "image") {
      if (!cfg.filename) return "No image selected";
      const hStr = Number(cfg.imageHeightPx) > 0 ? `${cfg.imageHeightPx}px` : "Auto";
      const wStr = Number(cfg.imageWidthPx) > 0 ? `${cfg.imageWidthPx}px` : "100%";
      return `${cfg.imageRole === "photo" ? "photo" : "image"} (${wStr} × ${hStr}): ${cfg.filename}`;
    }
    return "";
  }

  function computeGridRows(widgets) {
    const rows = [];
    let cur = { rowIndex: 0, usedCols: 0, items: [] };
    (widgets || []).forEach((w, idx) => {
      const span = Math.max(1, Math.min(12, Number(w?.colSpan) || 6));
      const startsNew = cur.items.length > 0 && (Boolean(w?.newRow) || cur.usedCols + span > 12);
      if (startsNew) {
        rows.push(cur);
        cur = { rowIndex: rows.length, usedCols: 0, items: [] };
      }
      cur.items.push({ idx, span, startCol: cur.usedCols + 1 });
      cur.usedCols += span;
    });
    if (cur.items.length > 0) rows.push(cur);
    return rows;
  }

  function canPlaceWidgetInRow(widgets, row, fromIdx) {
    if (!Array.isArray(widgets) || !row || !row.items?.length) return false;
    if (fromIdx < 0 || fromIdx >= widgets.length) return false;
    const fromSpan = Math.max(1, Math.min(12, Number(widgets[fromIdx]?.colSpan) || 6));
    const alreadyInRow = row.items.some((it) => it.idx === fromIdx);
    const isLastInRow = row.items[row.items.length - 1]?.idx === fromIdx;
    const effectiveUsed = alreadyInRow ? (row.usedCols - fromSpan) : row.usedCols;
    return !isLastInRow && (effectiveUsed + fromSpan <= 12);
  }

  function moveWidgetToIndex(widgets, fromIdx, insertIdx) {
    if (!Array.isArray(widgets) || fromIdx < 0 || fromIdx >= widgets.length) return false;
    let targetIdx = Math.max(0, Math.min(widgets.length, insertIdx));
    const [moved] = widgets.splice(fromIdx, 1);
    if (fromIdx < targetIdx) targetIdx -= 1;
    moved.newRow = false;
    widgets.splice(targetIdx, 0, moved);
    return true;
  }

  function renderLayoutPreview() {
    const d = state.draft;
    const host = document.getElementById("layoutGridPreview");
    if (!d || !host) return;
    const t = d.theme || {};
    if ((t.bgType || "gradient") === "gradient") {
      host.style.background = t.bgGradient || BRIGHT_DEFAULT_GRADIENTS[0];
      host.style.backgroundImage = t.bgGradient || BRIGHT_DEFAULT_GRADIENTS[0];
    } else if (t.bgType === "image" && t.bgImage) {
      const bgUrl = t.bgImageSource === "viz2d"
        ? `/api/visualizations/2d/images/${encodeURIComponent(t.bgImage)}`
        : `/api/user-dashboards/images/${encodeURIComponent(t.bgImage)}`;
      host.style.background = `#eef3fb url("${bgUrl}") center / cover no-repeat`;
    } else {
      host.style.background = t.bgColor || "#eef3fb";
    }

    host.classList.remove("is-dragging-widget");
    const widgets = d.widgets || [];
    if (widgets.length === 0) {
      host._udGridRows = [];
      host.innerHTML = `<div style="grid-column:1 / -1;text-align:center;color:var(--text-muted);padding:34px 12px;font-size:13px;">No widgets added yet. Use the ＋ buttons above to add Delegate panels, 2D Visuals, Node Map, Analytics plots, or Analytic Tables.</div>`;
      return;
    }

    const rows = computeGridRows(widgets);
    host._udGridRows = rows;

    const tilesHtml = widgets
      .map((w, idx) => {
        const meta = WIDGET_META[w.type] || { icon: "📦", label: w.type };
        const span = Math.max(1, Math.min(12, Number(w.colSpan) || 6));
        const gridCol = w.newRow ? `1 / span ${span}` : `span ${span}`;
        const hLabel = Number(w.heightPx) > 0 ? `${w.heightPx}px` : "Auto";
        const isSingleElem = w.type === "single_element";
        const sizeBadgeHtml = isSingleElem ? "" : `<span class="ud-tile-badge">${span}/12 · ${hLabel}</span>`;
        const spanChoices = isSingleElem ? [12, 6, 4, 2] : [12, 8, 6, 4, 3];
        const tileTitle = isSingleElem
          ? (w.title || w.config?.label || w.config?.readingVar || meta.label)
          : (w.title || meta.label);
        return `
          <div class="ud-widget-tile${isSingleElem ? " is-single-elem" : ""}" draggable="true" data-idx="${idx}" style="grid-column:${gridCol};border-radius:${Number(t.cardRadius) || 12}px;">
            <div class="ud-tile-top">
              <div class="ud-tile-title-row">
                <span class="ud-drag-handle" title="Drag card to swap or move to free row space">⋮⋮</span>
                <span>${meta.icon}</span>
                <strong style="font-size:12.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(tileTitle)}</strong>
              </div>
              <div class="ud-tile-actions">
                ${sizeBadgeHtml}
                <button type="button" class="btn btn-xs btn-secondary btn-w-cfg" data-idx="${idx}" title="Configure">⚙️</button>
                <button type="button" class="btn btn-xs btn-danger btn-w-del" data-idx="${idx}" title="Remove">✕</button>
              </div>
            </div>
            <div style="font-size:11.5px;color:var(--text-muted);word-break:break-word;">
              ${esc(describeWidgetSummary(w))}
            </div>
            <div class="ud-tile-controls">
              ${spanChoices.map((p) => `<button type="button" class="ud-span-pill ${span === p ? "active" : ""}" data-idx="${idx}" data-span="${p}">${p === 12 ? "Full" : p === 8 ? "2/3" : p === 6 ? "1/2" : p === 4 ? "1/3" : p === 3 ? "1/4" : "2"}</button>`).join("")}
              <label style="display:inline-flex;align-items:center;gap:4px;font-size:11px;color:var(--text-muted);margin-left:auto;cursor:pointer;">
                <input type="checkbox" class="chk-w-newrow" data-idx="${idx}" ${w.newRow ? "checked" : ""} />
                <span>New Row</span>
              </label>
            </div>
          </div>
        `;
      })
      .join("");

    const freeSlotsHtml = rows
      .filter((r) => r.usedCols < 12 && r.items.length > 0)
      .map((r) => {
        const freeCols = 12 - r.usedCols;
        const insertIdx = r.items[r.items.length - 1].idx + 1;
        return `
          <div class="ud-grid-free-slot" data-row-idx="${r.rowIndex}" data-insert-idx="${insertIdx}" data-free-cols="${freeCols}" style="grid-column:${r.usedCols + 1} / span ${freeCols};grid-row:${r.rowIndex + 1};border-radius:${Number(t.cardRadius) || 12}px;">
            ＋ Drop here · Row ${r.rowIndex + 1} (${freeCols}/12 free)
          </div>
        `;
      })
      .join("");

    host.innerHTML = tilesHtml + freeSlotsHtml;

    const clearDragVisuals = () => {
      state.dragWidgetIdx = -1;
      host.classList.remove("is-dragging-widget");
      host.querySelectorAll(".ud-widget-tile").forEach((el) => {
        el.classList.remove("is-dragging", "is-drag-over");
      });
      host.querySelectorAll(".ud-grid-free-slot").forEach((el) => {
        el.classList.remove("is-compatible", "is-drag-over");
      });
    };

    const findCompatibleRowForY = (clientY, fromIdx) => {
      const curWidgets = state.draft?.widgets;
      const curRows = host._udGridRows || [];
      for (const r of curRows) {
        if (!canPlaceWidgetInRow(curWidgets, r, fromIdx)) continue;
        let top = Infinity;
        let bottom = -Infinity;
        for (const it of r.items) {
          const tileEl = host.querySelector(`.ud-widget-tile[data-idx="${it.idx}"]`);
          if (!tileEl) continue;
          const rect = tileEl.getBoundingClientRect();
          if (rect.top < top) top = rect.top;
          if (rect.bottom > bottom) bottom = rect.bottom;
        }
        if (clientY >= top - 6 && clientY <= bottom + 6) {
          return r;
        }
      }
      return null;
    };

    if (!host.dataset.gridDnDBound) {
      host.dataset.gridDnDBound = "1";
      host.addEventListener("dragover", (e) => {
        if (e.target !== host) return;
        const fromIdx = state.dragWidgetIdx;
        const row = findCompatibleRowForY(e.clientY, fromIdx);
        host.querySelectorAll(".ud-grid-free-slot").forEach((el) => {
          el.classList.toggle("is-drag-over", Boolean(row) && Number(el.dataset.rowIdx) === row.rowIndex);
        });
        if (!row) return;
        e.preventDefault();
        if (e.dataTransfer) e.dataTransfer.dropEffect = "move";
      });
      host.addEventListener("drop", (e) => {
        if (e.target !== host) return;
        const fromIdx = state.dragWidgetIdx >= 0
          ? state.dragWidgetIdx
          : Number(e.dataTransfer?.getData("text/plain") ?? -1);
        const row = findCompatibleRowForY(e.clientY, fromIdx);
        if (!row) {
          clearDragVisuals();
          return;
        }
        e.preventDefault();
        const insertIdx = row.items[row.items.length - 1].idx + 1;
        const moved = moveWidgetToIndex(state.draft?.widgets, fromIdx, insertIdx);
        clearDragVisuals();
        if (moved) renderLayoutPreview();
      });
    }

    host.querySelectorAll(".ud-span-pill").forEach((b) => {
      b.addEventListener("click", () => {
        const i = Number(b.dataset.idx);
        state.draft.widgets[i].colSpan = Number(b.dataset.span);
        renderLayoutPreview();
      });
    });
    host.querySelectorAll(".chk-w-newrow").forEach((c) => {
      c.addEventListener("change", () => {
        state.draft.widgets[Number(c.dataset.idx)].newRow = c.checked;
        renderLayoutPreview();
      });
    });
    host.querySelectorAll(".btn-w-del").forEach((b) => {
      b.addEventListener("click", () => {
        state.draft.widgets.splice(Number(b.dataset.idx), 1);
        renderLayoutPreview();
      });
    });
    host.querySelectorAll(".btn-w-cfg").forEach((b) => {
      b.addEventListener("click", () => openWidgetConfigModal(Number(b.dataset.idx)));
    });

    host.querySelectorAll(".ud-grid-free-slot").forEach((slot) => {
      const rIdx = Number(slot.dataset.rowIdx);
      const insertIdx = Number(slot.dataset.insertIdx);
      slot.addEventListener("dragover", (e) => {
        if (!slot.classList.contains("is-compatible")) return;
        e.preventDefault();
        if (e.dataTransfer) e.dataTransfer.dropEffect = "move";
        slot.classList.add("is-drag-over");
      });
      slot.addEventListener("dragleave", () => {
        slot.classList.remove("is-drag-over");
      });
      slot.addEventListener("drop", (e) => {
        e.preventDefault();
        e.stopPropagation();
        slot.classList.remove("is-drag-over");
        const fromIdx = state.dragWidgetIdx >= 0
          ? state.dragWidgetIdx
          : Number(e.dataTransfer?.getData("text/plain") ?? -1);
        const arr = state.draft?.widgets;
        const row = (host._udGridRows || [])[rIdx];
        if (!canPlaceWidgetInRow(arr, row, fromIdx)) {
          clearDragVisuals();
          return;
        }
        const moved = moveWidgetToIndex(arr, fromIdx, insertIdx);
        clearDragVisuals();
        if (moved) renderLayoutPreview();
      });
    });

    host.querySelectorAll(".ud-widget-tile").forEach((tile) => {
      const idx = Number(tile.dataset.idx);
      tile.addEventListener("dragstart", (e) => {
        if (e.target && e.target.closest("button, input, select, label")) {
          e.preventDefault();
          return;
        }
        state.dragWidgetIdx = idx;
        tile.classList.add("is-dragging");
        if (e.dataTransfer) {
          e.dataTransfer.effectAllowed = "move";
          e.dataTransfer.setData("text/plain", String(idx));
        }
        requestAnimationFrame(() => {
          if (state.dragWidgetIdx !== idx) return;
          host.classList.add("is-dragging-widget");
          const curWidgets = state.draft?.widgets;
          host.querySelectorAll(".ud-grid-free-slot").forEach((slot) => {
            const r = rows[Number(slot.dataset.rowIdx)];
            slot.classList.toggle("is-compatible", canPlaceWidgetInRow(curWidgets, r, idx));
          });
        });
      });
      tile.addEventListener("dragover", (e) => {
        if (state.dragWidgetIdx < 0 || state.dragWidgetIdx === idx) return;
        e.preventDefault();
        if (e.dataTransfer) e.dataTransfer.dropEffect = "move";
        tile.classList.add("is-drag-over");
      });
      tile.addEventListener("dragleave", (e) => {
        if (!tile.contains(e.relatedTarget)) {
          tile.classList.remove("is-drag-over");
        }
      });
      tile.addEventListener("drop", (e) => {
        e.preventDefault();
        e.stopPropagation();
        tile.classList.remove("is-drag-over");
        const fromIdx = state.dragWidgetIdx >= 0
          ? state.dragWidgetIdx
          : Number(e.dataTransfer?.getData("text/plain") ?? -1);
        const arr = state.draft?.widgets;
        if (!Array.isArray(arr) || fromIdx < 0 || fromIdx >= arr.length || fromIdx === idx) {
          clearDragVisuals();
          return;
        }
        [arr[fromIdx], arr[idx]] = [arr[idx], arr[fromIdx]];
        clearDragVisuals();
        renderLayoutPreview();
      });
      tile.addEventListener("dragend", () => {
        clearDragVisuals();
      });
    });
  }

  function openWidgetConfigModal(idx) {
    const w = state.draft?.widgets?.[idx];
    if (!w) return;
    state.editingWidgetIdx = idx;
    const cfg = w.config || {};
    const meta = WIDGET_META[w.type] || { icon: "📦", label: w.type };
    document.getElementById("wcModalTitle").textContent = `${meta.icon} Configure ${meta.label}`;
    const body = document.getElementById("wcModalBody");

    let specificHtml = "";
    if (w.type === "delegate") {
      const opts = state.delegates.length
        ? state.delegates.map((d) => `<option value="${d.index}" ${Number(cfg.delegateIndex) === Number(d.index) ? "selected" : ""}>#${d.index} — ${esc(d.name)} (${esc(d.topic)})</option>`).join("")
        : `<option value="-1">— No DELEGATE nodes in working.fn —</option>`;
      specificHtml = `
        <div class="form-row">
          <label>DELEGATE Node</label>
          <select id="wcDelIndex" class="select">${opts}</select>
        </div>
        <label class="checkbox-label">
          <input type="checkbox" id="wcDelCompact" ${cfg.compact ? "checked" : ""} />
          <span>Compact item spacing</span>
        </label>
      `;
    } else if (w.type === "viz2d") {
      const opts = state.viz2dWidgets.length
        ? state.viz2dWidgets.map((v) => `<option value="${esc(v.id)}" ${cfg.vizWidgetId === v.id ? "selected" : ""}>${esc(v.name)}</option>`).join("")
        : `<option value="">— No saved 2D Visualizations —</option>`;
      specificHtml = `
        <div class="form-row">
          <label>2D Visualization Widget Set</label>
          <select id="wcVizId" class="select">${opts}</select>
        </div>
      `;
    } else if (w.type === "nodemap") {
      specificHtml = `
        <label class="checkbox-label">
          <input type="checkbox" id="wcMapInteractive" ${cfg.interactive ? "checked" : ""} />
          <span>Allow pan &amp; zoom interaction inside dashboard</span>
        </label>
        <label class="checkbox-label">
          <input type="checkbox" id="wcMapLegend" ${cfg.showLegend !== false ? "checked" : ""} />
          <span>Show topology legend</span>
        </label>
      `;
    } else if (w.type === "analytics") {
      const initialPlots = Array.isArray(cfg.plots) && cfg.plots.length > 0
        ? JSON.parse(JSON.stringify(cfg.plots))
        : [Object.assign(defaultAnalyticsPlot(cfg.trackMode || (cfg.chartRole === "elements" ? "element" : (cfg.targetFilter ? "target" : "user"))), {
            subject: cfg.subject || "",
            isAdminFilter: Boolean(cfg.isAdminFilter),
            ipAddress: cfg.ipAddress || "",
            elementFilter: cfg.elementFilter || "",
            elementFilters: Array.isArray(cfg.elementFilters) ? cfg.elementFilters.slice() : (cfg.elementFilter ? [cfg.elementFilter] : []),
            elementLabels: (cfg.elementLabels && typeof cfg.elementLabels === "object") ? Object.assign({}, cfg.elementLabels) : {},
            elementRates: (cfg.elementRates && typeof cfg.elementRates === "object") ? Object.assign({}, cfg.elementRates) : {},
            calcMode: cfg.calcMode || "cumulative_total",
            calcUnit: cfg.calcUnit !== undefined ? String(cfg.calcUnit) : "kWh",
            xAxisTitle: cfg.xAxisTitle || "",
            yAxisTitle: cfg.yAxisTitle || "",
            targetFilter: cfg.targetFilter || "",
            chartType: cfg.chartType || "bar",
            window: cfg.window || "24h",
            bucket: cfg.bucket || "auto",
            category: cfg.category || "",
            plotGroupBy: cfg.plotGroupBy || "auto",
            plotMetric: cfg.plotMetric || "count",
            showPoints: cfg.showPoints !== false,
            curveStyle: cfg.curveStyle || "auto",
            strokeWidth: Number(cfg.strokeWidth) || 2.2,
            barOrientation: cfg.barOrientation || "auto",
            barMode: cfg.barMode || "stacked",
            showValues: Boolean(cfg.showValues),
            legendPosition: cfg.legendPosition || "auto",
            theme: cfg.theme || "ggplot2",
          })];
      state.editingPlotsDraft = initialPlots;
      specificHtml = `
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Card Plot Arrangement</label>
            <select id="wcAnaPlotsLayout" class="select">
              <option value="stack" ${(cfg.plotsLayout || "stack") === "stack" ? "selected" : ""}>Stacked Vertically (top &amp; bottom)</option>
              <option value="grid" ${cfg.plotsLayout === "grid" ? "selected" : ""}>Side-by-Side Columns</option>
            </select>
          </div>
          <div class="form-row" style="justify-content:flex-end;">
            <label class="checkbox-label">
              <input type="checkbox" id="wcAnaAuto" ${cfg.autoRefresh !== false ? "checked" : ""} />
              <span>Auto-refresh every 5 seconds</span>
            </label>
          </div>
        </div>
        <div id="wcAnaPlotsList" style="display:flex;flex-direction:column;gap:12px;"></div>
        <div style="display:flex;justify-content:flex-start;">
          <button type="button" class="btn btn-sm btn-secondary" id="btnAddPlotToCard">＋ Add Another Plot to This Card</button>
        </div>
      `;
    } else if (w.type === "analytics_table") {
      const m = cfg.tableMode || "user_activity";
      specificHtml = `
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Table Mode / What to Track</label>
            <select id="wcTblMode" class="select">
              <option value="user_activity" ${m === "user_activity" ? "selected" : ""}>User Activity (User, Delegate, Action, Time)</option>
              <option value="delegate_logins" ${m === "delegate_logins" ? "selected" : ""}>Delegate Activations &amp; Logins</option>
              <option value="element_changes" ${m === "element_changes" ? "selected" : ""}>Switch, Signal &amp; Sensor Changes</option>
              <option value="system_events" ${m === "system_events" ? "selected" : ""}>System &amp; Telemetry Events</option>
            </select>
          </div>
          <div class="form-row">
            <label>Time Window</label>
            <select id="wcTblWindow" class="select">
              <option value="1h" ${cfg.window === "1h" ? "selected" : ""}>Last 1 Hour</option>
              <option value="6h" ${cfg.window === "6h" ? "selected" : ""}>Last 6 Hours</option>
              <option value="24h" ${(cfg.window || "24h") === "24h" ? "selected" : ""}>Last 24 Hours</option>
              <option value="7d" ${cfg.window === "7d" ? "selected" : ""}>Last 7 Days</option>
              <option value="30d" ${cfg.window === "30d" ? "selected" : ""}>Last 30 Days</option>
              <option value="all" ${cfg.window === "all" ? "selected" : ""}>All Time</option>
            </select>
          </div>
          <div class="form-row">
            <label>Max Rows Shown</label>
            <select id="wcTblLimit" class="select">
              ${[15, 25, 50, 100, 200].map((n) => `<option value="${n}" ${Number(cfg.rowLimit || 25) === n ? "selected" : ""}>Latest ${n} rows</option>`).join("")}
            </select>
          </div>
        </div>
        <div id="wcTblDynBox" style="display:flex;flex-direction:column;gap:8px;padding:10px 12px;border:1px solid var(--border);border-radius:8px;background:var(--bg-panel);"></div>
        <div style="display:flex;gap:14px;flex-wrap:wrap;">
          <label class="checkbox-label"><input type="checkbox" id="wcTblAuto" ${cfg.autoRefresh !== false ? "checked" : ""} /><span>Auto-refresh every 5 seconds</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcTblShowIp" ${cfg.showIpColumn ? "checked" : ""} /><span>Show IP &amp; Source column</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcTblShowSearch" ${cfg.showSearch !== false ? "checked" : ""} /><span>Show live filter bar</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcTblCompact" ${cfg.compactRows ? "checked" : ""} /><span>Compact rows</span></label>
        </div>
      `;
    } else if (w.type === "system_resources") {
      specificHtml = `
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Display Style</label>
            <select id="wcResLayout" class="select">
              <option value="cards" ${(cfg.layout || "cards") === "cards" ? "selected" : ""}>Metric Cards + Progress Bars</option>
              <option value="bars" ${cfg.layout === "bars" ? "selected" : ""}>Compact Stacked Bars</option>
            </select>
          </div>
          <div class="form-row">
            <label>Refresh Interval</label>
            <select id="wcResInterval" class="select">
              ${[2, 3, 5, 10, 30].map((sec) => `<option value="${sec}" ${Number(cfg.refreshIntervalSec || 3) === sec ? "selected" : ""}>Every ${sec} seconds</option>`).join("")}
            </select>
          </div>
        </div>
        <div style="display:flex;gap:14px;flex-wrap:wrap;">
          <label class="checkbox-label"><input type="checkbox" id="wcResCpu" ${cfg.showCpu !== false ? "checked" : ""} /><span>Show CPU Utilization</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResRam" ${cfg.showRam !== false ? "checked" : ""} /><span>Show RAM Memory</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResDisk" ${cfg.showDisk !== false ? "checked" : ""} /><span>Show Hard Drive Space</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResNet" ${cfg.showNetwork !== false ? "checked" : ""} /><span>Show Network Utilization (RX/TX)</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResNetBreakdown" ${cfg.showNetworkBreakdown !== false ? "checked" : ""} /><span>Allow Expandable Spark Component Network Breakdown</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResAlwaysShowTable" ${cfg.alwaysShowNetworkTable ? "checked" : ""} /><span>Always show component network table (visible by default on Web &amp; Android)</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResSpark" ${cfg.showSparkDetails !== false ? "checked" : ""} /><span>Show Spark Process &amp; Heap Details</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcResAuto" ${cfg.autoRefresh !== false ? "checked" : ""} /><span>Auto-refresh live</span></label>
        </div>
      `;
    } else if (w.type === "single_element") {
      const elems = state.scriptElements || [];
      const curKey = `${Number(cfg.nodeIndex) || 0}:${String(cfg.elementKind || "switch")}:${String(cfg.readingVar || "")}:${String(cfg.forceVar || "")}`;
      const selOpts = elems.length
        ? elems.map((el, i) => {
            const k = `${Number(el.nodeIndex) || 0}:${String(el.elementKind || "")}:${String(el.readingVar || "")}:${String(el.forceVar || "")}`;
            const kindTag = String(el.elementKind || "").toUpperCase();
            const vTxt = el.readingVar || el.forceVar || "";
            const nTxt = el.nodeName ? `Node #${el.nodeIndex} (${el.nodeName})` : `Node #${el.nodeIndex}`;
            return `<option value="${i}" ${k === curKey ? "selected" : ""}>${esc(nTxt)} · [${esc(kindTag)}] ${esc(el.label || vTxt)} (${esc(vTxt)})</option>`;
          }).join("")
        : `<option value="-1">— No node elements found in working.fn —</option>`;
      specificHtml = `
        <div class="form-row">
          <label>Filter Elements</label>
          <input type="text" id="wcSeSearch" class="input input-sm" placeholder="Search by node, kind (switch/sensor/signal/trigger/list), label, or $var…" />
        </div>
        <div class="form-row">
          <label>Script Element</label>
          <select id="wcSeSelect" class="select">${selOpts}</select>
        </div>
        <div id="wcSeHint" style="font-size:11.5px;color:var(--text-muted);padding:6px 10px;border-radius:6px;background:var(--bg-panel);border:1px solid var(--border);"></div>
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Label / Explanation Underneath</label>
            <input type="text" id="wcSeLabel" class="input" value="${esc(cfg.label || "")}" placeholder="e.g. Living Room Light" maxlength="80" />
          </div>
          <div class="form-row" id="wcSeUnitRow">
            <label>Sensor Unit (optional)</label>
            <input type="text" id="wcSeUnit" class="input" value="${esc(cfg.unit || "")}" placeholder="e.g. °C, %, bar" maxlength="24" />
          </div>
        </div>
        <div class="ud-form-grid" id="wcSeSwitchValsRow">
          <div class="form-row">
            <label>Switch ON Value</label>
            <input type="text" id="wcSeOnVal" class="input" value="${esc(cfg.onValue || "1")}" placeholder="1" maxlength="24" />
          </div>
          <div class="form-row">
            <label>Switch OFF Value</label>
            <input type="text" id="wcSeOffVal" class="input" value="${esc(cfg.offValue || "0")}" placeholder="0" maxlength="24" />
          </div>
        </div>
      `;
    } else if (w.type === "clock") {
      specificHtml = `
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Clock Style</label>
            <select id="wcClkStyle" class="select">
              <option value="digital" ${(cfg.clockStyle || "digital") === "digital" ? "selected" : ""}>Digital Bold</option>
              <option value="card" ${cfg.clockStyle === "card" ? "selected" : ""}>Compact Badge</option>
              <option value="minimal" ${cfg.clockStyle === "minimal" ? "selected" : ""}>Minimal Typographic</option>
            </select>
          </div>
          <div class="form-row">
            <label>Timezone (optional IANA, blank = local)</label>
            <input type="text" id="wcClkTz" class="input" value="${esc(cfg.timeZone || "")}" placeholder="e.g. Europe/Belgrade" />
          </div>
        </div>
        <div style="display:flex;gap:14px;flex-wrap:wrap;">
          <label class="checkbox-label"><input type="checkbox" id="wcClk24h" ${cfg.format24h !== false ? "checked" : ""} /><span>24-Hour Format</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcClkSec" ${cfg.showSeconds !== false ? "checked" : ""} /><span>Show Seconds</span></label>
          <label class="checkbox-label"><input type="checkbox" id="wcClkDate" ${cfg.showDate !== false ? "checked" : ""} /><span>Show Date</span></label>
        </div>
      `;
    } else if (w.type === "image") {
      const imgOpts = [`<option value="">— Choose Uploaded Image —</option>`]
        .concat(state.images.map((im) => `<option value="${esc(im.filename)}" ${cfg.filename === im.filename ? "selected" : ""}>${esc(im.filename)}</option>`))
        .join("");
      const defH = 180;
      const curW = cfg.imageWidthPx !== undefined ? Number(cfg.imageWidthPx) : 0;
      const curH = cfg.imageHeightPx !== undefined ? Number(cfg.imageHeightPx) : defH;
      const curRole = cfg.imageRole === "photo" ? "photo" : "custom";
      specificHtml = `
        <div class="form-row">
          <label>Image File</label>
          <div style="display:flex;gap:6px;">
            <select id="wcImgFile" class="select" style="flex:1;">${imgOpts}</select>
            <button type="button" class="btn btn-xs btn-secondary btn-upload-target" data-target="wcImgFile">⬆ Upload</button>
          </div>
        </div>
        <div class="ud-form-grid">
          <div class="form-row">
            <label>Image Role</label>
            <select id="wcImgRole" class="select">
              <option value="custom" ${curRole === "custom" ? "selected" : ""}>Custom Picture</option>
              <option value="photo" ${curRole === "photo" ? "selected" : ""}>User Photo / Avatar</option>
            </select>
          </div>
          <div class="form-row">
            <label>Fit Mode</label>
            <select id="wcImgFit" class="select">
              <option value="cover" ${(cfg.fit || "cover") === "cover" ? "selected" : ""}>Cover (Fill Frame)</option>
              <option value="contain" ${cfg.fit === "contain" ? "selected" : ""}>Contain (No Crop)</option>
              <option value="avatar" ${cfg.fit === "avatar" ? "selected" : ""}>Circular Avatar</option>
            </select>
          </div>
          <div class="form-row">
            <label>Image Width in px (0 = Auto / Full Card)</label>
            <input type="number" id="wcImgWidth" class="input" min="0" max="2400" step="10" value="${curW}" />
          </div>
          <div class="form-row">
            <label>Image Height in px (0 = Auto)</label>
            <input type="number" id="wcImgHeight" class="input" min="0" max="1200" step="10" value="${curH}" />
          </div>
        </div>
        <div class="form-row">
          <label>Caption (optional)</label>
          <input type="text" id="wcImgCaption" class="input" value="${esc(cfg.caption || "")}" placeholder="Optional caption text" />
        </div>
      `;
    }

    body.innerHTML = `
      <div class="ud-form-grid">
        <div class="form-row">
          <label>${w.type === "single_element" ? "Optional Card Header Title" : "Widget Title"}</label>
          <input type="text" id="wcTitle" class="input" value="${esc(w.type === "single_element" ? (w.title || "") : (w.title || meta.label))}" placeholder="${w.type === "single_element" ? "Leave blank for clean element + label below" : ""}" />
        </div>
        <div class="form-row">
          <label>Grid Width (1–12 columns)</label>
          <select id="wcColSpan" class="select">
            <option value="12" ${Number(w.colSpan) === 12 ? "selected" : ""}>12 / 12 — Full Row (1 per line)</option>
            <option value="8" ${Number(w.colSpan) === 8 ? "selected" : ""}>8 / 12 — Two-Thirds</option>
            <option value="6" ${Number(w.colSpan) === 6 ? "selected" : ""}>6 / 12 — Half (2 per line)</option>
            <option value="4" ${Number(w.colSpan) === 4 ? "selected" : ""}>4 / 12 — Third (3 per line)</option>
            <option value="3" ${Number(w.colSpan) === 3 ? "selected" : ""}>3 / 12 — Quarter (4 per line)</option>
            <option value="2" ${Number(w.colSpan) === 2 ? "selected" : ""}>2 / 12 — Compact Tile (6 per line)</option>
            ${![12, 8, 6, 4, 3, 2].includes(Number(w.colSpan)) ? `<option value="${Number(w.colSpan)}" selected>${Number(w.colSpan)} / 12 (Custom)</option>` : ""}
          </select>
        </div>
        <div class="form-row">
          <label>Height in px (0 = Auto)</label>
          <input type="number" id="wcHeightPx" class="input" min="0" max="1200" step="20" value="${Number(w.heightPx) || 0}" />
        </div>
        <div class="form-row" style="justify-content:flex-end;">
          <label class="checkbox-label">
            <input type="checkbox" id="wcNewRow" ${w.newRow ? "checked" : ""} />
            <span>Start on a New Row</span>
          </label>
        </div>
      </div>
      <div style="border-top:1px dashed var(--border);padding-top:10px;display:flex;flex-direction:column;gap:10px;">
        ${specificHtml}
      </div>
    `;

    body.querySelectorAll(".btn-upload-target").forEach((btn) => {
      btn.addEventListener("click", () => triggerImageUpload(btn.dataset.target));
    });

    if (w.type === "analytics") {
      const catalog = state.analyticsCatalog || { adminUsername: "admin", users: [], targets: [], elements: [] };
      const listHost = document.getElementById("wcAnaPlotsList");

      const syncDomIntoPlotsDraft = () => {
        if (!listHost) return;
        listHost.querySelectorAll(".wc-plot-box").forEach((box) => {
          const pi = Number(box.dataset.pidx);
          const p = state.editingPlotsDraft[pi];
          if (!p) return;
          p.title = box.querySelector(".wc-p-title")?.value.trim() || "";
          p.xAxisTitle = box.querySelector(".wc-p-xlabel")?.value.trim() || "";
          p.yAxisTitle = box.querySelector(".wc-p-ylabel")?.value.trim() || "";
          p.trackMode = box.querySelector(".wc-p-mode")?.value || "system";
          p.chartType = box.querySelector(".wc-p-type")?.value || "bar";
          p.theme = box.querySelector(".wc-p-theme")?.value || "ggplot2";
          p.window = box.querySelector(".wc-p-window")?.value || "24h";
          p.bucket = box.querySelector(".wc-p-bucket")?.value || "auto";
          p.category = box.querySelector(".wc-p-cat")?.value || "";
          p.plotGroupBy = box.querySelector(".wc-p-groupby")?.value || p.plotGroupBy || "auto";
          p.plotMetric = box.querySelector(".wc-p-metric")?.value || p.plotMetric || "count";
          p.showPoints = box.querySelector(".wc-p-pts")?.checked !== false;
          p.curveStyle = box.querySelector(".wc-p-curve")?.value || "auto";
          p.strokeWidth = parseFloat(box.querySelector(".wc-p-stroke")?.value || "2.2") || 2.2;
          p.barOrientation = box.querySelector(".wc-p-orient")?.value || "auto";
          p.barMode = box.querySelector(".wc-p-barmode")?.value || "stacked";
          p.showValues = Boolean(box.querySelector(".wc-p-showvals")?.checked);
          p.legendPosition = box.querySelector(".wc-p-legend")?.value || "auto";
          if (p.trackMode === "user") {
            const uSel = box.querySelector(".wc-p-user");
            const opt = uSel ? uSel.options[uSel.selectedIndex] : null;
            p.subject = uSel ? uSel.value : "";
            p.isAdminFilter = Boolean(opt && opt.dataset.admin === "1");
            p.ipAddress = p.isAdminFilter ? (box.querySelector(".wc-p-ip")?.value.trim() || "") : "";
            p.elementFilter = "";
            p.targetFilter = "";
          } else if (p.trackMode === "element" || p.trackMode === "calculated") {
            p.subject = "";
            p.isAdminFilter = false;
            p.ipAddress = "";
            const checkedElems = Array.from(box.querySelectorAll(".wc-p-elem-chk:checked")).map((cb) => cb.value);
            p.elementFilters = checkedElems;
            p.elementFilter = checkedElems.length === 1 ? checkedElems[0] : "";
            const lblMap = {};
            box.querySelectorAll(".wc-p-elem-alias").forEach((inp) => {
              const k = inp.dataset.elem;
              const v = inp.value.trim();
              if (k && v) lblMap[k] = v;
            });
            p.elementLabels = lblMap;
            if (p.trackMode === "calculated") {
              p.calcMode = box.querySelector(".wc-p-calcmode")?.value || p.calcMode || "cumulative_total";
              const unitEl = box.querySelector(".wc-p-calcunit");
              if (unitEl) p.calcUnit = unitEl.value.trim();
              const rateMap = {};
              box.querySelectorAll(".wc-p-elem-rate").forEach((inp) => {
                const k = inp.dataset.elem;
                const raw = inp.value.trim();
                const num = parseFloat(raw);
                if (k && raw !== "" && Number.isFinite(num)) {
                  rateMap[k] = num;
                }
              });
              p.elementRates = rateMap;
            }
            p.targetFilter = "";
          } else if (p.trackMode === "target") {
            p.subject = "";
            p.isAdminFilter = false;
            p.ipAddress = "";
            p.elementFilter = "";
            p.targetFilter = box.querySelector(".wc-p-target")?.value || "";
          } else {
            p.subject = "";
            p.isAdminFilter = false;
            p.ipAddress = "";
            p.elementFilter = "";
            p.targetFilter = "";
          }
        });
      };

      const renderPlotsEditor = () => {
        const plots = state.editingPlotsDraft || [];
        listHost.innerHTML = plots.map((p, pi) => {
          const m = p.trackMode || "system";
          let dynHtml = "";
          if (m === "user") {
            const users = catalog.users || [];
            const userOpts = [`<option value="">All Users</option>`].concat(
              users.map((u) => `<option value="${esc(u.value)}" data-admin="${u.isAdmin ? "1" : "0"}" ${p.subject === u.value ? "selected" : ""}>${esc(u.label)}</option>`)
            );
            if (p.subject && !users.some((u) => u.value === p.subject)) {
              userOpts.push(`<option value="${esc(p.subject)}" selected>${esc(p.subject)}</option>`);
            }
            const showIp = Boolean(p.isAdminFilter) || (p.subject && users.some((u) => u.value === p.subject && u.isAdmin));
            dynHtml = `
              <div class="ud-form-grid">
                <div class="form-row">
                  <label>Select User</label>
                  <select class="select wc-p-user">${userOpts.join("")}</select>
                </div>
                <div class="form-row wc-p-ip-row ${showIp ? "" : "hidden"}">
                  <label>Admin IP Filter (optional)</label>
                  <input type="text" class="input wc-p-ip" value="${esc(p.ipAddress || "")}" placeholder="e.g. 192.168.1.10" />
                </div>
              </div>`;
          } else if (m === "element" || m === "calculated") {
            const isCalc = m === "calculated";
            const elems = catalog.elements || [];
            const selectedArr = Array.isArray(p.elementFilters) && p.elementFilters.length > 0
              ? p.elementFilters
              : (p.elementFilter ? [p.elementFilter] : []);
            const selectedSet = new Set(selectedArr);
            const labelsMap = (p.elementLabels && typeof p.elementLabels === "object") ? p.elementLabels : {};
            const ratesMap = (p.elementRates && typeof p.elementRates === "object") ? p.elementRates : {};
            const cntLabel = selectedSet.size === 0 ? "All Monitored Elements" : `${selectedSet.size} selected`;
            const calcSettingsHtml = isCalc ? `
              <div class="ud-form-grid" style="margin-bottom:4px;">
                <div class="form-row">
                  <label>Calculation Type</label>
                  <select class="select wc-p-calcmode">
                    <option value="cumulative_total" ${(p.calcMode || "cumulative_total") === "cumulative_total" ? "selected" : ""}>Cumulative Total (Combined Sum of Elements)</option>
                    <option value="cumulative_by_element" ${p.calcMode === "cumulative_by_element" ? "selected" : ""}>Cumulative Consumption per Element</option>
                    <option value="bucket_total" ${p.calcMode === "bucket_total" ? "selected" : ""}>Consumption per Time Bucket (Combined)</option>
                    <option value="bucket_by_element" ${p.calcMode === "bucket_by_element" ? "selected" : ""}>Consumption per Time Bucket (Per Element)</option>
                    <option value="summary_by_element" ${p.calcMode === "summary_by_element" ? "selected" : ""}>Total Consumption per Element (Summary)</option>
                    <option value="instant_total" ${p.calcMode === "instant_total" ? "selected" : ""}>Combined Live Rate / Power (Sum)</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>Consumption / Output Unit</label>
                  <input type="text" class="input input-sm wc-p-calcunit" list="dlCalcUnits" value="${esc(p.calcUnit !== undefined ? p.calcUnit : "kWh")}" placeholder="e.g. kWh, Wh, kW, W, L, $" maxlength="24" />
                  <datalist id="dlCalcUnits">
                    <option value="kWh"></option>
                    <option value="Wh"></option>
                    <option value="kW"></option>
                    <option value="W"></option>
                    <option value="L"></option>
                    <option value="m³"></option>
                    <option value="$"></option>
                  </datalist>
                </div>
              </div>` : "";
            const elChecksHtml = elems.length > 0
              ? elems.map((el) => {
                  const rateVal = ratesMap[el.value] !== undefined ? ratesMap[el.value] : "1";
                  const rateInputHtml = isCalc
                    ? `<input type="number" step="any" class="input input-sm wc-p-elem-rate" data-elem="${esc(el.value)}" value="${esc(rateVal)}" placeholder="Rate/h" title="Consumption or rate per hour (e.g. 0.1 for 100W in kW, 0.5 for 0.5kW)" style="width:92px;flex-shrink:0;" />`
                    : "";
                  return `
                  <div class="wc-p-elem-item" data-search="${esc(String(el.label || el.value).toLowerCase())}" style="display:flex;align-items:center;gap:8px;padding:3px 2px;">
                    <label class="checkbox-label" style="flex:1;min-width:0;margin:0;font-size:12px;">
                      <input type="checkbox" class="wc-p-elem-chk" value="${esc(el.value)}" ${selectedSet.has(el.value) ? "checked" : ""} />
                      <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;" title="${esc(el.label)}">${esc(el.label)}</span>
                    </label>
                    ${rateInputHtml}
                    <input type="text" class="input input-sm wc-p-elem-alias" data-elem="${esc(el.value)}" value="${esc(labelsMap[el.value] || "")}" placeholder="Custom legend name…" maxlength="80" style="width:${isCalc ? "140px" : "175px"};flex-shrink:0;" />
                  </div>`;
                }).join("")
              : `<div style="font-size:12px;color:var(--text-muted);padding:4px;">No monitored elements configured in Telemetry yet.</div>`;
            const elHintText = isCalc
              ? "Check one or more elements and set each element's consumption/rate per hour (e.g. 0.1 for a 100W bulb in kW, 0.5 for 500W, or 100 in W/Wh)."
              : "Check elements to include and optionally type a custom legend name beside each (blank keeps the script name).";
            dynHtml = `
              ${calcSettingsHtml}
              <div class="form-row" style="gap:6px;">
                <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap;">
                  <label style="margin:0;">Select Elements${isCalc ? " &amp; Rate / Hour" : ""} (<span class="wc-p-elem-cnt">${cntLabel}</span>)</label>
                  <div style="display:flex;gap:6px;">
                    <button type="button" class="btn btn-xs btn-secondary wc-p-elem-all">All</button>
                    <button type="button" class="btn btn-xs btn-secondary wc-p-elem-none">Clear (All)</button>
                  </div>
                </div>
                <input type="search" class="input input-sm wc-p-elem-search" placeholder="Filter switches, sensors, signals…" />
                <div class="wc-p-elem-list" style="max-height:185px;overflow-y:auto;border:1px solid var(--border);border-radius:6px;padding:6px 8px;display:flex;flex-direction:column;gap:3px;background:var(--bg-input);">
                  ${elChecksHtml}
                </div>
                <div style="font-size:11px;color:var(--text-muted);">${elHintText}</div>
              </div>`;
          } else if (m === "target") {
            const targets = catalog.targets || [];
            const tOpts = targets.length > 0
              ? targets.map((t) => `<option value="${esc(t.value)}" ${p.targetFilter === t.value ? "selected" : ""}>${esc(t.label)}</option>`)
              : [`<option value="">No targets found</option>`];
            dynHtml = `
              <div class="form-row">
                <label>Select Target</label>
                <select class="select wc-p-target">${tOpts.join("")}</select>
              </div>`;
          } else {
            dynHtml = `<div style="font-size:11.5px;color:var(--text-muted);">Shows overall system events recorded in <code>SHARED/monitor.sql</code>.</div>`;
          }

          return `
            <div class="wc-plot-box" data-pidx="${pi}" style="border:1px solid var(--border);border-radius:8px;padding:10px 12px;background:var(--bg-panel);display:flex;flex-direction:column;gap:8px;">
              <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                <strong style="font-size:12.5px;">📊 Plot #${pi + 1}</strong>
                ${plots.length > 1 ? `<button type="button" class="btn btn-xs btn-danger btn-rm-plot" data-pidx="${pi}">✕ Remove</button>` : ""}
              </div>
              <div class="ud-form-grid">
                <div class="form-row">
                  <label>Plot Subtitle (optional)</label>
                  <input type="text" class="input input-sm wc-p-title" value="${esc(p.title || "")}" placeholder="e.g. Events Over Time" />
                </div>
                <div class="form-row">
                  <label>What to Track</label>
                  <select class="select wc-p-mode">
                    <option value="user" ${m === "user" ? "selected" : ""}>User Activity</option>
                    <option value="element" ${m === "element" ? "selected" : ""}>Element Changes</option>
                    <option value="calculated" ${m === "calculated" ? "selected" : ""}>Calculated Values &amp; Consumption (Rate / Cumulative)</option>
                    <option value="target" ${m === "target" ? "selected" : ""}>Delegate / Visual / Dashboard / Numpad</option>
                    <option value="system" ${m === "system" ? "selected" : ""}>Overall System Events</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>Chart Type</label>
                  <select class="select wc-p-type">
                    <option value="bar" ${p.chartType === "bar" ? "selected" : ""}>Bar Plot</option>
                    <option value="line" ${p.chartType === "line" ? "selected" : ""}>Line Plot</option>
                    <option value="area" ${p.chartType === "area" ? "selected" : ""}>Area Plot</option>
                    <option value="step" ${p.chartType === "step" ? "selected" : ""}>Step Plot</option>
                    <option value="point" ${p.chartType === "point" ? "selected" : ""}>Scatter Points</option>
                    <option value="donut" ${p.chartType === "donut" ? "selected" : ""}>Donut Plot</option>
                    <option value="pie" ${p.chartType === "pie" ? "selected" : ""}>Pie Plot</option>
                    <option value="heatmap" ${p.chartType === "heatmap" ? "selected" : ""}>Heatmap</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>Plot Theme</label>
                  <select class="select wc-p-theme">
                    <option value="ggplot2" ${(p.theme || "ggplot2") === "ggplot2" ? "selected" : ""}>Auto / ggplot2 (Matches Dashboard Style)</option>
                    <option value="cyber_glass" ${p.theme === "cyber_glass" ? "selected" : ""}>Cyber Dark Glass</option>
                    <option value="quartz" ${p.theme === "quartz" ? "selected" : ""}>Quartz Clean</option>
                    <option value="dark" ${p.theme === "dark" ? "selected" : ""}>Dark Slate</option>
                    <option value="vox" ${p.theme === "vox" ? "selected" : ""}>Vox Editorial</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>Time Window</label>
                  <select class="select wc-p-window">
                    <option value="1h" ${p.window === "1h" ? "selected" : ""}>Last 1 Hour</option>
                    <option value="6h" ${p.window === "6h" ? "selected" : ""}>Last 6 Hours</option>
                    <option value="today" ${p.window === "today" ? "selected" : ""}>Today (Since 00:00)</option>
                    <option value="24h" ${(p.window || "24h") === "24h" ? "selected" : ""}>Last 24 Hours</option>
                    <option value="7d" ${p.window === "7d" ? "selected" : ""}>Last 7 Days</option>
                    <option value="30d" ${p.window === "30d" ? "selected" : ""}>Last 30 Days</option>
                    <option value="all" ${p.window === "all" ? "selected" : ""}>All Time</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>Time Granularity (Bucket)</label>
                  <select class="select wc-p-bucket">
                    <option value="auto" ${(p.bucket || "auto") === "auto" ? "selected" : ""}>Auto</option>
                    <option value="minute" ${p.bucket === "minute" ? "selected" : ""}>Per Minute</option>
                    <option value="hour" ${p.bucket === "hour" ? "selected" : ""}>Per Hour</option>
                    <option value="day" ${p.bucket === "day" ? "selected" : ""}>Per Day</option>
                  </select>
                </div>
                <div class="form-row">
                  <label>X-Axis Label (optional)</label>
                  <input type="text" class="input input-sm wc-p-xlabel" value="${esc(p.xAxisTitle || "")}" placeholder="Auto (e.g. Time)" maxlength="80" />
                </div>
                <div class="form-row">
                  <label>Y-Axis Label (optional)</label>
                  <input type="text" class="input input-sm wc-p-ylabel" value="${esc(p.yAxisTitle || "")}" placeholder="Auto (e.g. Temperature °C)" maxlength="80" />
                </div>
              </div>
              <div class="${m === "calculated" ? "hidden" : ""}" style="border-top:1px dashed var(--border);padding-top:8px;display:flex;flex-direction:column;gap:8px;">
                <span style="font-size:11.5px;font-weight:700;color:var(--text-muted);">Category, Grouping &amp; Aggregation</span>
                <div class="ud-form-grid">
                  <div class="form-row">
                    <label>Group / Categorize By</label>
                    <select class="select wc-p-groupby">
                      <option value="auto" ${(p.plotGroupBy || "auto") === "auto" ? "selected" : ""}>Auto (Default for track mode)</option>
                      <option value="element" ${p.plotGroupBy === "element" ? "selected" : ""}>Element Name</option>
                      <option value="state" ${p.plotGroupBy === "state" ? "selected" : ""}>State / New Value (e.g. ON vs OFF)</option>
                      <option value="time" ${p.plotGroupBy === "time" ? "selected" : ""}>Time Bucket (Timeline Bars / Lines)</option>
                      <option value="category" ${p.plotGroupBy === "category" ? "selected" : ""}>Event Category (AUTH, DELEGATE, RUNTIME…)</option>
                      <option value="typeName" ${p.plotGroupBy === "typeName" ? "selected" : ""}>Event Type (Login, Switch Change…)</option>
                      <option value="source" ${p.plotGroupBy === "source" ? "selected" : ""}>Source / Channel (WEB, DELEGATE, AAU…)</option>
                      <option value="severity" ${p.plotGroupBy === "severity" ? "selected" : ""}>Severity (INFO, WARN, SECURITY…)</option>
                      <option value="subject" ${p.plotGroupBy === "subject" ? "selected" : ""}>User / Subject</option>
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Metric / Calculation</label>
                    <select class="select wc-p-metric">
                      <option value="count" ${(p.plotMetric || "count") === "count" ? "selected" : ""}>Total Event / Change Count</option>
                      <option value="on_off_split" ${p.plotMetric === "on_off_split" ? "selected" : ""}>Switch ON vs OFF Counts</option>
                      <option value="on_duration_min" ${p.plotMetric === "on_duration_min" ? "selected" : ""}>Active ON Duration (Minutes)</option>
                      <option value="avg_value" ${p.plotMetric === "avg_value" ? "selected" : ""}>Average Numeric Value</option>
                      <option value="min_value" ${p.plotMetric === "min_value" ? "selected" : ""}>Minimum Numeric Value</option>
                      <option value="max_value" ${p.plotMetric === "max_value" ? "selected" : ""}>Maximum Numeric Value</option>
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Filter Event Category (optional)</label>
                    <select class="select wc-p-cat">
                      <option value="">All Categories</option>
                      ${["AUTH", "DELEGATE", "RUNTIME", "SCRIPT", "SERVICE", "SECURITY", "AI"].map((c) => `<option value="${c}" ${p.category === c ? "selected" : ""}>${c}</option>`).join("")}
                    </select>
                  </div>
                </div>
              </div>
              <div style="border-top:1px dashed var(--border);padding-top:8px;display:flex;flex-direction:column;gap:8px;">
                <span style="font-size:11.5px;font-weight:700;color:var(--text-muted);">Visual Style &amp; Presentation</span>
                <div class="ud-form-grid">
                  <div class="form-row">
                    <label>Line Curve Style</label>
                    <select class="select wc-p-curve">
                      <option value="auto" ${(p.curveStyle || "auto") === "auto" ? "selected" : ""}>Auto (Step / Linear)</option>
                      <option value="linear" ${p.curveStyle === "linear" ? "selected" : ""}>Straight Lines (Linear)</option>
                      <option value="monotone" ${p.curveStyle === "monotone" ? "selected" : ""}>Smooth Curve (Monotone)</option>
                      <option value="step-after" ${p.curveStyle === "step-after" ? "selected" : ""}>Stepped (Step-After)</option>
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Line Thickness</label>
                    <select class="select wc-p-stroke">
                      ${[1.5, 2.2, 3.0, 4.0].map((sw) => `<option value="${sw}" ${Math.abs((Number(p.strokeWidth) || 2.2) - sw) < 0.2 ? "selected" : ""}>${sw} px</option>`).join("")}
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Bar Orientation</label>
                    <select class="select wc-p-orient">
                      <option value="auto" ${(p.barOrientation || "auto") === "auto" ? "selected" : ""}>Auto</option>
                      <option value="vertical" ${p.barOrientation === "vertical" ? "selected" : ""}>Vertical Columns</option>
                      <option value="horizontal" ${p.barOrientation === "horizontal" ? "selected" : ""}>Horizontal Bars</option>
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Multi-Series Bars</label>
                    <select class="select wc-p-barmode">
                      <option value="stacked" ${(p.barMode || "stacked") === "stacked" ? "selected" : ""}>Stacked</option>
                      <option value="grouped" ${p.barMode === "grouped" ? "selected" : ""}>Grouped (Side-by-Side)</option>
                    </select>
                  </div>
                  <div class="form-row">
                    <label>Legend Position</label>
                    <select class="select wc-p-legend">
                      <option value="auto" ${(p.legendPosition || "auto") === "auto" ? "selected" : ""}>Auto</option>
                      <option value="right" ${p.legendPosition === "right" ? "selected" : ""}>Right</option>
                      <option value="bottom" ${p.legendPosition === "bottom" ? "selected" : ""}>Bottom</option>
                      <option value="top" ${p.legendPosition === "top" ? "selected" : ""}>Top</option>
                      <option value="none" ${p.legendPosition === "none" ? "selected" : ""}>Hidden (No Legend)</option>
                    </select>
                  </div>
                </div>
                <div style="display:flex;gap:14px;flex-wrap:wrap;">
                  <label class="checkbox-label"><input type="checkbox" class="wc-p-pts" ${p.showPoints !== false ? "checked" : ""} /><span>Show Dots on Line / Step Plots</span></label>
                  <label class="checkbox-label"><input type="checkbox" class="wc-p-showvals" ${p.showValues ? "checked" : ""} /><span>Show Data Value Labels</span></label>
                </div>
              </div>
              ${dynHtml}
            </div>
          `;
        }).join("");

        listHost.querySelectorAll(".wc-plot-box").forEach((box) => {
          const pi = Number(box.dataset.pidx);
          const modeSel = box.querySelector(".wc-p-mode");
          const typeSel = box.querySelector(".wc-p-type");
          const uSel = box.querySelector(".wc-p-user");
          modeSel?.addEventListener("change", () => {
            syncDomIntoPlotsDraft();
            const p = state.editingPlotsDraft[pi];
            if (p.trackMode === "element" && p.chartType === "bar") p.chartType = "step";
            else if (p.trackMode === "calculated") {
              p.chartType = "area";
              if (p.window === "24h" && !p._winPicked) p.window = "today";
            } else if (!["element", "calculated"].includes(p.trackMode) && (p.chartType === "step" || p.chartType === "point")) p.chartType = "bar";
            renderPlotsEditor();
          });
          box.querySelector(".wc-p-window")?.addEventListener("change", () => {
            const p = state.editingPlotsDraft[pi];
            if (p) p._winPicked = true;
          });
          box.querySelectorAll(".wc-p-elem-rate").forEach((inp) => {
            inp.addEventListener("input", () => {
              syncDomIntoPlotsDraft();
            });
          });
          uSel?.addEventListener("change", () => {
            const opt = uSel.options[uSel.selectedIndex];
            const isAdm = Boolean(opt && opt.dataset.admin === "1");
            box.querySelector(".wc-p-ip-row")?.classList.toggle("hidden", !isAdm);
          });
          box.querySelector(".btn-rm-plot")?.addEventListener("click", () => {
            syncDomIntoPlotsDraft();
            state.editingPlotsDraft.splice(pi, 1);
            renderPlotsEditor();
          });

          const updateElemCnt = () => {
            const n = box.querySelectorAll(".wc-p-elem-chk:checked").length;
            const span = box.querySelector(".wc-p-elem-cnt");
            if (span) span.textContent = n === 0 ? "All Monitored Elements" : `${n} selected`;
          };
          box.querySelectorAll(".wc-p-elem-chk").forEach((cb) => {
            cb.addEventListener("change", () => {
              syncDomIntoPlotsDraft();
              updateElemCnt();
            });
          });
          box.querySelectorAll(".wc-p-elem-alias").forEach((inp) => {
            inp.addEventListener("input", () => {
              syncDomIntoPlotsDraft();
            });
          });
          box.querySelector(".wc-p-elem-search")?.addEventListener("input", (ev) => {
            const q = ev.target.value.trim().toLowerCase();
            box.querySelectorAll(".wc-p-elem-item").forEach((lbl) => {
              const hay = lbl.dataset.search || "";
              lbl.style.display = !q || hay.includes(q) ? "" : "none";
            });
          });
          box.querySelector(".wc-p-elem-all")?.addEventListener("click", () => {
            box.querySelectorAll(".wc-p-elem-item").forEach((lbl) => {
              if (lbl.style.display !== "none") {
                const cb = lbl.querySelector(".wc-p-elem-chk");
                if (cb) cb.checked = true;
              }
            });
            syncDomIntoPlotsDraft();
            updateElemCnt();
          });
          box.querySelector(".wc-p-elem-none")?.addEventListener("click", () => {
            box.querySelectorAll(".wc-p-elem-chk").forEach((cb) => { cb.checked = false; });
            syncDomIntoPlotsDraft();
            updateElemCnt();
          });
        });
      };

      renderPlotsEditor();
      document.getElementById("btnAddPlotToCard")?.addEventListener("click", () => {
        syncDomIntoPlotsDraft();
        if (state.editingPlotsDraft.length >= 6) {
          showToast("Up to 6 plots per card is supported", true);
          return;
        }
        state.editingPlotsDraft.push(defaultAnalyticsPlot("system"));
        renderPlotsEditor();
      });
    } else if (w.type === "analytics_table") {
      const catalog = state.analyticsCatalog || { adminUsername: "admin", users: [], targets: [], elements: [] };
      const tblDraft = {
        userFilter: cfg.userFilter || "",
        isAdminFilter: Boolean(cfg.isAdminFilter),
        ipAddress: cfg.ipAddress || "",
        targetFilter: cfg.targetFilter || "",
        activityScope: cfg.activityScope || "all",
        elementKind: cfg.elementKind || "all",
        elementFilter: cfg.elementFilter || "",
        category: cfg.category || "",
        search: cfg.search || "",
      };
      const dynBox = document.getElementById("wcTblDynBox");
      const modeSel = document.getElementById("wcTblMode");

      const buildUserOpts = (curVal) => {
        const users = catalog.users || [];
        const opts = [`<option value="">All Users</option>`].concat(
          users.map((u) => `<option value="${esc(u.value)}" data-admin="${u.isAdmin ? "1" : "0"}" ${curVal === u.value ? "selected" : ""}>${esc(u.label)}</option>`)
        );
        if (curVal && !users.some((u) => u.value === curVal)) {
          opts.push(`<option value="${esc(curVal)}" selected>${esc(curVal)}</option>`);
        }
        return opts.join("");
      };

      const buildTargetOpts = (curVal) => {
        const targets = catalog.targets || [];
        return [`<option value="">All Delegates, Visuals, Dashboards &amp; Numpads</option>`]
          .concat(targets.map((t) => `<option value="${esc(t.value)}" ${curVal === t.value ? "selected" : ""}>${esc(t.label)}</option>`))
          .join("");
      };

      const renderTblDyn = () => {
        const m = modeSel ? modeSel.value : "user_activity";
        if (!dynBox) return;
        if (m === "user_activity") {
          const users = catalog.users || [];
          const showIp = Boolean(tblDraft.isAdminFilter) || (tblDraft.userFilter && users.some((u) => u.value === tblDraft.userFilter && u.isAdmin));
          dynBox.innerHTML = `
            <div class="ud-form-grid">
              <div class="form-row">
                <label>Activity Scope</label>
                <select id="wcTblScope" class="select">
                  <option value="all" ${tblDraft.activityScope === "all" ? "selected" : ""}>All User &amp; Delegate Activity</option>
                  <option value="logins" ${tblDraft.activityScope === "logins" ? "selected" : ""}>Logins, Logouts &amp; Unlocks Only</option>
                  <option value="commands" ${tblDraft.activityScope === "commands" ? "selected" : ""}>Commands &amp; Edits Only</option>
                  <option value="security" ${tblDraft.activityScope === "security" ? "selected" : ""}>Blocked Actions &amp; Failed Logins</option>
                </select>
              </div>
              <div class="form-row">
                <label>Filter by User</label>
                <select id="wcTblUser" class="select">${buildUserOpts(tblDraft.userFilter)}</select>
              </div>
              <div class="form-row">
                <label>Filter by Delegate / Target</label>
                <select id="wcTblTarget" class="select">${buildTargetOpts(tblDraft.targetFilter)}</select>
              </div>
              <div class="form-row ${showIp ? "" : "hidden"}" id="wcTblIpRow">
                <label>Admin IP Filter (optional)</label>
                <input type="text" id="wcTblIp" class="input" value="${esc(tblDraft.ipAddress)}" placeholder="e.g. 192.168.1.10" />
              </div>
            </div>
          `;
          const uSel = document.getElementById("wcTblUser");
          uSel?.addEventListener("change", () => {
            const opt = uSel.options[uSel.selectedIndex];
            const isAdm = Boolean(opt && opt.dataset.admin === "1");
            tblDraft.userFilter = uSel.value;
            tblDraft.isAdminFilter = isAdm;
            document.getElementById("wcTblIpRow")?.classList.toggle("hidden", !isAdm);
          });
        } else if (m === "delegate_logins") {
          dynBox.innerHTML = `
            <div class="ud-form-grid">
              <div class="form-row">
                <label>Filter by Delegate / Visual / Dashboard / Numpad</label>
                <select id="wcTblTarget" class="select">${buildTargetOpts(tblDraft.targetFilter)}</select>
              </div>
              <div class="form-row">
                <label>Filter by Username (optional)</label>
                <select id="wcTblUser" class="select">${buildUserOpts(tblDraft.userFilter)}</select>
              </div>
            </div>
          `;
        } else if (m === "element_changes") {
          const allElems = catalog.elements || [];
          const renderElemSelect = (kind) => {
            const elSel = document.getElementById("wcTblElem");
            if (!elSel) return;
            const filtered = kind && kind !== "all"
              ? allElems.filter((el) => String(el.elementKind || "").toLowerCase() === kind)
              : allElems;
            elSel.innerHTML = [`<option value="">All ${kind && kind !== "all" ? kind + "s" : "Monitored Elements"}</option>`]
              .concat(filtered.map((el) => `<option value="${esc(el.value)}" ${tblDraft.elementFilter === el.value ? "selected" : ""}>${esc(el.label)}</option>`))
              .join("");
          };
          dynBox.innerHTML = `
            <div class="ud-form-grid">
              <div class="form-row">
                <label>Element Type</label>
                <select id="wcTblElKind" class="select">
                  <option value="all" ${(tblDraft.elementKind || "all") === "all" ? "selected" : ""}>All Elements (Switches, Signals, Sensors, Triggers, Lists)</option>
                  <option value="switch" ${tblDraft.elementKind === "switch" ? "selected" : ""}>Switches Only (ON / OFF transitions)</option>
                  <option value="signal" ${tblDraft.elementKind === "signal" ? "selected" : ""}>Signals Only (Value changes)</option>
                  <option value="sensor" ${tblDraft.elementKind === "sensor" ? "selected" : ""}>Sensors Only (Reading changes)</option>
                  <option value="trigger" ${tblDraft.elementKind === "trigger" ? "selected" : ""}>Triggers Only</option>
                  <option value="list" ${tblDraft.elementKind === "list" ? "selected" : ""}>Lists Only</option>
                </select>
              </div>
              <div class="form-row">
                <label>Specific Element (optional)</label>
                <select id="wcTblElem" class="select"></select>
              </div>
            </div>
          `;
          renderElemSelect(tblDraft.elementKind || "all");
          document.getElementById("wcTblElKind")?.addEventListener("change", (ev) => {
            tblDraft.elementKind = ev.target.value;
            tblDraft.elementFilter = "";
            renderElemSelect(tblDraft.elementKind);
          });
        } else {
          dynBox.innerHTML = `
            <div class="ud-form-grid">
              <div class="form-row">
                <label>Event Category</label>
                <select id="wcTblCat" class="select">
                  <option value="">All Categories</option>
                  ${["AUTH", "DELEGATE", "RUNTIME", "SCRIPT", "SERVICE", "SECURITY", "AI"].map((c) => `<option value="${c}" ${tblDraft.category === c ? "selected" : ""}>${c}</option>`).join("")}
                </select>
              </div>
              <div class="form-row">
                <label>Default Keyword Filter (optional)</label>
                <input type="text" id="wcTblSearch" class="input" value="${esc(tblDraft.search)}" placeholder="e.g. MQTT, pump, bob" />
              </div>
            </div>
          `;
        }
      };

      renderTblDyn();
      modeSel?.addEventListener("change", renderTblDyn);
    } else if (w.type === "single_element") {
      const elems = state.scriptElements || [];
      const sel = document.getElementById("wcSeSelect");
      const searchInp = document.getElementById("wcSeSearch");
      const labelInp = document.getElementById("wcSeLabel");
      const hintBox = document.getElementById("wcSeHint");
      const unitRow = document.getElementById("wcSeUnitRow");
      const swRow = document.getElementById("wcSeSwitchValsRow");

      const KIND_HINTS = {
        switch: "Toggle Switch: displays the switch icon button (cyan ON / orange forced) with the explanation label underneath.",
        sensor: "Sensor (Read-Only): displays the live reading value (+ optional unit) with the explanation label underneath.",
        signal: "Signal (Read-Only): underscores (_) sent by the microcontroller are displayed to the user as spaces.",
        trigger: "Transmitter: user can enter text with spaces; spaces are replaced with underscores (_) when sent toward the microcontroller.",
        list: "List: renders a range slider when list values/names form a numeric span (>10 items or range), otherwise a drop-down list.",
      };

      const syncSeKindUi = (autoFillLabel) => {
        const idxVal = parseInt(sel?.value ?? "-1", 10);
        const picked = idxVal >= 0 ? elems[idxVal] : null;
        const kind = picked ? String(picked.elementKind || "switch") : String(cfg.elementKind || "switch");
        if (hintBox) {
          hintBox.textContent = KIND_HINTS[kind] || "";
        }
        if (unitRow) {
          unitRow.style.display = kind === "sensor" ? "" : "none";
        }
        if (swRow) {
          swRow.style.display = kind === "switch" ? "" : "none";
        }
        if (autoFillLabel && picked && labelInp) {
          labelInp.value = picked.label || "";
        }
      };

      syncSeKindUi(false);
      sel?.addEventListener("change", () => syncSeKindUi(true));
      searchInp?.addEventListener("input", () => {
        const q = searchInp.value.trim().toLowerCase();
        if (!sel) return;
        Array.from(sel.options).forEach((opt) => {
          opt.hidden = Boolean(q) && !opt.textContent.toLowerCase().includes(q);
        });
      });
    }
    document.getElementById("widgetConfigModal").classList.remove("hidden");
  }

  function applyWidgetConfigModal() {
    const idx = state.editingWidgetIdx;
    const w = state.draft?.widgets?.[idx];
    if (!w) return;
    w.title = document.getElementById("wcTitle").value.trim();
    w.colSpan = Math.max(1, Math.min(12, parseInt(document.getElementById("wcColSpan").value, 10) || 6));
    w.heightPx = Math.max(0, Math.min(1200, parseInt(document.getElementById("wcHeightPx").value, 10) || 0));
    w.newRow = document.getElementById("wcNewRow").checked;

    const cfg = w.config || {};
    if (w.type === "delegate") {
      cfg.delegateIndex = parseInt(document.getElementById("wcDelIndex").value, 10);
      cfg.compact = document.getElementById("wcDelCompact").checked;
    } else if (w.type === "viz2d") {
      cfg.vizWidgetId = document.getElementById("wcVizId").value;
    } else if (w.type === "nodemap") {
      cfg.interactive = document.getElementById("wcMapInteractive").checked;
      cfg.showLegend = document.getElementById("wcMapLegend").checked;
    } else if (w.type === "analytics") {
      const listHost = document.getElementById("wcAnaPlotsList");
      const plotsOut = [];
      if (listHost) {
        listHost.querySelectorAll(".wc-plot-box").forEach((box) => {
          const m = box.querySelector(".wc-p-mode")?.value || "system";
          const uSel = box.querySelector(".wc-p-user");
          const uOpt = uSel ? uSel.options[uSel.selectedIndex] : null;
          const isAdm = m === "user" && Boolean(uOpt && uOpt.dataset.admin === "1");
          const pickedElems = (m === "element" || m === "calculated")
            ? Array.from(box.querySelectorAll(".wc-p-elem-chk:checked")).map((cb) => cb.value)
            : [];
          const pickedLabels = {};
          const pickedRates = {};
          if (m === "element" || m === "calculated") {
            box.querySelectorAll(".wc-p-elem-alias").forEach((inp) => {
              const k = inp.dataset.elem;
              const v = inp.value.trim();
              if (k && v) pickedLabels[k] = v;
            });
          }
          if (m === "calculated") {
            box.querySelectorAll(".wc-p-elem-rate").forEach((inp) => {
              const k = inp.dataset.elem;
              const raw = inp.value.trim();
              const num = parseFloat(raw);
              if (k && raw !== "" && Number.isFinite(num)) {
                pickedRates[k] = num;
              }
            });
          }
          plotsOut.push({
            title: box.querySelector(".wc-p-title")?.value.trim() || "",
            xAxisTitle: box.querySelector(".wc-p-xlabel")?.value.trim() || "",
            yAxisTitle: box.querySelector(".wc-p-ylabel")?.value.trim() || "",
            trackMode: m,
            chartType: box.querySelector(".wc-p-type")?.value || "bar",
            theme: box.querySelector(".wc-p-theme")?.value || "ggplot2",
            window: box.querySelector(".wc-p-window")?.value || "24h",
            bucket: box.querySelector(".wc-p-bucket")?.value || "auto",
            category: box.querySelector(".wc-p-cat")?.value || "",
            groupBy: "typeName",
            plotGroupBy: box.querySelector(".wc-p-groupby")?.value || "auto",
            plotMetric: box.querySelector(".wc-p-metric")?.value || "count",
            showPoints: box.querySelector(".wc-p-pts")?.checked !== false,
            curveStyle: box.querySelector(".wc-p-curve")?.value || "auto",
            strokeWidth: parseFloat(box.querySelector(".wc-p-stroke")?.value || "2.2") || 2.2,
            barOrientation: box.querySelector(".wc-p-orient")?.value || "auto",
            barMode: box.querySelector(".wc-p-barmode")?.value || "stacked",
            showValues: Boolean(box.querySelector(".wc-p-showvals")?.checked),
            legendPosition: box.querySelector(".wc-p-legend")?.value || "auto",
            chartRole: (m === "element" || m === "calculated") ? "elements" : (m === "user" ? "actorIp" : "timeline"),
            subject: m === "user" && uSel ? uSel.value : "",
            isAdminFilter: isAdm,
            ipAddress: isAdm ? (box.querySelector(".wc-p-ip")?.value.trim() || "") : "",
            elementFilter: pickedElems.length === 1 ? pickedElems[0] : "",
            elementFilters: pickedElems,
            elementLabels: pickedLabels,
            elementRates: pickedRates,
            calcMode: m === "calculated" ? (box.querySelector(".wc-p-calcmode")?.value || "cumulative_total") : "cumulative_total",
            calcUnit: m === "calculated" ? (box.querySelector(".wc-p-calcunit")?.value.trim() ?? "kWh") : "kWh",
            targetFilter: m === "target" ? (box.querySelector(".wc-p-target")?.value || "") : "",
          });
        });
      }
      const p0 = plotsOut[0] || {};
      cfg.plotsLayout = document.getElementById("wcAnaPlotsLayout")?.value === "grid" ? "grid" : "stack";
      cfg.autoRefresh = document.getElementById("wcAnaAuto")?.checked !== false;
      cfg.plots = plotsOut;
      Object.assign(cfg, p0);
      delete cfg.title;
    } else if (w.type === "analytics_table") {
      const m = document.getElementById("wcTblMode")?.value || "user_activity";
      const uSel = document.getElementById("wcTblUser");
      const uOpt = uSel ? uSel.options[uSel.selectedIndex] : null;
      const isAdm = m === "user_activity" && Boolean(uOpt && uOpt.dataset.admin === "1");
      cfg.tableMode = m;
      cfg.window = document.getElementById("wcTblWindow")?.value || "24h";
      cfg.rowLimit = Math.max(5, Math.min(500, parseInt(document.getElementById("wcTblLimit")?.value || "25", 10) || 25));
      cfg.autoRefresh = document.getElementById("wcTblAuto")?.checked !== false;
      cfg.showIpColumn = Boolean(document.getElementById("wcTblShowIp")?.checked);
      cfg.showSearch = document.getElementById("wcTblShowSearch")?.checked !== false;
      cfg.compactRows = Boolean(document.getElementById("wcTblCompact")?.checked);
      cfg.userFilter = (m === "user_activity" || m === "delegate_logins") && uSel ? uSel.value : "";
      cfg.isAdminFilter = isAdm;
      cfg.ipAddress = isAdm ? (document.getElementById("wcTblIp")?.value.trim() || "") : "";
      cfg.targetFilter = (m === "user_activity" || m === "delegate_logins") ? (document.getElementById("wcTblTarget")?.value || "") : "";
      cfg.activityScope = m === "user_activity" ? (document.getElementById("wcTblScope")?.value || "all") : "all";
      cfg.elementKind = m === "element_changes" ? (document.getElementById("wcTblElKind")?.value || "all") : "all";
      cfg.elementFilter = m === "element_changes" ? (document.getElementById("wcTblElem")?.value || "") : "";
      cfg.category = m === "system_events" ? (document.getElementById("wcTblCat")?.value || "") : "";
      cfg.search = m === "system_events" ? (document.getElementById("wcTblSearch")?.value.trim() || "") : "";
    } else if (w.type === "system_resources") {
      cfg.layout = document.getElementById("wcResLayout")?.value === "bars" ? "bars" : "cards";
      cfg.refreshIntervalSec = Math.max(2, Math.min(60, parseInt(document.getElementById("wcResInterval")?.value || "3", 10) || 3));
      cfg.showCpu = document.getElementById("wcResCpu")?.checked !== false;
      cfg.showRam = document.getElementById("wcResRam")?.checked !== false;
      cfg.showDisk = document.getElementById("wcResDisk")?.checked !== false;
      cfg.showNetwork = document.getElementById("wcResNet")?.checked !== false;
      cfg.showNetworkBreakdown = document.getElementById("wcResNetBreakdown")?.checked !== false;
      cfg.alwaysShowNetworkTable = Boolean(document.getElementById("wcResAlwaysShowTable")?.checked);
      cfg.showSparkDetails = document.getElementById("wcResSpark")?.checked !== false;
      cfg.autoRefresh = document.getElementById("wcResAuto")?.checked !== false;
    } else if (w.type === "single_element") {
      const elems = state.scriptElements || [];
      const pickedIdx = parseInt(document.getElementById("wcSeSelect")?.value ?? "-1", 10);
      const picked = pickedIdx >= 0 ? elems[pickedIdx] : null;
      if (picked) {
        cfg.nodeIndex = Number(picked.nodeIndex) || 0;
        cfg.elementKind = String(picked.elementKind || "switch");
        cfg.readingVar = String(picked.readingVar || "");
        cfg.forceVar = String(picked.forceVar || "");
      }
      cfg.label = document.getElementById("wcSeLabel")?.value.trim() || (picked?.label || "");
      cfg.unit = cfg.elementKind === "sensor" ? (document.getElementById("wcSeUnit")?.value.trim() || "") : "";
      cfg.onValue = document.getElementById("wcSeOnVal")?.value.trim() || "1";
      cfg.offValue = document.getElementById("wcSeOffVal")?.value.trim() || "0";
    } else if (w.type === "clock") {
      cfg.clockStyle = document.getElementById("wcClkStyle").value;
      cfg.timeZone = document.getElementById("wcClkTz").value.trim();
      cfg.format24h = document.getElementById("wcClk24h").checked;
      cfg.showSeconds = document.getElementById("wcClkSec").checked;
      cfg.showDate = document.getElementById("wcClkDate").checked;
    } else if (w.type === "image") {
      cfg.imageSource = "ud";
      cfg.filename = document.getElementById("wcImgFile").value;
      cfg.imageRole = document.getElementById("wcImgRole").value === "photo" ? "photo" : "custom";
      cfg.fit = document.getElementById("wcImgFit").value;
      cfg.imageWidthPx = Math.max(0, Math.min(2400, parseInt(document.getElementById("wcImgWidth")?.value || "0", 10) || 0));
      const rawH = parseInt(document.getElementById("wcImgHeight")?.value || "180", 10);
      cfg.imageHeightPx = Math.max(0, Math.min(1200, isNaN(rawH) ? 180 : rawH));
      cfg.caption = document.getElementById("wcImgCaption").value.trim();
    }
    w.config = cfg;
    document.getElementById("widgetConfigModal").classList.add("hidden");
    renderLayoutPreview();
  }

  function triggerImageUpload(targetSelectId) {
    state.pendingUploadTargetSelectId = targetSelectId || null;
    const inp = document.getElementById("hiddenImageInput");
    inp.value = "";
    inp.click();
  }

  function renderImagesLibraryModal() {
    const grid = document.getElementById("imagesLibraryGrid");
    if (!grid) return;
    if (state.images.length === 0) {
      grid.innerHTML = `<div class="empty-state" style="grid-column:1 / -1;padding:24px;">No images uploaded yet.</div>`;
      return;
    }
    grid.innerHTML = state.images
      .map(
        (im) => `
      <div style="border:1px solid var(--border);border-radius:8px;padding:8px;background:var(--bg-card);display:flex;flex-direction:column;gap:6px;">
        <img class="ud-img-thumb" src="${esc(im.url)}" alt="${esc(im.filename)}" />
        <div style="font-size:11px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;" title="${esc(im.filename)}">${esc(im.filename)}</div>
        <button type="button" class="btn btn-xs btn-danger btn-del-lib-img" data-fn="${esc(im.filename)}">🗑 Delete</button>
      </div>`
      )
      .join("");

    grid.querySelectorAll(".btn-del-lib-img").forEach((b) => {
      b.addEventListener("click", async () => {
        const res = await fetch(`/api/user-dashboards/images/${encodeURIComponent(b.dataset.fn)}`, { method: "DELETE" });
        const data = await res.json();
        if (res.ok && data.ok) {
          state.images = data.images || [];
          renderImagesLibraryModal();
          if (state.draft) syncFormFromDraft();
        }
      });
    });
  }

  async function saveActiveDashboard() {
    const d = state.draft;
    if (!d) return;
    const payload = JSON.parse(JSON.stringify(d));
    try {
      const res = await fetch("/api/user-dashboards", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to save dashboard");
      }
      state.dashboards = data.dashboards || state.dashboards;
      selectDashboard(data.dashboard.id);
      showToast(`Saved dashboard at ${data.dashboard.url}`);
    } catch (err) {
      showToast(err.message || "Failed to save dashboard", true);
    }
  }

  async function deleteActiveDashboard() {
    const d = state.draft;
    if (!d) return;
    if (!d.id) {
      selectDashboard(state.dashboards[0]?.id || null);
      return;
    }
    if (!confirm(`Delete user dashboard "${d.title}" (/u/${d.slug})?`)) return;
    try {
      const res = await fetch(`/api/user-dashboards/${encodeURIComponent(d.id)}`, { method: "DELETE" });
      const data = await res.json();
      if (!res.ok || !data.ok) throw new Error(data.error || "Delete failed");
      state.dashboards = data.dashboards || [];
      selectDashboard(state.dashboards[0]?.id || null);
      showToast("Dashboard deleted");
    } catch (err) {
      showToast(err.message || "Delete failed", true);
    }
  }

  function bindEvents() {
    document.getElementById("btnNewDashboard").addEventListener("click", startNewDashboard);
    document.getElementById("btnEmptyCreate").addEventListener("click", startNewDashboard);
    document.getElementById("btnSaveDashboard").addEventListener("click", saveActiveDashboard);
    document.getElementById("btnDeleteDashboard").addEventListener("click", deleteActiveDashboard);

    document.getElementById("btnCopyUrl").addEventListener("click", async () => {
      if (!state.draft) return;
      const fullUrl = `${window.location.origin}/u/${state.draft.slug || "user"}`;
      try {
        await navigator.clipboard.writeText(fullUrl);
        showToast(`Copied ${fullUrl}`);
      } catch (_) {
        showToast(fullUrl);
      }
    });

    document.querySelectorAll(".ud-tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const tab = btn.dataset.tab;
        document.querySelectorAll(".ud-tab-btn").forEach((b) => {
          b.className = `btn btn-sm ${b.dataset.tab === tab ? "btn-primary" : "btn-secondary"} ud-tab-btn`;
        });
        document.getElementById("tabPanelLayout").classList.toggle("hidden", tab !== "layout");
        document.getElementById("tabPanelSettings").classList.toggle("hidden", tab !== "settings");
        document.getElementById("tabPanelCredentials").classList.toggle("hidden", tab !== "credentials");
      });
    });

    ["btnQuickBgPicker", "btnToolbarBgPicker", "btnTabOpenBgPicker"].forEach((id) => {
      document.getElementById(id)?.addEventListener("click", openBgPickerModal);
    });
    document.getElementById("btnCloseBgModal")?.addEventListener("click", () => document.getElementById("bgPickerModal").classList.add("hidden"));
    document.getElementById("btnDoneBgModal")?.addEventListener("click", () => document.getElementById("bgPickerModal").classList.add("hidden"));
    document.getElementById("btnClearBgImage")?.addEventListener("click", () => {
      if (!state.draft) return;
      state.draft.theme.bgImage = "";
      state.draft.theme.bgType = "gradient";
      updateBgSummaryLabel();
      renderBgPickerModal();
      renderLayoutPreview();
    });
    document.getElementById("btnBgUploadImage")?.addEventListener("click", () => {
      state.pendingUploadForBackground = true;
      triggerImageUpload(null);
    });
    document.querySelectorAll(".btn-bg-theme-preset").forEach((btn) => {
      btn.addEventListener("click", () => {
        if (!state.draft) return;
        const mode = normalizeStyleKey(btn.dataset.mode || "light");
        applyStylePresetToDraft(mode);
        if (btn.dataset.bgtype === "solid" && btn.dataset.color) {
          state.draft.theme.bgType = "solid";
          state.draft.theme.bgColor = btn.dataset.color;
        }
        syncFormFromDraft();
        renderBgPickerModal();
        renderLayoutPreview();
      });
    });

    document.querySelectorAll("#stylePresetGrid .ud-style-card").forEach((card) => {
      card.addEventListener("click", () => {
        if (!state.draft) return;
        applyStylePresetToDraft(card.dataset.style || "light");
        syncFormFromDraft();
        renderBgPickerModal();
        renderLayoutPreview();
      });
    });

    document.querySelectorAll(".btn-add-widget").forEach((btn) => {
      btn.addEventListener("click", () => {
        if (!state.draft) return;
        const type = btn.dataset.wtype;
        const meta = WIDGET_META[type] || { label: type, defaultSpan: 6 };
        const w = {
          id: "w_" + Math.random().toString(36).slice(2, 10),
          type,
          title: type === "single_element" ? "" : meta.label,
          colSpan: meta.defaultSpan,
          newRow: type === "image" || type === "nodemap",
          heightPx: type === "nodemap" ? 420 : type === "viz2d" ? 360 : 0,
          config: defaultWidgetConfig(type),
        };
        state.draft.widgets.push(w);
        renderLayoutPreview();
        openWidgetConfigModal(state.draft.widgets.length - 1);
      });
    });

    // Settings inputs
    const updateSlugUi = () => {
      if (!state.draft) return;
      const urlPath = `/u/${state.draft.slug || "user"}`;
      document.getElementById("lblLiveUrl").textContent = urlPath;
      document.getElementById("lnkOpenLive").href = urlPath;
    };
    document.getElementById("inpDashTitle").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.title = e.target.value;
      document.getElementById("editorHeading").textContent = state.draft.title || "User Dashboard";
    });
    document.getElementById("inpDashSubtitle").addEventListener("input", (e) => {
      if (state.draft) state.draft.subtitle = e.target.value;
    });
    document.getElementById("inpDashSlug").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.slugTouched = true;
      state.draft.slug = slugify(e.target.value);
      updateSlugUi();
    });
    document.getElementById("inpDashUsername").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.username = e.target.value.trim();
      state.draft.clearCredentials = false;
      if (!state.slugTouched && state.draft.username) {
        state.draft.slug = slugify(state.draft.username);
        document.getElementById("inpDashSlug").value = state.draft.slug;
        updateSlugUi();
      }
    });
    document.getElementById("inpDashPassword").addEventListener("input", (e) => {
      if (state.draft) {
        state.draft.password = e.target.value;
        state.draft.clearCredentials = false;
      }
    });
    document.getElementById("btnClearCreds").addEventListener("click", () => {
      if (!state.draft) return;
      state.draft.username = "";
      state.draft.password = "";
      state.draft.hasPassword = false;
      state.draft.users = [];
      state.draft.clearCredentials = true;
      syncFormFromDraft();
      showToast("Credentials cleared — Save Dashboard to enable anonymous access.");
    });

    document.getElementById("btnAddDashExtraUser")?.addEventListener("click", () => {
      if (!state.draft) return;
      if (!Array.isArray(state.draft.users)) state.draft.users = [];
      state.draft.users.push({ username: "", password: "", hasPassword: false });
      state.draft.clearCredentials = false;
      renderDashExtraUsers();
    });

    document.getElementById("selThemeMode").addEventListener("change", (e) => {
      if (!state.draft) return;
      applyStylePresetToDraft(e.target.value);
      syncFormFromDraft();
      renderBgPickerModal();
      renderLayoutPreview();
    });
    document.getElementById("inpAccentColor").addEventListener("input", (e) => {
      if (state.draft) state.draft.theme.accentColor = e.target.value;
    });
    document.getElementById("inpBgColor").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.bgType = "solid";
      state.draft.theme.bgColor = e.target.value;
      updateBgSummaryLabel();
      renderBgPickerModal();
      renderLayoutPreview();
    });
    document.getElementById("inpBgGradient").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.bgType = "gradient";
      state.draft.theme.bgGradient = e.target.value;
      updateBgSummaryLabel();
      renderBgPickerModal();
      renderLayoutPreview();
    });
    document.querySelectorAll(".ud-grad-chip").forEach((c) => {
      c.addEventListener("click", () => {
        if (!state.draft) return;
        state.draft.theme.bgType = "gradient";
        state.draft.theme.bgGradient = c.dataset.grad;
        document.getElementById("inpBgGradient").value = c.dataset.grad;
        updateBgSummaryLabel();
        renderBgPickerModal();
        renderLayoutPreview();
      });
    });

    document.getElementById("selAvatarImage").addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.avatarImage = e.target.value;
    });

    document.getElementById("chkShowBannerClock")?.addEventListener("change", (e) => {
      if (!state.draft) return;
      state.draft.theme.showBannerClock = e.target.checked;
      document.getElementById("bannerClockConfigBox")?.classList.toggle("hidden", !e.target.checked);
    });
    document.getElementById("selBannerClock24h")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.bannerClock24h = e.target.value !== "false";
    });
    document.getElementById("selBannerClockStyle")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.bannerClockStyle = e.target.value;
    });
    document.getElementById("inpBannerClockTz")?.addEventListener("input", (e) => {
      if (state.draft) state.draft.theme.bannerClockTz = e.target.value.trim();
    });
    document.getElementById("chkBannerClockSec")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.bannerClockSeconds = e.target.checked;
    });
    document.getElementById("chkBannerClockDate")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.bannerClockDate = e.target.checked;
    });
    document.getElementById("chkShowAiAssistant")?.addEventListener("change", (e) => {
      if (!state.draft) return;
      state.draft.theme.showAiAssistant = e.target.checked;
      document.getElementById("aiPermissionBox")?.classList.toggle("hidden", !e.target.checked);
    });
    document.getElementById("chkAiAllowControl")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.aiAllowControl = e.target.checked;
    });

    document.getElementById("rngBgOverlay").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.bgOverlayOpacity = Number(e.target.value) / 100;
      document.getElementById("lblBgOverlayVal").textContent = `${e.target.value}%`;
    });
    document.getElementById("rngCardOpacity").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.cardBgOpacity = Number(e.target.value) / 100;
      document.getElementById("lblCardOpacityVal").textContent = `${e.target.value}%`;
    });
    document.getElementById("rngCardRadius").addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.cardRadius = Number(e.target.value);
      document.getElementById("lblCardRadiusVal").textContent = `${e.target.value}px`;
      renderLayoutPreview();
    });
    document.getElementById("chkShowHeader").addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.showHeader = e.target.checked;
    });

    document.getElementById("selFontFamily")?.addEventListener("change", (e) => {
      if (state.draft) state.draft.theme.fontFamily = e.target.value || "system";
    });
    document.getElementById("rngFontSizePx")?.addEventListener("input", (e) => {
      if (!state.draft) return;
      const sz = Math.max(11, Math.min(28, parseInt(e.target.value, 10) || 14));
      state.draft.theme.fontSizePx = sz;
      document.getElementById("lblFontSizeVal").textContent = `${sz}px`;
    });
    document.getElementById("inpFontColor")?.addEventListener("input", (e) => {
      if (!state.draft) return;
      state.draft.theme.fontColor = e.target.value;
      document.getElementById("lblFontColorVal").textContent = String(e.target.value || "").toUpperCase();
    });
    document.getElementById("btnResetFontColor")?.addEventListener("click", () => {
      if (!state.draft) return;
      state.draft.theme.fontColor = "";
      document.getElementById("inpFontColor").value = (state.draft.theme.mode || "light") === "light" ? "#151b26" : "#e6edf3";
      document.getElementById("lblFontColorVal").textContent = "Auto (Theme)";
    });

    document.querySelectorAll(".btn-upload-target").forEach((b) => {
      b.addEventListener("click", () => triggerImageUpload(b.dataset.target));
    });
    document.getElementById("hiddenImageInput").addEventListener("change", async (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      const fd = new FormData();
      fd.append("file", file);
      try {
        const res = await fetch("/api/user-dashboards/images/upload", { method: "POST", body: fd });
        const data = await res.json();
        if (!res.ok || !data.ok) throw new Error(data.error || "Upload failed");
        state.images = data.images || state.images;
        if (state.pendingUploadForBackground && state.draft) {
          state.pendingUploadForBackground = false;
          state.draft.theme.bgType = "image";
          state.draft.theme.bgImage = data.filename;
          state.draft.theme.bgImageSource = "ud";
          updateBgSummaryLabel();
          renderBgPickerModal();
          renderLayoutPreview();
        }
        if (state.pendingUploadTargetSelectId) {
          const selId = state.pendingUploadTargetSelectId;
          state.pendingUploadTargetSelectId = null;
          const sel = document.getElementById(selId);
          if (sel) {
            sel.innerHTML = [`<option value="">— Choose —</option>`]
              .concat(state.images.map((im) => `<option value="${esc(im.filename)}">${esc(im.filename)}</option>`))
              .join("");
            sel.value = data.filename;
            sel.dispatchEvent(new Event("change"));
          }
        }
        if (!document.getElementById("imagesLibraryModal").classList.contains("hidden")) {
          renderImagesLibraryModal();
        }
        showToast(`Uploaded ${data.filename}`);
      } catch (err) {
        showToast(err.message || "Image upload failed", true);
      }
    });

    document.getElementById("btnCloseWcModal").addEventListener("click", () => document.getElementById("widgetConfigModal").classList.add("hidden"));
    document.getElementById("btnCancelWcModal").addEventListener("click", () => document.getElementById("widgetConfigModal").classList.add("hidden"));
    document.getElementById("btnSaveWcModal").addEventListener("click", applyWidgetConfigModal);

    document.getElementById("btnManageImages").addEventListener("click", () => {
      renderImagesLibraryModal();
      document.getElementById("imagesLibraryModal").classList.remove("hidden");
    });
    document.getElementById("btnUploadLibraryImage").addEventListener("click", () => triggerImageUpload(null));
    document.getElementById("btnCloseImagesModal").addEventListener("click", () => document.getElementById("imagesLibraryModal").classList.add("hidden"));
    document.getElementById("btnFooterCloseImages").addEventListener("click", () => document.getElementById("imagesLibraryModal").classList.add("hidden"));
  }

  async function init() {
    bindEvents();
    try {
      await loadStudioData();
      renderDashboardList();
      if (state.dashboards.length > 0) {
        selectDashboard(state.dashboards[0].id);
      }
    } catch (err) {
      showToast(err.message || "Failed to initialize Studio", true);
    }
  }

  init();
})();
