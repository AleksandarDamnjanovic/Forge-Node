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
    setTimeout(() => div.remove(), 3000);
  }

  function extractSlugFromPath() {
    const m = window.location.pathname.match(/^\/u\/([a-zA-Z0-9_-]+)/);
    return m ? m[1].toLowerCase() : "";
  }

  const slug = extractSlugFromPath();
  const TOKEN_KEY = `forge_ud_token_${slug}`;
  const CONFIG_CACHE_KEY = `forge_ud_cfg_${slug}`;
  const NODEMAP_CACHE_KEY = `forge_ud_nodemap_${slug}`;
  const urlParams = new URLSearchParams(window.location.search);
  const reloadRequested = urlParams.get("reload") === "1" || urlParams.get("ignoreCache") === "1";
  let consumeReloadForConfig = reloadRequested;
  let consumeReloadForNodemap = reloadRequested;
  const isAndroidMode = urlParams.get("android") === "1" || Boolean(window.FnDelegateAndroid);
  if (isAndroidMode) {
    document.body.classList.add("ud-android");
  }
  const hasAndroidBridge = Boolean(window.FnDelegateAndroid && typeof window.FnDelegateAndroid.getToken === "function");
  const bridgeToken = hasAndroidBridge ? String(window.FnDelegateAndroid.getToken() || "") : "";
  if (hasAndroidBridge) {
    if (bridgeToken) {
      localStorage.setItem(TOKEN_KEY, bridgeToken);
    } else {
      localStorage.removeItem(TOKEN_KEY);
    }
  }

  const runtime = {
    slug,
    token: hasAndroidBridge ? bridgeToken : (localStorage.getItem(TOKEN_KEY) || ""),
    config: null,
    refValues: new Map(), // "$1$f1" -> string
    varValues: new Map(), // "1:$f1" -> string
    refListeners: [],     // { matchFn, renderFn }
    resourceListeners: [],
    vizControllers: [],
    mapControllers: [],
    analyticsTimers: [],
    chartRedraws: [],
    clockTimers: [],
    sse: null,
    needResourceParts: false,
  };

  const focusState = {
    open: false,
    refListeners: [],
    resourceListeners: [],
    vizControllers: [],
    mapControllers: [],
    analyticsTimers: [],
    chartRedraws: [],
    clockTimers: [],
  };
  let activeMountTarget = runtime;

  const WIDGET_FALLBACK_TITLES = {
    delegate: "Delegate Panel",
    viz2d: "2D Visual",
    nodemap: "Node Map",
    analytics: "Analytics Plot",
    analytics_table: "Analytic Table",
    system_resources: "System Resources",
    single_element: "Single Element",
    clock: "Clock",
    image: "Image",
  };

  function readLocalJsonCache(key) {
    try {
      const raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : null;
    } catch (_) {
      return null;
    }
  }

  function writeLocalJsonCache(key, value) {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch (_) {}
  }

  function authHeaders(extra = {}) {
    const h = Object.assign({}, extra);
    if (runtime.token) {
      h["Authorization"] = `Bearer ${runtime.token}`;
    }
    return h;
  }

  function scopedImgUrl(source, filename) {
    if (!filename) return "";
    const params = [];
    if (runtime.token) params.push(`token=${encodeURIComponent(runtime.token)}`);
    if (reloadRequested) params.push("ignoreCache=1");
    const qs = params.length ? `?${params.join("&")}` : "";
    return `/api/u/${encodeURIComponent(runtime.slug)}/images/${encodeURIComponent(source)}/${encodeURIComponent(filename)}${qs}`;
  }

  function rewriteVizUrlsForScope(vizObj) {
    const copy = JSON.parse(JSON.stringify(vizObj));
    const fix = (url) => {
      if (!url) return url;
      const prefix = "/api/visualizations/2d/images/";
      if (String(url).startsWith(prefix)) {
        return scopedImgUrl("viz2d", String(url).slice(prefix.length));
      }
      return url;
    };
    copy.imageUrl = fix(copy.imageUrl);
    if (Array.isArray(copy.pages)) {
      copy.pages.forEach((p) => {
        p.imageUrl = fix(p.imageUrl);
      });
    }
    return copy;
  }

  const BRIGHT_DEFAULT_GRADIENTS = [
    "linear-gradient(135deg, #eef3fb 0%, #f4effa 52%, #faefe8 100%)",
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

  const FONT_FAMILY_MAP = {
    system: "system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif",
    clean: "'Segoe UI', 'Helvetica Neue', Arial, sans-serif",
    rounded: "'Trebuchet MS', 'Gill Sans', 'Segoe UI', sans-serif",
    geometric: "Verdana, Geneva, Tahoma, sans-serif",
    serif: "Georgia, 'Times New Roman', serif",
    classic: "'Palatino Linotype', 'Book Antiqua', Palatino, serif",
    mono: "ui-monospace, 'Cascadia Mono', 'SFMono-Regular', Menlo, Consolas, monospace",
  };

  const STYLE_PRESET_META = {
    light: { isLight: true, bg: "linear-gradient(135deg, #f1f5f9 0%, #e9eff7 52%, #eef2ff 100%)", solid: "#f1f5f9", accent: "#2f81f7", cardOpacity: 0.97, overlay: 0.0 },
    cyber_dark: { isLight: false, bg: "linear-gradient(135deg, #060b16 0%, #0d162c 55%, #111c36 100%)", solid: "#060b16", accent: "#38bdf8", cardOpacity: 0.78, overlay: 0.15 },
    obsidian: { isLight: false, bg: "linear-gradient(135deg, #050a14 0%, #0a1526 50%, #0d1e30 100%)", solid: "#050a14", accent: "#22d3ee", cardOpacity: 0.84, overlay: 0.15 },
    cobalt: { isLight: false, bg: "linear-gradient(135deg, #070d1b 0%, #0d1b38 50%, #10244a 100%)", solid: "#070d1b", accent: "#60a5fa", cardOpacity: 0.78, overlay: 0.15 },
    slate: { isLight: false, bg: "linear-gradient(135deg, #0f172a 0%, #1e293b 100%)", solid: "#0f172a", accent: "#38bdf8", cardOpacity: 0.88, overlay: 0.15 },
  };

  function normalizeStyleKey(raw) {
    const k = String(raw || "light").toLowerCase();
    if (k === "dark") return "cyber_dark";
    if (k === "midnight") return "cobalt";
    return STYLE_PRESET_META[k] ? k : "light";
  }

  function resolveEffectiveStyle(theme = {}) {
    const urlOverride = urlParams.get("style");
    let bridgeOverride = "";
    try {
      bridgeOverride = window.FnDelegateAndroid?.getStyleOverride?.() || "";
    } catch (_) {}
    const localOverride = localStorage.getItem(`forge_ud_style_${slug}`) || "";
    const chosen = urlOverride || bridgeOverride || localOverride;
    if (chosen && chosen !== "auto") {
      return { mode: normalizeStyleKey(chosen), isOverridden: true, rawChoice: chosen };
    }
    return { mode: normalizeStyleKey(theme.mode || "light"), isOverridden: false, rawChoice: "auto" };
  }

  function applyTheme(theme = {}) {
    const eff = resolveEffectiveStyle(theme);
    const mode = eff.mode;
    const meta = STYLE_PRESET_META[mode] || STYLE_PRESET_META.light;
    const isLight = meta.isLight;
    runtime.activeStyle = mode;

    document.body.classList.remove("ud-light", "ud-dark-glass", "ud-style-light", "ud-style-cyber_dark", "ud-style-obsidian", "ud-style-cobalt", "ud-style-slate");
    document.body.classList.add(isLight ? "ud-light" : "ud-dark-glass");
    document.body.classList.add(`ud-style-${mode}`);

    document.documentElement.style.setProperty("--ud-accent", eff.isOverridden ? meta.accent : (theme.accentColor || meta.accent));
    document.documentElement.style.setProperty("--ud-card-radius", `${Number(theme.cardRadius) || 14}px`);
    document.documentElement.style.setProperty("--ud-card-opacity", String(eff.isOverridden ? meta.cardOpacity : (theme.cardBgOpacity ?? meta.cardOpacity)));
    document.documentElement.style.setProperty("--ud-overlay-opacity", String(eff.isOverridden ? meta.overlay : (theme.bgOverlayOpacity ?? meta.overlay)));

    const fKey = String(theme.fontFamily || "system").toLowerCase();
    document.documentElement.style.setProperty("--ud-font-family", FONT_FAMILY_MAP[fKey] || FONT_FAMILY_MAP.system);
    const fSize = Math.max(11, Math.min(28, Number(theme.fontSizePx) || 14));
    document.documentElement.style.setProperty("--ud-font-size", `${fSize}px`);
    const customColor = /^#[0-9a-fA-F]{6}$/.test(String(theme.fontColor || "")) ? String(theme.fontColor) : "";
    const resolvedFontColor = customColor || (isLight ? "#0f172a" : "#f1f5f9");
    document.documentElement.style.setProperty("--ud-font-color", resolvedFontColor);
    if (customColor) {
      document.documentElement.style.setProperty("--text-main", customColor);
      document.documentElement.style.setProperty("--text-muted", `color-mix(in srgb, ${customColor} 68%, transparent)`);
    } else {
      document.documentElement.style.removeProperty("--text-main");
      document.documentElement.style.removeProperty("--text-muted");
    }

    const bgEl = document.getElementById("udBgLayer");
    if (bgEl) {
      const serverMode = normalizeStyleKey(theme.mode || "light");
      if (eff.isOverridden && mode !== serverMode) {
        bgEl.style.background = meta.bg;
      } else {
        const bgType = theme.bgType || "gradient";
        if (bgType === "image" && theme.bgImage) {
          const bgSrc = theme.bgImageSource === "viz2d" ? "viz2d" : "ud";
          bgEl.style.background = `${meta.solid} url("${scopedImgUrl(bgSrc, theme.bgImage)}") center / cover no-repeat`;
        } else if (bgType === "gradient") {
          const useServerGrad = isLight || !BRIGHT_DEFAULT_GRADIENTS.includes(theme.bgGradient);
          bgEl.style.background = (useServerGrad && theme.bgGradient) ? theme.bgGradient : meta.bg;
        } else {
          bgEl.style.background = theme.bgColor || meta.solid;
        }
      }
    }
  }

  function cleanupControllerPool(pool) {
    pool.refListeners = [];
    pool.resourceListeners = [];
    pool.vizControllers = [];
    pool.mapControllers.forEach((c) => {
      try { c.destroy(); } catch (_) {}
    });
    pool.mapControllers = [];
    pool.analyticsTimers.forEach((t) => clearInterval(t));
    pool.analyticsTimers = [];
    pool.chartRedraws = [];
    pool.clockTimers.forEach((t) => clearInterval(t));
    pool.clockTimers = [];
  }

  function closeAndroidCardFocus() {
    cleanupControllerPool(focusState);
    focusState.open = false;
    const overlay = document.getElementById("udAndroidFocusOverlay");
    const host = document.getElementById("udFocusCardHost");
    if (overlay) overlay.classList.add("hidden");
    if (host) host.innerHTML = "";
    try { window.FnDelegateAndroid?.onFocusOpenChanged?.(false); } catch (_) {}
  }

  window.__udCloseCardFocus = closeAndroidCardFocus;

  function cleanupControllers() {
    closeAndroidCardFocus();
    cleanupControllerPool(runtime);
    if (runtime.sse) {
      try { runtime.sse.close(); } catch (_) {}
      runtime.sse = null;
    }
  }

  function notifyValueListeners() {
    for (const lst of runtime.refListeners) {
      try { lst(); } catch (_) {}
    }
    for (const lst of focusState.refListeners) {
      try { lst(); } catch (_) {}
    }
    for (const vc of runtime.vizControllers) {
      try { vc.redraw(); } catch (_) {}
    }
    for (const vc of focusState.vizControllers) {
      try { vc.redraw(); } catch (_) {}
    }
  }

  function applyTelemetryMaps(refValsObj, varValsObj, singleNodeIdx, singleVarName, singleVal) {
    if (refValsObj && typeof refValsObj === "object") {
      for (const [k, v] of Object.entries(refValsObj)) {
        const s = v === null || v === undefined ? "" : String(v);
        runtime.refValues.set(k, s);
        const mm = k.match(/^\$([0-9]+)(\$[A-Za-z0-9_]+)$/);
        if (mm) {
          runtime.varValues.set(`${mm[1]}:${mm[2]}`, s);
        }
      }
    }
    if (varValsObj && typeof varValsObj === "object") {
      for (const [k, v] of Object.entries(varValsObj)) {
        const s = v === null || v === undefined ? "" : String(v);
        runtime.varValues.set(k, s);
        const sep = k.indexOf(":");
        if (sep > 0) {
          const nIdx = k.slice(0, sep);
          const vName = k.slice(sep + 1);
          runtime.refValues.set(`$${nIdx}${vName}`, s);
        }
      }
    }
    if (singleNodeIdx !== undefined && singleNodeIdx !== null && singleVarName) {
      const nv = singleVarName.startsWith("$") ? singleVarName : `$${singleVarName}`;
      const s = singleVal === null || singleVal === undefined ? "" : String(singleVal);
      runtime.varValues.set(`${singleNodeIdx}:${nv}`, s);
      runtime.refValues.set(`$${singleNodeIdx}${nv}`, s);
    }
    notifyValueListeners();
  }

  function closeLiveStream() {
    if (runtime.sse) {
      try { runtime.sse.close(); } catch (_) {}
      runtime.sse = null;
    }
  }

  function openLiveStream(forceReopen = false) {
    if (typeof document !== "undefined" && document.hidden) {
      return;
    }
    const widgets = runtime.config?.widgets || [];
    const hasLive = widgets.some((w) => w.type === "delegate" || w.type === "viz2d" || w.type === "single_element");
    const hasRes = widgets.some((w) => w.type === "system_resources");
    const dot = document.getElementById("udStatusDot");
    const lbl = document.getElementById("udStatusLabel");
    if (!hasLive && !hasRes) {
      if (dot) dot.classList.remove("connecting");
      if (lbl) lbl.textContent = "System Online";
      return;
    }
    if (runtime.sse && !forceReopen) {
      return;
    }
    closeLiveStream();
    const params = [];
    if (runtime.token) params.push(`token=${encodeURIComponent(runtime.token)}`);
    if (hasRes) params.push(`includeParts=${runtime.needResourceParts ? "1" : "0"}`);
    const q = params.length ? `?${params.join("&")}` : "";
    const es = new EventSource(`/api/u/${encodeURIComponent(runtime.slug)}/stream${q}`);
    runtime.sse = es;

    const setStatus = (conn) => {
      if (!hasLive) {
        if (dot) dot.classList.remove("connecting");
        if (lbl) lbl.textContent = "System Online";
        return;
      }
      if (dot) dot.classList.toggle("connecting", !conn);
      if (lbl) lbl.textContent = conn ? "System Online" : "Connecting…";
    };

    es.addEventListener("snapshot", (ev) => {
      try {
        const d = JSON.parse(ev.data);
        setStatus(Boolean(d.mqttConnected));
        applyTelemetryMaps(d.refValues, d.varValues);
      } catch (_) {}
    });
    es.addEventListener("status", (ev) => {
      try {
        const d = JSON.parse(ev.data);
        setStatus(Boolean(d.connected));
      } catch (_) {}
    });
    es.addEventListener("telemetry", (ev) => {
      try {
        const d = JSON.parse(ev.data);
        applyTelemetryMaps(d.refValues, d.varValues, d.nodeIndex, d.varName, d.value);
      } catch (_) {}
    });
    es.addEventListener("resources", (ev) => {
      try {
        const d = JSON.parse(ev.data);
        for (const lst of runtime.resourceListeners) {
          try { lst(d); } catch (_) {}
        }
        for (const lst of focusState.resourceListeners) {
          try { lst(d); } catch (_) {}
        }
      } catch (_) {}
    });
    es.onerror = () => setStatus(false);
  }

  window.__udSyncStreamParts = () => openLiveStream(true);
  if (typeof document !== "undefined") {
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) {
        closeLiveStream();
      } else if (runtime.config) {
        openLiveStream(false);
      }
    });
    window.addEventListener("beforeunload", closeLiveStream);
  }

  async function sendScopedWrite(payload) {
    const res = await fetch(`/api/u/${encodeURIComponent(runtime.slug)}/write`, {
      method: "POST",
      headers: authHeaders({ "Content-Type": "application/json" }),
      body: JSON.stringify(payload),
    });
    const data = await res.json().catch(() => ({}));
    if (res.status === 401) {
      try { window.FnDelegateAndroid?.onAuthExpired?.(); } catch (_) {}
      showLoginScreen(runtime.config);
      throw new Error("Session expired");
    }
    if (!res.ok || !data.ok) {
      throw new Error(data.error || "Write rejected");
    }
    return data;
  }

  /* ----------------------------------------------------------------------
   * 1. Delegate Panel Widget Renderer
   * ---------------------------------------------------------------------- */
  function resolveDelegateSyncState(item) {
    const mRefs = Array.isArray(item.memberRefs) && item.memberRefs.length ? item.memberRefs : [item.ref];
    const cRefs = Array.isArray(item.companionRefs) && item.companionRefs.length
      ? item.companionRefs
      : (item.companionRef ? [item.companionRef] : []);

    let firstForce = null;
    let forceMixed = false;
    for (const r of mRefs) {
      const fv = String(runtime.refValues.get(r) ?? "").trim();
      if (fv !== "") {
        if (firstForce === null) firstForce = fv;
        else if (firstForce !== fv) forceMixed = true;
      }
    }
    if (firstForce !== null) {
      for (const r of mRefs) {
        if (String(runtime.refValues.get(r) ?? "").trim() === "") {
          forceMixed = true;
          break;
        }
      }
      return { isForced: true, mixed: forceMixed, activeVal: firstForce, hasCompanion: cRefs.length > 0 };
    }
    if (cRefs.length > 0) {
      let firstProg = null;
      let progMixed = false;
      for (const cr of cRefs) {
        const pv = String(runtime.refValues.get(cr) ?? "").trim();
        if (pv !== "") {
          if (firstProg === null) firstProg = pv;
          else if (firstProg !== pv) progMixed = true;
        }
      }
      if (firstProg !== null) {
        return { isForced: false, mixed: progMixed, activeVal: firstProg, hasCompanion: true };
      }
    }
    const direct = String(runtime.refValues.get(item.ref) ?? "").trim();
    return { isForced: direct !== "", mixed: false, activeVal: direct, hasCompanion: cRefs.length > 0 };
  }

  function renderDelegateItemNode(widgetId, item) {
    const wrap = document.createElement("div");
    wrap.className = "ud-del-item";

    const role = String(item.role || "");
    const kind = String(item.kind || "sensor");
    const writable = Boolean(item.writable);

    if (role === "group" && Array.isArray(item.subItems)) {
      const head = document.createElement("div");
      head.className = "ud-del-row";
      const title = document.createElement("strong");
      title.textContent = `🔗 ${item.label || "Group"}`;
      head.appendChild(title);

      const forceSubs = item.subItems.filter((s) => String(s.role || "").endsWith("_force"));
      if (forceSubs.length > 0) {
        const relAll = document.createElement("button");
        relAll.type = "button";
        relAll.className = "btn btn-xs ud-release-all-btn";
        relAll.textContent = "Release All";
        relAll.addEventListener("click", async () => {
          for (const fs of forceSubs) {
            runtime.refValues.set(fs.ref, "");
            notifyValueListeners();
            try { await sendScopedWrite({ widgetId, ref: fs.ref, value: "" }); } catch (e) { showToast(e.message, true); }
          }
        });
        head.appendChild(relAll);
      }
      wrap.appendChild(head);
      const subHost = document.createElement("div");
      subHost.style.cssText = "display:flex;flex-direction:column;gap:8px;padding-left:8px;border-left:2px solid var(--ud-accent);";
      for (const sub of item.subItems) {
        subHost.appendChild(renderDelegateItemNode(widgetId, sub));
      }
      wrap.appendChild(subHost);
      return wrap;
    }

    // Strictly read-only sensor/signal/programmable item (NO write controls!)
    if (!writable || kind === "sensor" || role === "sensor") {
      const row = document.createElement("div");
      row.className = "ud-del-row";
      const lbl = document.createElement("span");
      lbl.style.fontWeight = "600";
      lbl.textContent = `🌡️ ${item.label || item.varName || "Sensor"}`;
      const pill = document.createElement("span");
      pill.className = "ud-val-pill";
      pill.style.color = "#2ea043";
      const updateSensor = () => {
        const raw = String(runtime.refValues.get(item.ref) ?? "").trim();
        const u = item.unit ? ` ${item.unit}` : "";
        pill.textContent = raw === "" ? "—" : `${raw}${u}`;
      };
      updateSensor();
      activeMountTarget.refListeners.push(updateSensor);
      row.appendChild(lbl);
      row.appendChild(pill);
      wrap.appendChild(row);
      return wrap;
    }

    // Switch Force
    if (role === "switch_force") {
      const row = document.createElement("div");
      row.className = "ud-del-row";
      const lbl = document.createElement("span");
      lbl.style.fontWeight = "600";
      lbl.textContent = item.label || item.varName;

      const btns = document.createElement("div");
      btns.className = "ud-switch-wrap";

      const swBtn = document.createElement("button");
      swBtn.type = "button";
      swBtn.className = "ud-toggle-switch";
      swBtn.setAttribute("role", "switch");
      swBtn.setAttribute("aria-label", item.label || item.varName || "Switch");
      const thumb = document.createElement("span");
      thumb.className = "ud-toggle-thumb";
      swBtn.appendChild(thumb);

      const btnRel = document.createElement("button");
      btnRel.type = "button";
      btnRel.className = "btn btn-xs btn-secondary";
      btnRel.textContent = "↺";
      btnRel.title = "Release force";

      const updateSw = () => {
        const rs = resolveDelegateSyncState(item);
        const on = rs.activeVal === "1" || rs.activeVal.toLowerCase() === "true" || rs.activeVal.toLowerCase() === "on";
        swBtn.setAttribute("aria-checked", on ? "true" : "false");
        swBtn.classList.toggle("is-on", on);
        swBtn.classList.toggle("is-forced", rs.isForced);
        btnRel.disabled = !rs.isForced;
        btnRel.style.opacity = rs.isForced ? "1" : "0.4";
      };
      updateSw();
      activeMountTarget.refListeners.push(updateSw);

      swBtn.addEventListener("click", async () => {
        const rs = resolveDelegateSyncState(item);
        const curOn = rs.activeVal === "1" || rs.activeVal.toLowerCase() === "true" || rs.activeVal.toLowerCase() === "on";
        const nextVal = curOn ? "0" : "1";
        runtime.refValues.set(item.ref, nextVal);
        updateSw();
        try { await sendScopedWrite({ widgetId, ref: item.ref, value: nextVal }); } catch (e) { showToast(e.message, true); }
      });
      btnRel.addEventListener("click", async () => {
        runtime.refValues.set(item.ref, "");
        updateSw();
        try { await sendScopedWrite({ widgetId, ref: item.ref, value: "" }); } catch (e) { showToast(e.message, true); }
      });

      btns.appendChild(swBtn);
      btns.appendChild(btnRel);
      row.appendChild(lbl);
      row.appendChild(btns);
      wrap.appendChild(row);
      return wrap;
    }

    // List / List Force
    if ((role === "list" || role === "list_force") && Array.isArray(item.options) && item.options.length > 0) {
      const top = document.createElement("div");
      top.className = "ud-del-row";
      const lbl = document.createElement("span");
      lbl.style.fontWeight = "600";
      lbl.textContent = item.label || item.varName;
      const right = document.createElement("div");
      right.style.cssText = "display:flex;align-items:center;gap:6px;";
      const badge = document.createElement("span");
      badge.className = "ud-val-pill";
      right.appendChild(badge);
      let btnRel = null;
      if (role === "list_force") {
        btnRel = document.createElement("button");
        btnRel.type = "button";
        btnRel.className = "btn btn-xs btn-secondary";
        btnRel.textContent = "↺";
        btnRel.addEventListener("click", async () => {
          runtime.refValues.set(item.ref, "");
          if (Array.isArray(item.memberRefs)) item.memberRefs.forEach((mr) => runtime.refValues.set(mr, ""));
          notifyValueListeners();
          try { await sendScopedWrite({ widgetId, ref: item.ref, value: "" }); } catch (e) { showToast(e.message, true); }
        });
        right.appendChild(btnRel);
      }
      top.appendChild(lbl);
      top.appendChild(right);
      wrap.appendChild(top);

      const useSlider = item.options.length > 10 || item.syncGroup;
      if (useSlider) {
        const slider = document.createElement("input");
        slider.type = "range";
        slider.min = "0";
        slider.max = String(item.options.length - 1);
        slider.style.width = "100%";
        slider.addEventListener("change", async () => {
          const val = item.options[Number(slider.value)]?.value ?? slider.value;
          runtime.refValues.set(item.ref, val);
          if (Array.isArray(item.memberRefs)) item.memberRefs.forEach((mr) => runtime.refValues.set(mr, val));
          notifyValueListeners();
          try { await sendScopedWrite({ widgetId, ref: item.ref, value: val }); } catch (e) { showToast(e.message, true); }
        });
        wrap.appendChild(slider);

        const updateListSlider = () => {
          const rs = resolveDelegateSyncState(item);
          const optIdx = item.options.findIndex((o) => String(o.value) === String(rs.activeVal));
          if (optIdx >= 0) slider.value = String(optIdx);
          const optLbl = optIdx >= 0 ? item.options[optIdx].label : (rs.activeVal || "—");
          badge.textContent = rs.isForced ? optLbl : (rs.hasCompanion && rs.activeVal ? `Auto: ${optLbl}` : "—");
          badge.style.color = rs.isForced ? "#ea580c" : "#2ea043";
          if (btnRel) btnRel.disabled = !rs.isForced;
        };
        updateListSlider();
        activeMountTarget.refListeners.push(updateListSlider);
      } else {
        const pills = document.createElement("div");
        pills.className = "ud-opt-pills";
        const btns = item.options.map((opt) => {
          const b = document.createElement("button");
          b.type = "button";
          b.className = "ud-opt-pill";
          b.textContent = opt.label;
          b.addEventListener("click", async () => {
            runtime.refValues.set(item.ref, opt.value);
            if (Array.isArray(item.memberRefs)) item.memberRefs.forEach((mr) => runtime.refValues.set(mr, opt.value));
            notifyValueListeners();
            try { await sendScopedWrite({ widgetId, ref: item.ref, value: opt.value }); } catch (e) { showToast(e.message, true); }
          });
          pills.appendChild(b);
          return { b, val: String(opt.value), lbl: opt.label };
        });
        wrap.appendChild(pills);

        const updateListPills = () => {
          const rs = resolveDelegateSyncState(item);
          btns.forEach(({ b, val }) => {
            b.classList.remove("active-force", "active-prog");
            if (String(rs.activeVal) === val) {
              b.classList.add(rs.isForced ? "active-force" : "active-prog");
            }
          });
          const match = btns.find((x) => x.val === String(rs.activeVal));
          badge.textContent = match ? (rs.isForced ? match.lbl : `Auto: ${match.lbl}`) : (rs.activeVal || "—");
          badge.style.color = rs.isForced ? "#ea580c" : "#2ea043";
          if (btnRel) btnRel.disabled = !rs.isForced;
        };
        updateListPills();
        activeMountTarget.refListeners.push(updateListPills);
      }
      return wrap;
    }

    // Standard variable / trigger / trigger_force / fun / switch
    if (role === "fun" || role === "switch" || kind === "switch") {
      const row = document.createElement("div");
      row.className = "ud-del-row";
      const lbl = document.createElement("span");
      lbl.style.fontWeight = "600";
      lbl.textContent = item.label || item.varName;

      const wrapRight = document.createElement("div");
      wrapRight.className = "ud-switch-wrap";
      const swBtn = document.createElement("button");
      swBtn.type = "button";
      swBtn.className = "ud-toggle-switch";
      swBtn.setAttribute("role", "switch");
      swBtn.setAttribute("aria-label", item.label || item.varName || "Switch");
      const thumb = document.createElement("span");
      thumb.className = "ud-toggle-thumb";
      swBtn.appendChild(thumb);

      const updateToggle = () => {
        const cur = String(runtime.refValues.get(item.ref) ?? "0").trim();
        const on = cur === "1" || cur.toLowerCase() === "true" || cur.toLowerCase() === "on";
        swBtn.setAttribute("aria-checked", on ? "true" : "false");
        swBtn.classList.toggle("is-on", on);
      };
      updateToggle();
      activeMountTarget.refListeners.push(updateToggle);
      swBtn.addEventListener("click", async () => {
        const cur = String(runtime.refValues.get(item.ref) ?? "0").trim();
        const on = cur === "1" || cur.toLowerCase() === "true" || cur.toLowerCase() === "on";
        const nextVal = on ? "0" : "1";
        runtime.refValues.set(item.ref, nextVal);
        updateToggle();
        try { await sendScopedWrite({ widgetId, ref: item.ref, value: nextVal }); } catch (e) { showToast(e.message, true); }
      });
      wrapRight.appendChild(swBtn);
      row.appendChild(lbl);
      row.appendChild(wrapRight);
      wrap.appendChild(row);
      return wrap;
    }

    // Variable / Control / Trigger input + Apply
    const top = document.createElement("div");
    top.className = "ud-del-row";
    const lbl = document.createElement("span");
    lbl.style.fontWeight = "600";
    lbl.textContent = item.label || item.varName;
    const badge = document.createElement("span");
    badge.className = "ud-val-pill";
    const right = document.createElement("div");
    right.style.cssText = "display:flex;align-items:center;gap:6px;";
    right.appendChild(badge);

    let btnRel = null;
    if (role === "trigger_force") {
      btnRel = document.createElement("button");
      btnRel.type = "button";
      btnRel.className = "btn btn-xs btn-secondary";
      btnRel.textContent = "↺";
      btnRel.addEventListener("click", async () => {
        runtime.refValues.set(item.ref, "");
        notifyValueListeners();
        try { await sendScopedWrite({ widgetId, ref: item.ref, value: "" }); } catch (e) { showToast(e.message, true); }
      });
      right.appendChild(btnRel);
    }
    top.appendChild(lbl);
    top.appendChild(right);
    wrap.appendChild(top);

    const inpRow = document.createElement("div");
    inpRow.style.cssText = "display:flex;gap:6px;";
    const inp = document.createElement("input");
    inp.type = "text";
    inp.className = "input input-sm";
    inp.placeholder = "New value";
    const sendBtn = document.createElement("button");
    sendBtn.type = "button";
    sendBtn.className = "btn btn-xs btn-primary";
    sendBtn.textContent = "Apply";
    sendBtn.addEventListener("click", async () => {
      const val = inp.value.trim();
      if (!val) return;
      runtime.refValues.set(item.ref, val);
      notifyValueListeners();
      try {
        await sendScopedWrite({ widgetId, ref: item.ref, value: val });
        inp.value = "";
      } catch (e) {
        showToast(e.message, true);
      }
    });
    inpRow.appendChild(inp);
    inpRow.appendChild(sendBtn);
    wrap.appendChild(inpRow);

    const updateCtrl = () => {
      const rs = resolveDelegateSyncState(item);
      badge.textContent = rs.activeVal === "" ? "—" : (item.unit ? `${rs.activeVal} ${item.unit}` : rs.activeVal);
      if (btnRel) btnRel.disabled = !rs.isForced;
    };
    updateCtrl();
    activeMountTarget.refListeners.push(updateCtrl);

    return wrap;
  }

  function mountDelegateWidget(bodyEl, widget) {
    const del = widget.delegate;
    if (!del || !Array.isArray(del.items) || del.items.length === 0) {
      bodyEl.innerHTML = `<div style="color:var(--text-muted);font-size:12px;padding:12px;">Delegate node unavailable or has no assigned items.</div>`;
      return;
    }
    const list = document.createElement("div");
    list.className = "ud-del-list";
    for (const item of del.items) {
      list.appendChild(renderDelegateItemNode(widget.id, item));
    }
    bodyEl.appendChild(list);
  }

  /* ----------------------------------------------------------------------
   * 2. 2D Visual Widget Renderer (via ForgeNodeViz2d.render2dCanvas)
   * ---------------------------------------------------------------------- */
  function createScopedVizStore(enrichedViz, widgetId) {
    const nodesMeta = new Map();
    for (const nm of enrichedViz.nodesMeta || []) {
      nodesMeta.set(Number(nm.index), nm);
      for (const [vn, iv] of Object.entries(nm.initialVars || {})) {
        const key = `${nm.index}:${vn.startsWith("$") ? vn : "$" + vn}`;
        if (!runtime.varValues.has(key)) {
          runtime.varValues.set(key, String(iv ?? ""));
        }
      }
    }

    const getVarState = (nodeIndex, varName) => {
      if (!varName) return { value: "", isLive: false };
      const nv = varName.startsWith("$") ? varName : `$${varName}`;
      const val = runtime.varValues.get(`${nodeIndex}:${nv}`);
      return { value: val ?? "", isLive: true };
    };

    const resolveForceVar = (item, allowFallback = false) => {
      const fv = String(item?.forceVar ?? "").trim();
      if (fv && fv.toLowerCase() !== "null") return fv.startsWith("$") ? fv : `$${fv}`;
      return allowFallback ? String(item?.readingVar ?? "").trim() : "";
    };

    return {
      getVarState,
      resolveForceVar,
      getNode: (idx) => nodesMeta.get(Number(idx)) || null,
      getTopicActivity: () => ({ count: 0, updatedAt: "" }),
      getSwitchState: (item) => {
        const nIdx = Number(item.nodeIndex);
        const effForce = resolveForceVar(item, false);
        const rState = getVarState(nIdx, item.readingVar);
        const fState = effForce ? getVarState(nIdx, effForce) : { value: "" };
        const fTrim = String(fState.value ?? "").trim();
        const isForced = Boolean(effForce) && fTrim !== "" && fTrim.toLowerCase() !== "null";
        const activeVal = isForced ? fTrim : String(rState.value ?? "").trim();
        const onVal = String(item.onValue ?? "1").trim();
        const offVal = String(item.offValue ?? "0").trim();
        return { isOn: activeVal === onVal, isForced, activeVal, readingVal: rState.value, forceVal: fState.value, isLive: true, onVal, offVal };
      },
      getListMetaForItem: (item) => {
        const nm = nodesMeta.get(Number(item.nodeIndex));
        if (!nm || !Array.isArray(nm.lists)) return null;
        const effForce = resolveForceVar(item, false);
        const found = nm.lists.find((l) => (item.readingVar && l.state === item.readingVar) || (effForce && l.force === effForce));
        if (!found || !Array.isArray(found.options)) return null;
        const arr = found.options.map((o) => ({ value: String(o.value), label: String(o.label) }));
        arr.isRangeList = Boolean(found.isRangeList);
        return arr;
      },
      writeVar: async (nodeIndex, varName, rawVal) => {
        try {
          const valStr = rawVal === null || rawVal === undefined ? "" : String(rawVal);
          runtime.varValues.set(`${nodeIndex}:${varName.startsWith("$") ? varName : "$" + varName}`, valStr);
          notifyValueListeners();
          await sendScopedWrite({ widgetId, nodeIndex, varName, value: valStr });
        } catch (e) {
          showToast(e.message, true);
        }
      },
    };
  }

  function mountViz2dWidget(bodyEl, widget) {
    if (!widget.viz2d || !window.ForgeNodeViz2d) {
      bodyEl.innerHTML = `<div style="color:var(--text-muted);font-size:12px;padding:12px;">2D Visualization not found.</div>`;
      return;
    }
    const scopedViz = rewriteVizUrlsForScope(widget.viz2d);
    const liveStore = createScopedVizStore(scopedViz, widget.id);
    const canvasHost = document.createElement("div");
    canvasHost.style.width = "100%";
    bodyEl.appendChild(canvasHost);

    let pageIdx = 0;
    const redraw = () => {
      window.ForgeNodeViz2d.render2dCanvas({
        container: canvasHost,
        widget: scopedViz,
        liveStore,
        mode: "live",
        pageIndex: pageIdx,
        onPageChange: (nextIdx) => {
          pageIdx = nextIdx;
          redraw();
        },
      });
    };
    redraw();
    activeMountTarget.vizControllers.push({ redraw });
  }

  /* ----------------------------------------------------------------------
   * 3. Node Map Widget Renderer (via ForgeNodeMap)
   * ---------------------------------------------------------------------- */
  function mountNodeMapWidget(bodyEl, widget, opts = {}) {
    if (!window.ForgeNodeMap) {
      bodyEl.innerHTML = `<div style="color:var(--text-muted);font-size:12px;">Node Map engine unavailable.</div>`;
      return;
    }
    const cfg = widget.config || {};
    const allowInteractive = opts.isFocus ? true : (opts.isCompactPreview ? false : Boolean(cfg.interactive));
    const stage = document.createElement("div");
    stage.style.cssText = opts.isCompactPreview
      ? "width:100%;flex:1;min-height:120px;position:relative;"
      : (opts.isFocus
          ? "width:100%;flex:1;min-height:60vh;position:relative;"
          : "width:100%;flex:1;min-height:260px;position:relative;");
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    svg.setAttribute("class", "ud-map-svg");
    svg.setAttribute("viewBox", "0 0 1400 920");
    svg.setAttribute("preserveAspectRatio", "xMidYMid meet");
    stage.appendChild(svg);
    bodyEl.appendChild(stage);

    const ctrl = window.ForgeNodeMap.createNodeMapController({
      svg,
      stage: allowInteractive ? stage : null,
      interactive: allowInteractive,
      autoFitViewBox: true,
      idPrefix: `ud-map-${opts.isFocus ? "focus-" : ""}${widget.id}-`,
      pollMs: 5000,
      stateFetcher: async () => {
        const cachedMap = readLocalJsonCache(NODEMAP_CACHE_KEY);
        const bypass = consumeReloadForNodemap;
        consumeReloadForNodemap = false;
        const qs = [];
        if (bypass) {
          qs.push("ignoreCache=1");
        } else if (cachedMap?.nodesHash && Array.isArray(cachedMap.nodes)) {
          qs.push(`knownNodesHash=${encodeURIComponent(cachedMap.nodesHash)}`);
        }
        const url = `/api/u/${encodeURIComponent(runtime.slug)}/nodemap${qs.length ? `?${qs.join("&")}` : ""}`;
        const res = await fetch(url, { headers: authHeaders(), cache: bypass ? "reload" : "no-store" });
        if (!res.ok) return null;
        const json = await res.json();
        if (json?.unchanged && cachedMap && Array.isArray(cachedMap.nodes)) {
          return { ok: true, nodes: cachedMap.nodes, sys: json.sys };
        }
        if (json?.nodesHash && Array.isArray(json.nodes)) {
          writeLocalJsonCache(NODEMAP_CACHE_KEY, { nodesHash: json.nodesHash, nodes: json.nodes });
        }
        return json;
      },
    });
    ctrl.start();
    activeMountTarget.mapControllers.push(ctrl);
  }

  /* ----------------------------------------------------------------------
   * 4. Analytics Plot Widget Renderer (via ForgeAnalyticsCharts + Vega-Lite)
   * ---------------------------------------------------------------------- */
  function mountAnalyticsWidget(bodyEl, widget, opts = {}) {
    const cfg = widget.config || {};
    const plots = (Array.isArray(cfg.plots) && cfg.plots.length > 0) ? cfg.plots : [cfg];
    const layoutMode = cfg.plotsLayout === "grid" ? "grid" : "stack";
    const pool = activeMountTarget;

    const wrap = document.createElement("div");
    wrap.className = `ud-charts-wrap layout-${layoutMode}`;
    bodyEl.appendChild(wrap);

    const mountSinglePlot = (pCfg) => {
      const slot = document.createElement("div");
      slot.className = "ud-subplot-slot";
      if (pCfg.title) {
        const subLbl = document.createElement("div");
        subLbl.className = "ud-subplot-title";
        subLbl.textContent = pCfg.title;
        slot.appendChild(subLbl);
      }
      const hostDiv = document.createElement("div");
      hostDiv.className = "ud-chart-host";
      const plotDiv = document.createElement("div");
      plotDiv.style.cssText = "width:100%;max-width:100%;min-width:0;display:flex;align-items:center;justify-content:center;overflow:hidden;";
      hostDiv.appendChild(plotDiv);
      slot.appendChild(hostDiv);
      wrap.appendChild(slot);

      const ANA_CACHE_PREFIX = `forge_ud_ana_v1:${runtime.slug}:`;
      const baseP = new URLSearchParams({
        window: pCfg.window || "24h",
        bucket: pCfg.bucket || "auto",
        category: pCfg.category || "",
        subject: pCfg.subject || "",
        ipAddress: pCfg.isAdminFilter ? (pCfg.ipAddress || "") : "",
        targetFilter: pCfg.targetFilter || "",
      });
      const baseGrp = String(pCfg.plotGroupBy || "auto").toLowerCase();
      const baseMode = String(pCfg.trackMode || "").toLowerCase();
      const baseMetric = String(pCfg.plotMetric || "count").toLowerCase();
      const baseMark = String(pCfg.chartType || "bar").toLowerCase();
      let baseScope = "";
      if ((baseMode === "element" || baseMode === "calculated") && ["auto", "element", "state", "time"].includes(baseGrp)) {
        baseScope = "element";
      } else if (baseMode && baseMode !== "element" && baseMode !== "calculated") {
        baseScope = "events";
      }
      let baseAgg = "";
      if (baseScope === "element" && baseMode === "element" && ["count", "avg_value", "min_value", "max_value"].includes(baseMetric)) {
        if ((baseMark === "bar" && ["auto", "element"].includes(baseGrp))
            || ((baseMark === "donut" || baseMark === "pie") && baseGrp === "element")) {
          baseAgg = "element_summary";
        } else if (baseMark === "line" || baseMark === "area") {
          baseAgg = "line_bucket";
        }
      }
      if (baseScope) baseP.set("scope", baseScope);
      if (baseAgg) baseP.set("agg", baseAgg);
      const baseElList = Array.isArray(pCfg.elementFilters)
        ? pCfg.elementFilters.filter(Boolean)
        : (pCfg.elementFilter ? [pCfg.elementFilter] : []);
      for (const ef of baseElList) baseP.append("elementFilter", ef);
      const anaCacheKey = ANA_CACHE_PREFIX + baseP.toString();

      let lastEtag = "";
      let lastData = null;
      let lastLatestId = 0;

      const clearSlugAnalyticsCache = () => {
        try {
          const toDel = [];
          for (let i = 0; i < localStorage.length; i++) {
            const k = localStorage.key(i);
            if (k && k.startsWith(ANA_CACHE_PREFIX)) toDel.push(k);
          }
          toDel.forEach((k) => localStorage.removeItem(k));
        } catch (_) {}
      };

      const saveAnalyticsCache = () => {
        if (!lastData || !lastData.ok) return;
        const payload = {
          etag: lastEtag,
          latestElementId: lastLatestId,
          savedAt: Date.now(),
          data: lastData,
        };
        try {
          localStorage.setItem(anaCacheKey, JSON.stringify(payload));
        } catch (_) {
          try {
            let oldestKey = null;
            let oldestTs = Infinity;
            for (let i = 0; i < localStorage.length; i++) {
              const k = localStorage.key(i);
              if (!k || !k.startsWith("forge_ud_ana_v1:")) continue;
              const entry = readLocalJsonCache(k);
              const ts = Number(entry?.savedAt) || 0;
              if (ts < oldestTs) {
                oldestTs = ts;
                oldestKey = k;
              }
            }
            if (oldestKey) {
              localStorage.removeItem(oldestKey);
              localStorage.setItem(anaCacheKey, JSON.stringify(payload));
            }
          } catch (_) {}
        }
      };

      const renderPlotData = async (data) => {
        if ((plotDiv.clientWidth || hostDiv.clientWidth || bodyEl.clientWidth) === 0) {
          await new Promise((r) => requestAnimationFrame(() => r()));
        }
        const { spec, emptyMessage } = window.ForgeAnalyticsCharts.buildAnalyticsSpec(data, pCfg);
        const compactMobile = window.innerWidth <= 820;
        const isStackedMulti = layoutMode === "stack" && plots.length > 1;
        const measuredContainerW = Math.floor(
          plotDiv.clientWidth || hostDiv.clientWidth || bodyEl.clientWidth || (window.innerWidth - 36)
        );
        let h;
        let explicitW;
        if (opts.isCompactPreview) {
          explicitW = Math.max(180, measuredContainerW - 6);
          h = isStackedMulti ? 125 : 175;
        } else if (opts.isFocus) {
          explicitW = Math.max(220, measuredContainerW - 8);
          const availH = Math.max(240, window.innerHeight - 160);
          h = isStackedMulti
            ? Math.max(165, Math.min(240, Math.floor((availH - (plots.length - 1) * 24) / plots.length)))
            : availH;
        } else if (Number(widget.heightPx) > 180) {
          const avail = Math.min(Number(widget.heightPx) - 70, compactMobile ? 250 : 900);
          h = isStackedMulti
            ? Math.max(155, Math.floor((avail - (plots.length - 1) * 28) / plots.length))
            : avail;
        } else {
          h = isStackedMulti ? 175 : (compactMobile ? 210 : 250);
        }
        await window.ForgeAnalyticsCharts.renderVegaPlot(plotDiv, spec, {
          theme: pCfg.theme || "ggplot2",
          dashboardStyle: runtime.activeStyle || "light",
          width: explicitW,
          height: h,
          compact: Boolean(opts.isCompactPreview),
          compactStacked: Boolean(opts.isCompactPreview && isStackedMulti),
          actions: isAndroidMode ? false : undefined,
          emptyMessage,
        });
      };

      const cachedAna = readLocalJsonCache(anaCacheKey);
      if (cachedAna && cachedAna.data?.ok && (Date.now() - (Number(cachedAna.savedAt) || 0)) < 12 * 3600 * 1000) {
        lastEtag = cachedAna.etag || "";
        lastLatestId = Number(cachedAna.latestElementId) || 0;
        lastData = cachedAna.data;
        renderPlotData(lastData).catch(() => {});
      }

      const loadAndRender = async (isTimerTick = false) => {
        if (isTimerTick && document.hidden) {
          return;
        }
        if (isTimerTick && opts.isCompactPreview && focusState.open) {
          return;
        }
        const tMode = String(pCfg.trackMode || "").toLowerCase();
        const grp = String(pCfg.plotGroupBy || "auto").toLowerCase();
        let anaScope = "";
        if ((tMode === "element" || tMode === "calculated") && ["auto", "element", "state", "time"].includes(grp)) {
          anaScope = "element";
        } else if (tMode && tMode !== "element" && tMode !== "calculated") {
          anaScope = "events";
        }
        const p = new URLSearchParams({
          window: pCfg.window || "24h",
          bucket: pCfg.bucket || "auto",
          category: pCfg.category || "",
          subject: pCfg.subject || "",
          ipAddress: pCfg.isAdminFilter ? (pCfg.ipAddress || "") : "",
          targetFilter: pCfg.targetFilter || "",
        });
        if (anaScope) p.set("scope", anaScope);
        if (baseAgg && (baseAgg === "element_summary" || !lastData || lastLatestId <= 0)) {
          p.set("agg", baseAgg);
        }
        if (anaScope === "element" && baseAgg !== "element_summary" && lastData && lastLatestId > 0) {
          p.set("sinceId", String(lastLatestId));
        }
        const elList = Array.isArray(pCfg.elementFilters)
          ? pCfg.elementFilters.filter(Boolean)
          : (pCfg.elementFilter ? [pCfg.elementFilter] : []);
        for (const ef of elList) {
          p.append("elementFilter", ef);
        }
        const reqUrl = `/api/u/${encodeURIComponent(runtime.slug)}/analytics?${p.toString()}`;
        try {
          if (!runtime.inflightAnalytics) runtime.inflightAnalytics = new Map();
          const cacheKey = `${reqUrl}|${lastEtag}`;
          let fetchPromise = runtime.inflightAnalytics.get(cacheKey);
          if (!fetchPromise) {
            const headers = Object.assign({}, authHeaders());
            if (lastEtag) {
              headers["If-None-Match"] = lastEtag;
            }
            fetchPromise = fetch(reqUrl, { headers, cache: "no-store" })
              .then(async (res) => {
                const etag = res.headers?.get?.("ETag") || "";
                if (res.status === 304) {
                  return { status: 304, ok: true, notModified: true, etag: etag || lastEtag, data: null };
                }
                const json = await res.json().catch(() => null);
                return { status: res.status, ok: res.ok, notModified: false, etag, data: json };
              })
              .finally(() => {
                runtime.inflightAnalytics.delete(cacheKey);
              });
            runtime.inflightAnalytics.set(cacheKey, fetchPromise);
          }

          const resp = await fetchPromise;
          if (resp.status === 401) {
            clearSlugAnalyticsCache();
            try { window.FnDelegateAndroid?.onAuthExpired?.(); } catch (_) {}
            plotDiv.innerHTML = `<div style="color:var(--text-muted);font-size:12px;padding:12px;">Session expired — re-authenticating…</div>`;
            return;
          }

          let data;
          if (resp.notModified && lastData) {
            if (tMode !== "calculated") {
              return;
            }
            data = Object.assign({}, lastData, {
              summary: Object.assign({}, lastData.summary || {}, { windowEnd: new Date().toISOString() }),
            });
          } else {
            data = resp.data;
            if (!resp.ok || !data || !data.ok) {
              if (!lastData) {
                plotDiv.innerHTML = `<div style="color:var(--text-muted);font-size:12px;padding:12px;">${esc(data?.error || "Analytics unavailable")}</div>`;
              }
              return;
            }
            if (resp.etag) lastEtag = resp.etag;
            if (data.delta === true && lastData) {
              const existing = Array.isArray(lastData.elementTransitions) ? lastData.elementTransitions.slice() : [];
              const seenIds = new Set();
              for (const t of existing) {
                if (t && t.id != null) seenIds.add(t.id);
              }
              let addedCount = 0;
              const incoming = Array.isArray(data.elementTransitions) ? data.elementTransitions : [];
              for (const t of incoming) {
                if (!t) continue;
                if (t.id != null && seenIds.has(t.id)) continue;
                if (t.id != null) seenIds.add(t.id);
                existing.push(t);
                addedCount++;
              }
              if (!lastData.priorElementStates || typeof lastData.priorElementStates !== "object") {
                lastData.priorElementStates = {};
              }
              let prunedCount = 0;
              const wsRaw = data.summary?.windowStart || "";
              const wsMs = wsRaw ? Date.parse(wsRaw) : NaN;
              if (!Number.isNaN(wsMs)) {
                while (existing.length > 0) {
                  const headMs = Date.parse(existing[0]?.time || "");
                  if (!Number.isNaN(headMs) && headMs < wsMs) {
                    const dropped = existing.shift();
                    prunedCount++;
                    if (dropped && dropped.element) {
                      lastData.priorElementStates[dropped.element] = {
                        value: dropped.newValue,
                        numericValue: dropped.numericValue,
                        time: dropped.time,
                      };
                    }
                  } else {
                    break;
                  }
                }
              }
              while (existing.length > 2000) {
                const dropped = existing.shift();
                prunedCount++;
                if (dropped && dropped.element) {
                  lastData.priorElementStates[dropped.element] = {
                    value: dropped.newValue,
                    numericValue: dropped.numericValue,
                    time: dropped.time,
                  };
                }
              }
              lastData.elementTransitions = existing;
              lastData.summary = Object.assign({}, lastData.summary || {}, data.summary || {});
              if (Number(data.latestElementId) > 0) {
                lastLatestId = Number(data.latestElementId);
              }
              saveAnalyticsCache();
              if (addedCount === 0 && prunedCount === 0 && tMode !== "calculated") {
                return;
              }
              data = lastData;
            } else {
              if (Number(data.latestElementId) > 0) {
                lastLatestId = Number(data.latestElementId);
              }
              lastData = data;
              saveAnalyticsCache();
            }
          }
          await renderPlotData(data);
        } catch (e) {
          plotDiv.innerHTML = `<div style="color:var(--danger);font-size:12px;padding:12px;">Failed to load analytics: ${esc(e.message)}</div>`;
        }
      };
      pool.chartRedraws.push(loadAndRender);
      loadAndRender(false);
      if (cfg.autoRefresh !== false) {
        pool.analyticsTimers.push(setInterval(() => loadAndRender(true), 5000));
      }
    };

    for (const pCfg of plots) {
      mountSinglePlot(pCfg);
    }
  }

  /* ----------------------------------------------------------------------
   * 4B. Analytic Table Widget Renderer
   * ---------------------------------------------------------------------- */
  function formatTableTime(isoStr) {
    if (!isoStr) return "—";
    try {
      const d = new Date(isoStr);
      if (isNaN(d.getTime())) return isoStr;
      return d.toLocaleString([], {
        month: "short",
        day: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
        hour12: false,
      });
    } catch (_) {
      return isoStr;
    }
  }

  function renderValueBadgeHtml(kind, rawVal, isNew) {
    const v = String(rawVal ?? "").trim();
    if (!v) return `<span style="color:var(--text-muted);">—</span>`;
    if (kind === "switch" || kind === "trigger") {
      if (v === "1") return `<span class="ud-tbl-badge state-on">ON (1)</span>`;
      if (v === "0") return `<span class="ud-tbl-badge state-off">OFF (0)</span>`;
    }
    return isNew
      ? `<span class="ud-tbl-badge sev-ok ud-tbl-mono">${esc(v)}</span>`
      : `<span class="ud-tbl-mono" style="color:var(--text-muted);">${esc(v)}</span>`;
  }

  function renderActionBadgeHtml(row) {
    const tn = row.typeName || "";
    const lbl = row.action || tn || "Event";
    let cls = "sev-ok";
    if (tn === "Element State Changed") {
      if (lbl === "Turned ON") cls = "state-on";
      else if (lbl === "Turned OFF") cls = "state-off";
    } else if (tn === "User Access Delegate" || tn === "Numpad Unlocked" || tn === "Admin Logged In") {
      cls = "state-on";
    } else if (tn === "Delegate Logged Out" || tn === "Admin Logged Out") {
      cls = "state-off";
    } else if (tn.includes("Failed") || tn.includes("Unauthorized") || row.severity === "ERROR" || row.severity === "CRITICAL") {
      cls = "sev-err";
    } else if (row.severity === "WARNING") {
      cls = "sev-warn";
    }
    return `<span class="ud-tbl-badge ${cls}">${esc(lbl)}</span>`;
  }

  function mountAnalyticsTableWidget(bodyEl, widget, opts = {}) {
    const cfg = widget.config || {};
    const tableMode = cfg.tableMode || "user_activity";
    const pool = activeMountTarget;
    const wrap = document.createElement("div");
    wrap.className = "ud-tbl-widget";

    const bar = document.createElement("div");
    bar.className = "ud-tbl-bar";
    const meta = document.createElement("div");
    meta.className = "ud-tbl-meta";
    const countPill = document.createElement("span");
    countPill.className = "ud-tbl-count-pill";
    countPill.textContent = "Loading…";
    const modeTag = document.createElement("span");
    modeTag.textContent = tableMode === "delegate_logins"
      ? "Delegate Activations"
      : tableMode === "element_changes"
        ? "Element Changes"
        : tableMode === "system_events"
          ? "System Events"
          : "User Activity";
    const winTag = document.createElement("span");
    winTag.textContent = `· ${cfg.window || "24h"}`;
    meta.appendChild(countPill);
    meta.appendChild(modeTag);
    meta.appendChild(winTag);
    bar.appendChild(meta);

    const ctrls = document.createElement("div");
    ctrls.className = "ud-tbl-controls";
    let searchInp = null;
    let userSearchTerm = "";
    if (!opts.isCompactPreview && cfg.showSearch !== false) {
      searchInp = document.createElement("input");
      searchInp.type = "search";
      searchInp.className = "ud-tbl-search";
      searchInp.placeholder = "Filter rows…";
      ctrls.appendChild(searchInp);
    }
    const refreshBtn = document.createElement("button");
    refreshBtn.type = "button";
    refreshBtn.className = "btn btn-xs btn-secondary";
    refreshBtn.title = "Refresh table";
    refreshBtn.textContent = "↻";
    if (!opts.isCompactPreview) {
      ctrls.appendChild(refreshBtn);
    }
    bar.appendChild(ctrls);
    wrap.appendChild(bar);

    const scrollBox = document.createElement("div");
    scrollBox.className = "ud-tbl-scroll";
    if (opts.isFocus) {
      scrollBox.style.maxHeight = "65vh";
      scrollBox.style.overflowY = "auto";
    } else if (Number(widget.heightPx) > 180) {
      scrollBox.style.maxHeight = `${Math.max(180, Number(widget.heightPx) - 110)}px`;
      scrollBox.style.overflowY = "auto";
    }
    wrap.appendChild(scrollBox);
    bodyEl.appendChild(wrap);

    const showIp = Boolean(cfg.showIpColumn);
    const compactCls = (cfg.compactRows || opts.isCompactPreview) ? " is-compact" : "";

    const renderRows = (data) => {
      const rows = Array.isArray(data.rows) ? data.rows : [];
      const total = Number(data.totalMatching) || rows.length;
      countPill.textContent = `${rows.length} of ${total} rows`;

      if (rows.length === 0) {
        scrollBox.innerHTML = `<div style="padding:24px 14px;text-align:center;color:var(--text-muted);font-size:12.5px;">No matching telemetry records found for the selected filter and time window.</div>`;
        return;
      }

      let headers = [];
      let rowMapper = null;
      if (tableMode === "delegate_logins") {
        headers = ["Time", "Delegate / Target", "Username", "Event"];
        if (showIp) headers.push("IP / Source");
        rowMapper = (r) => {
          const cells = [
            `<td class="ud-tbl-time" title="${esc(r.time)}">${esc(formatTableTime(r.time))}</td>`,
            `<td>${esc(r.target || r.subject || "—")}</td>`,
            `<td class="ud-tbl-user">${esc(r.user || r.subject || "—")}</td>`,
            `<td>${renderActionBadgeHtml(r)}</td>`,
          ];
          if (showIp) cells.push(`<td class="ud-tbl-mono">${esc([r.ipAddress, r.source].filter(Boolean).join(" · ") || "—")}</td>`);
          return cells.join("");
        };
      } else if (tableMode === "element_changes") {
        headers = ["Time", "Element", "Kind", "Previous", "New State / Value"];
        if (showIp) headers.push("Source");
        rowMapper = (r) => {
          const elLbl = r.elementName
            ? `Node #${r.nodeIndex} · ${r.elementName}`
            : (r.target || r.subject || "—");
          const kindLbl = r.elementKind || "element";
          const cells = [
            `<td class="ud-tbl-time" title="${esc(r.time)}">${esc(formatTableTime(r.time))}</td>`,
            `<td><strong>${esc(elLbl)}</strong></td>`,
            `<td><span class="ud-tbl-badge state-off">${esc(kindLbl.toUpperCase())}</span></td>`,
            `<td>${renderValueBadgeHtml(kindLbl, r.oldValue, false)}</td>`,
            `<td>${renderValueBadgeHtml(kindLbl, r.newValue, true)}</td>`,
          ];
          if (showIp) cells.push(`<td class="ud-tbl-mono">${esc(r.source || "AAU")}</td>`);
          return cells.join("");
        };
      } else if (tableMode === "system_events") {
        headers = ["Time", "Event", "Category", "User / Subject", "Details"];
        if (showIp) headers.push("IP / Source");
        rowMapper = (r) => {
          const cells = [
            `<td class="ud-tbl-time" title="${esc(r.time)}">${esc(formatTableTime(r.time))}</td>`,
            `<td>${renderActionBadgeHtml(r)}</td>`,
            `<td><span class="ud-tbl-badge">${esc(r.category || "SYSTEM")}</span></td>`,
            `<td class="ud-tbl-user">${esc(r.user || r.subject || "—")}</td>`,
            `<td class="ud-tbl-mono">${esc(r.details || "—")}</td>`,
          ];
          if (showIp) cells.push(`<td class="ud-tbl-mono">${esc([r.ipAddress, r.source].filter(Boolean).join(" · ") || "—")}</td>`);
          return cells.join("");
        };
      } else {
        // user_activity: what user, what delegate/target, at what time, did what
        headers = ["Time", "User", "Delegate / Target", "Action", "Details"];
        if (showIp) headers.push("IP / Source");
        rowMapper = (r) => {
          const cells = [
            `<td class="ud-tbl-time" title="${esc(r.time)}">${esc(formatTableTime(r.time))}</td>`,
            `<td class="ud-tbl-user">${esc(r.user || "—")}</td>`,
            `<td>${esc(r.target || "—")}</td>`,
            `<td>${renderActionBadgeHtml(r)}</td>`,
            `<td class="ud-tbl-mono">${esc(r.details || "—")}</td>`,
          ];
          if (showIp) cells.push(`<td class="ud-tbl-mono">${esc([r.ipAddress, r.source].filter(Boolean).join(" · ") || "—")}</td>`);
          return cells.join("");
        };
      }

      scrollBox.innerHTML = `
        <table class="ud-analytics-table${compactCls}">
          <thead><tr>${headers.map((h) => `<th>${esc(h)}</th>`).join("")}</tr></thead>
          <tbody>${rows.map((r) => `<tr>${rowMapper(r)}</tr>`).join("")}</tbody>
        </table>
      `;
    };

    const loadTable = async (isTimerTick = false) => {
      if (isTimerTick && document.hidden) {
        return;
      }
      if (isTimerTick && opts.isCompactPreview && focusState.open) {
        return;
      }
      const mergedSearch = [cfg.search || "", userSearchTerm].filter(Boolean).join(" ").trim();
      const lim = opts.isCompactPreview
        ? Math.min(6, Number(cfg.rowLimit) || 25)
        : (Number(cfg.rowLimit) || 25);
      const p = new URLSearchParams({
        tableMode,
        window: cfg.window || "24h",
        userFilter: cfg.userFilter || "",
        targetFilter: cfg.targetFilter || "",
        activityScope: cfg.activityScope || "all",
        elementKind: cfg.elementKind || "all",
        elementFilter: cfg.elementFilter || "",
        category: cfg.category || "",
        ipAddress: cfg.isAdminFilter ? (cfg.ipAddress || "") : "",
        search: mergedSearch,
        limit: String(lim),
      });
      try {
        const res = await fetch(`/api/u/${encodeURIComponent(runtime.slug)}/analytics-table?${p.toString()}`, {
          headers: authHeaders(),
          cache: "no-store",
        });
        if (res.status === 401) {
          try { window.FnDelegateAndroid?.onAuthExpired?.(); } catch (_) {}
          scrollBox.innerHTML = `<div style="padding:16px;color:var(--text-muted);font-size:12px;">Session expired — re-authenticating…</div>`;
          return;
        }
        const data = await res.json();
        if (!res.ok || !data.ok) {
          scrollBox.innerHTML = `<div style="padding:16px;color:var(--text-muted);font-size:12px;">${esc(data.error || "Analytic table unavailable")}</div>`;
          return;
        }
        renderRows(data);
      } catch (e) {
        scrollBox.innerHTML = `<div style="padding:16px;color:var(--danger);font-size:12px;">Failed to load analytic table: ${esc(e.message)}</div>`;
      }
    };

    refreshBtn.addEventListener("click", () => loadTable(false));
    if (searchInp) {
      let deb = null;
      searchInp.addEventListener("input", () => {
        userSearchTerm = searchInp.value.trim();
        clearTimeout(deb);
        deb = setTimeout(() => loadTable(false), 220);
      });
    }

    loadTable(false);
    if (cfg.autoRefresh !== false) {
      pool.analyticsTimers.push(setInterval(() => loadTable(true), 5000));
    }
  }

  /* ----------------------------------------------------------------------
   * 4b. System Resources Widget Renderer (Spark CPU, RAM & Disk Usage)
   * ---------------------------------------------------------------------- */
  function formatBytesHuman(bytes) {
    const n = Number(bytes) || 0;
    if (n <= 0) return "0 B";
    const units = ["B", "KB", "MB", "GB", "TB"];
    let idx = 0;
    let val = n;
    while (val >= 1024 && idx < units.length - 1) {
      val /= 1024;
      idx++;
    }
    const decimals = idx === 0 ? 0 : (val >= 100 ? 0 : (val >= 10 ? 1 : 2));
    return `${val.toFixed(decimals)} ${units[idx]}`;
  }

  function formatUptimeHuman(ms) {
    const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
    const d = Math.floor(sec / 86400);
    const h = Math.floor((sec % 86400) / 3600);
    const m = Math.floor((sec % 3600) / 60);
    if (d > 0) return `${d}d ${h}h ${m}m`;
    if (h > 0) return `${h}h ${m}m`;
    return `${m}m ${sec % 60}s`;
  }

  function usageLevelClass(pct) {
    if (pct >= 85) return "lvl-crit";
    if (pct >= 65) return "lvl-warn";
    return "lvl-ok";
  }

  function mountSystemResourcesWidget(bodyEl, widget, opts = {}) {
    const cfg = widget.config || {};
    const showCpu = cfg.showCpu !== false;
    const showRam = cfg.showRam !== false;
    const showDisk = cfg.showDisk !== false;
    const showNetwork = cfg.showNetwork !== false;
    const showNetworkBreakdown = cfg.showNetworkBreakdown !== false;
    const showSparkDetails = cfg.showSparkDetails !== false;
    const layoutMode = cfg.layout === "bars" ? "bars" : "cards";
    const refreshSec = Math.max(2, Math.min(60, Number(cfg.refreshIntervalSec) || 3));
    const pool = activeMountTarget;
    const alwaysStorageKey = `forge_ud_res_always_table_${runtime.slug}_${widget.id || "res"}`;
    let storedAlways = null;
    try {
      const rawPref = localStorage.getItem(alwaysStorageKey);
      if (rawPref === "1" || rawPref === "0") storedAlways = rawPref === "1";
    } catch (_) {}
    let alwaysShowTable = storedAlways !== null ? storedAlways : Boolean(cfg.alwaysShowNetworkTable);
    let breakdownOpen = alwaysShowTable;

    const wrap = document.createElement("div");
    wrap.className = "ud-res-wrap";

    const head = document.createElement("div");
    head.className = "ud-res-head";

    const metaGroup = document.createElement("div");
    metaGroup.className = "ud-res-meta-group";
    const sparkPill = document.createElement("span");
    sparkPill.className = "ud-res-pill";
    sparkPill.textContent = "⚡ Spark Server";
    const uptimeSpan = document.createElement("span");
    uptimeSpan.textContent = "Uptime: —";
    metaGroup.appendChild(sparkPill);
    metaGroup.appendChild(uptimeSpan);
    head.appendChild(metaGroup);

    if (!opts.isCompactPreview) {
      const btnRefresh = document.createElement("button");
      btnRefresh.type = "button";
      btnRefresh.className = "btn btn-xs btn-secondary";
      btnRefresh.textContent = "↻ Refresh";
      btnRefresh.addEventListener("click", (ev) => {
        ev.stopPropagation();
        loadResources();
      });
      head.appendChild(btnRefresh);
    }

    const grid = document.createElement("div");
    grid.className = `ud-res-grid layout-${layoutMode}`;
    grid.innerHTML = `<div style="padding:18px;text-align:center;color:var(--text-muted);font-size:12.5px;">Sampling Spark system resources...</div>`;

    wrap.appendChild(head);
    wrap.appendChild(grid);

    let expandRow = null;
    let expandBtn = null;
    let alwaysChk = null;
    let ifacesSpan = null;
    let breakdownBox = null;

    const syncUdBreakdownUi = () => {
      const isOpen = alwaysShowTable || breakdownOpen;
      if (alwaysChk) alwaysChk.checked = alwaysShowTable;
      if (breakdownBox) {
        breakdownBox.classList.toggle("hidden", !isOpen);
        breakdownBox.classList.toggle("is-always-shown", alwaysShowTable);
      }
      if (expandBtn) {
        expandBtn.textContent = isOpen
          ? "▾ Hide Network Breakdown by Spark Component"
          : "▸ Show Network Breakdown by Spark Component";
        expandBtn.disabled = alwaysShowTable;
        expandBtn.style.opacity = alwaysShowTable ? "0.65" : "";
      }
    };

    if (showNetwork && showNetworkBreakdown) {
      if (!opts.isCompactPreview) {
        expandRow = document.createElement("div");
        expandRow.className = "ud-net-expand-row";
        const controlsLeft = document.createElement("div");
        controlsLeft.style.cssText = "display:flex;align-items:center;gap:10px;flex-wrap:wrap;";
        expandBtn = document.createElement("button");
        expandBtn.type = "button";
        expandBtn.className = "ud-net-expand-btn";
        const alwaysLbl = document.createElement("label");
        alwaysLbl.className = "ud-net-always-lbl";
        alwaysChk = document.createElement("input");
        alwaysChk.type = "checkbox";
        alwaysChk.checked = alwaysShowTable;
        const alwaysTxt = document.createElement("span");
        alwaysTxt.textContent = "Always show table";
        alwaysLbl.appendChild(alwaysChk);
        alwaysLbl.appendChild(alwaysTxt);
        controlsLeft.appendChild(expandBtn);
        controlsLeft.appendChild(alwaysLbl);

        ifacesSpan = document.createElement("span");
        ifacesSpan.style.cssText = "font-size:calc(var(--ud-font-size) * 0.78);color:var(--text-muted);font-family:var(--font-mono);";
        expandRow.appendChild(controlsLeft);
        expandRow.appendChild(ifacesSpan);

        expandBtn.addEventListener("click", (ev) => {
          ev.stopPropagation();
          if (alwaysShowTable) return;
          breakdownOpen = !breakdownOpen;
          syncUdBreakdownUi();
          runtime.needResourceParts = Boolean(breakdownBox) && (alwaysShowTable || breakdownOpen);
          if (breakdownOpen) {
            loadResources(false);
            if (breakdownBox) {
              requestAnimationFrame(() => {
                try { breakdownBox.scrollIntoView({ behavior: "smooth", block: "nearest" }); } catch (_) {}
              });
            }
          }
          if (window.__udSyncStreamParts) window.__udSyncStreamParts();
        });
        alwaysChk.addEventListener("change", (ev) => {
          ev.stopPropagation();
          alwaysShowTable = Boolean(alwaysChk.checked);
          breakdownOpen = alwaysShowTable;
          try { localStorage.setItem(alwaysStorageKey, alwaysShowTable ? "1" : "0"); } catch (_) {}
          syncUdBreakdownUi();
          runtime.needResourceParts = Boolean(breakdownBox) && (alwaysShowTable || breakdownOpen);
          if (alwaysShowTable) {
            loadResources(false);
          }
          if (window.__udSyncStreamParts) window.__udSyncStreamParts();
        });
        wrap.appendChild(expandRow);
      }

      if (!opts.isCompactPreview || alwaysShowTable) {
        breakdownBox = document.createElement("div");
        breakdownBox.className = "ud-net-breakdown";
        wrap.appendChild(breakdownBox);
        syncUdBreakdownUi();
      }
    }

    bodyEl.appendChild(wrap);

    const buildTileHtml = (icon, label, pct, primaryLine, secondaryLine) => {
      const clamped = Math.max(0, Math.min(100, Number(pct) || 0));
      const lvl = usageLevelClass(clamped);
      return `
        <div class="ud-res-tile">
          <div class="ud-res-tile-top">
            <span class="ud-res-label">${icon} ${esc(label)}</span>
            <span class="ud-res-pct">${clamped.toFixed(1)}%</span>
          </div>
          <div class="ud-res-bar-track">
            <div class="ud-res-bar-fill ${lvl}" style="width:${clamped.toFixed(1)}%"></div>
          </div>
          <div class="ud-res-sub">
            <span>${esc(primaryLine)}</span>
            ${secondaryLine ? `<span>${esc(secondaryLine)}</span>` : ""}
          </div>
        </div>
      `;
    };

    let lastFullUdResources = null;

    const mergeCompactUdResources = (prev, incoming) => {
      if (!incoming || !incoming.ok) return incoming;
      if (!incoming.compact) {
        lastFullUdResources = incoming;
        return incoming;
      }
      const base = prev || {};
      const merged = {
        ok: true,
        uptimeMillis: incoming.uptimeMillis ?? base.uptimeMillis,
        cpu: Object.assign({}, base.cpu || {}, incoming.cpu || {}),
        memory: Object.assign({}, base.memory || {}, incoming.memory || {}),
        disk: incoming.disk ? incoming.disk : (base.disk || {}),
        network: Object.assign({}, base.network || {}, incoming.network || {}),
      };
      if (Array.isArray(incoming.network?.parts)) {
        const prevParts = Array.isArray(base.network?.parts) ? base.network.parts : [];
        const byId = new Map(prevParts.map((p) => [p.id, p]));
        const seen = new Set();
        const outParts = [];
        for (const cp of incoming.network.parts) {
          if (!cp || !cp.id) continue;
          seen.add(cp.id);
          outParts.push(Object.assign({}, byId.get(cp.id) || {}, cp));
        }
        for (const pp of prevParts) {
          if (pp && pp.id && !seen.has(pp.id)) {
            outParts.push(pp);
          }
        }
        outParts.sort((a, b) => (Number(b.totalBytes) || 0) - (Number(a.totalBytes) || 0));
        merged.network.parts = outParts;
      }
      lastFullUdResources = merged;
      return merged;
    };

    const renderResourcesData = (rawData) => {
      const data = mergeCompactUdResources(lastFullUdResources, rawData);
      if (!data || !data.ok) return;
      uptimeSpan.textContent = `Uptime: ${formatUptimeHuman(data.uptimeMillis)}`;
      const cpu = data.cpu || {};
      const mem = data.memory || {};
      const disk = data.disk || {};
      const net = data.network || {};

      const tiles = [];
      if (showCpu) {
        const sparkCpu = Number(cpu.sparkPercent) || 0;
        const cores = Number(cpu.cores) || 1;
        const subLeft = "Local Spark process";
        const subRight = showSparkDetails && cpu.sparkThreads
          ? `${cores} core(s) · ${cpu.sparkThreads} threads`
          : `${cores} core(s)`;
        tiles.push(buildTileHtml("⚙️", "Spark CPU Utilization", sparkCpu, subLeft, subRight));
      }
      if (showRam) {
        const ramPct = Number(mem.sparkHeapPercent ?? mem.usedPercent) || 0;
        const usedStr = `Heap: ${formatBytesHuman(mem.sparkHeapUsedBytes)} / ${formatBytesHuman(mem.sparkHeapMaxBytes)}`;
        const rssBytes = Number(mem.sparkRssBytes) || 0;
        const sparkStr = showSparkDetails
          ? (rssBytes > 0 ? `RSS: ${formatBytesHuman(rssBytes)}` : `Non-Heap: ${formatBytesHuman(mem.sparkNonHeapUsedBytes)}`)
          : `Allocated: ${formatBytesHuman(mem.sparkProcessBytes)}`;
        tiles.push(buildTileHtml("🧠", "Spark RAM Memory", ramPct, usedStr, sparkStr));
      }
      if (showDisk) {
        const sparkDiskBytes = Math.max(0, Number(disk.sparkUsedBytes ?? disk.usedBytes) || 0);
        const bd = disk.sparkBreakdown || {};
        const sharedBytes = Math.max(0, Number(bd.sharedBytes) || 0);
        const runtimeBytes = Math.max(0, (Number(bd.aauBytes) || 0) + (Number(bd.auBytes) || 0) + (Number(bd.helpersBytes) || 0));
        const uiBytes = Math.max(0, Number(bd.uiBytes) || 0);
        const ratioPct = sparkDiskBytes > 0 ? Math.min(100, ((sharedBytes + runtimeBytes) * 100) / sparkDiskBytes) : 0;
        tiles.push(`
          <div class="ud-res-tile">
            <div class="ud-res-tile-top">
              <span class="ud-res-label">💾 Spark Hard Drive</span>
              <span class="ud-res-pct">${esc(formatBytesHuman(sparkDiskBytes))}</span>
            </div>
            <div class="ud-res-bar-track">
              <div class="ud-res-bar-fill lvl-ok" style="width:${ratioPct.toFixed(1)}%"></div>
            </div>
            <div class="ud-res-sub">
              <span>SHARED + AAU: ${esc(formatBytesHuman(sharedBytes + runtimeBytes))}</span>
              <span>UI / App: ${esc(formatBytesHuman(uiBytes))}</span>
            </div>
          </div>
        `);
      }
      if (showNetwork) {
        tiles.push(`
          <div class="ud-res-tile">
            <div class="ud-res-tile-top">
              <span class="ud-res-label">🌐 Spark Network</span>
              <span class="ud-res-pct">${esc(formatBytesHuman(net.totalBytes))}</span>
            </div>
            <div class="ud-net-io-row">
              <span class="ud-net-rx">↓ ${esc(formatBytesHuman(net.totalRxBytes))}</span>
              <span class="ud-net-tx">↑ ${esc(formatBytesHuman(net.totalTxBytes))}</span>
            </div>
            <div class="ud-res-sub">
              <span>RX: ${esc(formatBytesHuman(net.rxRateBps))}/s</span>
              <span>TX: ${esc(formatBytesHuman(net.txRateBps))}/s</span>
            </div>
          </div>
        `);
      }

      grid.innerHTML = tiles.length
        ? tiles.join("")
        : `<div style="padding:18px;text-align:center;color:var(--text-muted);">No resource metrics enabled in widget config.</div>`;

      if (breakdownBox) {
        if (ifacesSpan) {
          const peers = Number(net.externalMqttPeers) || 0;
          const peerTxt = peers > 0 ? ` · Ext MQTT Nodes: ${peers}` : "";
          ifacesSpan.textContent = `Internal (Docker): ${formatBytesHuman(net.internalBytes)} · External: ${formatBytesHuman(net.externalBytes)}${peerTxt}`;
        }
        const netParts = Array.isArray(net.parts) ? net.parts : [];
        if (netParts.length > 0 || !(alwaysShowTable || breakdownOpen)) {
          breakdownBox.innerHTML = `
            ${opts.isCompactPreview ? "" : `
              <div class="ud-net-cum-bar">
                <span><strong>Cumulative:</strong> ${esc(formatBytesHuman(net.totalBytes))} (<span class="ud-net-rx">↓ ${esc(formatBytesHuman(net.totalRxBytes))} RX</span> · <span class="ud-net-tx">↑ ${esc(formatBytesHuman(net.totalTxBytes))} TX</span>)</span>
                <span>🐳 Int: ${esc(formatBytesHuman(net.internalBytes))} (↓${esc(formatBytesHuman(net.internalRxBytes))} ↑${esc(formatBytesHuman(net.internalTxBytes))})</span>
                <span>🌍 Ext: ${esc(formatBytesHuman(net.externalBytes))} (↓${esc(formatBytesHuman(net.externalRxBytes))} ↑${esc(formatBytesHuman(net.externalTxBytes))})</span>
              </div>
            `}
            <table class="ud-net-table">
              <thead>
                <tr>
                  <th>Spark Component</th>
                  <th>Live Rate (RX / TX)</th>
                  <th>Internal / External (Docker)</th>
                  <th>Received</th>
                  <th>Sent</th>
                  <th>Total</th>
                  <th>Share</th>
                </tr>
              </thead>
              <tbody>
                ${netParts.map((p) => {
                  const share = Math.max(0, Math.min(100, Number(p.sharePercent) || 0));
                  const scope = String(p.scope || "idle");
                  const scopeText = p.scopeLabel || (scope === "internal" ? "Internal (Docker)" : scope === "external" ? "External" : scope === "mixed" ? "Internal + External" : scope === "deactivated" ? "Deactivated" : "Idle");
                  const scopeIcon = scope === "internal" ? "🐳" : scope === "external" ? "🌍" : scope === "mixed" ? "🔄" : scope === "deactivated" ? "○" : "•";
                  const intB = Number(p.internalBytes) || 0;
                  const extB = Number(p.externalBytes) || 0;
                  let splitHtml = "";
                  if (p.internalOnly && !p.externalOnly) {
                    splitHtml = intB > 0
                      ? `<div class="ud-net-scope-split"><span>🐳 Int: ${esc(formatBytesHuman(intB))} (↓${esc(formatBytesHuman(p.internalRxBytes))} ↑${esc(formatBytesHuman(p.internalTxBytes))})</span></div>`
                      : "";
                  } else if (p.externalOnly) {
                    splitHtml = extB > 0
                      ? `<div class="ud-net-scope-split"><span>🌍 Ext: ${esc(formatBytesHuman(extB))} (↓${esc(formatBytesHuman(p.externalRxBytes))} ↑${esc(formatBytesHuman(p.externalTxBytes))})</span></div>`
                      : "";
                  } else if (intB > 0 || extB > 0) {
                    splitHtml = `
                      <div class="ud-net-scope-split">
                        <span>🐳 Int: ${esc(formatBytesHuman(intB))} (↓${esc(formatBytesHuman(p.internalRxBytes))} ↑${esc(formatBytesHuman(p.internalTxBytes))})</span>
                        <span>🌍 Ext: ${esc(formatBytesHuman(extB))} (↓${esc(formatBytesHuman(p.externalRxBytes))} ↑${esc(formatBytesHuman(p.externalTxBytes))})</span>
                      </div>
                    `;
                  }
                  return `
                    <tr>
                      <td>${esc(p.label)}</td>
                      <td><span class="ud-net-rx">↓ ${esc(formatBytesHuman(p.rxRateBps))}/s</span> / <span class="ud-net-tx">↑ ${esc(formatBytesHuman(p.txRateBps))}/s</span></td>
                      <td>
                        <div class="ud-net-scope-cell">
                          <span class="ud-net-scope-badge scope-${esc(scope)}">${scopeIcon} ${esc(scopeText)}</span>
                          ${splitHtml}
                        </div>
                      </td>
                      <td class="ud-net-rx">↓ ${esc(formatBytesHuman(p.rxBytes))}</td>
                      <td class="ud-net-tx">↑ ${esc(formatBytesHuman(p.txBytes))}</td>
                      <td><strong>${esc(formatBytesHuman(p.totalBytes))}</strong></td>
                      <td><span class="ud-net-share-track"><span class="ud-net-share-fill" style="width:${share.toFixed(1)}%"></span></span>${share.toFixed(1)}%</td>
                    </tr>
                  `;
                }).join("")}
              </tbody>
            </table>
          `;
        }
      }
    };

    const loadResources = async (isTimerTick = false) => {
      if (isTimerTick && document.hidden) {
        return;
      }
      if (isTimerTick && opts.isCompactPreview && focusState.open) {
        return;
      }
      const needParts = Boolean(breakdownBox) && (alwaysShowTable || breakdownOpen);
      try {
        const res = await fetch(`/api/u/${encodeURIComponent(runtime.slug)}/system-resources?includeParts=${needParts ? "1" : "0"}`, {
          headers: authHeaders(),
          cache: "no-store",
        });
        if (res.status === 401) {
          try { window.FnDelegateAndroid?.onAuthExpired?.(); } catch (_) {}
          grid.innerHTML = `<div style="padding:14px;text-align:center;color:var(--text-muted);font-size:12px;">Session expired — re-authenticating…</div>`;
          return;
        }
        const data = await res.json().catch(() => null);
        if (!res.ok || !data || !data.ok) {
          grid.innerHTML = `<div style="padding:14px;text-align:center;color:var(--text-muted);font-size:12px;">${esc(data?.error || `System resources unavailable (HTTP ${res.status})`)}</div>`;
          return;
        }
        renderResourcesData(data);
      } catch (e) {
        grid.innerHTML = `<div style="padding:14px;text-align:center;color:var(--danger);font-size:12px;">Failed to load system resources: ${esc(e?.message || "network error")}</div>`;
      }
    };

    runtime.needResourceParts = Boolean(breakdownBox) && (alwaysShowTable || breakdownOpen);
    pool.resourceListeners.push(renderResourcesData);
    if (typeof EventSource !== "function") {
      loadResources(false);
      if (cfg.autoRefresh !== false) {
        pool.analyticsTimers.push(setInterval(() => loadResources(true), refreshSec * 1000));
      }
    } else if (!runtime.sse) {
      loadResources(false);
    }
  }

  /* ----------------------------------------------------------------------
   * 5. Clock & 6. Custom Image Widgets
   * ---------------------------------------------------------------------- */
  function mountClockWidget(bodyEl, widget) {
    const cfg = widget.config || {};
    const box = document.createElement("div");
    box.className = "ud-clock-box";
    const timeEl = document.createElement("div");
    timeEl.className = "ud-clock-time";
    const dateEl = document.createElement("div");
    dateEl.className = "ud-clock-date";
    box.appendChild(timeEl);
    if (cfg.showDate !== false) box.appendChild(dateEl);
    bodyEl.appendChild(box);

    const tick = () => {
      const now = new Date();
      const tz = cfg.timeZone ? cfg.timeZone : undefined;
      try {
        timeEl.textContent = now.toLocaleTimeString([], {
          hour: "2-digit",
          minute: "2-digit",
          second: cfg.showSeconds !== false ? "2-digit" : undefined,
          hour12: cfg.format24h === false,
          timeZone: tz,
        });
        if (cfg.showDate !== false) {
          dateEl.textContent = now.toLocaleDateString([], {
            weekday: "long",
            year: "numeric",
            month: "short",
            day: "numeric",
            timeZone: tz,
          });
        }
      } catch (_) {
        timeEl.textContent = now.toLocaleTimeString();
      }
    };
    tick();
    activeMountTarget.clockTimers.push(setInterval(tick, 1000));
  }

  function mountImageWidget(bodyEl, widget) {
    const cfg = widget.config || {};
    const box = document.createElement("div");
    box.className = "ud-image-box";
    if (!cfg.filename) {
      box.innerHTML = `<div style="color:var(--text-muted);font-size:12px;">No image configured</div>`;
      bodyEl.appendChild(box);
      return;
    }
    const img = document.createElement("img");
    img.src = scopedImgUrl(cfg.imageSource || "ud", cfg.filename);
    img.alt = cfg.caption || widget.title || "Dashboard image";
    img.className = cfg.fit === "avatar" ? "fit-avatar" : cfg.fit === "contain" ? "fit-contain" : "fit-cover";
    const imgW = Number(cfg.imageWidthPx) || 0;
    const imgH = Number(cfg.imageHeightPx) || 0;
    if (imgW > 0) {
      img.style.width = `${imgW}px`;
      img.style.maxWidth = "100%";
    }
    if (imgH > 0) {
      img.style.height = `${imgH}px`;
    } else if (cfg.fit !== "avatar") {
      img.style.maxHeight = "220px";
    }
    box.appendChild(img);
    if (cfg.caption) {
      const cap = document.createElement("div");
      cap.style.cssText = "font-size:12px;color:var(--text-muted);text-align:center;";
      cap.textContent = cfg.caption;
      box.appendChild(cap);
    }
    bodyEl.appendChild(box);
  }

  /* ----------------------------------------------------------------------
   * 8. Single Element Widget Renderer (Switch, Sensor, Signal, Trigger, List)
   * ---------------------------------------------------------------------- */
  function readSingleElementVar(se, varName) {
    if (!se || !varName) return "";
    const nIdx = Number(se.nodeIndex) || 0;
    const nv = String(varName).startsWith("$") ? String(varName) : `$${varName}`;
    const key = `${nIdx}:${nv}`;
    if (runtime.varValues.has(key)) {
      return String(runtime.varValues.get(key) ?? "");
    }
    if (se.initialVars && Object.prototype.hasOwnProperty.call(se.initialVars, nv)) {
      return String(se.initialVars[nv] ?? "");
    }
    return "";
  }

  function mountSingleElementWidget(bodyEl, widget, opts = {}) {
    const cfg = widget.config || {};
    const se = widget.singleElement || {
      nodeIndex: Number(cfg.nodeIndex) || 0,
      elementKind: cfg.elementKind || "switch",
      readingVar: cfg.readingVar || "",
      forceVar: cfg.forceVar || "",
      label: cfg.label || "",
      unit: cfg.unit || "",
      onValue: cfg.onValue || "1",
      offValue: cfg.offValue || "0",
      initialVars: {},
      listMeta: null,
    };

    const kind = String(se.elementKind || "switch").toLowerCase();
    const labelText = se.label || cfg.label || widget.title || se.readingVar || se.forceVar || "Element";
    const effForce = String(se.forceVar || "").trim();
    const readingVar = String(se.readingVar || "").trim();
    const nodeIdx = Number(se.nodeIndex) || 0;

    const wrap = document.createElement("div");
    wrap.className = "ud-se-wrap";
    const controlBox = document.createElement("div");
    controlBox.className = "ud-se-control";
    wrap.appendChild(controlBox);

    const lblEl = document.createElement("div");
    lblEl.className = "ud-se-label";
    lblEl.textContent = labelText;
    wrap.appendChild(lblEl);

    bodyEl.appendChild(wrap);

    const getState = () => {
      const fRaw = effForce ? readSingleElementVar(se, effForce).trim() : "";
      const isForced = Boolean(effForce) && fRaw !== "" && fRaw.toLowerCase() !== "null";
      const rRaw = readingVar ? readSingleElementVar(se, readingVar).trim() : "";
      const activeVal = isForced ? fRaw : rRaw;
      return { activeVal, isForced, rRaw, fRaw };
    };

    const sendSingleWrite = async (rawVal) => {
      if (!nodeIdx || !effForce) {
        showToast("Element has no writable force variable", true);
        return;
      }
      const nv = effForce.startsWith("$") ? effForce : `$${effForce}`;
      const valStr = rawVal === null || rawVal === undefined ? "" : String(rawVal);
      runtime.varValues.set(`${nodeIdx}:${nv}`, valStr);
      runtime.refValues.set(`$${nodeIdx}${nv}`, valStr);
      notifyValueListeners();
      try {
        await sendScopedWrite({ widgetId: widget.id, nodeIndex: nodeIdx, varName: nv, value: valStr });
      } catch (e) {
        showToast(e.message, true);
      }
    };

    const makeReleaseBtn = () => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "btn btn-xs btn-secondary ud-se-rel-btn";
      btn.textContent = "↺";
      btn.title = "Release force";
      btn.addEventListener("click", (ev) => {
        ev.stopPropagation();
        sendSingleWrite("");
      });
      return btn;
    };

    if (kind === "switch") {
      const swBtn = document.createElement("button");
      swBtn.type = "button";
      swBtn.className = "ud-toggle-switch";
      swBtn.setAttribute("role", "switch");
      swBtn.setAttribute("aria-label", labelText);
      const thumb = document.createElement("span");
      thumb.className = "ud-toggle-thumb";
      swBtn.appendChild(thumb);
      const relBtn = makeReleaseBtn();

      controlBox.appendChild(swBtn);
      if (!opts.isCompactPreview && effForce) {
        controlBox.appendChild(relBtn);
      }

      const onVal = String(se.onValue ?? "1").trim() || "1";
      const offVal = String(se.offValue ?? "0").trim() || "0";

      const update = () => {
        const st = getState();
        const isOn =
          st.activeVal === onVal ||
          (onVal === "1" && (st.activeVal.toLowerCase() === "true" || st.activeVal.toLowerCase() === "on"));
        swBtn.setAttribute("aria-checked", isOn ? "true" : "false");
        swBtn.classList.toggle("is-on", isOn);
        swBtn.classList.toggle("is-forced", st.isForced);
        relBtn.classList.toggle("hidden", !st.isForced);
      };

      if (!opts.isCompactPreview) {
        swBtn.addEventListener("click", (ev) => {
          ev.stopPropagation();
          const st = getState();
          const curOn =
            st.activeVal === onVal ||
            (onVal === "1" && (st.activeVal.toLowerCase() === "true" || st.activeVal.toLowerCase() === "on"));
          sendSingleWrite(curOn ? offVal : onVal);
        });
      }
      update();
      activeMountTarget.refListeners.push(update);
      return;
    }

    if (kind === "sensor" || kind === "signal") {
      const readout = document.createElement("div");
      readout.className = kind === "signal" ? "ud-se-readout ud-se-signal-readout" : "ud-se-readout";
      controlBox.appendChild(readout);

      const update = () => {
        const st = getState();
        if (st.activeVal === "") {
          readout.textContent = "—";
        } else if (kind === "signal") {
          readout.textContent = st.activeVal.replace(/_/g, " ");
        } else {
          readout.textContent = se.unit ? `${st.activeVal} ${se.unit}` : st.activeVal;
        }
      };
      update();
      activeMountTarget.refListeners.push(update);
      return;
    }

    if (kind === "trigger") {
      if (opts.isCompactPreview) {
        const preview = document.createElement("div");
        preview.className = "ud-se-readout ud-se-signal-readout";
        controlBox.appendChild(preview);
        const update = () => {
          const st = getState();
          preview.textContent = st.activeVal ? st.activeVal.replace(/_/g, " ") : "Transmitter";
          preview.classList.toggle("is-forced", st.isForced);
        };
        update();
        activeMountTarget.refListeners.push(update);
        return;
      }

      const curBadge = document.createElement("div");
      curBadge.className = "ud-se-trigger-current";

      const form = document.createElement("form");
      form.className = "ud-se-trigger-form";
      const inp = document.createElement("input");
      inp.type = "text";
      inp.className = "ud-se-trigger-input";
      inp.placeholder = "Type message…";
      const sendBtn = document.createElement("button");
      sendBtn.type = "submit";
      sendBtn.className = "btn btn-xs btn-primary";
      sendBtn.textContent = "Send";
      const relBtn = makeReleaseBtn();

      form.appendChild(inp);
      form.appendChild(sendBtn);
      if (effForce) form.appendChild(relBtn);
      controlBox.appendChild(form);
      wrap.insertBefore(curBadge, lblEl);

      form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        const encoded = inp.value.trim().replace(/\s+/g, "_");
        sendSingleWrite(encoded);
      });

      const update = () => {
        const st = getState();
        const human = st.activeVal ? st.activeVal.replace(/_/g, " ") : "";
        curBadge.textContent = human ? `Current: ${human}` : "";
        curBadge.classList.toggle("hidden", !human);
        relBtn.classList.toggle("hidden", !st.isForced);
        if (document.activeElement !== inp && human && !inp.value) {
          inp.value = human;
        }
      };
      update();
      activeMountTarget.refListeners.push(update);
      return;
    }

    // List element: slider when numeric range, drop-down select otherwise
    const meta = se.listMeta || null;
    const options = Array.isArray(meta?.options) ? meta.options : [];
    const resolveIndexStr = (raw) => {
      const s = String(raw ?? "").trim();
      if (!s) return "0";
      const byVal = options.find((o) => String(o.value) === s);
      if (byVal) return String(byVal.value);
      const byLbl = options.find((o) => String(o.label) === s);
      if (byLbl) return String(byLbl.value);
      const asNum = Number(s);
      if (Number.isFinite(asNum) && asNum >= 0 && asNum < options.length) {
        return String(Math.floor(asNum));
      }
      return "0";
    };

    if (opts.isCompactPreview || options.length === 0) {
      const readout = document.createElement("div");
      readout.className = "ud-se-readout ud-se-signal-readout";
      controlBox.appendChild(readout);
      const update = () => {
        const st = getState();
        if (options.length === 0) {
          readout.textContent = st.activeVal || "—";
        } else {
          const idxStr = resolveIndexStr(st.activeVal);
          const matched = options.find((o) => String(o.value) === idxStr) || options[0];
          readout.textContent = matched ? matched.label : (st.activeVal || "—");
        }
        readout.classList.toggle("is-forced", st.isForced);
      };
      update();
      activeMountTarget.refListeners.push(update);
      return;
    }

    const relBtn = makeReleaseBtn();
    if (meta && meta.isRangeList) {
      const sliderBox = document.createElement("div");
      sliderBox.className = "ud-se-slider-box";
      const topRow = document.createElement("div");
      topRow.style.cssText = "display:flex;align-items:center;justify-content:center;gap:6px;";
      const valBadge = document.createElement("span");
      valBadge.className = "ud-val-pill";
      topRow.appendChild(valBadge);
      if (effForce) topRow.appendChild(relBtn);

      const slider = document.createElement("input");
      slider.type = "range";
      slider.className = "ud-se-slider";
      slider.min = "0";
      slider.max = String(Math.max(0, options.length - 1));
      slider.step = "1";

      sliderBox.appendChild(topRow);
      sliderBox.appendChild(slider);
      controlBox.appendChild(sliderBox);

      let dragging = false;
      slider.addEventListener("pointerdown", () => { dragging = true; });
      slider.addEventListener("pointerup", () => { dragging = false; });
      slider.addEventListener("input", () => {
        const opt = options[Number(slider.value)];
        if (opt) valBadge.textContent = opt.label;
      });
      slider.addEventListener("change", () => {
        dragging = false;
        sendSingleWrite(String(slider.value));
      });

      const update = () => {
        const st = getState();
        const idxStr = resolveIndexStr(st.activeVal);
        const matched = options.find((o) => String(o.value) === idxStr) || options[0];
        if (!dragging) slider.value = idxStr;
        valBadge.textContent = matched ? matched.label : idxStr;
        valBadge.classList.toggle("is-forced", st.isForced);
        relBtn.classList.toggle("hidden", !st.isForced);
      };
      update();
      activeMountTarget.refListeners.push(update);
    } else {
      const sel = document.createElement("select");
      sel.className = "select ud-se-select";
      sel.innerHTML = options.map((o) => `<option value="${esc(o.value)}">${esc(o.label)}</option>`).join("");
      controlBox.appendChild(sel);
      if (effForce) controlBox.appendChild(relBtn);

      sel.addEventListener("change", () => {
        sendSingleWrite(sel.value);
      });

      const update = () => {
        const st = getState();
        const idxStr = resolveIndexStr(st.activeVal);
        sel.value = idxStr;
        sel.classList.toggle("is-forced", st.isForced);
        relBtn.classList.toggle("hidden", !st.isForced);
      };
      update();
      activeMountTarget.refListeners.push(update);
    }
  }

  function syncBannerAiAssistant(enabled) {
    const shouldShow = Boolean(enabled) && !isAndroidMode;
    const host = document.getElementById("udBannerAiHost");
    const existingBtn = document.getElementById("btnOpenSparkAi");
    if (!shouldShow) {
      window.__fnDisableWebAi = true;
      window.__fnScopedAiConfig = null;
      if (host) {
        host.innerHTML = "";
        host.classList.add("hidden");
      }
      if (existingBtn) {
        existingBtn.style.display = "none";
      }
      document.getElementById("fnAiDrawer")?.classList.remove("open");
      document.getElementById("fnAiBackdrop")?.classList.remove("open");
      return;
    }
    window.__fnDisableWebAi = false;
    window.__fnScopedAiConfig = {
      slug,
      title: runtime.config?.title || slug,
      authHeaders: () => authHeaders(),
    };
    if (host) {
      host.classList.remove("hidden");
    }
    if (existingBtn) {
      existingBtn.className = "fn-ai-trigger-btn";
      existingBtn.style.display = "";
      if (host && existingBtn.parentElement !== host) {
        host.innerHTML = "";
        host.appendChild(existingBtn);
      }
      try { window.__fnRefreshScopedAiStatus?.(); } catch (_) {}
      return;
    }
    if (!window.__fnWebAiInitialized && !window.__fnWebAiScriptRequested) {
      window.__fnWebAiScriptRequested = true;
      const s = document.createElement("script");
      s.src = "/ai-assistant.js?v=3";
      s.defer = true;
      document.head.appendChild(s);
    }
  }

  function appendHeaderClock(rightEl, t) {
    if (!t.showBannerClock) return;
    const style = ["digital", "pill", "minimal"].includes(t.bannerClockStyle) ? t.bannerClockStyle : "digital";
    const box = document.createElement("div");
    box.id = "udHeaderClock";
    box.className = `ud-header-clock style-${style}`;
    const timeEl = document.createElement("div");
    timeEl.className = "ud-header-clock-time";
    box.appendChild(timeEl);
    let dateEl = null;
    if (t.bannerClockDate !== false) {
      dateEl = document.createElement("div");
      dateEl.className = "ud-header-clock-date";
      box.appendChild(dateEl);
    }
    rightEl.appendChild(box);

    const tz = t.bannerClockTz ? t.bannerClockTz : undefined;
    const tick = () => {
      const now = new Date();
      try {
        timeEl.textContent = now.toLocaleTimeString([], {
          hour: "2-digit",
          minute: "2-digit",
          second: t.bannerClockSeconds !== false ? "2-digit" : undefined,
          hour12: t.bannerClock24h === false,
          timeZone: tz,
        });
        if (dateEl) {
          const dStr = now.toLocaleDateString([], {
            weekday: "short",
            month: "short",
            day: "numeric",
            timeZone: tz,
          });
          dateEl.textContent = `• ${dStr}`;
        }
      } catch (_) {
        timeEl.textContent = now.toLocaleTimeString();
      }
    };
    tick();
    activeMountTarget.clockTimers.push(setInterval(tick, 1000));
  }

  function renderTopHeader(cfg) {
    const host = document.getElementById("udTopHeader");
    if (!host) return;
    host.innerHTML = "";
    const t = cfg.theme || {};
    if (t.showHeader === false) {
      host.classList.add("hidden");
      return;
    }

    const left = document.createElement("div");
    left.className = "ud-header-left";

    const brand = document.createElement("div");
    brand.className = "ud-brand-wrap";
    const logo = document.createElement("img");
    logo.className = "ud-brand-logo";
    logo.src = "/Forge Node Studio Icon.png";
    logo.alt = "Forge Node";
    const brandName = document.createElement("span");
    brandName.className = "ud-brand-name";
    brandName.textContent = "Forge Node";
    brand.appendChild(logo);
    brand.appendChild(brandName);
    left.appendChild(brand);

    const sep = document.createElement("div");
    sep.className = "ud-brand-sep";
    left.appendChild(sep);

    const ident = document.createElement("div");
    ident.className = "ud-dash-ident";
    const titleEl = document.createElement("h1");
    titleEl.id = "udHeaderTitle";
    titleEl.className = "ud-header-title";
    titleEl.textContent = (cfg.title || slug) + (cfg.subtitle ? `  •  ${cfg.subtitle}` : "");
    ident.appendChild(titleEl);

    const statusLine = document.createElement("div");
    statusLine.className = "ud-header-status-line";

    const sysStatus = document.createElement("span");
    sysStatus.className = "ud-status-item";
    const dot = document.createElement("span");
    dot.id = "udStatusDot";
    dot.className = "ud-status-dot";
    const sLbl = document.createElement("span");
    sLbl.id = "udStatusLabel";
    sLbl.textContent = "System Online";
    sysStatus.appendChild(dot);
    sysStatus.appendChild(sLbl);
    statusLine.appendChild(sysStatus);

    if (typeof cfg.activeNodeCount === "number" && cfg.activeNodeCount > 0) {
      const nodesStatus = document.createElement("span");
      nodesStatus.className = "ud-status-item";
      const nDot = document.createElement("span");
      nDot.className = "ud-status-dot";
      const nLbl = document.createElement("span");
      nLbl.textContent = `Active Nodes: ${cfg.activeNodeCount}`;
      nodesStatus.appendChild(nDot);
      nodesStatus.appendChild(nLbl);
      statusLine.appendChild(nodesStatus);
    }

    ident.appendChild(statusLine);
    left.appendChild(ident);
    host.appendChild(left);

    const right = document.createElement("div");
    right.className = "ud-header-right";

    appendHeaderClock(right, t);

    // End-user style switcher (allows switching between Clean Light, Cyber Dark, Obsidian HUD, Cobalt Glow, Slate)
    if (!isAndroidMode) {
      const styleSel = document.createElement("select");
      styleSel.id = "selUdViewerStyle";
      styleSel.className = "ud-style-select";
      styleSel.title = "Switch dashboard visual style";
      const eff = resolveEffectiveStyle(t);
      const opts = [
        ["auto", "🎨 Auto (Default)"],
        ["light", "☀️ Clean Light"],
        ["cyber_dark", "🌌 Cyber Dark"],
        ["obsidian", "🛰️ Obsidian HUD"],
        ["cobalt", "💠 Cobalt Glow"],
        ["slate", "🪨 Slate"],
      ];
      styleSel.innerHTML = opts.map(([v, l]) => `<option value="${v}" ${eff.rawChoice === v ? "selected" : ""}>${l}</option>`).join("");
      styleSel.addEventListener("change", () => {
        if (styleSel.value === "auto") {
          localStorage.removeItem(`forge_ud_style_${slug}`);
        } else {
          localStorage.setItem(`forge_ud_style_${slug}`, styleSel.value);
        }
        applyTheme(runtime.config?.theme || {});
        for (const redrawChart of runtime.chartRedraws) {
          try { redrawChart(); } catch (_) {}
        }
      });
      right.appendChild(styleSel);
    }

    const aiHost = document.createElement("div");
    aiHost.id = "udBannerAiHost";
    aiHost.className = t.showAiAssistant && !isAndroidMode ? "" : "hidden";
    right.appendChild(aiHost);

    if (t.avatarImage) {
      const avatar = document.createElement("img");
      avatar.id = "udAvatarImg";
      avatar.className = "ud-avatar";
      avatar.src = scopedImgUrl("ud", t.avatarImage);
      avatar.alt = "User";
      right.appendChild(avatar);
    }

    if (cfg.requiresAuth) {
      const logoutBtn = document.createElement("button");
      logoutBtn.type = "button";
      logoutBtn.id = "btnUdLogout";
      logoutBtn.className = "btn btn-xs btn-secondary";
      logoutBtn.textContent = "🚪 Logout";
      logoutBtn.addEventListener("click", async () => {
        try {
          await fetch(`/api/u/${encodeURIComponent(slug)}/logout`, { method: "POST", headers: authHeaders() });
        } catch (_) {}
        runtime.token = "";
        localStorage.removeItem(TOKEN_KEY);
        await loadDashboard();
      });
      right.appendChild(logoutBtn);
    }

    host.appendChild(right);
    host.classList.remove("hidden");
  }

  function mountSingleWidget(bodyEl, w, opts = {}) {
    if (w.type === "delegate") mountDelegateWidget(bodyEl, w, opts);
    else if (w.type === "viz2d") mountViz2dWidget(bodyEl, w, opts);
    else if (w.type === "nodemap") mountNodeMapWidget(bodyEl, w, opts);
    else if (w.type === "analytics") mountAnalyticsWidget(bodyEl, w, opts);
    else if (w.type === "analytics_table") mountAnalyticsTableWidget(bodyEl, w, opts);
    else if (w.type === "system_resources") mountSystemResourcesWidget(bodyEl, w, opts);
    else if (w.type === "single_element") mountSingleElementWidget(bodyEl, w, opts);
    else if (w.type === "clock") mountClockWidget(bodyEl, w, opts);
    else if (w.type === "image") mountImageWidget(bodyEl, w, opts);
  }

  function openAndroidCardFocus(widget) {
    const overlay = document.getElementById("udAndroidFocusOverlay");
    const host = document.getElementById("udFocusCardHost");
    const titleEl = document.getElementById("udFocusTitle");
    if (!overlay || !host || !widget) return;

    closeAndroidCardFocus();
    focusState.open = true;
    if (titleEl) {
      titleEl.textContent = widget.title || widget.singleElement?.label || widget.config?.label || WIDGET_FALLBACK_TITLES[widget.type] || widget.type || "Widget";
    }
    host.innerHTML = "";
    overlay.classList.remove("hidden");

    activeMountTarget = focusState;
    try {
      mountSingleWidget(host, widget, { isFocus: true, isCompactPreview: false });
    } finally {
      activeMountTarget = runtime;
    }
    try { window.FnDelegateAndroid?.onFocusOpenChanged?.(true); } catch (_) {}
  }

  function renderDashboardContent(cfg) {
    cleanupControllers();
    runtime.config = cfg;
    applyTheme(cfg.theme || {});

    document.title = cfg.title || "Forge Node User Dashboard";
    document.getElementById("udLoginView").classList.add("hidden");
    document.getElementById("udNotFoundView").classList.add("hidden");
    document.getElementById("udMainShell").classList.remove("hidden");

    renderTopHeader(cfg);
    const t = cfg.theme || {};
    syncBannerAiAssistant(Boolean(t.showAiAssistant));

    const grid = document.getElementById("udGridHost");
    grid.innerHTML = "";
    const widgets = Array.isArray(cfg.widgets) ? cfg.widgets : [];
    if (widgets.length === 0) {
      grid.innerHTML = `<div class="ud-panel-card" style="grid-column:1 / -1;text-align:center;color:var(--text-muted);padding:36px;">No widgets configured on this dashboard yet.</div>`;
      return;
    }

    for (let wi = 0; wi < widgets.length; wi++) {
      const w = widgets[wi];
      const card = document.createElement("article");
      card.className = "ud-panel-card";
      if (w.type === "single_element") {
        card.classList.add("ud-card-single-elem");
      }
      if (w.type === "viz2d") {
        card.classList.add("ud-card-viz2d");
      } else if (w.type === "analytics") {
        card.classList.add("ud-card-analytics");
      } else if (w.type === "analytics_table") {
        card.classList.add("ud-card-analytics-table");
      } else if (w.type === "system_resources") {
        card.classList.add("ud-card-system-res");
      } else if (isAndroidMode) {
        const rowStart = wi - (wi % 2);
        const rowPartner = widgets[rowStart] === w ? widgets[rowStart + 1] : widgets[rowStart];
        if (rowPartner && rowPartner.type === "viz2d") {
          card.classList.add("ud-row-has-viz2d");
        }
      }
      const span = Math.max(1, Math.min(12, Number(w.colSpan) || (w.type === "single_element" ? 2 : 6)));
      card.style.gridColumn = w.newRow ? `1 / span ${span}` : `span ${span}`;
      if (Number(w.heightPx) > 0 && !isAndroidMode) {
        card.style.minHeight = `${Number(w.heightPx)}px`;
      }

      const isCompactTile = isAndroidMode;
      if (isCompactTile) {
        card.classList.add("ud-android-compact-tile");
      }

      const headerTitle = w.type === "single_element"
        ? (w.title || "")
        : (w.title || (isAndroidMode ? (WIDGET_FALLBACK_TITLES[w.type] || w.type) : ""));
      if (headerTitle) {
        const head = document.createElement("div");
        head.className = "ud-card-head";
        const titleEl = document.createElement("div");
        titleEl.className = "ud-card-title";
        titleEl.textContent = headerTitle;
        head.appendChild(titleEl);
        if (isAndroidMode) {
          const expandChip = document.createElement("span");
          expandChip.className = "ud-expand-chip";
          expandChip.textContent = "⤢";
          expandChip.title = (w.type === "delegate" || w.type === "viz2d") ? "Open full screen" : "Fit screen";
          head.appendChild(expandChip);
        }
        card.appendChild(head);
      } else if (isAndroidMode && w.type === "single_element") {
        const expandChip = document.createElement("span");
        expandChip.className = "ud-expand-chip ud-se-expand-corner";
        expandChip.textContent = "⤢";
        card.appendChild(expandChip);
      }

      const body = document.createElement("div");
      body.className = "ud-card-body";
      card.appendChild(body);
      grid.appendChild(card);

      mountSingleWidget(body, w, { isCompactPreview: isCompactTile, isFocus: false });

      if (isAndroidMode) {
        card.addEventListener("click", () => {
          if ((w.type === "delegate" || w.type === "viz2d")
              && window.FnDelegateAndroid
              && typeof window.FnDelegateAndroid.launchDashboardWidget === "function") {
            window.FnDelegateAndroid.launchDashboardWidget(w.id);
            return;
          }
          openAndroidCardFocus(w);
        });
      }
    }

    openLiveStream();
  }

  function showLoginScreen(cfg) {
    cleanupControllers();
    syncBannerAiAssistant(false);
    runtime.config = cfg;
    runtime.numpadPin = "";
    const topHeader = document.getElementById("udTopHeader");
    if (topHeader) {
      topHeader.innerHTML = "";
      topHeader.classList.add("hidden");
    }
    applyTheme(cfg?.theme || {});
    document.getElementById("udMainShell").classList.add("hidden");
    document.getElementById("udNotFoundView").classList.add("hidden");
    document.getElementById("udLoginView").classList.remove("hidden");
    document.getElementById("loginErrorBox").classList.add("hidden");

    const isNumpad = cfg?.authMode === "numpad" && Boolean(cfg?.numpadId);
    document.getElementById("udCredentialFields").classList.toggle("hidden", isNumpad);
    document.getElementById("udNumpadGate").classList.toggle("hidden", !isNumpad);
    document.getElementById("loginUsername").required = !isNumpad;
    document.getElementById("loginPassword").required = !isNumpad;

    if (isNumpad) {
      document.getElementById("loginTitle").textContent = cfg?.numpadName || cfg?.title || `Unlock /u/${slug}`;
      document.getElementById("loginSubtitle").textContent =
        cfg?.numpadDescription || cfg?.subtitle || `Numerical Numpad Protection (/u/${slug})`;
      updateUdNumpadDisplay();
    } else {
      document.getElementById("loginTitle").textContent = cfg?.title || `Sign in — /u/${slug}`;
      document.getElementById("loginSubtitle").textContent = cfg?.subtitle || `Protected User Dashboard (/u/${slug})`;
    }
    const av = document.getElementById("loginAvatarImg");
    if (cfg?.theme?.avatarImage) {
      av.src = scopedImgUrl("ud", cfg.theme.avatarImage);
      av.classList.remove("hidden");
    } else {
      av.classList.add("hidden");
    }
  }

  function updateUdNumpadDisplay() {
    const el = document.getElementById("udNumpadDots");
    if (!el) return;
    const pin = runtime.numpadPin || "";
    el.textContent = pin ? "• ".repeat(pin.length).trim() : "Enter PIN";
    el.style.color = pin ? "var(--text-main)" : "var(--text-muted)";
  }

  async function submitUdNumpadUnlock() {
    const errBox = document.getElementById("loginErrorBox");
    errBox.classList.add("hidden");
    const numpadId = runtime.config?.numpadId;
    if (!numpadId) return;
    const pin = runtime.numpadPin || "";
    if (!pin) {
      errBox.textContent = "Please enter the numerical password";
      errBox.classList.remove("hidden");
      return;
    }
    try {
      const res = await fetch(`/api/numpads/public/${encodeURIComponent(numpadId)}/unlock`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ pin }),
      });
      const data = await res.json().catch(() => ({}));
      runtime.numpadPin = "";
      updateUdNumpadDisplay();
      if (!res.ok || !data.ok) {
        errBox.textContent = data.error || "Incorrect numerical password";
        errBox.classList.remove("hidden");
        return;
      }
      if (data.token) {
        runtime.token = data.token;
        localStorage.setItem(TOKEN_KEY, data.token);
        try { window.FnDelegateAndroid?.onTokenUpdated?.(data.token); } catch (_) {}
      }
      const dashCfg = data.dashboard || runtime.config;
      if (dashCfg?.hash) {
        writeLocalJsonCache(CONFIG_CACHE_KEY, { hash: dashCfg.hash, data: dashCfg });
      }
      try { window.FnDelegateAndroid?.onTitleChanged?.(String(dashCfg?.title || slug)); } catch (_) {}
      renderDashboardContent(dashCfg);
    } catch (err) {
      errBox.textContent = err.message || "Unlock failed";
      errBox.classList.remove("hidden");
    }
  }

  function showNotFound(msg) {
    cleanupControllers();
    syncBannerAiAssistant(false);
    const topHeader = document.getElementById("udTopHeader");
    if (topHeader) {
      topHeader.innerHTML = "";
      topHeader.classList.add("hidden");
    }
    document.getElementById("udMainShell").classList.add("hidden");
    document.getElementById("udLoginView").classList.add("hidden");
    document.getElementById("udNotFoundView").classList.remove("hidden");
    document.getElementById("notFoundMsg").textContent = msg || "User dashboard not found.";
  }

  async function loadDashboard() {
    if (!slug) {
      showNotFound("Invalid user dashboard URL.");
      return;
    }
    try {
      const cachedCfg = readLocalJsonCache(CONFIG_CACHE_KEY);
      const bypass = consumeReloadForConfig;
      consumeReloadForConfig = false;
      const qs = [];
      if (bypass) {
        qs.push("ignoreCache=1");
      } else if (cachedCfg?.hash && cachedCfg?.data) {
        qs.push(`knownHash=${encodeURIComponent(cachedCfg.hash)}`);
      }
      const cfgUrl = `/api/u/${encodeURIComponent(slug)}/config${qs.length ? `?${qs.join("&")}` : ""}`;
      const res = await fetch(cfgUrl, {
        headers: authHeaders(),
        cache: bypass ? "reload" : "no-store",
      });
      if (res.status === 404) {
        showNotFound(`Dashboard "/u/${slug}" was not found.`);
        return;
      }
      let data = await res.json();
      if (!res.ok || !data.ok) {
        showNotFound(data.error || "Could not load dashboard.");
        return;
      }
      if (data.requiresAuth && !data.authenticated) {
        runtime.token = "";
        localStorage.removeItem(TOKEN_KEY);
        try { window.FnDelegateAndroid?.onAuthExpired?.(); } catch (_) {}
        if (data.unchanged && cachedCfg?.data) {
          data = cachedCfg.data;
        }
        showLoginScreen(data);
        return;
      }
      if (data.unchanged && cachedCfg?.data) {
        data = cachedCfg.data;
      } else if (data.hash) {
        writeLocalJsonCache(CONFIG_CACHE_KEY, { hash: data.hash, data });
      }
      try { window.FnDelegateAndroid?.onTitleChanged?.(String(data.title || slug)); } catch (_) {}
      renderDashboardContent(data);
    } catch (e) {
      showNotFound(e.message || "Connection error.");
    }
  }

  document.getElementById("udLoginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const errBox = document.getElementById("loginErrorBox");
    errBox.classList.add("hidden");
    const username = document.getElementById("loginUsername").value.trim();
    const password = document.getElementById("loginPassword").value;
    try {
      const res = await fetch(`/api/u/${encodeURIComponent(slug)}/login`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        errBox.textContent = data.error || "Invalid username or password";
        errBox.classList.remove("hidden");
        return;
      }
      if (data.token) {
        runtime.token = data.token;
        localStorage.setItem(TOKEN_KEY, data.token);
        try { window.FnDelegateAndroid?.onTokenUpdated?.(data.token); } catch (_) {}
      }
      if (data.dashboard?.hash) {
        writeLocalJsonCache(CONFIG_CACHE_KEY, { hash: data.dashboard.hash, data: data.dashboard });
      }
      try { window.FnDelegateAndroid?.onTitleChanged?.(String(data.dashboard?.title || slug)); } catch (_) {}
      renderDashboardContent(data.dashboard);
    } catch (err) {
      errBox.textContent = err.message || "Sign in failed";
      errBox.classList.remove("hidden");
    }
  });

  document.getElementById("udNumpadKeys").addEventListener("click", (e) => {
    const btn = e.target.closest(".ud-numpad-key");
    if (!btn) return;
    if (btn.dataset.digit !== undefined) {
      if ((runtime.numpadPin || "").length < 24) {
        runtime.numpadPin = (runtime.numpadPin || "") + btn.dataset.digit;
      }
    } else if (btn.dataset.action === "clear") {
      runtime.numpadPin = "";
    } else if (btn.dataset.action === "back") {
      runtime.numpadPin = (runtime.numpadPin || "").slice(0, -1);
    }
    updateUdNumpadDisplay();
  });

  document.getElementById("btnUdNumpadUnlock").addEventListener("click", submitUdNumpadUnlock);
  document.getElementById("btnUdFocusBack")?.addEventListener("click", closeAndroidCardFocus);
  document.getElementById("btnUdFocusClose")?.addEventListener("click", closeAndroidCardFocus);

  let resizeTimer = null;
  window.__udOnAppResume = () => {
    if (document.hidden) return;
    const pool = focusState.open ? focusState : runtime;
    for (const redrawChart of pool.chartRedraws) {
      try { redrawChart(false); } catch (_) {}
    }
  };
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) window.__udOnAppResume();
  });
  window.__udRefitLayouts = () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(() => {
      for (const redrawChart of runtime.chartRedraws) {
        try { redrawChart(); } catch (_) {}
      }
      for (const redrawChart of focusState.chartRedraws) {
        try { redrawChart(); } catch (_) {}
      }
    }, 180);
  };
  window.addEventListener("resize", window.__udRefitLayouts);
  window.addEventListener("orientationchange", window.__udRefitLayouts);

  loadDashboard();
})();
