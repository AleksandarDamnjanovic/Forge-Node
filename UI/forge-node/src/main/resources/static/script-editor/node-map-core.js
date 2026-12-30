/**
 * Forge Node — Shared Live Spark Node Map Renderer & Polling Engine
 * Used by both /script-editor/node-map.html (interactive full view)
 * and /index.html (640x480 live animated dashboard widget).
 */
(function (global) {
  const ROLE_COLORS = {
    MASTER: "#2ea043",
    SLAVE: "#d96b27",
    SHUNT: "#c68611",
    BRIDGE: "#1b9aaa",
    DELEGATE: "#8957e5",
    STREAM: "#2f81f7",
    REMOTE: "#e5484d",
    SPARK: "#d96b27",
  };

  function esc(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function svgEl(tag, attrs = {}) {
    const el = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [k, v] of Object.entries(attrs)) {
      el.setAttribute(k, v);
    }
    return el;
  }

  function collectCrossNodeRefs(n) {
    const refs = new Set();
    const scanText = (txt) => {
      if (!txt) return;
      const re = /\$([0-9]+)\$[A-Za-z0-9_]+/g;
      let m;
      while ((m = re.exec(String(txt))) !== null) {
        const tid = parseInt(m[1], 10);
        if (tid !== n.index) refs.add(tid);
      }
    };
    (n.variables || []).forEach((v) => scanText(v.value));
    (n.elements || []).forEach((el) => {
      scanText(el.value);
      scanText(el.force);
      scanText(el.state);
      scanText(el.listValues);
      scanText(el.listNames);
    });
    (n.sensors || []).forEach((s) => {
      scanText(s.epoh);
      scanText(s.result);
    });
    (n.programs || []).forEach((p) => {
      scanText(p.elements);
      scanText(p.epoh);
      scanText(p.switchTime);
      scanText(p.lastIndex);
      scanText(p.targetVar);
      scanText(p.tick);
      scanText(p.funName);
      scanText(p.functionVar);
      scanText(p.start);
      scanText(p.end);
      (p.conditions || []).forEach((c) => {
        scanText(c.left);
        scanText(c.right);
      });
      (p.results || []).forEach((r) => {
        scanText(r.left);
        scanText(r.right);
      });
      (p.statements || []).forEach((st) => {
        scanText(st.target);
        scanText(st.value);
        scanText(st.left);
        scanText(st.right);
      });
    });
    return refs;
  }

  function computeEdgeGeometry(a, b, edge) {
    const mode = edge.routeMode || "curve";
    if (mode === "ortho-hv") {
      const d = `M ${a.x.toFixed(2)} ${a.y.toFixed(2)} L ${b.x.toFixed(2)} ${a.y.toFixed(2)} L ${b.x.toFixed(2)} ${b.y.toFixed(2)}`;
      const lx = Math.abs(b.x - a.x) > 280 ? (a.x + (b.x - a.x) * 0.65) : b.x;
      const ly = a.y - 10;
      return { d, lx, ly };
    }
    if (mode === "ortho-vh") {
      const d = `M ${a.x.toFixed(2)} ${a.y.toFixed(2)} L ${a.x.toFixed(2)} ${b.y.toFixed(2)} L ${b.x.toFixed(2)} ${b.y.toFixed(2)}`;
      const lx = a.x;
      const ly = b.y + 16;
      return { d, lx, ly };
    }
    if (mode === "ortho-outer-right") {
      const outerX = Math.max(a.x, b.x) + 145;
      const d = `M ${a.x.toFixed(2)} ${a.y.toFixed(2)} L ${outerX.toFixed(2)} ${a.y.toFixed(2)} L ${outerX.toFixed(2)} ${b.y.toFixed(2)} L ${b.x.toFixed(2)} ${b.y.toFixed(2)}`;
      const lx = outerX;
      const ly = (a.y + b.y) / 2 - 8;
      return { d, lx, ly };
    }
    const mx = (a.x + b.x) / 2;
    const my = (a.y + b.y) / 2 - (edge.curveOffset ?? 20);
    const d = `M ${a.x.toFixed(2)} ${a.y.toFixed(2)} Q ${mx.toFixed(2)} ${my.toFixed(2)} ${b.x.toFixed(2)} ${b.y.toFixed(2)}`;
    return { d, lx: mx, ly: my - 6 };
  }

  function buildNodeTooltipHtml(n, sys = {}) {
    const color = ROLE_COLORS[n.type] || "#2f81f7";
    let extra = "";

    if (n.type === "DELEGATE") {
      const reads = (n.delegateReading || [])
        .map((r) => (r && typeof r === "object" ? `array ${r.ref}` : r))
        .join(", ") || "none";
      const writes = (n.delegateWriting || []).map((w) => `${w.type} ${w.ref}`).join(", ") || "none";
      const userNames = (n.meta?.users || []).map((u) => u?.username).filter(Boolean);
      const userLabel = userNames.length > 0 ? userNames.join(", ") : (n.meta?.username || "(unset)");
      extra = `
        <div class="hud-section">
          <div><strong>epoh:</strong> ${esc(n.meta?.epoh ?? 3)}s · <strong>users:</strong> ${esc(userLabel)}</div>
          <div><strong>&lt;reading&gt;:</strong> <code>${esc(reads)}</code></div>
          <div><strong>&lt;writing&gt;:</strong> <code>${esc(writes)}</code></div>
        </div>
      `;
    } else if (n.type === "STREAM") {
      const ctrls = (n.meta?.streamControls || []).map((c) => `${c.varName} (${c.mode} ${c.extension})`).join(", ") || "none";
      const streamLive = Boolean(sys.streamerConnected) && Array.isArray(sys.attachedStreamIndices) && sys.attachedStreamIndices.includes(Number(n.index));
      extra = `
        <div class="hud-section">
          <div><strong>status:</strong> <span style="color:${streamLive ? "#2ea043" : "#e5484d"};font-weight:700;">${streamLive ? "CONNECTED to fn-streamer" : "DISCONNECTED"}</span></div>
          <div><strong>stream user:</strong> ${esc(n.meta?.streamUser || "(unset)")}</div>
          <div><strong>controls:</strong> <code>${esc(ctrls)}</code></div>
        </div>
      `;
    } else {
      const metaParts = [];
      if (n.meta?.master !== null && n.meta?.master !== undefined) metaParts.push(`master=#${n.meta.master}`);
      else if (n.type === "BRIDGE") metaParts.push("Bridge Superior (direct MQTT)");
      if (n.meta?.slaves?.length) metaParts.push(`slaves=[${n.meta.slaves.join(", ")}]`);
      extra = `
        <div class="hud-section">
          ${metaParts.length ? `<div><strong>meta:</strong> ${esc(metaParts.join(" · "))}</div>` : ""}
          <div><strong>variables:</strong> ${(n.variables || []).length} · <strong>sensors:</strong> ${(n.sensors || []).length} · <strong>elements:</strong> ${(n.elements || []).length} · <strong>programs:</strong> ${(n.programs || []).length}</div>
        </div>
      `;
    }

    return `
      <div class="hud-title">
        <span>#${esc(n.index)} ${esc(n.name)}</span>
        <span class="hud-badge" style="background:${color}22;color:${color};border-color:${color}55;">${esc(n.type)}</span>
      </div>
      <div class="hud-kv">
        <span class="hud-k">Topic:</span><span class="hud-v">${esc(n.topic)}</span>
        <span class="hud-k">Link:</span><span class="hud-v">${n.meta?.master != null ? `Node #${esc(n.meta.master)}` : (n.type === "STREAM" ? "fn-streamer" : "MQTT Broker")}</span>
      </div>
      ${extra}
    `;
  }

  /**
   * Creates a live Spark Node Map controller bound to an SVG element.
   *
   * Options:
   * - svg: SVGSVGElement (required)
   * - stage: HTMLElement for pan/zoom/paused class (optional)
   * - interactive: boolean (default true) — enables drag, pan, zoom, and tooltips
   * - autoFitViewBox: boolean (default false) — expands viewBox in widget mode if topology overflows 1400x920
   * - idPrefix: string (default "") — prefix for SVG defs/path IDs to prevent DOM ID collisions
   * - pollMs: number (default 4000)
   * - onShowTooltip(html, event) / onHideTooltip() / onMoveTooltip(event)
   * - onStateUpdate({ nodes, sys })
   */
  function createNodeMapController(options) {
    const svg = options.svg;
    const stage = options.stage || null;
    const interactive = options.interactive !== false;
    const autoFitViewBox = Boolean(options.autoFitViewBox);
    const idPrefix = options.idPrefix || "";
    const pollMs = Number(options.pollMs) > 0 ? Number(options.pollMs) : 4000;
    const onShowTooltip = options.onShowTooltip || null;
    const onHideTooltip = options.onHideTooltip || null;
    const onMoveTooltip = options.onMoveTooltip || null;
    const onStateUpdate = options.onStateUpdate || null;

    let animPaused = false;
    let viewBox = { x: 0, y: 0, w: 1400, h: 920 };
    let isPanning = false;
    let panStart = { x: 0, y: 0, vx: 0, vy: 0 };

    const graphEntities = new Map();
    let graphEdges = [];
    let sparkFrame = null;
    let draggedEntityId = null;
    let dragOffset = { x: 0, y: 0 };
    let physicsRafId = null;
    let pollTimerId = null;
    let sseSource = null;
    let sseReconnectTimerId = null;
    let latestStreamHubSnap = null;
    let visibilityListener = null;
    let unloadListener = null;
    let lastStateSignature = null;
    let destroyed = false;
    let cachedWorkingFnEtag = "";
    let cachedWorkingFnJson = null;

    function applyViewBox() {
      svg.setAttribute("viewBox", `${viewBox.x} ${viewBox.y} ${viewBox.w} ${viewBox.h}`);
    }

    function clientToSvg(cx, cy) {
      const rect = svg.getBoundingClientRect();
      return {
        x: viewBox.x + ((cx - rect.left) / rect.width) * viewBox.w,
        y: viewBox.y + ((cy - rect.top) / rect.height) * viewBox.h,
      };
    }

    function zoomBy(factor) {
      const cx = viewBox.x + viewBox.w / 2;
      const cy = viewBox.y + viewBox.h / 2;
      viewBox.w = Math.max(550, Math.min(2800, viewBox.w * factor));
      viewBox.h = Math.max(360, Math.min(1800, viewBox.h * factor));
      viewBox.x = cx - viewBox.w / 2;
      viewBox.y = cy - viewBox.h / 2;
      applyViewBox();
    }

    function resetZoom() {
      viewBox = { x: 0, y: 0, w: 1400, h: 920 };
      applyViewBox();
    }

    function setPaused(paused) {
      animPaused = Boolean(paused);
      if (stage) stage.classList.toggle("paused", animPaused);
      if (typeof svg.pauseAnimations === "function" && typeof svg.unpauseAnimations === "function") {
        if (animPaused) svg.pauseAnimations();
        else svg.unpauseAnimations();
      }
      return animPaused;
    }

    function handleStageMouseDown(e) {
      if (e.target.closest(".node-card-svg")) return;
      isPanning = true;
      panStart = { x: e.clientX, y: e.clientY, vx: viewBox.x, vy: viewBox.y };
    }

    function handleWindowMouseMove(e) {
      if (draggedEntityId) {
        const ent = graphEntities.get(draggedEntityId);
        if (ent) {
          const pt = clientToSvg(e.clientX, e.clientY);
          ent.x = pt.x - dragOffset.x;
          ent.y = pt.y - dragOffset.y;
          ent.vx = 0;
          ent.vy = 0;
        }
        if (onHideTooltip) onHideTooltip();
        return;
      }
      if (isPanning) {
        const rect = svg.getBoundingClientRect();
        if (rect.width > 0 && rect.height > 0) {
          const dx = ((e.clientX - panStart.x) / rect.width) * viewBox.w;
          const dy = ((e.clientY - panStart.y) / rect.height) * viewBox.h;
          viewBox.x = panStart.vx - dx;
          viewBox.y = panStart.vy - dy;
          applyViewBox();
        }
      }
      if (onMoveTooltip) onMoveTooltip(e);
    }

    function handleWindowMouseUp() {
      isPanning = false;
      draggedEntityId = null;
    }

    function handleStageWheel(e) {
      e.preventDefault();
      const factor = e.deltaY > 0 ? 1.12 : 0.89;
      zoomBy(factor);
    }

    if (interactive && stage) {
      stage.addEventListener("mousedown", handleStageMouseDown);
      window.addEventListener("mousemove", handleWindowMouseMove);
      window.addEventListener("mouseup", handleWindowMouseUp);
      stage.addEventListener("wheel", handleStageWheel, { passive: false });
    }

    function updateSparkBoundingBox() {
      if (!sparkFrame || !sparkFrame.localIds.length) return;
      let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
      for (const id of sparkFrame.localIds) {
        const ent = graphEntities.get(id);
        if (!ent) continue;
        minX = Math.min(minX, ent.x - 112);
        maxX = Math.max(maxX, ent.x + 112);
        minY = Math.min(minY, ent.y - 46);
        maxY = Math.max(maxY, ent.y + 46);
      }
      if (!isFinite(minX)) return;
      const padX = 28;
      const padTop = 44;
      const padBottom = 24;
      const rx = minX - padX;
      const ry = minY - padTop;
      const rw = (maxX - minX) + padX * 2;
      const rh = (maxY - minY) + padTop + padBottom;
      sparkFrame.rectEl.setAttribute("x", rx.toFixed(1));
      sparkFrame.rectEl.setAttribute("y", ry.toFixed(1));
      sparkFrame.rectEl.setAttribute("width", rw.toFixed(1));
      sparkFrame.rectEl.setAttribute("height", rh.toFixed(1));
      if (sparkFrame.iconEl) {
        sparkFrame.iconEl.setAttribute("x", (rx + 16).toFixed(1));
        sparkFrame.iconEl.setAttribute("y", (ry + 10).toFixed(1));
      }
      sparkFrame.titleEl.setAttribute("x", (rx + 39).toFixed(1));
      sparkFrame.titleEl.setAttribute("y", (ry + 24).toFixed(1));
    }

    function fitViewBoxToEntities() {
      if (!autoFitViewBox || graphEntities.size === 0) return;
      let minX = 0;
      let minY = 0;
      let maxX = 1400;
      let maxY = 920;
      for (const ent of graphEntities.values()) {
        minX = Math.min(minX, ent.x - 140);
        maxX = Math.max(maxX, ent.x + 140);
        minY = Math.min(minY, ent.y - 90);
        maxY = Math.max(maxY, ent.y + 90);
      }
      viewBox = {
        x: minX,
        y: minY,
        w: maxX - minX,
        h: maxY - minY,
      };
      applyViewBox();
    }

    function startPhysicsLoop() {
      if (physicsRafId) cancelAnimationFrame(physicsRafId);

      function step() {
        if (destroyed) return;
        const springK = 0.048;
        const anchorK = draggedEntityId ? 0.006 : 0.035;
        const damping = 0.78;

        for (const edge of graphEdges) {
          const a = graphEntities.get(edge.fromId);
          const b = graphEntities.get(edge.toId);
          if (!a || !b) continue;

          const restDx = b.restX - a.restX;
          const restDy = b.restY - a.restY;
          const curDx = b.x - a.x;
          const curDy = b.y - a.y;

          const fx = (curDx - restDx) * springK;
          const fy = (curDy - restDy) * springK;

          if (a.id !== draggedEntityId) {
            a.vx += fx;
            a.vy += fy;
          }
          if (b.id !== draggedEntityId) {
            b.vx -= fx;
            b.vy -= fy;
          }
        }

        for (const ent of graphEntities.values()) {
          if (ent.id === draggedEntityId) continue;
          ent.vx += (ent.restX - ent.x) * anchorK;
          ent.vy += (ent.restY - ent.y) * anchorK;
          ent.vx *= damping;
          ent.vy *= damping;
          ent.x += ent.vx;
          ent.y += ent.vy;
        }

        for (const ent of graphEntities.values()) {
          if (ent.el) {
            ent.el.setAttribute("transform", `translate(${ent.x.toFixed(2)}, ${ent.y.toFixed(2)})`);
          }
        }

        updateSparkBoundingBox();

        for (const edge of graphEdges) {
          const a = graphEntities.get(edge.fromId);
          const b = graphEntities.get(edge.toId);
          if (!a || !b) continue;
          const geom = computeEdgeGeometry(a, b, edge);
          edge.pathEl.setAttribute("d", geom.d);
          if (edge.glowPathEl) edge.glowPathEl.setAttribute("d", geom.d);
          if (edge.labelEl) {
            edge.labelEl.setAttribute("x", geom.lx.toFixed(2));
            edge.labelEl.setAttribute("y", geom.ly.toFixed(2));
          }
        }

        physicsRafId = requestAnimationFrame(step);
      }

      physicsRafId = requestAnimationFrame(step);
    }

    function registerEntity(id, x, y, el) {
      graphEntities.set(id, { id, x, y, vx: 0, vy: 0, restX: x, restY: y, el });
      el.setAttribute("transform", `translate(${x}, ${y})`);
      if (interactive) {
        el.addEventListener("mousedown", (e) => {
          e.stopPropagation();
          draggedEntityId = id;
          const pt = clientToSvg(e.clientX, e.clientY);
          const ent = graphEntities.get(id);
          dragOffset = { x: pt.x - ent.x, y: pt.y - ent.y };
          if (onHideTooltip) onHideTooltip();
        });
      }
    }

    function drawAnimatedEdge(layer, fromId, toId, color, id, dashed, isRemoteSpecial, labelText, durSec, curveOffset = 20, routeMode = "curve") {
      const a = graphEntities.get(fromId);
      const b = graphEntities.get(toId);
      if (!a || !b) return;

      const scopedId = `${idPrefix}${id}`;
      const edgeSpec = { curveOffset, routeMode };
      const geom = computeEdgeGeometry(a, b, edgeSpec);
      const d = geom.d;

      let glowPathEl = null;
      if (isRemoteSpecial) {
        glowPathEl = svgEl("path", {
          d,
          fill: "none",
          stroke: color,
          "stroke-width": "7",
          "stroke-opacity": "0.18",
        });
        layer.appendChild(glowPathEl);
      }

      const pathEl = svgEl("path", {
        id: scopedId,
        d,
        fill: "none",
        stroke: color,
        "stroke-width": isRemoteSpecial ? "2.8" : (dashed ? "1.6" : "2.1"),
        "stroke-opacity": isRemoteSpecial ? "0.95" : (dashed ? "0.6" : "0.78"),
        class: isRemoteSpecial ? "edge-remote-flow" : (labelText ? "edge-internal-flow" : "edge-flow"),
      });
      layer.appendChild(pathEl);

      let labelEl = null;
      if (labelText) {
        labelEl = svgEl("text", {
          x: geom.lx,
          y: geom.ly,
          "text-anchor": "middle",
          fill: color,
          "font-size": isRemoteSpecial ? "9.5" : "8.5",
          "font-weight": "700",
          "font-family": "monospace",
          "letter-spacing": "0.6",
        });
        labelEl.textContent = labelText;
        layer.appendChild(labelEl);
      }

      if (!dashed) {
        const dot = svgEl("circle", {
          r: isRemoteSpecial ? "4.6" : "3.4",
          fill: color,
          filter: `url(#${idPrefix}glowFilter)`,
        });
        const anim = svgEl("animateMotion", { dur: `${durSec}s`, repeatCount: "indefinite" });
        anim.appendChild(svgEl("mpath", { href: `#${scopedId}` }));
        dot.appendChild(anim);
        layer.appendChild(dot);
      }

      graphEdges.push({ id: scopedId, fromId, toId, pathEl, glowPathEl, labelEl, dashed, isRemoteSpecial, curveOffset, routeMode });
    }

    function drawSystemUnitCard(layer, u) {
      const g = svgEl("g", { class: "node-card-svg" });
      const w = 216;
      const h = 88;
      const hw = w / 2;
      const hh = h / 2;
      const statusCol = u.statusColor || u.color;

      if (u.remote) {
        g.appendChild(svgEl("rect", {
          x: -hw - 5, y: -hh - 5, width: w + 10, height: h + 10, rx: "19",
          fill: "none",
          stroke: u.ok ? u.color : "#e5484d",
          "stroke-width": "1.3",
          "stroke-opacity": "0.55",
          "stroke-dasharray": "5 4",
        }));
      }

      g.appendChild(svgEl("rect", {
        x: -hw, y: -hh, width: w, height: h, rx: "16",
        fill: "var(--bg-card-solid, var(--bg-card))",
        stroke: u.color,
        "stroke-width": "2",
      }));

      g.appendChild(svgEl("rect", {
        x: -hw, y: -hh, width: w, height: 26, rx: "16",
        fill: u.color,
        "fill-opacity": "0.14",
      }));

      const tag = svgEl("text", {
        x: -hw + 12, y: -hh + 16.5,
        "text-anchor": "start",
        fill: u.color,
        "font-size": "9.5",
        "font-weight": "800",
        "font-family": "var(--font-mono)",
      });
      tag.textContent = u.tag;
      g.appendChild(tag);

      const statusTxt = String(u.statusText || (u.ok ? "ONLINE" : "OFFLINE"));
      const stLabel = svgEl("text", {
        x: hw - 12, y: -hh + 16.5,
        "text-anchor": "end",
        fill: statusCol,
        "font-size": "9.5",
        "font-weight": "800",
        "font-family": "var(--font-mono)",
      });
      stLabel.textContent = `● ${statusTxt}`;
      g.appendChild(stLabel);

      if (u.svgIcon) {
        const iconOffset = Math.min(68, Math.max(36, u.title.length * 4.5 + 16));
        g.appendChild(svgEl("image", {
          href: u.svgIcon,
          x: -iconOffset,
          y: -8,
          width: "18",
          height: "18",
        }));
      }

      const title = svgEl("text", {
        x: u.svgIcon ? 10 : 0, y: 7,
        "text-anchor": "middle",
        fill: "var(--text-main)",
        "font-size": "14.5",
        "font-weight": "800",
      });
      title.textContent = u.svgIcon ? u.title : (u.icon ? `${u.icon} ${u.title}` : u.title);
      g.appendChild(title);

      const sub = svgEl("text", {
        x: 0, y: 25,
        "text-anchor": "middle",
        fill: "var(--text-muted)",
        "font-size": "10.5",
        "font-family": "var(--font-mono)",
      });
      sub.textContent = u.sub;
      g.appendChild(sub);

      if (interactive && onShowTooltip) {
        g.addEventListener("mouseenter", (e) => {
          if (draggedEntityId) return;
          onShowTooltip(`
            <div class="hud-title">
              <span>${esc(u.icon ? u.icon + " " + u.title : u.title)}</span>
              <span class="hud-badge" style="background:${u.color}22;color:${u.color};border-color:${u.color}55;">${esc(u.tag)}</span>
            </div>
            <div class="hud-kv" style="margin-bottom:6px;">
              <span class="hud-k">Kind:</span><span class="hud-v">${u.remote ? "External Infrastructure Module" : "Spark Core Module"}</span>
              <span class="hud-k">State:</span><span class="hud-v" style="color:${statusCol};font-weight:700;">${esc(statusTxt)}</span>
            </div>
            <div class="hud-section">${esc(u.info)}</div>
          `, e);
        });
        if (onHideTooltip) g.addEventListener("mouseleave", onHideTooltip);
      }

      layer.appendChild(g);
      return g;
    }

    function drawScriptNodeCard(layer, n, sys = {}) {
      const g = svgEl("g", { class: "node-card-svg" });
      const isStream = n.type === "STREAM";
      const streamLive = isStream && Boolean(sys.streamerConnected) && Array.isArray(sys.attachedStreamIndices) && sys.attachedStreamIndices.includes(Number(n.index));
      const color = isStream ? (streamLive ? "#2ea043" : "#e5484d") : (ROLE_COLORS[n.type] || "#2f81f7");
      const w = 186;
      const h = isStream ? 84 : 78;

      g.appendChild(svgEl("rect", {
        x: -w / 2, y: -h / 2, width: w, height: h, rx: "16",
        fill: "var(--bg-card-solid, var(--bg-card))",
        stroke: color,
        "stroke-width": isStream ? "2.1" : "1.8",
        "stroke-dasharray": isStream && !streamLive ? "5 4" : "none",
      }));

      g.appendChild(svgEl("rect", {
        x: -w / 2 + 10, y: -h / 2 + 9, width: 76, height: 18, rx: "9",
        fill: color, "fill-opacity": "0.15",
      }));
      const typeTxt = svgEl("text", {
        x: -w / 2 + 48, y: -h / 2 + 21.5,
        "text-anchor": "middle",
        fill: color,
        "font-size": "9.5",
        "font-weight": "800",
        "font-family": "var(--font-mono)",
      });
      typeTxt.textContent = n.type;
      g.appendChild(typeTxt);

      const idTxt = svgEl("text", {
        x: w / 2 - 12, y: -h / 2 + 21.5,
        "text-anchor": "end",
        fill: "var(--text-muted)",
        "font-size": "11",
        "font-family": "var(--font-mono)",
      });
      idTxt.textContent = `#${n.index}`;
      g.appendChild(idTxt);

      const nameTxt = svgEl("text", {
        x: 0, y: isStream ? 4 : 8,
        "text-anchor": "middle",
        fill: "var(--text-main)",
        "font-size": "13.5",
        "font-weight": "700",
      });
      nameTxt.textContent = n.name.length > 20 ? n.name.slice(0, 19) + "…" : n.name;
      g.appendChild(nameTxt);

      const topicTxt = svgEl("text", {
        x: 0, y: isStream ? 20 : 25,
        "text-anchor": "middle",
        fill: "var(--text-muted)",
        "font-size": "10.5",
        "font-family": "var(--font-mono)",
      });
      topicTxt.textContent = `topic: ${n.topic}`;
      g.appendChild(topicTxt);

      if (isStream) {
        const stTxt = svgEl("text", {
          x: 0, y: 34,
          "text-anchor": "middle",
          fill: streamLive ? "#2ea043" : "#e5484d",
          "font-size": "9.5",
          "font-weight": "800",
          "font-family": "var(--font-mono)",
        });
        stTxt.textContent = streamLive ? "● CONNECTED" : "○ DISCONNECTED";
        g.appendChild(stTxt);
      }

      if (interactive && onShowTooltip) {
        g.addEventListener("mouseenter", (e) => {
          if (draggedEntityId) return;
          onShowTooltip(buildNodeTooltipHtml(n, sys), e);
        });
        if (onHideTooltip) g.addEventListener("mouseleave", onHideTooltip);
      }

      layer.appendChild(g);
      return g;
    }

    function renderDiagram(nodes, sys) {
      svg.innerHTML = "";
      graphEntities.clear();
      graphEdges = [];

      const defs = svgEl("defs");
      const glow = svgEl("filter", { id: `${idPrefix}glowFilter`, x: "-30%", y: "-30%", width: "160%", height: "160%" });
      glow.appendChild(svgEl("feGaussianBlur", { stdDeviation: "4", result: "blur" }));
      const merge = svgEl("feMerge");
      merge.appendChild(svgEl("feMergeNode", { in: "blur" }));
      merge.appendChild(svgEl("feMergeNode", { in: "SourceGraphic" }));
      glow.appendChild(merge);
      defs.appendChild(glow);

      const sparkModPat = svgEl("pattern", { id: `${idPrefix}sparkModuleGrid`, width: "12", height: "12", patternUnits: "userSpaceOnUse" });
      sparkModPat.appendChild(svgEl("rect", { width: "12", height: "12", fill: "#0a1320" }));
      sparkModPat.appendChild(svgEl("path", { d: "M 12 0 L 0 0 0 12", fill: "none", stroke: "rgba(240, 136, 62, 0.08)", "stroke-width": "0.8" }));
      defs.appendChild(sparkModPat);

      const extModPat = svgEl("pattern", { id: `${idPrefix}extModuleHatch`, width: "10", height: "10", patternUnits: "userSpaceOnUse", patternTransform: "rotate(45)" });
      extModPat.appendChild(svgEl("rect", { width: "10", height: "10", fill: "#101620" }));
      extModPat.appendChild(svgEl("line", { x1: "0", y1: "0", x2: "0", y2: "10", stroke: "rgba(139, 148, 158, 0.10)", "stroke-width": "3" }));
      defs.appendChild(extModPat);

      svg.appendChild(defs);

      const frameLayer = svgEl("g", { id: `${idPrefix}frameLayer` });
      const edgesLayer = svgEl("g", { id: `${idPrefix}edgesLayer` });
      const nodesLayer = svgEl("g", { id: `${idPrefix}nodesLayer` });
      svg.appendChild(frameLayer);
      svg.appendChild(edgesLayer);
      svg.appendChild(nodesLayer);

      const localIds = ["unit-ui"];
      if (sys.aauLocal) localIds.push("unit-aau");
      if (sys.auLocal) localIds.push("unit-au");
      if (sys.mqttLocal) localIds.push("unit-mqtt");

      const frameRect = svgEl("rect", {
        rx: "24",
        fill: "rgba(217, 107, 39, 0.05)",
        stroke: "#d96b27",
        "stroke-width": "2.2",
        "stroke-dasharray": "10 5",
        class: "spark-frame-pulse",
      });
      const frameIcon = svgEl("image", {
        href: "/icons/papirus/forge-node.svg",
        width: "18",
        height: "18",
      });
      const frameTitle = svgEl("text", {
        fill: "#d96b27",
        "font-size": "15",
        "font-weight": "800",
        "letter-spacing": "1.2",
      });
      frameTitle.textContent = "Spark";
      if (interactive && onShowTooltip) {
        frameRect.addEventListener("mouseenter", (e) => {
          if (draggedEntityId) return;
          onShowTooltip(`
            <div class="hud-title">
              <span>🔥 Spark</span>
              <span class="hud-badge">CORE</span>
            </div>
            <div class="hud-kv">
              <span class="hud-k">UI:</span><span class="hud-v" style="color:#2ea043;font-weight:700;">Inside Spark</span>
              <span class="hud-k">AAU:</span><span class="hud-v">${sys.aauLocal ? "Inside Spark" : "Remote Unit"}</span>
              <span class="hud-k">MQTT:</span><span class="hud-v">${sys.mqttLocal ? "Inside Spark" : "Remote Unit"}</span>
              <span class="hud-k">AU:</span><span class="hud-v">${sys.auLocal ? "Inside Spark" : "Remote / Disabled"}</span>
            </div>
          `, e);
        });
        if (onHideTooltip) frameRect.addEventListener("mouseleave", onHideTooltip);
      }
      frameLayer.appendChild(frameRect);
      frameLayer.appendChild(frameIcon);
      frameLayer.appendChild(frameTitle);
      sparkFrame = { rectEl: frameRect, iconEl: frameIcon, titleEl: frameTitle, localIds };

      const unitDefs = [
        {
          id: "unit-ui",
          x: 700, y: 172,
          icon: "🖥",
          svgIcon: "/icons/papirus/desktop.svg",
          title: "UI",
          sub: "Dashboard & Studio",
          tag: "SPARK MODULE",
          statusText: "ACTIVE",
          statusColor: "#2ea043",
          color: "#d96b27",
          ok: true,
          remote: false,
          info: "Core Forge Node Web UI, Script Studio, and Delegate Gateway module running inside Spark.",
        },
        {
          id: "unit-aau",
          x: sys.aauLocal ? 540 : 265,
          y: sys.aauLocal ? 306 : 215,
          icon: "⚙",
          svgIcon: "/icons/papirus/aau-cpu.svg",
          title: "AAU",
          sub: sys.aauLocal ? "Automation Engine" : "Remote AAU Host",
          tag: sys.aauLocal ? "SPARK MODULE" : "REMOTE MODULE",
          statusText: sys.aauLocal ? (sys.aauRunning ? "RUNNING" : "STOPPED") : "REMOTE",
          statusColor: sys.aauLocal ? (sys.aauRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          color: sys.aauLocal ? (sys.aauRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          ok: sys.aauRunning,
          remote: !sys.aauLocal,
          info: sys.aauLocal
            ? `Auxiliary Automation Unit module inside Spark (${sys.aauRunning ? "Running" : "Stopped"}).`
            : "Auxiliary Automation Unit module running externally outside Spark.",
        },
        {
          id: "unit-au",
          x: sys.auLocal ? 860 : 1135,
          y: sys.auLocal ? 306 : 215,
          icon: "🛡",
          svgIcon: "/icons/papirus/shield.svg",
          title: "AU",
          sub: sys.auLocal ? `TCP Port :${sys.auPort}` : "External / Disabled",
          tag: sys.auLocal ? "SPARK MODULE" : "REMOTE MODULE",
          statusText: sys.auLocal ? (sys.auRunning ? "SERVING" : "STOPPED") : "OFFLINE",
          statusColor: sys.auLocal ? (sys.auRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          color: sys.auLocal ? (sys.auRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          ok: sys.auRunning,
          remote: !sys.auLocal,
          info: sys.auLocal
            ? `Administrative Unit module inside Spark (port ${sys.auPort}, ${sys.auRunning ? "Serving" : "Stopped"}).`
            : "Administrative Unit module operating externally or disabled outside Spark.",
        },
        {
          id: "unit-mqtt",
          x: 700,
          y: sys.mqttLocal ? 442 : 520,
          icon: "📡",
          svgIcon: "/icons/papirus/mqtt-monitor.svg",
          title: "MQTT Broker",
          sub: sys.mqttLocal ? "Mosquitto TLS" : `${sys.mqttIp}:${sys.mqttPort}`,
          tag: sys.mqttLocal ? "SPARK MODULE" : "REMOTE MODULE",
          statusText: sys.mqttLocal ? (sys.mqttRunning ? "RUNNING" : "STOPPED") : "REMOTE",
          statusColor: sys.mqttLocal ? (sys.mqttRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          color: sys.mqttLocal ? (sys.mqttRunning ? "#2ea043" : "#c68611") : ROLE_COLORS.REMOTE,
          ok: sys.mqttRunning,
          remote: !sys.mqttLocal,
          info: sys.mqttLocal
            ? `Local Mosquitto TLS broker module inside Spark (${sys.mqttRunning ? "Running" : "Stopped"}).`
            : `Remote MQTT broker module at ${sys.mqttIp}:${sys.mqttPort}.`,
        },
      ];

      const hasStreamNodes = sys.streamerConnected || nodes.some((n) => n.type === "STREAM");
      if (hasStreamNodes) {
        unitDefs.push({
          id: "unit-streamer",
          x: 1145,
          y: 442,
          icon: "🎬",
          svgIcon: sys.streamerConnected ? "/icons/papirus/streamer-on.svg" : "/icons/papirus/streamer-off.svg",
          title: "fn-streamer",
          sub: "Media Stream Service",
          tag: "EXTERNAL MODULE",
          statusText: sys.streamerConnected ? "ONLINE" : "OFFLINE",
          statusColor: sys.streamerConnected ? "#2ea043" : "#e5484d",
          color: sys.streamerConnected ? "#2f81f7" : "#818fa3",
          ok: sys.streamerConnected,
          remote: true,
          info: sys.streamerConnected
            ? `External fn-streamer service module connected at ${sys.streamerUrl} (CA & broker certs synced).`
            : "External fn-streamer service module (disconnected — stream nodes offline).",
        });
      }

      unitDefs.forEach((u) => {
        const el = drawSystemUnitCard(nodesLayer, u);
        registerEntity(u.id, u.x, u.y, el);
      });

      drawAnimatedEdge(edgesLayer, "unit-ui", "unit-aau", !sys.aauLocal ? ROLE_COLORS.REMOTE : "#d96b27", "edge-ui-aau", false, !sys.aauLocal, !sys.aauLocal ? "REMOTE AAU" : "UI ↔ AAU", 2.2, 16, "ortho-hv");
      drawAnimatedEdge(edgesLayer, "unit-ui", "unit-au", !sys.auLocal ? ROLE_COLORS.REMOTE : "#d96b27", "edge-ui-au", false, !sys.auLocal, !sys.auLocal ? "REMOTE AU" : "UI ↔ AU", 2.2, 16, "ortho-hv");
      drawAnimatedEdge(edgesLayer, "unit-aau", "unit-mqtt", (!sys.aauLocal || !sys.mqttLocal) ? ROLE_COLORS.REMOTE : "#2ea043", "edge-aau-mqtt", false, (!sys.aauLocal || !sys.mqttLocal), (!sys.aauLocal || !sys.mqttLocal) ? "REMOTE MQTT" : "AAU ↔ MQTT", 2.0, 18, "ortho-vh");
      drawAnimatedEdge(edgesLayer, "unit-au", "unit-mqtt", (!sys.auLocal || !sys.mqttLocal) ? ROLE_COLORS.REMOTE : "#2ea043", "edge-au-mqtt", false, (!sys.auLocal || !sys.mqttLocal), (!sys.auLocal || !sys.mqttLocal) ? "REMOTE MQTT" : "AU ↔ MQTT", 2.0, 18, "ortho-vh");

      if (hasStreamNodes) {
        drawAnimatedEdge(
          edgesLayer,
          "unit-ui",
          "unit-streamer",
          sys.streamerConnected ? "#2ea043" : "#e5484d",
          "edge-ui-streamer",
          !sys.streamerConnected,
          sys.streamerConnected,
          sys.streamerConnected ? "TLS STREAMER ACTIVE" : "STREAMER DISCONNECTED",
          2.4,
          24,
          sys.auLocal ? "ortho-hv" : "ortho-outer-right"
        );
      }

      const mqttPos = graphEntities.get("unit-mqtt");
      const topLevel = nodes.filter((n) =>
        n.type === "MASTER" ||
        n.type === "SHUNT" ||
        n.type === "DELEGATE" ||
        n.type === "STREAM" ||
        (n.type === "BRIDGE" && (n.meta?.master === null || n.meta?.master === undefined))
      );
      const childBridges = nodes.filter((n) => n.type === "BRIDGE" && n.meta?.master !== null && n.meta?.master !== undefined);
      const slaves = nodes.filter((n) => n.type === "SLAVE");

      const nodePos = {};
      const startAngle = 0.16;
      const endAngle = Math.PI - 0.16;
      const topCount = Math.max(1, topLevel.length);
      const baseRx = Math.max(540, topCount * 115);
      const baseRy = Math.max(260, topCount * 32);
      topLevel.forEach((n, idx) => {
        const t = topLevel.length === 1 ? 0.5 : idx / (topLevel.length - 1);
        const angle = startAngle + t * (endAngle - startAngle);
        const ringFactor = topLevel.length <= 2 ? 1 : (idx % 2 === 0 ? 1.12 : 0.68);
        nodePos[n.index] = {
          x: mqttPos.x + Math.cos(angle) * baseRx * ringFactor,
          y: mqttPos.y + Math.sin(angle) * baseRy * ringFactor + 60,
        };
      });

      childBridges.forEach((b, idx) => {
        const parent = nodePos[b.meta.master] || { x: mqttPos.x - 240, y: mqttPos.y + 260 };
        nodePos[b.index] = {
          x: parent.x + (idx % 2 === 0 ? -185 : 185),
          y: parent.y + 155,
        };
      });

      const slavesByParent = new Map();
      slaves.forEach((s) => {
        const pid = s.meta?.master ?? -1;
        if (!slavesByParent.has(pid)) slavesByParent.set(pid, []);
        slavesByParent.get(pid).push(s);
      });
      slavesByParent.forEach((list, pid) => {
        const parent = nodePos[pid] || { x: mqttPos.x, y: mqttPos.y + 280 };
        list.forEach((s, i) => {
          const offset = (i - (list.length - 1) / 2) * 195;
          const staggerY = list.length > 3 && i % 2 === 1 ? 52 : 0;
          nodePos[s.index] = {
            x: parent.x + offset,
            y: parent.y + 160 + staggerY,
          };
        });
      });

      nodes.forEach((n) => {
        const p = nodePos[n.index];
        if (!p) return;
        const el = drawScriptNodeCard(nodesLayer, n, sys);
        registerEntity(`node-${n.index}`, p.x, p.y, el);
      });

      nodes.forEach((n) => {
        const nid = `node-${n.index}`;
        if (!graphEntities.has(nid)) return;
        const color = ROLE_COLORS[n.type] || "#58a6ff";

        if (n.type === "MASTER" || n.type === "SHUNT" || (n.type === "BRIDGE" && (n.meta?.master === null || n.meta?.master === undefined))) {
          drawAnimatedEdge(edgesLayer, nid, "unit-mqtt", color, `edge-n-${n.index}`, false, false, "", 2.6, 20);
        } else if (n.type === "DELEGATE") {
          drawAnimatedEdge(edgesLayer, nid, "unit-mqtt", color, `edge-n-${n.index}`, false, false, "", 2.5, 20);
          const refs = new Set();
          const sgMap = new Map((n.meta?.syncGroups || []).map((sg) => [sg.name, sg.refs || []]));
          const addRefTarget = (tok) => {
            const s = String(tok || "").trim();
            const m = s.match(/^\$([0-9]+)\$/);
            if (m) {
              refs.add(parseInt(m[1], 10));
            } else if (sgMap.has(s)) {
              sgMap.get(s).forEach((mr) => {
                const mm = String(mr).match(/^\$([0-9]+)\$/);
                if (mm) refs.add(parseInt(mm[1], 10));
              });
            }
          };
          (n.delegateReading || []).forEach((r) => {
            if (r && typeof r === "object" && Array.isArray(r.refs)) {
              r.refs.forEach(addRefTarget);
            } else {
              addRefTarget(r);
            }
          });
          (n.delegateWriting || []).forEach((w) => {
            if (Array.isArray(w?.refs)) {
              w.refs.forEach(addRefTarget);
            } else {
              addRefTarget(w?.ref);
            }
          });
          refs.forEach((tid) => {
            if (tid !== n.index && graphEntities.has(`node-${tid}`)) {
              drawAnimatedEdge(edgesLayer, nid, `node-${tid}`, "rgba(137, 87, 229, 0.55)", `edge-del-${n.index}-${tid}`, true, false, "", 4.0, 14);
            }
          });
        } else if (n.type === "STREAM") {
          const stTarget = graphEntities.has("unit-streamer") ? "unit-streamer" : "unit-ui";
          const streamLive = sys.streamerConnected && sys.attachedStreamIndices.includes(Number(n.index));
          drawAnimatedEdge(
            edgesLayer,
            nid,
            stTarget,
            streamLive ? "#2ea043" : "#e5484d",
            `edge-st-${n.index}`,
            !streamLive,
            streamLive,
            streamLive ? "STREAM LIVE" : "OFFLINE",
            2.4,
            20
          );
        } else if ((n.type === "BRIDGE" || n.type === "SLAVE") && n.meta?.master != null) {
          const pid = `node-${n.meta.master}`;
          if (graphEntities.has(pid)) {
            drawAnimatedEdge(edgesLayer, nid, pid, color, `edge-child-${n.index}`, false, false, "", 2.6, 16);
          }
        }

        if (n.type !== "DELEGATE") {
          const crossRefs = collectCrossNodeRefs(n);
          crossRefs.forEach((tid) => {
            if (graphEntities.has(`node-${tid}`)) {
              drawAnimatedEdge(edgesLayer, nid, `node-${tid}`, "rgba(27, 154, 170, 0.55)", `edge-xref-${n.index}-${tid}`, true, false, "", 3.6, 18);
            }
          });
        }
      });

      updateSparkBoundingBox();
      fitViewBoxToEntities();
      startPhysicsLoop();
    }

    async function fetchStateAndRender(force = false) {
      if (destroyed || draggedEntityId) return;
      if (!force && typeof document !== "undefined" && document.hidden) return;
      let nodes = [];
      let sys = {};
      let sigPayload = null;

      if (typeof options.stateFetcher === "function") {
        const fetched = await options.stateFetcher();
        if (destroyed || !fetched) return;
        nodes = Array.isArray(fetched.nodes) ? fetched.nodes : [];
        sys = fetched.sys && typeof fetched.sys === "object" ? fetched.sys : {};
        sigPayload = { nodes, sys };
      } else {
        const sharedSnap = typeof options.getHubSnapshot === "function"
          ? options.getHubSnapshot()
          : (options.useHubStream ? latestStreamHubSnap : null);
        const incomingWfEtag = sharedSnap?.workingFnEtag || "";
        const skipWorkingFnFetch = Boolean(
          (options.pushDriven || options.useHubStream) &&
          cachedWorkingFnJson &&
          incomingWfEtag &&
          incomingWfEtag === cachedWorkingFnEtag
        );
        const fnHeaders = {};
        if (cachedWorkingFnEtag && cachedWorkingFnJson) {
          fnHeaders["If-None-Match"] = cachedWorkingFnEtag;
        }
        const [fnRes, snapRes] = await Promise.all([
          skipWorkingFnFetch
            ? Promise.resolve(cachedWorkingFnJson)
            : fetch("/api/working-fn", { headers: fnHeaders, cache: "no-store" })
                .then(async (r) => {
                  if (r.status === 304 && cachedWorkingFnJson) {
                    return cachedWorkingFnJson;
                  }
                  if (!r.ok) return null;
                  const et = r.headers?.get?.("ETag") || "";
                  const json = await r.json();
                  if (et) cachedWorkingFnEtag = et;
                  if (json) cachedWorkingFnJson = json;
                  return json;
                })
                .catch(() => null),
          sharedSnap
            ? Promise.resolve(sharedSnap)
            : fetch("/api/system/hub-snapshot?includeConfig=0", { cache: "no-store" })
                .then((r) => (r.ok ? r.json() : null))
                .catch(() => null),
        ]);

        if (destroyed) return;

        const aauRes = snapRes?.aau || null;
        const mqttRes = snapRes?.mqtt || null;
        const auRes = snapRes?.au || null;
        const streamerRes = snapRes?.streamer || null;

        let scriptText = fnRes && fnRes.content ? fnRes.content : "";
        if (!scriptText.trim()) {
          try {
            scriptText = localStorage.getItem("forge_node_studio_code_v1") || "";
          } catch (_) {}
        }
        const model = scriptText.trim() && typeof global.parseFnScript === "function"
          ? global.parseFnScript(scriptText)
          : { nodes: [] };
        nodes = model.nodes || [];

        sys = {
          aauLocal: aauRes ? !aauRes.remoteAau : false,
          aauRunning: aauRes ? Boolean(aauRes.localAauRunning) : false,
          mqttLocal: mqttRes ? !mqttRes.remoteMqtt : false,
          mqttRunning: mqttRes ? Boolean(mqttRes.localMqttRunning) : false,
          mqttIp: mqttRes?.config?.ip || "remote",
          mqttPort: mqttRes?.config?.port || 8883,
          auLocal: auRes ? Boolean(auRes.exposeAu) : false,
          auRunning: auRes ? Boolean(auRes.auRunning) : false,
          auPort: auRes?.auPort || 10010,
          streamerConnected: streamerRes ? Boolean(streamerRes.connected) : false,
          streamerUrl: streamerRes?.streamerUrl || "",
          attachedStreamIndices: Array.isArray(streamerRes?.attachedIndices) ? streamerRes.attachedIndices.map((x) => Number(x)) : [],
        };
        sigPayload = { scriptText, sys };
      }

      if (onStateUpdate) {
        onStateUpdate({ nodes, sys });
      }

      const sig = JSON.stringify(sigPayload);
      if (force || sig !== lastStateSignature) {
        lastStateSignature = sig;
        renderDiagram(nodes, sys);
      }
    }

    function closeHubStream() {
      if (sseReconnectTimerId) {
        clearTimeout(sseReconnectTimerId);
        sseReconnectTimerId = null;
      }
      if (sseSource) {
        try {
          sseSource.close();
        } catch (_) {}
        sseSource = null;
      }
    }

    function openHubStream() {
      if (destroyed || sseSource || typeof EventSource !== "function") return;
      if (typeof document !== "undefined" && document.hidden) return;
      let es;
      try {
        es = new EventSource("/api/system/hub/stream?includeResources=0&includeConfig=0");
      } catch (_) {
        if (!pollTimerId) {
          fetchStateAndRender(true);
          pollTimerId = setInterval(() => fetchStateAndRender(false), pollMs);
        }
        return;
      }
      sseSource = es;
      const onHubEvent = (e) => {
        if (destroyed || sseSource !== es) return;
        try {
          const payload = JSON.parse(e.data || "{}");
          if (!payload || typeof payload !== "object") return;
          const isFirst = !latestStreamHubSnap;
          latestStreamHubSnap = Object.assign({}, latestStreamHubSnap || {}, payload);
          fetchStateAndRender(isFirst);
        } catch (_) {}
      };
      es.addEventListener("snapshot", onHubEvent);
      es.addEventListener("status", onHubEvent);
      es.onerror = () => {
        if (destroyed || sseSource !== es) return;
        if (es.readyState === EventSource.CLOSED) {
          closeHubStream();
          if (typeof document === "undefined" || !document.hidden) {
            if (!sseReconnectTimerId) {
              sseReconnectTimerId = setTimeout(() => {
                sseReconnectTimerId = null;
                if (!destroyed && (typeof document === "undefined" || !document.hidden)) {
                  openHubStream();
                }
              }, 5000);
            }
          }
        }
      };
    }

    function start() {
      if (destroyed) return;
      if (options.useHubStream && typeof EventSource === "function") {
        if (!visibilityListener && typeof document !== "undefined") {
          visibilityListener = () => {
            if (document.hidden) {
              closeHubStream();
            } else {
              openHubStream();
            }
          };
          document.addEventListener("visibilitychange", visibilityListener);
        }
        if (!unloadListener && typeof window !== "undefined") {
          unloadListener = () => closeHubStream();
          window.addEventListener("beforeunload", unloadListener);
        }
        openHubStream();
        return;
      }
      fetchStateAndRender(true);
      if (!options.pushDriven && !pollTimerId) {
        pollTimerId = setInterval(() => fetchStateAndRender(false), pollMs);
      }
    }

    function stop() {
      closeHubStream();
      if (visibilityListener && typeof document !== "undefined") {
        document.removeEventListener("visibilitychange", visibilityListener);
        visibilityListener = null;
      }
      if (unloadListener && typeof window !== "undefined") {
        window.removeEventListener("beforeunload", unloadListener);
        unloadListener = null;
      }
      if (pollTimerId) {
        clearInterval(pollTimerId);
        pollTimerId = null;
      }
      if (physicsRafId) {
        cancelAnimationFrame(physicsRafId);
        physicsRafId = null;
      }
    }

    function destroy() {
      destroyed = true;
      stop();
      if (interactive && stage) {
        stage.removeEventListener("mousedown", handleStageMouseDown);
        window.removeEventListener("mousemove", handleWindowMouseMove);
        window.removeEventListener("mouseup", handleWindowMouseUp);
        stage.removeEventListener("wheel", handleStageWheel);
      }
      svg.innerHTML = "";
      graphEntities.clear();
      graphEdges = [];
    }

    return {
      start,
      stop,
      destroy,
      refresh: () => fetchStateAndRender(true),
      zoomBy,
      resetZoom,
      setPaused,
      isPaused: () => animPaused,
    };
  }

  global.ForgeNodeMap = {
    ROLE_COLORS,
    createNodeMapController,
  };
})(window);
