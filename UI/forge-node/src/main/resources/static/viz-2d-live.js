/**
 * Forge Node — Shared 2D Visualization Live MQTT Store & Pin Renderer
 * Used by both /index.html (Main Dashboard 2D Widgets) and /visualization-2d.html (2D Studio).
 */
(function (global) {
  const KIND_DEFAULTS = {
    sensor: { icon: "🌡️", color: "#2f81f7" },
    signal: { icon: "📶", color: "#0891b2" },
    switch: { icon: "💡", color: "#2ea043" },
    trigger: { icon: "🎯", color: "#c68611" },
    list: { icon: "📋", color: "#0d9488" },
    variable: { icon: "𝑥", color: "#8957e5" },
    element: { icon: "⚡", color: "#c68611" },
    node: { icon: "📡", color: "#1b9aaa" },
    group: { icon: "🔗", color: "#2563eb" },
    array: { icon: "📦", color: "#7c3aed" },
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

  function parseArrayTokensMeta(rawArr) {
    const s = String(rawArr ?? "").trim();
    if (!s.startsWith("[") || !s.endsWith("]")) return { items: [], isRangeExpr: false };
    const inner = s.slice(1, -1).trim();
    if (!inner) return { items: [], isRangeExpr: false };
    const rawTokens = inner.split(",").map((tok) => {
      let t = tok.trim();
      if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) {
        t = t.slice(1, -1);
      }
      return t;
    });
    const rangeRe = /^(-?[0-9]+)\s*-\s*(-?[0-9]+)$/;
    const items = [];
    let isRangeExpr = false;
    for (let ti = 0; ti < rawTokens.length; ti++) {
      const t = rawTokens[ti];
      const m = rangeRe.exec(t);
      if (m) {
        const start = parseInt(m[1], 10);
        const end = parseInt(m[2], 10);
        if (!isNaN(start) && !isNaN(end) && end >= start && (end - start) <= 2048) {
          if (rawTokens.length === 1) isRangeExpr = true;
          for (let n = start; n <= end; n++) {
            items.push(String(n));
          }
          continue;
        }
      }
      items.push(t);
    }
    return { items, isRangeExpr };
  }

  function parseArrayTokens(rawArr) {
    return parseArrayTokensMeta(rawArr).items;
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
        const cleared = valStr === "" || valStr.toLowerCase() === "null";
        setVarValue(nodeIndex, normalizedVar, cleared ? "" : valStr, true);
        onUpdate();
        if (cleared) {
          setTimeout(() => refreshReferencedNodes([nodeIndex]), 260);
        }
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

    function resolveForceVar(item, allowControlFallback) {
      if (!item) return "";
      const explicit = String(item.forceVar || "").trim();
      if (explicit && explicit.toLowerCase() !== "null") return explicit;
      const node = nodeByIndex.get(Number(item.nodeIndex));
      const kind = String(item.kind || "").toLowerCase();
      const elType = String(item.elementType || "").toLowerCase();
      if (node && Array.isArray(node.elements)) {
        const rVar = String(item.readingVar || "").trim();
        let el = null;
        if (kind === "switch") {
          el = node.elements.find((e) => e.elType === "switch" && rVar && e.value === rVar);
        } else if (kind === "list" || elType === "list") {
          el = node.elements.find((e) => e.elType === "list" && rVar && e.state === rVar);
        } else if (kind === "trigger" || elType === "trigger") {
          el = node.elements.find((e) => e.elType === "trigger" && rVar && e.state === rVar);
        }
        if (el && el.force && String(el.force).trim().toLowerCase() !== "null") {
          return String(el.force).trim();
        }
      }
      if (allowControlFallback && (kind === "list" || elType === "list" || kind === "switch" || kind === "trigger" || elType === "trigger")) {
        return String(item.readingVar || "").trim();
      }
      return "";
    }

    function getSwitchState(item) {
      const nodeIndex = Number(item.nodeIndex);
      const effForce = resolveForceVar(item, false);
      const rState = getVarState(nodeIndex, item.readingVar);
      const fState = effForce ? getVarState(nodeIndex, effForce) : { value: "", isLive: false };
      const forceTrim = String(fState.value ?? "").trim();
      const isForced = Boolean(effForce) && forceTrim !== "" && forceTrim.toLowerCase() !== "null";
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
      const effForce = resolveForceVar(item, false);
      const el = node.elements.find(
        (e) =>
          e.elType === "list" &&
          ((item.readingVar && e.state === item.readingVar) || (effForce && e.force === effForce))
      );
      if (!el) return null;
      const valVar = (node.variables || []).find((v) => v.name === el.listValues);
      const nameVar = (node.variables || []).find((v) => v.name === el.listNames);
      const valMeta = valVar ? parseArrayTokensMeta(valVar.value) : { items: [], isRangeExpr: false };
      const nameMeta = nameVar ? parseArrayTokensMeta(nameVar.value) : { items: [], isRangeExpr: false };
      const vals = valMeta.items;
      const names = nameMeta.items;
      const optCount = Math.max(names.length, vals.length);
      const opts = [];
      for (let i = 0; i < optCount; i++) {
        opts.push({
          value: String(i),
          label: names[i] !== undefined ? String(names[i]) : (vals[i] !== undefined ? String(vals[i]) : String(i)),
        });
      }
      const allLabelsNumeric = opts.length > 0 && opts.every((o) => /^-?[0-9]+(\.[0-9]+)?$/.test(String(o.label ?? "").trim()));
      const hasRangeNames = nameMeta.isRangeExpr || (names.length === 0 && valMeta.isRangeExpr);
      opts.isRangeList = allLabelsNumeric && ((valMeta.isRangeExpr && hasRangeNames && opts.length > 1) || opts.length > 10);
      return opts;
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
      resolveForceVar,
      getTopicActivity: (topic) => topicActivity.get(topic) || { count: 0, updatedAt: "" },
      getStatus: () => ({
        bridgeRunning: bridgeStatus.running,
        bridgePort: bridgeStatus.port,
        mqttConnected,
        mqttConfigured: Boolean(mqttConfig && mqttConfig.configured),
      }),
    };
  }

  function collectLeafMembers(groupItem) {
    const out = [];
    const seen = new Set();
    const walk = (arr, depth) => {
      if (!Array.isArray(arr) || depth > 4) return;
      for (const m of arr) {
        if (!m || typeof m !== "object") continue;
        if (m.kind === "group" || m.kind === "array") {
          walk(m.members, depth + 1);
        } else if (!seen.has(m)) {
          seen.add(m);
          out.push(m);
        }
      }
    };
    walk(groupItem && groupItem.members, 0);
    return out;
  }

  function resolveWriteVar(liveStore, item) {
    if (!item) return "";
    if (liveStore && typeof liveStore.resolveForceVar === "function") {
      return liveStore.resolveForceVar(item, true);
    }
    return String(item.forceVar || item.readingVar || "").trim();
  }

  function resolveDirectForceVar(liveStore, item) {
    if (!item) return "";
    if (liveStore && typeof liveStore.resolveForceVar === "function") {
      return liveStore.resolveForceVar(item, false);
    }
    return String(item.forceVar || "").trim();
  }

  function isNumericRangeListOpts(listOpts) {
    if (!Array.isArray(listOpts) || listOpts.length === 0) return false;
    if (listOpts.isRangeList) return true;
    return listOpts.length > 10 && listOpts.every((o) => {
      const lbl = String(o.label ?? "").trim();
      return lbl !== "" && /^-?[0-9]+(\.[0-9]+)?$/.test(lbl) && /^-?[0-9]+(\.[0-9]+)?$/.test(String(o.value ?? "").trim());
    });
  }

  function writeMembersForceVar(liveStore, members, value) {
    if (!liveStore || !Array.isArray(members)) return;
    for (const m of members) {
      const wVar = resolveWriteVar(liveStore, m);
      if (m && wVar) {
        liveStore.writeVar(m.nodeIndex, wVar, value);
      }
    }
  }

  function buildListControlNodes(host, opts) {
    const { container, liveStore, listOpts, curVal, isForced, onSelectValue, onRelease } = opts;
    const matchedOpt = listOpts.find((o) => String(o.value) === String(curVal));
    if (isNumericRangeListOpts(listOpts)) {
      const parsedCur = parseInt(curVal, 10);
      const safeIdx = (!isNaN(parsedCur) && parsedCur >= 0 && parsedCur < listOpts.length) ? parsedCur : 0;

      const slider = document.createElement("input");
      slider.type = "range";
      slider.className = "viz2d-pin-slider";
      slider.min = "0";
      slider.max = String(listOpts.length - 1);
      slider.step = "1";
      slider.value = String(safeIdx);

      const valSpan = document.createElement("span");
      valSpan.className = "viz2d-pin-val";
      valSpan.textContent = matchedOpt ? matchedOpt.label : (listOpts[safeIdx]?.label ?? "0");

      slider.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        if (container && container.dataset) container.dataset.viz2dSliding = "1";
      });
      slider.addEventListener("click", (e) => e.stopPropagation());
      slider.addEventListener("input", (e) => {
        e.stopPropagation();
        if (container && container.dataset) container.dataset.viz2dSliding = "1";
        const idx = Math.max(0, Math.min(listOpts.length - 1, parseInt(slider.value, 10) || 0));
        valSpan.textContent = listOpts[idx]?.label ?? String(idx);
      });
      const commitSlider = () => {
        if (container && container.dataset) container.dataset.viz2dSliding = "";
        const idx = Math.max(0, Math.min(listOpts.length - 1, parseInt(slider.value, 10) || 0));
        onSelectValue(String(idx));
      };
      slider.addEventListener("change", commitSlider);
      slider.addEventListener("pointerup", () => {
        if (container && container.dataset) container.dataset.viz2dSliding = "";
      });
      slider.addEventListener("blur", () => {
        if (container && container.dataset) container.dataset.viz2dSliding = "";
      });
      host.appendChild(slider);
      host.appendChild(valSpan);
    } else {
      const sel = document.createElement("select");
      sel.className = "viz2d-pin-select";
      if (!matchedOpt) {
        const emptyOpt = document.createElement("option");
        emptyOpt.value = "";
        emptyOpt.textContent = curVal || "— Select —";
        emptyOpt.selected = true;
        sel.appendChild(emptyOpt);
      }
      for (const opt of listOpts) {
        const oEl = document.createElement("option");
        oEl.value = opt.value;
        oEl.textContent = opt.label;
        if (String(opt.value) === String(curVal)) oEl.selected = true;
        sel.appendChild(oEl);
      }
      sel.addEventListener("click", (e) => e.stopPropagation());
      sel.addEventListener("change", () => {
        if (sel.value !== "") {
          onSelectValue(sel.value);
        }
      });
      host.appendChild(sel);
    }
    if (isForced) {
      const fTag = document.createElement("span");
      fTag.className = "viz2d-pin-force-tag";
      fTag.textContent = "FORCED";
      host.appendChild(fTag);

      const relBtn = document.createElement("button");
      relBtn.type = "button";
      relBtn.className = "viz2d-pin-release-btn";
      relBtn.title = "Release force (null)";
      relBtn.textContent = "↺";
      relBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        onRelease();
      });
      host.appendChild(relBtn);
    }
  }

  function resolveGroupInferredKind(groupItem, members, liveStore) {
    if (Array.isArray(members) && members.length > 0) {
      const hasList = members.some((m) => m && (
        m.kind === "list"
        || (m.kind === "element" && m.elementType === "list")
        || (liveStore && liveStore.getListMetaForItem(m))
      ));
      if (hasList) return "list";
    }
    const rawMk = String((groupItem && groupItem.memberKind) || "").trim().toLowerCase();
    if (rawMk && rawMk !== "element") return rawMk;
    if (Array.isArray(members) && members[0]) {
      return members[0].elementType || members[0].kind || "switch";
    }
    return "switch";
  }

  function appendGroupControls(targetEl, groupItem, ctx) {
    const { container, liveStore, mode, opts, asPin } = ctx;
    const members = collectLeafMembers(groupItem);
    const inferredKind = resolveGroupInferredKind(groupItem, members, liveStore);

    if (members.length === 0) {
      const emptyVal = document.createElement("span");
      emptyVal.className = "viz2d-pin-val";
      emptyVal.textContent = "0 items";
      targetEl.appendChild(emptyVal);
      if (asPin) targetEl.title = `${groupItem.label || "Sync Group"} (no members)`;
      return;
    }

    if (inferredKind === "switch") {
      const states = members.map((m) => (liveStore
        ? liveStore.getSwitchState(m)
        : { isOn: false, isForced: false, isLive: false, onVal: m.onValue || "1", offVal: m.offValue || "0" }));
      const onCount = states.filter((s) => s.isOn).length;
      const allOn = onCount === states.length;
      const anyOn = onCount > 0;
      const anyForced = states.some((s) => s.isForced);
      const anyLive = states.some((s) => s.isLive);

      if (asPin) {
        targetEl.classList.add(allOn ? "switch-on" : "switch-off");
        if (anyLive) targetEl.classList.add("is-live");
      }

      const statusText = `${allOn ? "ON" : (anyOn ? `MIX ${onCount}/${states.length}` : "OFF")}${anyLive ? "" : "*"}`;
      const clickable = mode === "live" && members.some((m) => Boolean(m.forceVar));

      const applyGroupSwitchClick = (e) => {
        if (e && e.target && e.target.closest && e.target.closest(".viz2d-pin-release-btn")) return;
        if (!liveStore) return;
        for (let i = 0; i < members.length; i++) {
          const m = members[i];
          const st = states[i];
          if (!m.forceVar) continue;
          const nextVal = (allOn && anyForced) ? "null" : (allOn ? st.offVal : st.onVal);
          liveStore.writeVar(m.nodeIndex, m.forceVar, nextVal);
        }
      };

      if (asPin) {
        const valSpan = document.createElement("span");
        valSpan.className = "viz2d-pin-val";
        valSpan.textContent = statusText;
        targetEl.appendChild(valSpan);
        if (anyForced) {
          const fTag = document.createElement("span");
          fTag.className = "viz2d-pin-force-tag";
          fTag.textContent = "FORCED";
          targetEl.appendChild(fTag);
        }
        if (clickable) {
          targetEl.classList.add("interactive-switch");
          targetEl.title = `Sync Group (${members.length} switches) · click to toggle all`;
          targetEl.addEventListener("click", applyGroupSwitchClick);
        }
      } else {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "viz2d-array-subbtn " + (allOn ? "on" : (anyOn ? "mixed" : "off"));
        btn.textContent = `${statusText}${anyForced ? " ⚡" : ""}`;
        btn.disabled = !clickable;
        if (clickable) {
          btn.addEventListener("click", (e) => {
            e.stopPropagation();
            applyGroupSwitchClick(e);
          });
        }
        targetEl.appendChild(btn);
      }

      if (mode === "live" && anyForced && clickable) {
        const relBtn = document.createElement("button");
        relBtn.type = "button";
        relBtn.className = "viz2d-pin-release-btn";
        relBtn.title = "Release all force overrides in group";
        relBtn.textContent = "↺";
        relBtn.addEventListener("click", (e) => {
          e.stopPropagation();
          writeMembersForceVar(liveStore, members, "null");
        });
        targetEl.appendChild(relBtn);
      }
      return;
    }

    if (inferredKind === "list") {
      let listOpts = [];
      for (const m of members) {
        const found = liveStore ? liveStore.getListMetaForItem(m) : null;
        if (found && found.length) {
          listOpts = found;
          break;
        }
      }
      const memberStates = members.map((m) => {
        const effF = resolveDirectForceVar(liveStore, m);
        const r = liveStore ? liveStore.getVarState(m.nodeIndex, m.readingVar) : { value: "", isLive: false };
        const f = (liveStore && effF) ? liveStore.getVarState(m.nodeIndex, effF) : { value: "", isLive: false };
        const fTrim = String(f.value ?? "").trim();
        const forced = Boolean(effF) && fTrim !== "" && fTrim.toLowerCase() !== "null";
        return { curVal: forced ? fTrim : String(r.value ?? "").trim(), isForced: forced, isLive: r.isLive || f.isLive };
      });
      const anyForced = memberStates.some((s) => s.isForced);
      const anyLive = memberStates.some((s) => s.isLive);
      if (asPin && anyLive) targetEl.classList.add("is-live");
      const firstVal = memberStates[0]?.curVal ?? "";
      const allSame = memberStates.every((s) => s.curVal === firstVal);
      const curVal = allSame ? firstVal : "";
      const anyWritable = members.some((m) => Boolean(resolveWriteVar(liveStore, m)));

      if (mode === "live" && anyWritable && listOpts.length > 0) {
        buildListControlNodes(targetEl, {
          container,
          liveStore,
          listOpts,
          curVal: allSame ? curVal : (memberStates[0]?.curVal ?? "0"),
          isForced: anyForced,
          onSelectValue: (val) => writeMembersForceVar(liveStore, members, val),
          onRelease: () => writeMembersForceVar(liveStore, members, "null"),
        });
      } else {
        const matched = listOpts.find((o) => String(o.value) === firstVal);
        const valSpan = document.createElement("span");
        valSpan.className = "viz2d-pin-val";
        valSpan.textContent = allSame ? (matched ? matched.label : (firstVal || "—")) : `MIX (${members.length})`;
        targetEl.appendChild(valSpan);
      }
      if (asPin) targetEl.title = `Sync Group (${members.length} lists)`;
      return;
    }

    // sensor, signal, trigger, variable
    const isTrigger = inferredKind === "trigger";
    const memberReads = members.map((m) => {
      const r = liveStore ? liveStore.getVarState(m.nodeIndex, m.readingVar) : { value: "", isLive: false };
      const f = (liveStore && m.forceVar) ? liveStore.getVarState(m.nodeIndex, m.forceVar) : { value: "", isLive: false };
      const fTrim = String(f.value ?? "").trim();
      const forced = Boolean(m.forceVar) && fTrim !== "" && fTrim.toLowerCase() !== "null";
      return {
        raw: forced ? fTrim : String(r.value ?? "").trim(),
        isForced: forced,
        isLive: Boolean(r.isLive || f.isLive),
        unit: m.unit || "",
      };
    });
    const anyForced = memberReads.some((x) => x.isForced);
    const anyLive = memberReads.some((x) => x.isLive);
    if (asPin && anyLive) targetEl.classList.add("is-live");

    const nonEmpty = memberReads.map((x) => x.raw).filter((v) => v !== "");
    const firstRaw = nonEmpty[0] || "";
    const allEqual = memberReads.length > 0 && memberReads.every((x) => x.raw === firstRaw);
    const unitSuffix = memberReads[0]?.unit ? ` ${memberReads[0].unit}` : "";
    const summary = allEqual && firstRaw !== ""
      ? `${firstRaw}${unitSuffix}`
      : (nonEmpty.length > 0 ? nonEmpty.slice(0, 2).map((v) => `${v}${unitSuffix}`).join(" · ") + (nonEmpty.length > 2 ? ` (+${nonEmpty.length - 2})` : "") : "—");

    const valSpan = document.createElement("span");
    valSpan.className = "viz2d-pin-val";
    valSpan.textContent = summary;
    targetEl.appendChild(valSpan);

    if (anyForced) {
      const fTag = document.createElement("span");
      fTag.className = "viz2d-pin-force-tag";
      fTag.textContent = "FORCED";
      targetEl.appendChild(fTag);
    }

    const canSyncWrite = mode === "live" && (isTrigger || inferredKind === "variable") && members.some((m) => Boolean(m.forceVar));
    if (canSyncWrite) {
      const setBtn = document.createElement("button");
      setBtn.type = "button";
      setBtn.className = "viz2d-pin-write-btn";
      setBtn.textContent = "Set";
      setBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        if (!liveStore) return;
        const promptLabel = isTrigger ? "textual value" : "value";
        const next = prompt(`Enter ${promptLabel} for all ${members.length} members of "${groupItem.label || "Sync Group"}":`, firstRaw);
        if (next !== null && next.trim() !== "") {
          writeMembersForceVar(liveStore, members, next.trim());
        }
      });
      targetEl.appendChild(setBtn);

      if (anyForced) {
        const relBtn = document.createElement("button");
        relBtn.type = "button";
        relBtn.className = "viz2d-pin-release-btn";
        relBtn.title = "Release all forced members (null)";
        relBtn.textContent = "↺";
        relBtn.addEventListener("click", (e) => {
          e.stopPropagation();
          writeMembersForceVar(liveStore, members, "null");
        });
        targetEl.appendChild(relBtn);
      }
    }
    if (asPin) targetEl.title = `Sync Group (${members.length} ${inferredKind}s)`;
  }

  function appendArrayRowControl(ctrlHost, subItem, ctx) {
    const { container, liveStore, mode, opts } = ctx;
    if (subItem.kind === "group") {
      appendGroupControls(ctrlHost, subItem, { container, liveStore, mode, opts, asPin: false });
      return;
    }

    const k = subItem.kind || "sensor";
    if (k === "switch") {
      const sw = liveStore
        ? liveStore.getSwitchState(subItem)
        : { isOn: false, isForced: false, isLive: false, onVal: subItem.onValue || "1", offVal: subItem.offValue || "0" };
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "viz2d-array-subbtn " + (sw.isOn ? "on" : "off");
      btn.textContent = (sw.isOn ? "ON" : "OFF") + (sw.isForced ? " ⚡" : "");
      btn.disabled = !(mode === "live" && subItem.forceVar && liveStore);
      btn.addEventListener("click", (e) => {
        e.stopPropagation();
        if (!liveStore || !subItem.forceVar) return;
        const nextVal = (sw.isForced && sw.isOn) ? "null" : (sw.isOn ? sw.offVal : sw.onVal);
        liveStore.writeVar(subItem.nodeIndex, subItem.forceVar, nextVal);
      });
      ctrlHost.appendChild(btn);
      if (mode === "live" && sw.isForced && subItem.forceVar) {
        const relBtn = document.createElement("button");
        relBtn.type = "button";
        relBtn.className = "viz2d-pin-release-btn";
        relBtn.textContent = "↺";
        relBtn.addEventListener("click", (e) => {
          e.stopPropagation();
          liveStore.writeVar(subItem.nodeIndex, subItem.forceVar, "null");
        });
        ctrlHost.appendChild(relBtn);
      }
      return;
    }

    if (k === "list" || (k === "element" && liveStore && liveStore.getListMetaForItem(subItem))) {
      const listOpts = (liveStore && liveStore.getListMetaForItem(subItem)) || [];
      const effF = resolveDirectForceVar(liveStore, subItem);
      const wVar = resolveWriteVar(liveStore, subItem);
      const rState = liveStore ? liveStore.getVarState(subItem.nodeIndex, subItem.readingVar) : { value: "" };
      const fState = (liveStore && effF) ? liveStore.getVarState(subItem.nodeIndex, effF) : { value: "" };
      const fTrim = String(fState.value ?? "").trim();
      const isForced = Boolean(effF) && fTrim !== "" && fTrim.toLowerCase() !== "null";
      const curVal = isForced ? fTrim : String(rState.value ?? "").trim();

      if (mode === "live" && wVar && listOpts.length > 0) {
        buildListControlNodes(ctrlHost, {
          container,
          liveStore,
          listOpts,
          curVal,
          isForced,
          onSelectValue: (val) => liveStore.writeVar(subItem.nodeIndex, wVar, val),
          onRelease: () => liveStore.writeVar(subItem.nodeIndex, effF || wVar, "null"),
        });
      } else {
        const matched = listOpts.find((o) => String(o.value) === curVal);
        const valSpan = document.createElement("span");
        valSpan.className = "viz2d-pin-val";
        valSpan.textContent = matched ? matched.label : (curVal || "—");
        ctrlHost.appendChild(valSpan);
      }
      return;
    }

    // sensor, signal, trigger, variable
    const isTrigger = k === "trigger" || (k === "element" && subItem.elementType === "trigger");
    const rState = liveStore ? liveStore.getVarState(subItem.nodeIndex, subItem.readingVar) : { value: "" };
    const fState = (liveStore && subItem.forceVar) ? liveStore.getVarState(subItem.nodeIndex, subItem.forceVar) : { value: "" };
    const fTrim = String(fState.value ?? "").trim();
    const isForced = Boolean(subItem.forceVar) && fTrim !== "" && fTrim.toLowerCase() !== "null";
    const displayRaw = isForced ? fTrim : String(rState.value ?? "");
    const unitSuffix = subItem.unit ? ` ${subItem.unit}` : "";

    const valSpan = document.createElement("span");
    valSpan.className = "viz2d-pin-val";
    valSpan.textContent = (displayRaw !== "" ? `${displayRaw}${unitSuffix}` : "—") + (isForced ? " ⚡" : "");
    ctrlHost.appendChild(valSpan);

    const targetVar = isTrigger ? subItem.forceVar : (subItem.forceVar || subItem.readingVar);
    if (mode === "live" && (isTrigger ? subItem.forceVar : (subItem.writable && targetVar))) {
      const setBtn = document.createElement("button");
      setBtn.type = "button";
      setBtn.className = "viz2d-pin-write-btn";
      setBtn.textContent = "Set";
      setBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        if (typeof opts.onWriteVar === "function") {
          opts.onWriteVar(subItem, targetVar, displayRaw);
        } else if (liveStore) {
          const next = prompt(`Enter value for ${subItem.label || targetVar}:`, displayRaw);
          if (next !== null && next.trim() !== "") {
            liveStore.writeVar(subItem.nodeIndex, targetVar, next.trim());
          }
        }
      });
      ctrlHost.appendChild(setBtn);

      if (isForced && subItem.forceVar) {
        const relBtn = document.createElement("button");
        relBtn.type = "button";
        relBtn.className = "viz2d-pin-release-btn";
        relBtn.textContent = "↺";
        relBtn.addEventListener("click", (e) => {
          e.stopPropagation();
          if (liveStore) liveStore.writeVar(subItem.nodeIndex, subItem.forceVar, "null");
        });
        ctrlHost.appendChild(relBtn);
      }
    }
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
    if (container.dataset && container.dataset.viz2dSliding === "1" && container._viz2dRenderedPage === safePageIndex) {
      return;
    }
    container._viz2dRenderedPage = safePageIndex;
    if (!(container._viz2dOpenArrays instanceof Set)) {
      container._viz2dOpenArrays = new Set();
    }
    if (container._viz2dResizeObserver) {
      try {
        container._viz2dResizeObserver.disconnect();
      } catch (_) {}
      container._viz2dResizeObserver = null;
    }
    const prevLayer = container.querySelector(".viz2d-pins-layer");
    const cachedScale = (prevLayer && prevLayer.style.getPropertyValue("--pin-scale"))
      || container._viz2dLastScale
      || (container.closest && container.closest(".viz-widget-half") ? "0.52" : "");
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
    if (cachedScale) {
      layer.style.setProperty("--pin-scale", cachedScale);
    }
    box.appendChild(layer);

    const REF_IMAGE_WIDTH = 920;
    const MIN_PIN_SCALE = studioSize ? 0.55 : 0.36;
    const updatePinScale = () => {
      const rect = box.getBoundingClientRect();
      if (rect.width <= 0) return;
      const ratio = rect.width / REF_IMAGE_WIDTH;
      const clamped = Math.max(MIN_PIN_SCALE, Math.min(1, Math.round(ratio * 1000) / 1000));
      const nextScale = String(clamped);
      layer.style.setProperty("--pin-scale", nextScale);
      container._viz2dLastScale = nextScale;
    };
    img.addEventListener("load", updatePinScale);
    if (typeof ResizeObserver === "function") {
      const ro = new ResizeObserver(updatePinScale);
      ro.observe(box);
      container._viz2dResizeObserver = ro;
    }
    requestAnimationFrame(updatePinScale);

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

    const openPopovers = [];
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
          const releaseOnOff = sw.isForced && sw.isOn;
          pin.title = `Node #${item.nodeIndex} · reading: ${item.readingVar || "—"} · force: ${item.forceVar} (${releaseOnOff ? "click to release force" : "click to toggle"})`;
          pin.addEventListener("click", (e) => {
            if (e.target.closest(".viz2d-pin-release-btn")) return;
            const nextVal = (sw.isForced && sw.isOn) ? "null" : (sw.isOn ? sw.offVal : sw.onVal);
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
      } else if (item.kind === "group") {
        appendGroupControls(pin, item, { container, liveStore, mode, opts, asPin: true });
      } else if (item.kind === "array") {
        pin.classList.add("array-pin");
        const arrMembers = Array.isArray(item.members) ? item.members : [];
        const badge = document.createElement("span");
        badge.className = "viz2d-pin-count-pill";
        badge.textContent = `${arrMembers.length} item${arrMembers.length === 1 ? "" : "s"}`;
        pin.appendChild(badge);
        pin.title = `${item.label || "Element Array"} (${arrMembers.length} items) · click to expand`;

        const isOpen = mode === "live" && container._viz2dOpenArrays.has(item.id);
        if (isOpen) {
          pin.classList.add("array-open");
          const pop = document.createElement("div");
          pop.className = "viz2d-array-popover";
          pop.addEventListener("click", (e) => e.stopPropagation());

          const popHead = document.createElement("div");
          popHead.className = "viz2d-array-pop-head";
          const popTitle = document.createElement("span");
          popTitle.textContent = `${displayIcon ? displayIcon + " " : ""}${rawLabel || "Element Array"}`;
          const popClose = document.createElement("button");
          popClose.type = "button";
          popClose.className = "viz2d-array-pop-close";
          popClose.textContent = "✕";
          popClose.addEventListener("click", (e) => {
            e.stopPropagation();
            container._viz2dOpenArrays.delete(item.id);
            render2dCanvas(opts);
          });
          popHead.append(popTitle, popClose);
          pop.appendChild(popHead);

          const rowsHost = document.createElement("div");
          rowsHost.className = "viz2d-array-rows";
          if (arrMembers.length === 0) {
            const emptyRow = document.createElement("div");
            emptyRow.style.cssText = "font-size:11px;color:var(--text-muted);padding:4px 2px;";
            emptyRow.textContent = "Empty array — add items or groups in 2D Studio.";
            rowsHost.appendChild(emptyRow);
          } else {
            for (const sub of arrMembers) {
              const r = document.createElement("div");
              r.className = "viz2d-array-row";
              const rDef = KIND_DEFAULTS[sub.kind] || KIND_DEFAULTS.sensor;
              const rLbl = document.createElement("span");
              rLbl.className = "viz2d-array-row-label";
              const rIco = document.createElement("span");
              rIco.textContent = sub.icon || rDef.icon;
              const rTxt = document.createElement("span");
              rTxt.textContent = sub.kind === "group" ? (sub.label || "Sync Group") : (sub.label || sub.kind || "Item");
              rLbl.append(rIco, rTxt);

              const rCtrl = document.createElement("div");
              rCtrl.className = "viz2d-array-row-ctrl";
              appendArrayRowControl(rCtrl, sub, { container, liveStore, mode, opts });
              if (rCtrl.querySelector(".viz2d-pin-slider")) {
                r.classList.add("has-slider");
              }
              r.append(rLbl, rCtrl);
              rowsHost.appendChild(r);
            }
          }
          pop.appendChild(rowsHost);
          openPopovers.push(pop);
        }

        if (mode === "live") {
          pin.addEventListener("click", (e) => {
            e.stopPropagation();
            if (container._viz2dOpenArrays.has(item.id)) {
              container._viz2dOpenArrays.delete(item.id);
            } else {
              container._viz2dOpenArrays.add(item.id);
            }
            render2dCanvas(opts);
          });
        }
      } else if (item.kind === "list" || (item.kind === "element" && liveStore && liveStore.getListMetaForItem(item))) {
        const listOpts = (liveStore && liveStore.getListMetaForItem(item)) || [];
        const effF = resolveDirectForceVar(liveStore, item);
        const wVar = resolveWriteVar(liveStore, item);
        const rState = liveStore ? liveStore.getVarState(item.nodeIndex, item.readingVar) : { value: "", isLive: false };
        const fState = (liveStore && effF) ? liveStore.getVarState(item.nodeIndex, effF) : { value: "", isLive: false };
        const fTrim = String(fState.value ?? "").trim();
        const isForced = Boolean(effF) && fTrim !== "" && fTrim.toLowerCase() !== "null";
        const curVal = isForced ? fTrim : String(rState.value ?? "").trim();
        const matchedOpt = listOpts.find((o) => String(o.value) === curVal);
        if (rState.isLive || fState.isLive) pin.classList.add("is-live");

        if (mode === "live" && wVar && listOpts.length > 0) {
          buildListControlNodes(pin, {
            container,
            liveStore,
            listOpts,
            curVal,
            isForced,
            onSelectValue: (val) => liveStore.writeVar(item.nodeIndex, wVar, val),
            onRelease: () => liveStore.writeVar(item.nodeIndex, effF || wVar, "null"),
          });
        } else {
          const valSpan = document.createElement("span");
          valSpan.className = "viz2d-pin-val";
          valSpan.textContent = matchedOpt ? matchedOpt.label : (curVal || "—");
          pin.appendChild(valSpan);
        }
        pin.title = `Node #${item.nodeIndex} · control: ${item.readingVar || "—"}${effF ? " · force: " + effF : ""}`;
      } else {
        // sensor, signal, variable, or trigger
        const isTrigger = item.kind === "trigger" || (item.kind === "element" && item.elementType === "trigger");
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

        if (isForced) {
          const fTag = document.createElement("span");
          fTag.className = "viz2d-pin-force-tag";
          fTag.textContent = "FORCED";
          pin.appendChild(fTag);
        }

        if (mode === "live" && (isTrigger ? item.forceVar : (item.forceVar || item.writable))) {
          const targetVar = isTrigger ? item.forceVar : (item.forceVar || item.readingVar);
          if (isTrigger && item.forceVar) {
            const setBtn = document.createElement("button");
            setBtn.type = "button";
            setBtn.className = "viz2d-pin-write-btn";
            setBtn.textContent = "Set";
            const triggerPrompt = (e) => {
              e.stopPropagation();
              if (typeof opts.onWriteVar === "function") {
                opts.onWriteVar(item, item.forceVar, displayRaw);
              } else if (liveStore) {
                const next = prompt(`Enter textual value for ${item.label || item.forceVar} (${item.forceVar} on Node #${item.nodeIndex}):`, displayRaw);
                if (next !== null && next.trim() !== "") {
                  liveStore.writeVar(item.nodeIndex, item.forceVar, next.trim());
                }
              }
            };
            setBtn.addEventListener("click", triggerPrompt);
            pin.appendChild(setBtn);

            if (isForced) {
              const relBtn = document.createElement("button");
              relBtn.type = "button";
              relBtn.className = "viz2d-pin-release-btn";
              relBtn.title = `Release force (${item.forceVar} = null) — revert to ${item.readingVar || "control"}`;
              relBtn.textContent = "↺";
              relBtn.addEventListener("click", (e) => {
                e.stopPropagation();
                if (liveStore) liveStore.writeVar(item.nodeIndex, item.forceVar, "null");
              });
              pin.appendChild(relBtn);
            }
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

      if (pin.querySelector(".viz2d-pin-slider")) {
        const headChildren = [];
        const ctrlChildren = [];
        Array.from(pin.childNodes).forEach((ch) => {
          if (ch.classList && (
            ch.classList.contains("viz2d-pin-icon")
            || ch.classList.contains("viz2d-pin-label")
            || ch.classList.contains("viz2d-pin-desc")
            || ch.classList.contains("viz2d-pin-force-tag")
            || ch.classList.contains("viz2d-pin-release-btn")
          )) {
            headChildren.push(ch);
          } else {
            ctrlChildren.push(ch);
          }
        });
        pin.innerHTML = "";
        pin.classList.add("has-slider");
        if (headChildren.length > 0) {
          const headRow = document.createElement("div");
          headRow.className = "viz2d-pin-head";
          headChildren.forEach((ch) => headRow.appendChild(ch));
          pin.appendChild(headRow);
        }
        const ctrlRow = document.createElement("div");
        ctrlRow.className = "viz2d-pin-ctrl-row";
        ctrlChildren.forEach((ch) => ctrlRow.appendChild(ch));
        pin.appendChild(ctrlRow);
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
    for (const pop of openPopovers) {
      outer.appendChild(pop);
    }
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
