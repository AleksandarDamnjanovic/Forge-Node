/**
 * Forge Node — Shared 2D Visualization Live MQTT Store & Pin Renderer
 * Used by both /index.html (Main Dashboard 2D Widgets) and /visualization-2d.html (2D Studio).
 */
(function (global) {
  const KIND_DEFAULTS = {
    sensor: { icon: "🌡️", color: "#2f81f7" },
    switch: { icon: "💡", color: "#2ea043" },
    variable: { icon: "𝑥", color: "#8957e5" },
    element: { icon: "⚡", color: "#c68611" },
    node: { icon: "📡", color: "#1b9aaa" },
  };

  function formatTime(date) {
    return date.toTimeString().split(" ")[0];
  }

  function cleanLiteralValue(rawVal, type) {
    let v = String(rawVal ?? "").trim();
    if (type === "string" && v.length >= 2 && v.startsWith('"') && v.endsWith('"')) {
      v = v.slice(1, -1);
    }
    return v;
  }

  function parseArrayTokens(rawArr) {
    const s = String(rawArr ?? "").trim();
    if (!s.startsWith("[") || !s.endsWith("]")) return [];
    const inner = s.slice(1, -1).trim();
    if (!inner) return [];
    return inner.split(",").map((tok) => {
      let t = tok.trim();
      if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) {
        t = t.slice(1, -1);
      }
      return t;
    });
  }

  function createLiveMqttStore(options = {}) {
    const onUpdate = typeof options.onUpdate === "function" ? options.onUpdate : () => {};
    const onToast = typeof options.onToast === "function" ? options.onToast : () => {};

    let nodes = [];
    let nodeByIndex = new Map();
    let varValues = new Map(); // nodeIndex -> Map(varName -> { value, isLive, updatedAt, initialValue })
    let topicActivity = new Map(); // topic -> { count, updatedAt }
    let bridgeStatus = { running: false, port: 8765 };
    let mqttConfig = null;
    let mqttConnected = false;
    let sseSource = null;
    let lastAdminQueryNodeIndex = null;
    let refreshTimerId = null;
    let autoConnectedOnce = false;
    let destroyed = false;

    function ensureNodeVarMap(nodeIndex) {
      const idx = Number(nodeIndex);
      if (!varValues.has(idx)) {
        varValues.set(idx, new Map());
      }
      return varValues.get(idx);
    }

    function setVarValue(nodeIndex, varName, value, isLive = true) {
      if (!varName) return;
      const key = String(varName).trim().startsWith("$") ? String(varName).trim() : "$" + String(varName).trim();
      const map = ensureNodeVarMap(nodeIndex);
      const prev = map.get(key) || { initialValue: "", value: "", isLive: false, updatedAt: "" };
      map.set(key, {
        initialValue: prev.initialValue,
        value: String(value ?? ""),
        isLive: Boolean(isLive),
        updatedAt: formatTime(new Date()),
      });
    }

    function hydrateNodesFromScript(scriptText) {
      const model = scriptText && scriptText.trim() && typeof global.parseFnScript === "function"
        ? global.parseFnScript(scriptText)
        : { nodes: [] };
      nodes = Array.isArray(model.nodes) ? model.nodes : [];
      nodeByIndex = new Map();

      for (const n of nodes) {
        nodeByIndex.set(Number(n.index), n);
        const map = ensureNodeVarMap(n.index);
        for (const v of n.variables || []) {
          const initVal = cleanLiteralValue(v.value, v.type);
          const existing = map.get(v.name);
          if (!existing) {
            map.set(v.name, {
              initialValue: initVal,
              value: initVal,
              isLive: false,
              updatedAt: "",
            });
          } else {
            existing.initialValue = initVal;
            if (!existing.isLive) {
              existing.value = initVal;
            }
          }
        }
      }
    }

    function processIncomingMqttMessage(topic, payload) {
      const nowStr = formatTime(new Date());
      const cleanPayload = String(payload ?? "").trim();
      if (!cleanPayload) return;

      const act = topicActivity.get(topic) || { count: 0, updatedAt: "" };
      act.count += 1;
      act.updatedAt = nowStr;
      topicActivity.set(topic, act);

      const targetNode = nodes.find((n) => n.topic === topic) || null;

      if (topic === "admin") {
        if (cleanPayload.startsWith("--response--")) {
          const inner = cleanPayload
            .replace(/^--response--/, "")
            .replace(/--end response--\s*$/, "")
            .trim();
          const activeNode = lastAdminQueryNodeIndex != null ? nodeByIndex.get(Number(lastAdminQueryNodeIndex)) : null;
          if (activeNode && inner.includes("$") && inner.includes("=")) {
            for (const rLine of inner.split(/\r?\n/)) {
              const l = rLine.trim().replace(/\s+/g, " ");
              const eq = l.indexOf("=");
              if (eq === -1) continue;
              const varMatch = l.slice(0, eq).match(/\$[a-zA-Z0-9_]+/);
              if (!varMatch) continue;
              const vName = varMatch[0];
              let vVal = l.slice(eq + 1).trim().replace(/^"|"$/g, "");
              if (vVal.toLowerCase() === "null") vVal = "";
              setVarValue(activeNode.index, vName, vVal, true);
            }
          }
        } else if (cleanPayload.includes("readVariables(")) {
          const m = cleanPayload.match(/readVariables\s*\(\s*([0-9]+)\s*\)/);
          if (m) {
            lastAdminQueryNodeIndex = parseInt(m[1], 10);
          }
        } else if (cleanPayload.includes("writeVar(")) {
          const m = cleanPayload.match(/writeVar\s*\(\s*([0-9]+)\s*,\s*(\$[a-zA-Z0-9_]+)\s*,\s*([^)]+)\)/);
          if (m) {
            const nIdx = parseInt(m[1], 10);
            const vName = m[2].trim();
            let vVal = m[3].trim().replace(/^"|"$/g, "");
            if (vVal.toLowerCase() === "null") vVal = "";
            setVarValue(nIdx, vName, vVal, true);
          }
        }
      }

      const tokens = cleanPayload.split(/\s+/).filter(Boolean);
      let rdPos = 0;

      for (const tok of tokens) {
        if (tok.startsWith("RI_")) {
          const firstU = tok.indexOf("_");
          const secondU = tok.indexOf("_", firstU + 1);
          if (secondU !== -1) {
            const reqNodeIdx = parseInt(tok.slice(firstU + 1, secondU), 10);
            const rest = tok.slice(secondU + 1);
            const thirdU = rest.indexOf("_");
            if (thirdU !== -1) {
              const rawVar = rest.slice(0, thirdU).replace(/^\$/, "");
              const writeVal = rest.slice(thirdU + 1);
              setVarValue(reqNodeIdx, "$" + rawVar, writeVal, true);
            }
          }
          continue;
        }

        if (tok.startsWith("RD_")) {
          const firstU = tok.indexOf("_");
          const secondU = tok.indexOf("_", firstU + 1);
          if (secondU !== -1 && targetNode && targetNode.type === "DELEGATE") {
            const respNodeIdx = parseInt(tok.slice(firstU + 1, secondU), 10);
            const respVal = tok.slice(secondU + 1);
            const readingList = Array.isArray(targetNode.delegateReading) ? targetNode.delegateReading : [];
            const flatRefs = [];
            for (const r of readingList) {
              if (r && typeof r === "object" && Array.isArray(r.refs)) {
                r.refs.forEach((x) => flatRefs.push(x));
              } else if (typeof r === "string") {
                flatRefs.push(r);
              }
            }
            const candidateRef = flatRefs[rdPos];
            if (candidateRef) {
              const mm = String(candidateRef).match(/^\$([0-9]+)\$([A-Za-z0-9_]+)$/);
              if (mm && parseInt(mm[1], 10) === respNodeIdx) {
                setVarValue(respNodeIdx, "$" + mm[2], respVal, true);
              }
            }
            rdPos++;
          }
          continue;
        }

        const parts = tok.split("_").filter(Boolean);
        if (parts.length >= 3 && ["I", "Ci", "Cr", "Cq"].includes(parts[0])) {
          const cmd = parts[0];
          const nIdx = parseInt(parts[1], 10);
          const nodeObj = nodeByIndex.get(nIdx) || targetNode;
          if (nodeObj && nodeObj.topic && nodeObj.topic !== topic) {
            const tAct = topicActivity.get(nodeObj.topic) || { count: 0, updatedAt: "" };
            tAct.count += 1;
            tAct.updatedAt = nowStr;
            topicActivity.set(nodeObj.topic, tAct);
          }
          if (cmd === "Cq" || !nodeObj) continue;

          const kind = parts[2];
          const itemIdx = parseInt(parts[3], 10);
          const val = parts.slice(4).join("_");
          if (val === "") continue;

          if (kind === "SI") {
            const sig = (nodeObj.sensors || []).find((s) => s.senType === "signal" && Number(s.index) === itemIdx);
            if (sig && sig.readings) {
              setVarValue(nodeObj.index, sig.readings, val, true);
            }
          } else if (kind === "S" || kind === "R") {
            const sen = (nodeObj.sensors || []).find((s) => s.senType !== "signal" && Number(s.index) === itemIdx);
            if (sen && sen.readings) {
              setVarValue(nodeObj.index, sen.readings, val, true);
            }
          } else if (kind === "C") {
            const sw = (nodeObj.elements || []).find((e) => e.elType === "switch" && Number(e.index) === itemIdx);
            if (sw && sw.value) {
              setVarValue(nodeObj.index, sw.value, val, true);
            }
          } else if (kind === "T") {
            const el = (nodeObj.elements || []).find(
              (e) => (e.elType === "trigger" || e.elType === "list") && Number(e.index) === itemIdx
            );
            if (el) {
              const targetVar = el.elType === "list" ? el.state : el.value;
              if (targetVar) {
                setVarValue(nodeObj.index, targetVar, val, true);
              }
            }
          }
        }
      }

      onUpdate();
    }

    function openSseStream() {
      if (sseSource || destroyed) return;
      const es = new EventSource("/api/stream");
      es.onmessage = (ev) => {
        try {
          const data = JSON.parse(ev.data);
          if (data.type === "mqtt_message") {
            processIncomingMqttMessage(data.topic, data.payload);
          } else if (data.type === "status") {
            mqttConnected = Boolean(data.connected);
            onUpdate();
          }
        } catch (_) {}
      };
      es.onerror = () => {
        // Keep silent; polling refreshes status cleanly
      };
      sseSource = es;
    }

    function closeSseStream() {
      if (sseSource) {
        try {
          sseSource.close();
        } catch (_) {}
        sseSource = null;
      }
    }

    async function loadScript() {
      const fnRes = await fetch("/api/working-fn", { cache: "no-store" })
        .then((r) => (r.ok ? r.json() : null))
        .catch(() => null);
      let scriptText = fnRes && fnRes.content ? fnRes.content : "";
      if (!scriptText.trim()) {
        try {
          scriptText = localStorage.getItem("forge_node_studio_code_v1") || "";
        } catch (_) {}
      }
      hydrateNodesFromScript(scriptText);
    }

    async function syncBridgeAndMqtt(connectIfReady = true) {
      if (destroyed) return;
      const [bRes, cRes] = await Promise.all([
        fetch("/api/bridge/status", { cache: "no-store" }).then((r) => (r.ok ? r.json() : null)).catch(() => null),
        fetch("/api/config", { cache: "no-store" }).then((r) => (r.ok ? r.json() : null)).catch(() => null),
      ]);

      if (destroyed) return;
      if (bRes && bRes.ok) {
        bridgeStatus = { running: Boolean(bRes.running), port: bRes.port || 8765 };
      }
      if (cRes && cRes.ok) {
        mqttConfig = cRes.config || null;
        mqttConnected = Boolean(cRes.connected);
      }

      if (bridgeStatus.running) {
        openSseStream();
        if (!mqttConnected && connectIfReady && !autoConnectedOnce && mqttConfig && mqttConfig.configured) {
          autoConnectedOnce = true;
          await connectBrokerInternal();
        }
      } else {
        closeSseStream();
        mqttConnected = false;
      }
      onUpdate();
    }

    async function connectBrokerInternal() {
      if (!mqttConfig) return false;
      const topics = nodes.map((n) => n.topic).filter(Boolean);
      if (!topics.includes("admin")) topics.push("admin");
      try {
        const resp = await fetch("/api/connect", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            ip: mqttConfig.ip,
            port: Number(mqttConfig.port || 8883),
            username: mqttConfig.username || "",
            password: mqttConfig.password || "",
            caCertPath: mqttConfig.ca_cert_path || "",
            brokerCertPath: mqttConfig.broker_cert_path || "",
            subscribeAdmin: mqttConfig.subscribe_admin !== false,
            topics,
          }),
        });
        const data = await resp.json().catch(() => ({}));
        if (resp.ok && data.ok) {
          mqttConnected = true;
          openSseStream();
          onUpdate();
          return true;
        }
      } catch (_) {}
      return false;
    }

    async function startBridgeAndConnect() {
      try {
        if (!bridgeStatus.running) {
          const bRes = await fetch("/api/bridge/start", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ port: bridgeStatus.port || 8765 }),
          });
          const bData = await bRes.json().catch(() => ({}));
          if (!bRes.ok || !bData.ok) {
            onToast(bData.error || "Failed to start MQTT Bridge", true);
            return false;
          }
          bridgeStatus.running = true;
        }
        await syncBridgeAndMqtt(false);
        if (!mqttConnected && mqttConfig && mqttConfig.configured) {
          const ok = await connectBrokerInternal();
          if (ok) {
            onToast("Connected to MQTT broker for live 2D widgets");
            refreshReferencedNodes(nodes.map((n) => n.index));
            return true;
          }
        }
        if (!mqttConfig || !mqttConfig.configured) {
          onToast("MQTT Bridge started — configure MQTT connection in MQTT Monitor or MQTT Server card", false);
        }
        return mqttConnected;
      } catch (e) {
        onToast(e.message || "Failed to connect live MQTT", true);
        return false;
      }
    }

    async function publishMessage(topic, payload) {
      if (!bridgeStatus.running || !mqttConnected) {
        onToast("Connect MQTT Bridge first to control live devices", true);
        return false;
      }
      try {
        const res = await fetch("/api/publish", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ topic, payload }),
        });
        const data = await res.json().catch(() => ({}));
        if (!res.ok || !data.ok) {
          onToast(data.error || "MQTT publish failed", true);
          return false;
        }
        return true;
      } catch (e) {
        onToast(e.message || "MQTT publish error", true);
        return false;
      }
    }

    async function writeVar(nodeIndex, varName, rawValue) {
      if (!varName) {
        onToast("No force/target variable configured for this control", true);
        return false;
      }
      const normalizedVar = String(varName).trim().startsWith("$")
        ? String(varName).trim()
        : "$" + String(varName).trim();
      const valStr = String(rawValue ?? "").trim();
      const ok = await publishMessage("admin", `writeVar(${Number(nodeIndex)}, ${normalizedVar}, ${valStr})`);
      if (ok) {
        setVarValue(nodeIndex, normalizedVar, valStr.toLowerCase() === "null" ? "" : valStr, true);
        onUpdate();
      }
      return ok;
    }

    async function refreshReferencedNodes(nodeIndices) {
      if (!bridgeStatus.running || !mqttConnected) return;
      const unique = Array.from(new Set((nodeIndices || []).map((x) => Number(x)).filter((x) => !isNaN(x))));
      for (const idx of unique) {
        const node = nodeByIndex.get(idx);
        if (node && (node.type === "DELEGATE" || node.type === "STREAM")) continue;
        await publishMessage("admin", `readVariables(${idx})`);
      }
    }

    function getVarState(nodeIndex, varName) {
      if (!varName) return { value: "", isLive: false, updatedAt: "", initialValue: "" };
      const key = String(varName).trim().startsWith("$") ? String(varName).trim() : "$" + String(varName).trim();
      const map = varValues.get(Number(nodeIndex));
      return map && map.has(key)
        ? map.get(key)
        : { value: "", isLive: false, updatedAt: "", initialValue: "" };
    }

    function getSwitchState(item) {
      const nodeIndex = Number(item.nodeIndex);
      const rState = getVarState(nodeIndex, item.readingVar);
      const fState = item.forceVar ? getVarState(nodeIndex, item.forceVar) : { value: "", isLive: false };
      const forceTrim = String(fState.value ?? "").trim();
      const isForced = Boolean(item.forceVar) && forceTrim !== "" && forceTrim.toLowerCase() !== "null";
      const activeVal = isForced ? forceTrim : String(rState.value ?? "").trim();
      const onVal = String(item.onValue ?? "1").trim();
      const offVal = String(item.offValue ?? "0").trim();
      const isOn = activeVal === onVal;
      const isLive = Boolean(rState.isLive || fState.isLive);
      return {
        isOn,
        isForced,
        activeVal,
        readingVal: rState.value,
        forceVal: fState.value,
        isLive,
        onVal,
        offVal,
      };
    }

    function getListMetaForItem(item) {
      const node = nodeByIndex.get(Number(item.nodeIndex));
      if (!node || !Array.isArray(node.elements)) return null;
      const el = node.elements.find(
        (e) =>
          e.elType === "list" &&
          ((item.readingVar && e.state === item.readingVar) || (item.forceVar && e.force === item.forceVar))
      );
      if (!el) return null;
      const valVar = (node.variables || []).find((v) => v.name === el.listValues);
      const nameVar = (node.variables || []).find((v) => v.name === el.listNames);
      const vals = valVar ? parseArrayTokens(valVar.value) : [];
      const names = nameVar ? parseArrayTokens(nameVar.value) : [];
      return vals.map((v, i) => ({ value: v, label: names[i] ?? v }));
    }

    async function start() {
      if (destroyed) return;
      await loadScript();
      await syncBridgeAndMqtt(true);
      if (!refreshTimerId) {
        refreshTimerId = setInterval(async () => {
          await loadScript();
          await syncBridgeAndMqtt(false);
        }, 5000);
      }
    }

    function stop() {
      if (refreshTimerId) {
        clearInterval(refreshTimerId);
        refreshTimerId = null;
      }
      closeSseStream();
    }

    function destroy() {
      destroyed = true;
      stop();
    }

    return {
      start,
      stop,
      destroy,
      loadScript,
      syncBridgeAndMqtt,
      startBridgeAndConnect,
      writeVar,
      refreshReferencedNodes,
      getNodes: () => nodes,
      getNode: (idx) => nodeByIndex.get(Number(idx)) || null,
      getVarState,
      getSwitchState,
      getListMetaForItem,
      getTopicActivity: (topic) => topicActivity.get(topic) || { count: 0, updatedAt: "" },
      getStatus: () => ({
        bridgeRunning: bridgeStatus.running,
        bridgePort: bridgeStatus.port,
        mqttConnected,
        mqttConfigured: Boolean(mqttConfig && mqttConfig.configured),
      }),
    };
  }

  function getWidgetPages(widget) {
    if (widget && Array.isArray(widget.pages) && widget.pages.length > 0) {
      return widget.pages;
    }
    return [
      {
        id: "page_1",
        name: (widget && widget.name) || "Set 1",
        imageUrl: (widget && widget.imageUrl) || "",
        items: (widget && Array.isArray(widget.items)) ? widget.items : [],
      },
    ];
  }

  function render2dCanvas(opts) {
    const container = opts.container;
    const widget = opts.widget || { items: [] };
    const liveStore = opts.liveStore || null;
    const mode = opts.mode || "live"; // "live" | "edit"
    const showGrid = Boolean(opts.showGrid);
    const selectedItemId = opts.selectedItemId || null;
    const studioSize = Boolean(opts.studioSize);
    const pages = getWidgetPages(widget);
    const rawPageIdx = Number(opts.pageIndex ?? 0);
    const safePageIndex = Math.max(0, Math.min(pages.length - 1, isNaN(rawPageIdx) ? 0 : rawPageIdx));
    const activePage = pages[safePageIndex] || { imageUrl: "", items: [] };

    if (!container) return;
    container.innerHTML = "";

    const outer = document.createElement("div");
    outer.className = "viz2d-stage-outer" + (studioSize ? " viz2d-studio-canvas" : "");

    if (!activePage.imageUrl) {
      const empty = document.createElement("div");
      empty.className = "viz2d-empty-placeholder";
      empty.innerHTML = mode === "edit"
        ? "<div><strong>No background image uploaded yet</strong></div><div>Upload a blueprint, 3D house render, or regional map from the left panel (or drag &amp; drop an image here).</div>"
        : "<div><strong>No image configured</strong></div><div>Open the 2D Widget Editor to upload an image and place items.</div>";
      outer.appendChild(empty);
      container.appendChild(outer);
      if (pages.length > 1 && opts.showPagesBar !== false) {
        appendPagesBar(container, pages, safePageIndex, opts.onPageChange);
      }
      return;
    }

    const box = document.createElement("div");
    box.className = "viz2d-image-box";

    const img = document.createElement("img");
    img.className = "viz2d-bg-img";
    img.src = activePage.imageUrl;
    img.alt = activePage.name || widget.name || "2D Visualization";
    box.appendChild(img);

    const layer = document.createElement("div");
    layer.className = "viz2d-pins-layer" + (showGrid ? " show-grid" : "");
    box.appendChild(layer);

    if (mode === "edit" && typeof opts.onCanvasClick === "function") {
      layer.addEventListener("click", (e) => {
        if (e.target.closest(".viz2d-pin")) return;
        const rect = layer.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return;
        const xPct = Math.max(0, Math.min(100, ((e.clientX - rect.left) / rect.width) * 100));
        const yPct = Math.max(0, Math.min(100, ((e.clientY - rect.top) / rect.height) * 100));
        opts.onCanvasClick(Math.round(xPct * 100) / 100, Math.round(yPct * 100) / 100);
      });
    }

    const items = Array.isArray(activePage.items) ? activePage.items : [];
    for (const item of items) {
      const defaults = KIND_DEFAULTS[item.kind] || KIND_DEFAULTS.sensor;
      const pin = document.createElement("div");
      const sizeClass = item.size === "sm" ? " size-sm" : (item.size === "lg" ? " size-lg" : "");
      pin.className = "viz2d-pin" + sizeClass;
      pin.style.left = `${Number(item.x ?? 50)}%`;
      pin.style.top = `${Number(item.y ?? 50)}%`;
      if (item.color) {
        pin.style.setProperty("--pin-color", item.color);
      } else {
        pin.style.setProperty("--pin-color", defaults.color);
      }

      if (mode === "edit") {
        pin.classList.add("editable");
        if (item.id === selectedItemId) {
          pin.classList.add("selected");
        }
      }

      const iconStr = String(item.icon ?? "").trim();
      const displayIcon = iconStr !== "" ? iconStr : defaults.icon;
      if (displayIcon) {
        const iconSpan = document.createElement("span");
        iconSpan.className = "viz2d-pin-icon";
        iconSpan.textContent = displayIcon;
        pin.appendChild(iconSpan);
      }

      const rawLabel = String(item.label ?? "").trim();
      if (rawLabel !== "") {
        const labelSpan = document.createElement("span");
        labelSpan.className = "viz2d-pin-label";
        labelSpan.textContent = rawLabel;
        pin.appendChild(labelSpan);
      }

      const rawDesc = String(item.description ?? "").trim();
      if (rawDesc !== "") {
        const descSpan = document.createElement("span");
        descSpan.className = "viz2d-pin-desc";
        descSpan.textContent = rawDesc;
        pin.appendChild(descSpan);
      }

      if (item.kind === "switch") {
        const sw = liveStore
          ? liveStore.getSwitchState(item)
          : { isOn: false, isForced: false, activeVal: "0", isLive: false, onVal: item.onValue || "1", offVal: item.offValue || "0" };
        pin.classList.add(sw.isOn ? "switch-on" : "switch-off");
        if (sw.isLive) pin.classList.add("is-live");

        const valSpan = document.createElement("span");
        valSpan.className = "viz2d-pin-val";
        valSpan.textContent = sw.isLive ? (sw.isOn ? "ON" : "OFF") : (sw.isOn ? "ON*" : "OFF*");
        pin.appendChild(valSpan);

        if (sw.isForced) {
          const fTag = document.createElement("span");
          fTag.className = "viz2d-pin-force-tag";
          fTag.textContent = "FORCED";
          pin.appendChild(fTag);
        }

        if (mode === "live" && item.forceVar) {
          pin.classList.add("interactive-switch");
          pin.title = `Node #${item.nodeIndex} · reading: ${item.readingVar || "—"} · force: ${item.forceVar} (click to toggle)`;
          pin.addEventListener("click", (e) => {
            if (e.target.closest(".viz2d-pin-release-btn")) return;
            const nextVal = sw.isOn ? sw.offVal : sw.onVal;
            if (typeof opts.onToggleSwitch === "function") {
              opts.onToggleSwitch(item, nextVal);
            } else if (liveStore) {
              liveStore.writeVar(item.nodeIndex, item.forceVar, nextVal);
            }
          });

          if (sw.isForced) {
            const relBtn = document.createElement("button");
            relBtn.type = "button";
            relBtn.className = "viz2d-pin-release-btn";
            relBtn.title = `Release force override (${item.forceVar} = null)`;
            relBtn.textContent = "↺";
            relBtn.addEventListener("click", (e) => {
              e.stopPropagation();
              if (typeof opts.onReleaseForce === "function") {
                opts.onReleaseForce(item);
              } else if (liveStore) {
                liveStore.writeVar(item.nodeIndex, item.forceVar, "null");
              }
            });
            pin.appendChild(relBtn);
          }
        } else {
          pin.title = `Node #${item.nodeIndex} · reading: ${item.readingVar || "—"} · force: ${item.forceVar || "—"}`;
        }
      } else if (item.kind === "node") {
        const node = liveStore ? liveStore.getNode(item.nodeIndex) : null;
        const act = node && liveStore ? liveStore.getTopicActivity(node.topic) : { count: 0 };
        if (act.count > 0) pin.classList.add("is-live");
        const showMeta = item.showNodeMeta !== false;
        if (showMeta) {
          const valSpan = document.createElement("span");
          valSpan.className = "viz2d-pin-val";
          valSpan.textContent = node ? `#${node.index} ${node.type}` : `#${item.nodeIndex}`;
          pin.appendChild(valSpan);
        } else {
          const dotSpan = document.createElement("span");
          dotSpan.className = "viz2d-node-live-dot";
          pin.appendChild(dotSpan);
        }
        pin.title = node
          ? `Node #${node.index} "${node.name}" [${node.type}] · topic: ${node.topic}${rawDesc ? " · " + rawDesc : ""}`
          : `Node #${item.nodeIndex}${rawDesc ? " · " + rawDesc : ""}`;
      } else if (item.kind === "element" && liveStore && liveStore.getListMetaForItem(item)) {
        const listOpts = liveStore.getListMetaForItem(item);
        const rState = liveStore.getVarState(item.nodeIndex, item.readingVar);
        const fState = item.forceVar ? liveStore.getVarState(item.nodeIndex, item.forceVar) : { value: "" };
        const fTrim = String(fState.value ?? "").trim();
        const isForced = Boolean(item.forceVar) && fTrim !== "" && fTrim.toLowerCase() !== "null";
        const curVal = isForced ? fTrim : String(rState.value ?? "");
        const matchedOpt = listOpts.find((o) => String(o.value) === curVal);
        if (rState.isLive || fState.isLive) pin.classList.add("is-live");

        if (mode === "live" && item.forceVar) {
          const sel = document.createElement("select");
          sel.className = "viz2d-pin-select";
          for (const opt of listOpts) {
            const oEl = document.createElement("option");
            oEl.value = opt.value;
            oEl.textContent = opt.label;
            if (String(opt.value) === curVal) oEl.selected = true;
            sel.appendChild(oEl);
          }
          sel.addEventListener("change", () => {
            liveStore.writeVar(item.nodeIndex, item.forceVar, sel.value);
          });
          pin.appendChild(sel);
          if (isForced) {
            const relBtn = document.createElement("button");
            relBtn.type = "button";
            relBtn.className = "viz2d-pin-release-btn";
            relBtn.title = `Release force (${item.forceVar} = null)`;
            relBtn.textContent = "↺";
            relBtn.addEventListener("click", (e) => {
              e.stopPropagation();
              liveStore.writeVar(item.nodeIndex, item.forceVar, "null");
            });
            pin.appendChild(relBtn);
          }
        } else {
          const valSpan = document.createElement("span");
          valSpan.className = "viz2d-pin-val";
          valSpan.textContent = matchedOpt ? matchedOpt.label : (curVal || "—");
          pin.appendChild(valSpan);
        }
      } else {
        // sensor, variable, or trigger element
        const rState = liveStore ? liveStore.getVarState(item.nodeIndex, item.readingVar) : { value: "", isLive: false };
        const fState = (liveStore && item.forceVar) ? liveStore.getVarState(item.nodeIndex, item.forceVar) : { value: "", isLive: false };
        const fTrim = String(fState.value ?? "").trim();
        const isForced = Boolean(item.forceVar) && fTrim !== "" && fTrim.toLowerCase() !== "null";
        const displayRaw = isForced ? fTrim : String(rState.value ?? "");
        const isLive = Boolean(rState.isLive || fState.isLive);
        if (isLive) pin.classList.add("is-live");

        const valSpan = document.createElement("span");
        valSpan.className = "viz2d-pin-val";
        const unitSuffix = item.unit ? ` ${item.unit}` : "";
        valSpan.textContent = displayRaw !== "" ? `${displayRaw}${unitSuffix}` : "—";
        pin.appendChild(valSpan);

        if (mode === "live" && (item.forceVar || item.writable)) {
          const targetVar = item.forceVar || item.readingVar;
          if (item.kind === "element" && item.elementType === "trigger") {
            const trigBtn = document.createElement("button");
            trigBtn.type = "button";
            trigBtn.className = "viz2d-pin-write-btn";
            trigBtn.textContent = "Trigger";
            trigBtn.addEventListener("click", (e) => {
              e.stopPropagation();
              if (liveStore) liveStore.writeVar(item.nodeIndex, targetVar, "1");
            });
            pin.appendChild(trigBtn);
          } else if (item.writable && targetVar) {
            const setBtn = document.createElement("button");
            setBtn.type = "button";
            setBtn.className = "viz2d-pin-write-btn";
            setBtn.textContent = "Set";
            setBtn.addEventListener("click", (e) => {
              e.stopPropagation();
              if (typeof opts.onWriteVar === "function") {
                opts.onWriteVar(item, targetVar, displayRaw);
              }
            });
            pin.appendChild(setBtn);
          }
        }
        pin.title = `Node #${item.nodeIndex} · reading: ${item.readingVar || "—"}${item.forceVar ? " · force: " + item.forceVar : ""}${isLive ? " (Live MQTT)" : " (Script default / waiting for MQTT)"}`;
      }

      if (mode === "edit") {
        let dragStarted = false;
        let moved = false;
        let startX = 0;
        let startY = 0;

        pin.addEventListener("pointerdown", (e) => {
          e.preventDefault();
          e.stopPropagation();
          dragStarted = true;
          moved = false;
          startX = e.clientX;
          startY = e.clientY;
          if (typeof opts.onDragStateChange === "function") {
            opts.onDragStateChange(true);
          }
          if (typeof opts.onSelectItem === "function") {
            opts.onSelectItem(item.id);
          }

          const onMove = (me) => {
            if (!dragStarted) return;
            if (Math.abs(me.clientX - startX) > 2 || Math.abs(me.clientY - startY) > 2) {
              moved = true;
            }
            const rect = layer.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) return;
            const xPct = Math.max(0, Math.min(100, ((me.clientX - rect.left) / rect.width) * 100));
            const yPct = Math.max(0, Math.min(100, ((me.clientY - rect.top) / rect.height) * 100));
            const rx = Math.round(xPct * 100) / 100;
            const ry = Math.round(yPct * 100) / 100;
            pin.style.left = `${rx}%`;
            pin.style.top = `${ry}%`;
            if (typeof opts.onMoveItem === "function") {
              opts.onMoveItem(item.id, rx, ry, false);
            }
          };

          const finishDrag = (ue) => {
            window.removeEventListener("pointermove", onMove);
            window.removeEventListener("pointerup", finishDrag);
            window.removeEventListener("pointercancel", finishDrag);
            if (!dragStarted) return;
            dragStarted = false;
            if (typeof opts.onDragStateChange === "function") {
              opts.onDragStateChange(false);
            }
            if (moved && ue && typeof opts.onMoveItem === "function") {
              const rect = layer.getBoundingClientRect();
              if (rect.width > 0 && rect.height > 0) {
                const xPct = Math.max(0, Math.min(100, ((ue.clientX - rect.left) / rect.width) * 100));
                const yPct = Math.max(0, Math.min(100, ((ue.clientY - rect.top) / rect.height) * 100));
                opts.onMoveItem(item.id, Math.round(xPct * 100) / 100, Math.round(yPct * 100) / 100, true);
              }
            }
          };

          window.addEventListener("pointermove", onMove);
          window.addEventListener("pointerup", finishDrag);
          window.addEventListener("pointercancel", finishDrag);
        });
      }

      layer.appendChild(pin);
    }

    outer.appendChild(box);
    container.appendChild(outer);

    if (pages.length > 1 && opts.showPagesBar !== false) {
      appendPagesBar(container, pages, safePageIndex, opts.onPageChange);
    }
  }

  function appendPagesBar(container, pages, activeIdx, onPageChange) {
    const bar = document.createElement("div");
    bar.className = "viz2d-pages-bar";

    const prevBtn = document.createElement("button");
    prevBtn.type = "button";
    prevBtn.className = "viz2d-page-arrow";
    prevBtn.textContent = "‹";
    prevBtn.title = "Previous set";
    prevBtn.addEventListener("click", () => {
      if (typeof onPageChange === "function") {
        onPageChange((activeIdx - 1 + pages.length) % pages.length);
      }
    });

    const scroll = document.createElement("div");
    scroll.className = "viz2d-pages-scroll";
    pages.forEach((p, idx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "viz2d-page-btn" + (idx === activeIdx ? " active" : "");
      btn.textContent = p.name || `Set ${idx + 1}`;
      btn.addEventListener("click", () => {
        if (typeof onPageChange === "function") {
          onPageChange(idx);
        }
      });
      scroll.appendChild(btn);
    });

    const nextBtn = document.createElement("button");
    nextBtn.type = "button";
    nextBtn.className = "viz2d-page-arrow";
    nextBtn.textContent = "›";
    nextBtn.title = "Next set";
    nextBtn.addEventListener("click", () => {
      if (typeof onPageChange === "function") {
        onPageChange((activeIdx + 1) % pages.length);
      }
    });

    const counter = document.createElement("span");
    counter.className = "viz2d-page-counter";
    counter.textContent = `${activeIdx + 1} / ${pages.length}`;

    bar.appendChild(prevBtn);
    bar.appendChild(scroll);
    bar.appendChild(nextBtn);
    bar.appendChild(counter);
    container.appendChild(bar);
  }

  global.ForgeNodeViz2d = {
    KIND_DEFAULTS,
    getWidgetPages,
    createLiveMqttStore,
    render2dCanvas,
  };
})(window);
