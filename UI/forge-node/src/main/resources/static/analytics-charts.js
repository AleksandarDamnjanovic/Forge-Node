/**
 * Forge Node — Shared Vega-Lite Analytics Spec Builder & Renderer (ggplot2-styled)
 * Used by /telemetry.html and /user-dashboard-view.html (/u/{slug}).
 */
(function (global) {
  function escHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function resolveThemeConfig(themeName, options = {}) {
    const key = String(themeName || "ggplot2").trim();
    const dashStyle = String(options.dashboardStyle || "").toLowerCase();
    const isDarkDash = ["cyber_dark", "obsidian", "cobalt", "slate", "dark", "midnight"].includes(dashStyle);
    const isCompact = Boolean(options.compact);
    const isCompactStacked = Boolean(options.compactStacked);
    const compactAxisExtra = isCompact
      ? {
          labelFontSize: isCompactStacked ? 8 : 9,
          titleFontSize: isCompactStacked ? 8.5 : 10,
          labelPadding: 3,
          tickSize: 3,
          tickCount: isCompactStacked ? 3 : 4,
          labelLimit: 64,
        }
      : {};
    const compactLegendExtra = isCompact
      ? {
          labelFontSize: 8.5,
          titleFontSize: 9,
          symbolSize: 32,
          labelLimit: 72,
          title: null,
          orient: "right",
        }
      : {};
    if (key === "cyber_glass" || isDarkDash || key === "dark") {
      return {
        background: "transparent",
        padding: isCompact ? { top: 4, right: 6, bottom: 4, left: 6 } : undefined,
        view: { fill: "rgba(6, 12, 26, 0.56)", stroke: "rgba(56, 189, 248, 0.28)", strokeWidth: 1 },
        title: { color: "#f1f5f9", fontSize: isCompact ? 10 : 13, fontWeight: 700 },
        axis: Object.assign({
          domain: false,
          grid: true,
          gridColor: "rgba(148, 163, 184, 0.16)",
          gridOpacity: 1,
          labelColor: "#94a3b8",
          labelPadding: 6,
          tickColor: "rgba(148, 163, 184, 0.35)",
          tickSize: 5,
          titleColor: "#e2e8f0",
          titleFontSize: 12,
          titleFontWeight: 600,
        }, compactAxisExtra),
        legend: Object.assign({
          labelColor: "#cbd5e1",
          titleColor: "#f1f5f9",
          labelFontSize: 11,
          symbolSize: 64,
        }, compactLegendExtra),
        bar: { cornerRadiusEnd: 3 },
        range: {
          category: [
            "#22d3ee",
            "#fb7185",
            "#60a5fa",
            "#f59e0b",
            "#a855f7",
            "#34d399",
            "#38bdf8",
            "#f472b6",
            "#fb923c",
            "#818cf8",
          ],
          heatmap: ["#082f49", "#0369a1", "#0284c7", "#38bdf8", "#7dd3fc"],
        },
      };
    }
    if (key === "ggplot2" || key === "auto") {
      const base = (global.vegaThemes && global.vegaThemes.ggplot2) ? global.vegaThemes.ggplot2 : {};
      return Object.assign({}, base, {
        background: "transparent",
        padding: isCompact ? { top: 4, right: 6, bottom: 4, left: 6 } : undefined,
        view: { fill: "#f2f6fc", stroke: "#d9e3f0", strokeWidth: 1 },
        title: { color: "#151b26", fontSize: isCompact ? 10 : 13, fontWeight: 700 },
        axis: Object.assign({
          domain: false,
          grid: true,
          gridColor: "#ffffff",
          gridOpacity: 1,
          labelColor: "#475569",
          labelPadding: 5,
          tickColor: "#94a3b8",
          tickSize: 5,
          titleColor: "#151b26",
          titleFontSize: 12,
          titleFontWeight: 600,
        }, compactAxisExtra),
        legend: Object.assign({
          labelColor: "#334155",
          titleColor: "#151b26",
          labelFontSize: 11,
          symbolSize: 60,
        }, compactLegendExtra),
        range: {
          category: [
            "#2f81f7",
            "#16a34a",
            "#f59e0b",
            "#ef4444",
            "#8b5cf6",
            "#06b6d4",
            "#ec4899",
            "#10b981",
            "#f97316",
            "#6366f1",
          ],
          heatmap: ["#e0f2fe", "#7dd3fc", "#38bdf8", "#0284c7", "#1d4ed8"],
        },
      });
    }
    if (global.vegaThemes && global.vegaThemes[key]) {
      return global.vegaThemes[key];
    }
    return undefined;
  }

  function buildAnalyticsSpec(analyticsData, cfg = {}) {
    const res = _buildRawAnalyticsSpec(analyticsData, cfg);
    if (res && res.spec) {
      res.spec = applyPlotPresentationOptions(res.spec, cfg);
    }
    return res;
  }

  function applyPlotPresentationOptions(rawSpec, cfg = {}) {
    if (!rawSpec || !rawSpec.encoding) return rawSpec;
    let spec = Object.assign({}, rawSpec);
    let mark = typeof spec.mark === "string" ? { type: spec.mark } : Object.assign({}, spec.mark || {});
    let enc = Object.assign({}, spec.encoding);

    const markType = String(mark.type || "").toLowerCase();
    const showPoints = cfg.showPoints !== false;
    const curveStyle = String(cfg.curveStyle || "auto").toLowerCase();
    const strokeW = Math.max(1, Math.min(6, Number(cfg.strokeWidth) || 2.2));
    const barOrient = String(cfg.barOrientation || "auto").toLowerCase();
    const barMode = String(cfg.barMode || "stacked").toLowerCase();
    const legendPos = String(cfg.legendPosition || "auto").toLowerCase();
    const showValues = Boolean(cfg.showValues);

    if (markType === "line") {
      mark.point = showPoints;
      mark.strokeWidth = strokeW;
      if (["linear", "monotone", "step-after"].includes(curveStyle)) {
        mark.interpolate = curveStyle;
      }
    } else if (markType === "area") {
      mark.point = showPoints ? { size: 36 } : false;
      mark.line = { strokeWidth: strokeW };
      if (["linear", "monotone", "step-after"].includes(curveStyle)) {
        mark.interpolate = curveStyle;
      }
    }

    if (markType === "bar" && enc.x && enc.y) {
      const xIsQuant = enc.x.type === "quantitative";
      const yIsQuant = enc.y.type === "quantitative";
      const wantSwap = (barOrient === "vertical" && xIsQuant && !yIsQuant)
        || (barOrient === "horizontal" && yIsQuant && !xIsQuant);
      if (wantSwap) {
        const oldX = Object.assign({}, enc.x);
        const oldY = Object.assign({}, enc.y);
        if (oldY.sort === "-x") oldY.sort = "-y";
        else if (oldX.sort === "-y") oldX.sort = "-x";
        if (oldY.axis && oldY.axis.labelAngle === undefined && oldY.type !== "quantitative") {
          oldY.axis = Object.assign({}, oldY.axis, { labelAngle: -25 });
        }
        enc.x = oldY;
        enc.y = oldX;
      }
    }

    if (markType === "bar" && barMode === "grouped" && enc.color && enc.color.field) {
      const xIsQuant = enc.x && enc.x.type === "quantitative";
      const offsetChannel = xIsQuant ? "yOffset" : "xOffset";
      enc[offsetChannel] = { field: enc.color.field, type: "nominal" };
    }

    if (enc.color && legendPos !== "auto") {
      if (legendPos === "none") {
        enc.color = Object.assign({}, enc.color, { legend: null });
      } else if (["right", "bottom", "top", "left"].includes(legendPos)) {
        const prevLeg = (enc.color.legend && typeof enc.color.legend === "object") ? enc.color.legend : {};
        enc.color = Object.assign({}, enc.color, {
          legend: Object.assign({}, prevLeg, { orient: legendPos }),
        });
      }
    }

    const xLbl = String(cfg.xAxisTitle || "").trim();
    const yLbl = String(cfg.yAxisTitle || "").trim();
    if (xLbl && enc.x) {
      enc.x = Object.assign({}, enc.x, { title: xLbl });
    }
    if (yLbl && enc.y) {
      enc.y = Object.assign({}, enc.y, { title: yLbl });
    }

    spec.mark = mark;
    spec.encoding = enc;

    if (showValues && (markType === "bar" || markType === "line" || markType === "area" || markType === "point") && enc.x && enc.y) {
      const xQuant = enc.x.type === "quantitative";
      const valField = xQuant ? enc.x.field : (enc.y.type === "quantitative" ? enc.y.field : null);
      if (valField) {
        const textMark = (markType === "bar")
          ? (xQuant
              ? { type: "text", align: "left", baseline: "middle", dx: 4, fontSize: 10, fontWeight: "bold" }
              : { type: "text", align: "center", baseline: "bottom", dy: -4, fontSize: 10, fontWeight: "bold" })
          : { type: "text", align: "center", baseline: "bottom", dy: -7, fontSize: 10, fontWeight: "bold" };
        const textEnc = {
          x: enc.x,
          y: enc.y,
          text: { field: valField, type: "quantitative", format: ".3~g" },
        };
        if (enc.xOffset) textEnc.xOffset = enc.xOffset;
        if (enc.yOffset) textEnc.yOffset = enc.yOffset;
        return {
          data: spec.data,
          layer: [
            { mark, encoding: enc },
            { mark: textMark, encoding: textEnc },
          ],
        };
      }
    }

    return spec;
  }

  function classifySwitchOnOff(rawVal) {
    const s = String(rawVal ?? "").trim().toLowerCase();
    if (s === "1" || s === "true" || s === "on" || s === "active" || s === "high" || s === "open") return "ON";
    if (s === "0" || s === "false" || s === "off" || s === "inactive" || s === "low" || s === "closed") return "OFF";
    return rawVal ? String(rawVal).trim() : "(empty)";
  }

  function bucketTimeIso(rawIso, bucketMode) {
    const s = String(rawIso || "").trim();
    if (!s) return "";
    if (bucketMode === "day") return s.slice(0, 10);
    if (bucketMode === "minute") return s.slice(0, 16);
    return s.slice(0, 13) + ":00";
  }

  function computeOnDurationMinutes(transitions) {
    const byElem = new Map();
    transitions.forEach((t) => {
      if (!byElem.has(t.element)) byElem.set(t.element, []);
      byElem.get(t.element).push(t);
    });
    const out = [];
    const nowMs = Date.now();
    byElem.forEach((list, elem) => {
      const sorted = list.slice().sort((a, b) => Date.parse(a.time) - Date.parse(b.time));
      let activeStartMs = null;
      let totalMs = 0;
      for (const t of sorted) {
        const ts = Date.parse(t.time);
        if (isNaN(ts)) continue;
        const state = classifySwitchOnOff(t.newValue);
        if (state === "ON") {
          if (activeStartMs === null) activeStartMs = ts;
        } else {
          if (activeStartMs !== null && ts >= activeStartMs) {
            totalMs += (ts - activeStartMs);
          }
          activeStartMs = null;
        }
      }
      if (activeStartMs !== null && nowMs >= activeStartMs) {
        totalMs += Math.min(nowMs - activeStartMs, 30 * 86400 * 1000);
      }
      out.push({ element: elem, value: Math.round((totalMs / 60000) * 100) / 100 });
    });
    return out.sort((a, b) => b.value - a.value);
  }

  function aggregateNumericByKey(transitions, keyFn, metric) {
    const map = new Map();
    transitions.forEach((t) => {
      if (t.numericValue === null || t.numericValue === undefined || isNaN(Number(t.numericValue))) return;
      const k = keyFn(t);
      const v = Number(t.numericValue);
      const acc = map.get(k) || { sum: 0, count: 0, min: v, max: v };
      acc.sum += v;
      acc.count += 1;
      if (v < acc.min) acc.min = v;
      if (v > acc.max) acc.max = v;
      map.set(k, acc);
    });
    const out = [];
    map.forEach((acc, key) => {
      let val = acc.sum / acc.count;
      if (metric === "min_value") val = acc.min;
      else if (metric === "max_value") val = acc.max;
      out.push({ key, value: Math.round(val * 100) / 100 });
    });
    return out;
  }

  function factorFromElementState(rawVal, numVal) {
    const sw = classifySwitchOnOff(rawVal);
    if (sw === "ON") return 1;
    if (sw === "OFF") return 0;
    if (numVal !== null && numVal !== undefined && !isNaN(Number(numVal))) {
      return Number(numVal);
    }
    return 0;
  }

  function roundCalcVal(v) {
    return Math.round((Number(v) || 0) * 100000) / 100000;
  }

  function formatCalcBucketLabel(tsMs, stepMs, spanMs) {
    const dt = new Date(tsMs);
    if (stepMs >= 86400000) {
      const m = String(dt.getMonth() + 1).padStart(2, "0");
      const day = String(dt.getDate()).padStart(2, "0");
      return `${dt.getFullYear()}-${m}-${day}`;
    }
    const hh = String(dt.getHours()).padStart(2, "0");
    const mm = String(dt.getMinutes()).padStart(2, "0");
    if (spanMs <= 26 * 3600000) {
      return `${hh}:${mm}`;
    }
    const mo = String(dt.getMonth() + 1).padStart(2, "0");
    const d = String(dt.getDate()).padStart(2, "0");
    return `${mo}-${d} ${hh}:${mm}`;
  }

  function buildCalculatedAnalyticsSpec(d, cfg) {
    const calcMode = String(cfg.calcMode || "cumulative_total").toLowerCase();
    const rawUnit = cfg.calcUnit !== undefined ? String(cfg.calcUnit).trim() : "kWh";
    const unitSuffix = rawUnit ? ` (${rawUnit})` : "";
    const ratesMap = (cfg.elementRates && typeof cfg.elementRates === "object") ? cfg.elementRates : {};
    const aliases = (cfg.elementLabels && typeof cfg.elementLabels === "object") ? cfg.elementLabels : {};
    const resolveAlias = (raw) => {
      const custom = aliases[raw];
      return (typeof custom === "string" && custom.trim()) ? custom.trim() : raw;
    };
    const resolveRate = (raw) => {
      const v = Number(ratesMap[raw]);
      return Number.isFinite(v) ? v : 1;
    };

    const selectedList = Array.isArray(cfg.elementFilters)
      ? cfg.elementFilters.map((x) => String(x || "").trim()).filter(Boolean)
      : [];
    const singleEl = String(cfg.elementFilter || "").trim();
    if (singleEl && !selectedList.includes(singleEl)) selectedList.push(singleEl);

    const allTrans = Array.isArray(d.elementTransitions) ? d.elementTransitions : [];
    const priorStates = (d.priorElementStates && typeof d.priorElementStates === "object") ? d.priorElementStates : {};

    let elemKeys = selectedList.slice();
    if (elemKeys.length === 0) {
      const seen = new Set();
      allTrans.forEach((t) => { if (t.element) seen.add(t.element); });
      Object.keys(priorStates).forEach((k) => seen.add(k));
      elemKeys = Array.from(seen);
    }
    if (elemKeys.length === 0) {
      return {
        spec: { data: { values: [] }, mark: "line", encoding: {} },
        emptyMessage: "Select monitored elements and enable Element Change Tracking to calculate consumption.",
      };
    }

    const summary = d.summary || {};
    const winEndParsed = Date.parse(summary.windowEnd || "");
    const winEndMs = !isNaN(winEndParsed) ? winEndParsed : Date.now();
    let winStartMs = Date.parse(summary.windowStart || "");
    if (isNaN(winStartMs)) {
      let earliest = Infinity;
      const keySet = new Set(elemKeys);
      allTrans.forEach((t) => {
        if (!keySet.has(t.element)) return;
        const ts = Date.parse(t.time);
        if (!isNaN(ts) && ts < earliest) earliest = ts;
      });
      if (!isFinite(earliest)) {
        return {
          spec: { data: { values: [] }, mark: "line", encoding: {} },
          emptyMessage: "No recorded transitions available in this time window yet.",
        };
      }
      winStartMs = earliest;
    }
    if (winEndMs <= winStartMs) {
      return {
        spec: { data: { values: [] }, mark: "line", encoding: {} },
        emptyMessage: "Selected time window has no duration yet.",
      };
    }

    const intervalsByElem = new Map();
    const labelByElem = new Map();
    const usedLabelCounts = new Map();
    elemKeys.forEach((rawKey) => {
      let baseLbl = resolveAlias(rawKey);
      const cnt = (usedLabelCounts.get(baseLbl) || 0) + 1;
      usedLabelCounts.set(baseLbl, cnt);
      if (cnt > 1) baseLbl = `${baseLbl} (${cnt})`;
      labelByElem.set(rawKey, baseLbl);

      const prior = priorStates[rawKey];
      let factor = prior ? factorFromElementState(prior.value, prior.numericValue) : 0;
      let cursor = winStartMs;
      const rate = resolveRate(rawKey);
      const evs = allTrans
        .filter((t) => t.element === rawKey)
        .map((t) => ({ ts: Date.parse(t.time), newValue: t.newValue, numericValue: t.numericValue }))
        .filter((t) => !isNaN(t.ts) && t.ts >= winStartMs && t.ts <= winEndMs)
        .sort((a, b) => a.ts - b.ts);

      const ivals = [];
      for (const ev of evs) {
        if (ev.ts > cursor) {
          ivals.push({ start: cursor, end: ev.ts, ratePerHour: factor * rate });
        }
        factor = factorFromElementState(ev.newValue, ev.numericValue);
        cursor = ev.ts;
      }
      if (winEndMs > cursor) {
        ivals.push({ start: cursor, end: winEndMs, ratePerHour: factor * rate });
      }
      intervalsByElem.set(rawKey, ivals);
    });

    const mark = String(cfg.chartType || (calcMode === "instant_total" ? "step" : calcMode.startsWith("cumulative") ? "area" : "bar")).toLowerCase();

    if (calcMode === "summary_by_element") {
      const rows = elemKeys.map((rawKey) => {
        const ivals = intervalsByElem.get(rawKey) || [];
        let total = 0;
        ivals.forEach((iv) => {
          total += ((iv.end - iv.start) / 3600000) * iv.ratePerHour;
        });
        return {
          element: labelByElem.get(rawKey),
          value: roundCalcVal(total),
        };
      }).sort((a, b) => b.value - a.value);

      const yTitle = `Total${unitSuffix}`;
      if (mark === "donut" || mark === "pie") {
        return {
          spec: {
            data: { values: rows },
            mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
            encoding: {
              theta: { field: "value", type: "quantitative", stack: true },
              color: { field: "element", type: "nominal", title: "Element" },
              tooltip: [
                { field: "element", type: "nominal", title: "Element" },
                { field: "value", type: "quantitative", title: yTitle, format: ".5~g" },
              ],
            },
          },
          emptyMessage: "No element data available.",
        };
      }
      return {
        spec: {
          data: { values: rows },
          mark: { type: "bar" },
          encoding: {
            y: { field: "element", type: "nominal", sort: "-x", title: "Element" },
            x: { field: "value", type: "quantitative", title: yTitle },
            color: { field: "element", type: "nominal", legend: null },
            tooltip: [
              { field: "element", type: "nominal", title: "Element" },
              { field: "value", type: "quantitative", title: yTitle, format: ".5~g" },
            ],
          },
        },
        emptyMessage: "No element data available.",
      };
    }

    if (calcMode === "instant_total") {
      const evPoints = [];
      elemKeys.forEach((rawKey) => {
        (intervalsByElem.get(rawKey) || []).forEach((iv) => {
          evPoints.push({ ts: iv.start, rawKey, ratePerHour: iv.ratePerHour });
        });
      });
      evPoints.sort((a, b) => a.ts - b.ts);
      const curRates = new Map();
      const series = [];
      let i = 0;
      while (i < evPoints.length) {
        const tCur = evPoints[i].ts;
        while (i < evPoints.length && evPoints[i].ts === tCur) {
          curRates.set(evPoints[i].rawKey, evPoints[i].ratePerHour);
          i++;
        }
        let sum = 0;
        curRates.forEach((v) => { sum += v; });
        series.push({
          time: new Date(tCur).toISOString(),
          series: "Combined Active Rate",
          value: roundCalcVal(sum),
        });
      }
      if (series.length > 0) {
        const last = series[series.length - 1];
        const endIso = new Date(winEndMs).toISOString();
        if (last.time !== endIso) {
          series.push({ time: endIso, series: last.series, value: last.value });
        }
      }
      const yTitle = rawUnit ? `Active Rate (${rawUnit}/h)` : "Active Rate";
      return {
        spec: {
          data: { values: series },
          mark: mark === "area"
            ? { type: "area", line: true, interpolate: "step-after", opacity: 0.65 }
            : mark === "point"
            ? { type: "point", filled: true, size: 75 }
            : { type: "line", interpolate: mark === "line" ? "linear" : "step-after", point: true, strokeWidth: 2.2 },
          encoding: {
            x: { field: "time", type: "temporal", title: "Time" },
            y: { field: "value", type: "quantitative", title: yTitle },
            color: { field: "series", type: "nominal", legend: null },
            tooltip: [
              { field: "time", type: "temporal", title: "Time" },
              { field: "value", type: "quantitative", title: yTitle, format: ".5~g" },
            ],
          },
        },
        emptyMessage: "No element state data available in this window.",
      };
    }

    const bucketPref = String(cfg.bucket || "auto").toLowerCase();
    const spanMs = winEndMs - winStartMs;
    let stepMs = 3600000;
    if (bucketPref === "minute") stepMs = 60000;
    else if (bucketPref === "hour") stepMs = 3600000;
    else if (bucketPref === "day") stepMs = 86400000;
    else {
      if (spanMs <= 2 * 3600000) stepMs = 60000;
      else if (spanMs <= 8 * 3600000) stepMs = 900000;
      else if (spanMs <= 48 * 3600000) stepMs = 3600000;
      else stepMs = 86400000;
    }
    const winKey = String(summary.window || cfg.window || "").toLowerCase();
    const alignedStart = winKey === "today" ? winStartMs : Math.floor(winStartMs / stepMs) * stepMs;
    while ((winEndMs - alignedStart) / stepMs > 1500) {
      stepMs *= 2;
    }

    const buckets = [];
    for (let bStart = alignedStart; bStart < winEndMs; bStart += stepMs) {
      buckets.push({
        start: bStart,
        end: Math.min(winEndMs, bStart + stepMs),
        iso: new Date(bStart).toISOString(),
        label: formatCalcBucketLabel(bStart, stepMs, spanMs),
      });
    }
    if (buckets.length === 0) {
      buckets.push({
        start: winStartMs,
        end: winEndMs,
        iso: new Date(winStartMs).toISOString(),
        label: formatCalcBucketLabel(winStartMs, stepMs, spanMs),
      });
    }

    const bucketTotalsByElem = new Map();
    elemKeys.forEach((rawKey) => {
      const arr = new Array(buckets.length).fill(0);
      const ivals = intervalsByElem.get(rawKey) || [];
      for (const iv of ivals) {
        for (let bi = 0; bi < buckets.length; bi++) {
          const bk = buckets[bi];
          const ov = Math.min(iv.end, bk.end) - Math.max(iv.start, bk.start);
          if (ov > 0) {
            arr[bi] += (ov / 3600000) * iv.ratePerHour;
          }
        }
      }
      bucketTotalsByElem.set(rawKey, arr);
    });

    const isCumulative = calcMode === "cumulative_total" || calcMode === "cumulative_by_element";
    const isCombined = calcMode === "cumulative_total" || calcMode === "bucket_total";
    const plotRows = [];

    if (isCombined) {
      let running = 0;
      for (let bi = 0; bi < buckets.length; bi++) {
        let sumBk = 0;
        elemKeys.forEach((rawKey) => {
          sumBk += bucketTotalsByElem.get(rawKey)[bi] || 0;
        });
        running += sumBk;
        plotRows.push({
          time: buckets[bi].iso,
          timeLabel: buckets[bi].label,
          series: elemKeys.length > 1 ? `Combined (${elemKeys.length})` : labelByElem.get(elemKeys[0]),
          value: roundCalcVal(isCumulative ? running : sumBk),
        });
      }
    } else {
      elemKeys.forEach((rawKey) => {
        const lbl = labelByElem.get(rawKey);
        const arr = bucketTotalsByElem.get(rawKey) || [];
        let running = 0;
        for (let bi = 0; bi < buckets.length; bi++) {
          running += arr[bi] || 0;
          plotRows.push({
            time: buckets[bi].iso,
            timeLabel: buckets[bi].label,
            series: lbl,
            value: roundCalcVal(isCumulative ? running : (arr[bi] || 0)),
          });
        }
      });
    }

    const yTitle = isCumulative
      ? `Cumulative${unitSuffix}`
      : `Consumption${unitSuffix}`;
    const isBar = mark === "bar";
    const xField = isBar ? "timeLabel" : "time";
    const xType = isBar ? "ordinal" : "temporal";
    return {
      spec: {
        data: { values: plotRows },
        mark: mark === "area"
          ? { type: "area", line: true, opacity: 0.65 }
          : (mark === "line" || mark === "step")
          ? { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 }
          : mark === "point"
          ? { type: "point", filled: true, size: 75 }
          : { type: "bar" },
        encoding: {
          x: {
            field: xField,
            type: xType,
            title: "Time",
            sort: isBar ? null : undefined,
            axis: isBar ? { labelAngle: -30 } : undefined,
          },
          y: { field: "value", type: "quantitative", title: yTitle },
          color: isCombined
            ? { field: "series", type: "nominal", legend: null }
            : { field: "series", type: "nominal", title: "Element" },
          tooltip: [
            { field: xField, type: xType, title: "Time" },
            { field: "series", type: "nominal", title: "Series" },
            { field: "value", type: "quantitative", title: yTitle, format: ".5~g" },
          ],
        },
      },
      emptyMessage: "No calculated data available in this time window.",
    };
  }

  function _buildRawAnalyticsSpec(analyticsData, cfg = {}) {
    const d = analyticsData || {};
    const trackMode = String(cfg.trackMode || "").toLowerCase();

    if (trackMode === "calculated") {
      return buildCalculatedAnalyticsSpec(d, cfg);
    }

    if (trackMode) {
      const mark = String(cfg.chartType || (trackMode === "element" ? "step" : "bar"));
      const plotGroupBy = String(cfg.plotGroupBy || "auto");
      const plotMetric = String(cfg.plotMetric || "count");
      const bucketMode = String(cfg.bucket || "auto");

      if (trackMode === "element") {
        const elemList = Array.isArray(cfg.elementFilters)
          ? cfg.elementFilters.map((x) => String(x || "").trim()).filter(Boolean)
          : [];
        const singleElem = String(cfg.elementFilter || "").trim();
        if (singleElem && !elemList.includes(singleElem)) elemList.push(singleElem);
        const elemSet = elemList.length > 0 ? new Set(elemList) : null;
        const aliases = (cfg.elementLabels && typeof cfg.elementLabels === "object") ? cfg.elementLabels : {};
        const resolveAlias = (raw) => {
          const custom = aliases[raw];
          return (typeof custom === "string" && custom.trim()) ? custom.trim() : raw;
        };
        const allTrans = d.elementTransitions || [];
        const filtered = (elemSet ? allTrans.filter((t) => elemSet.has(t.element)) : allTrans)
          .map((t) => Object.assign({}, t, { element: resolveAlias(t.element) }));
        const isSingleElem = elemList.length === 1;

        if (plotMetric === "on_duration_min") {
          const durRows = computeOnDurationMinutes(filtered).slice(0, 15);
          if (mark === "donut" || mark === "pie") {
            return {
              spec: {
                data: { values: durRows },
                mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
                encoding: {
                  theta: { field: "value", type: "quantitative", stack: true },
                  color: { field: "element", type: "nominal", title: "Element" },
                  tooltip: [
                    { field: "element", type: "nominal", title: "Element" },
                    { field: "value", type: "quantitative", title: "Active ON (min)" },
                  ],
                },
              },
              emptyMessage: "No switch ON duration intervals recorded in this window yet.",
            };
          }
          return {
            spec: {
              data: { values: durRows },
              mark: { type: "bar" },
              encoding: {
                y: { field: "element", type: "nominal", sort: "-x", title: "Element" },
                x: { field: "value", type: "quantitative", title: "Active ON Duration (min)" },
                color: { field: "element", type: "nominal", legend: null },
                tooltip: [
                  { field: "element", type: "nominal", title: "Element" },
                  { field: "value", type: "quantitative", title: "ON Duration (min)" },
                ],
              },
            },
            emptyMessage: "No switch ON duration intervals recorded in this window yet.",
          };
        }

        if (plotMetric === "avg_value" || plotMetric === "min_value" || plotMetric === "max_value") {
          const aggLbl = plotMetric === "min_value" ? "Min Value" : (plotMetric === "max_value" ? "Max Value" : "Avg Value");
          const sumRows = Array.isArray(d.elementSummary) && d.elementSummary.length > 0 ? d.elementSummary : null;
          if (sumRows && !(plotGroupBy === "time" || mark === "line" || mark === "area" || mark === "step")) {
            const metricField = plotMetric === "min_value" ? "minValue" : (plotMetric === "max_value" ? "maxValue" : "avgValue");
            const rows = sumRows
              .filter((r) => !elemSet || elemSet.has(r.element))
              .map((r) => ({ key: resolveAlias(r.element), value: r[metricField] }))
              .filter((r) => r.value !== null && r.value !== undefined && Number.isFinite(Number(r.value)))
              .map((r) => ({ key: r.key, value: Number(Number(r.value).toFixed(2)) }))
              .sort((a, b) => b.value - a.value)
              .slice(0, 15);
            if (mark === "donut" || mark === "pie") {
              return {
                spec: {
                  data: { values: rows },
                  mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
                  encoding: {
                    theta: { field: "value", type: "quantitative", stack: true },
                    color: { field: "key", type: "nominal", title: "Element" },
                    tooltip: [
                      { field: "key", type: "nominal", title: "Element" },
                      { field: "value", type: "quantitative", title: aggLbl },
                    ],
                  },
                },
                emptyMessage: "No numeric element values recorded in this window yet.",
              };
            }
            return {
              spec: {
                data: { values: rows },
                mark: { type: "bar" },
                encoding: {
                  y: { field: "key", type: "nominal", sort: "-x", title: "Element" },
                  x: { field: "value", type: "quantitative", title: aggLbl },
                  color: { field: "key", type: "nominal", legend: null },
                  tooltip: [
                    { field: "key", type: "nominal", title: "Element" },
                    { field: "value", type: "quantitative", title: aggLbl },
                  ],
                },
              },
              emptyMessage: "No numeric element values recorded in this window yet.",
            };
          }
          if (plotGroupBy === "time" || mark === "line" || mark === "area" || mark === "step") {
            const rows = aggregateNumericByKey(
              filtered,
              (t) => `${bucketTimeIso(t.time, bucketMode)}|${t.element}`,
              plotMetric
            ).map((r) => {
              const sep = r.key.indexOf("|");
              return { time: r.key.slice(0, sep), element: r.key.slice(sep + 1), value: r.value };
            });
            return {
              spec: {
                data: { values: rows },
                mark: mark === "area"
                  ? { type: "area", line: true, opacity: 0.65 }
                  : mark === "bar"
                  ? { type: "bar" }
                  : { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 },
                encoding: {
                  x: { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time", axis: mark === "bar" ? { labelAngle: -30 } : undefined },
                  y: { field: "value", type: "quantitative", title: aggLbl },
                  color: { field: "element", type: "nominal", title: "Element" },
                  tooltip: [
                    { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time" },
                    { field: "element", type: "nominal", title: "Element" },
                    { field: "value", type: "quantitative", title: aggLbl },
                  ],
                },
              },
              emptyMessage: "No numeric element values recorded in this window yet.",
            };
          }
          const rows = aggregateNumericByKey(filtered, (t) => t.element, plotMetric)
            .sort((a, b) => b.value - a.value)
            .slice(0, 15);
          if (mark === "donut" || mark === "pie") {
            return {
              spec: {
                data: { values: rows },
                mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
                encoding: {
                  theta: { field: "value", type: "quantitative", stack: true },
                  color: { field: "key", type: "nominal", title: "Element" },
                  tooltip: [
                    { field: "key", type: "nominal", title: "Element" },
                    { field: "value", type: "quantitative", title: aggLbl },
                  ],
                },
              },
              emptyMessage: "No numeric element values recorded in this window yet.",
            };
          }
          return {
            spec: {
              data: { values: rows },
              mark: { type: "bar" },
              encoding: {
                y: { field: "key", type: "nominal", sort: "-x", title: "Element" },
                x: { field: "value", type: "quantitative", title: aggLbl },
                color: { field: "key", type: "nominal", legend: null },
                tooltip: [
                  { field: "key", type: "nominal", title: "Element" },
                  { field: "value", type: "quantitative", title: aggLbl },
                ],
              },
            },
            emptyMessage: "No numeric element values recorded in this window yet.",
          };
        }

        if (plotMetric === "on_off_split") {
          if (plotGroupBy === "time" || mark === "line" || mark === "area" || mark === "step") {
            const tMap = new Map();
            filtered.forEach((t) => {
              const st = classifySwitchOnOff(t.newValue);
              const ser = isSingleElem ? st : `${t.element} (${st})`;
              const k = `${bucketTimeIso(t.time, bucketMode)}|${ser}`;
              tMap.set(k, (tMap.get(k) || 0) + 1);
            });
            const values = Array.from(tMap.entries()).map(([k, count]) => {
              const sep = k.indexOf("|");
              return { time: k.slice(0, sep), series: k.slice(sep + 1), count };
            });
            return {
              spec: {
                data: { values },
                mark: mark === "area"
                  ? { type: "area", line: true, opacity: 0.65 }
                  : (mark === "line" || mark === "step")
                  ? { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 }
                  : { type: "bar" },
                encoding: {
                  x: { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time", axis: mark === "bar" ? { labelAngle: -30 } : undefined },
                  y: { field: "count", type: "quantitative", title: "Transitions" },
                  color: { field: "series", type: "nominal", title: "Switch State" },
                  tooltip: [
                    { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time" },
                    { field: "series", type: "nominal", title: "State" },
                    { field: "count", type: "quantitative", title: "Count" },
                  ],
                },
              },
              emptyMessage: "No ON/OFF switch transitions recorded in this window yet.",
            };
          }
          const sMap = new Map();
          filtered.forEach((t) => {
            const st = classifySwitchOnOff(t.newValue);
            const k = `${t.element}|${st}`;
            sMap.set(k, (sMap.get(k) || 0) + 1);
          });
          const values = Array.from(sMap.entries()).map(([k, count]) => {
            const sep = k.indexOf("|");
            return { element: k.slice(0, sep), state: k.slice(sep + 1), count };
          });
          if (mark === "donut" || mark === "pie") {
            const pieRows = values.map((v) => ({ label: isSingleElem ? v.state : `${v.element}: ${v.state}`, count: v.count }));
            return {
              spec: {
                data: { values: pieRows },
                mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
                encoding: {
                  theta: { field: "count", type: "quantitative", stack: true },
                  color: { field: "label", type: "nominal", title: "Switch State" },
                  tooltip: [
                    { field: "label", type: "nominal", title: "State" },
                    { field: "count", type: "quantitative", title: "Transitions" },
                  ],
                },
              },
              emptyMessage: "No ON/OFF switch transitions recorded in this window yet.",
            };
          }
          if (mark === "heatmap") {
            return {
              spec: {
                data: { values },
                mark: "rect",
                encoding: {
                  x: { field: "state", type: "nominal", title: "New State" },
                  y: { field: "element", type: "nominal", title: "Element" },
                  color: { field: "count", type: "quantitative", title: "Transitions" },
                  tooltip: [
                    { field: "element", type: "nominal", title: "Element" },
                    { field: "state", type: "nominal", title: "State" },
                    { field: "count", type: "quantitative", title: "Count" },
                  ],
                },
              },
              emptyMessage: "No ON/OFF switch transitions recorded in this window yet.",
            };
          }
          return {
            spec: {
              data: { values },
              mark: { type: "bar" },
              encoding: {
                y: { field: "element", type: "nominal", sort: "-x", title: "Element" },
                x: { field: "count", type: "quantitative", title: "Transitions (ON vs OFF)" },
                color: { field: "state", type: "nominal", title: "New State" },
                tooltip: [
                  { field: "element", type: "nominal", title: "Element" },
                  { field: "state", type: "nominal", title: "New State" },
                  { field: "count", type: "quantitative", title: "Count" },
                ],
              },
            },
            emptyMessage: "No ON/OFF switch transitions recorded in this window yet.",
          };
        }

        if (mark === "donut" || mark === "pie") {
          const sumRows = Array.isArray(d.elementSummary) && d.elementSummary.length > 0 ? d.elementSummary : null;
          let values;
          if (sumRows && plotGroupBy === "element") {
            values = sumRows
              .filter((r) => !elemSet || elemSet.has(r.element))
              .sort((a, b) => (b.count || 0) - (a.count || 0))
              .slice(0, 15)
              .map((r) => ({ label: resolveAlias(r.element), count: r.count || 0 }));
          } else {
            const valMap = new Map();
            filtered.forEach((t) => {
              const label = plotGroupBy === "element"
                ? t.element
                : (plotGroupBy === "state" || isSingleElem)
                ? (t.newValue || "(empty)")
                : `${t.element}: ${t.newValue || "(empty)"}`;
              valMap.set(label, (valMap.get(label) || 0) + 1);
            });
            values = Array.from(valMap.entries())
              .sort((a, b) => b[1] - a[1])
              .slice(0, 15)
              .map(([label, count]) => ({ label, count }));
          }
          return {
            spec: {
              data: { values },
              mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
              encoding: {
                theta: { field: "count", type: "quantitative", stack: true },
                color: { field: "label", type: "nominal", title: "State Value" },
                tooltip: [
                  { field: "label", type: "nominal", title: "State" },
                  { field: "count", type: "quantitative", title: "Transitions" },
                ],
              },
            },
            emptyMessage: "No element state changes recorded for this selection yet.",
          };
        }

        if (mark === "bar") {
          if (plotGroupBy === "state") {
            const stMap = new Map();
            filtered.forEach((t) => {
              const st = classifySwitchOnOff(t.newValue);
              stMap.set(st, (stMap.get(st) || 0) + 1);
            });
            const values = Array.from(stMap.entries())
              .sort((a, b) => b[1] - a[1])
              .map(([state, count]) => ({ state, count }));
            return {
              spec: {
                data: { values },
                mark: { type: "bar" },
                encoding: {
                  y: { field: "state", type: "nominal", sort: "-x", title: "State / Value" },
                  x: { field: "count", type: "quantitative", title: "Transitions" },
                  color: { field: "state", type: "nominal", legend: null },
                  tooltip: [
                    { field: "state", type: "nominal", title: "State" },
                    { field: "count", type: "quantitative", title: "Transitions" },
                  ],
                },
              },
              emptyMessage: "No element state changes recorded for this selection yet.",
            };
          }
          if (plotGroupBy === "time") {
            const tMap = new Map();
            filtered.forEach((t) => {
              const k = `${bucketTimeIso(t.time, bucketMode)}|${t.element}`;
              tMap.set(k, (tMap.get(k) || 0) + 1);
            });
            const values = Array.from(tMap.entries()).map(([k, count]) => {
              const sep = k.indexOf("|");
              return { time: k.slice(0, sep), element: k.slice(sep + 1), count };
            });
            return {
              spec: {
                data: { values },
                mark: { type: "bar" },
                encoding: {
                  x: { field: "time", type: "ordinal", title: "Time Bucket", axis: { labelAngle: -30 } },
                  y: { field: "count", type: "quantitative", title: "Changes" },
                  color: { field: "element", type: "nominal", title: "Element" },
                  tooltip: [
                    { field: "time", type: "ordinal", title: "Bucket" },
                    { field: "element", type: "nominal", title: "Element" },
                    { field: "count", type: "quantitative", title: "Changes" },
                  ],
                },
              },
              emptyMessage: "No element state changes recorded for this selection yet.",
            };
          }
          const sumRows = Array.isArray(d.elementSummary) && d.elementSummary.length > 0 ? d.elementSummary : null;
          let values;
          if (sumRows) {
            values = sumRows
              .filter((r) => !elemSet || elemSet.has(r.element))
              .sort((a, b) => (b.count || 0) - (a.count || 0))
              .slice(0, 15)
              .map((r) => ({ element: resolveAlias(r.element), count: r.count || 0 }));
          } else {
            const cntMap = new Map();
            filtered.forEach((t) => {
              cntMap.set(t.element, (cntMap.get(t.element) || 0) + 1);
            });
            values = Array.from(cntMap.entries())
              .sort((a, b) => b[1] - a[1])
              .slice(0, 15)
              .map(([element, count]) => ({ element, count }));
          }
          return {
            spec: {
              data: { values },
              mark: { type: "bar" },
              encoding: {
                y: { field: "element", type: "nominal", sort: "-x", title: "Element" },
                x: { field: "count", type: "quantitative", title: "Changes" },
                color: { field: "element", type: "nominal", legend: null },
                tooltip: [
                  { field: "element", type: "nominal", title: "Element" },
                  { field: "count", type: "quantitative", title: "Changes" },
                ],
              },
            },
            emptyMessage: "No element state changes recorded for this selection yet.",
          };
        }

        const numericVals = filtered.filter((t) => t.numericValue !== null && t.numericValue !== undefined);
        if (numericVals.length > 0 && (mark === "step" || mark === "line" || mark === "area" || mark === "point")) {
          const isStep = mark === "step";
          const isPoint = mark === "point";
          const isArea = mark === "area";
          return {
            spec: {
              data: { values: numericVals },
              mark: isPoint
                ? { type: "point", filled: true, size: 80 }
                : isArea
                ? { type: "area", line: true, opacity: 0.65 }
                : { type: "line", interpolate: isStep ? "step-after" : "linear", point: true, strokeWidth: 2.2 },
              encoding: {
                x: { field: "time", type: "temporal", title: "Time" },
                y: { field: "numericValue", type: "quantitative", title: "Value" },
                color: { field: "element", type: "nominal", title: "Element" },
                tooltip: [
                  { field: "time", type: "temporal", title: "Time" },
                  { field: "element", type: "nominal", title: "Element" },
                  { field: "oldValue", type: "nominal", title: "Previous" },
                  { field: "newValue", type: "nominal", title: "New Value" },
                  { field: "numericValue", type: "quantitative", title: "Numeric" },
                ],
              },
            },
            emptyMessage: "No element state changes recorded for this selection yet.",
          };
        }

        return {
          spec: {
            data: { values: filtered },
            mark: { type: "point", filled: true, size: 80 },
            encoding: {
              x: { field: "time", type: "temporal", title: "Time" },
              y: { field: "newValue", type: "nominal", title: "State Value" },
              color: { field: "element", type: "nominal", title: "Element" },
              tooltip: [
                { field: "time", type: "temporal", title: "Time" },
                { field: "element", type: "nominal", title: "Element" },
                { field: "oldValue", type: "nominal", title: "Previous" },
                { field: "newValue", type: "nominal", title: "New State" },
              ],
            },
          },
          emptyMessage: "No element state changes recorded for this selection yet.",
        };
      }

      // Explicit category/source/severity/typeName/subject grouping for bar/donut/pie when plotGroupBy is set
      if (["category", "typeName", "severity", "source", "subject"].includes(plotGroupBy)
          && (mark === "bar" || mark === "donut" || mark === "pie")) {
        const gMap = new Map();
        let dimTitle = "Category";
        if (plotGroupBy === "category") {
          dimTitle = "Event Category";
          (d.byCategory || []).forEach((r) => gMap.set(r.category || "OTHER", (gMap.get(r.category || "OTHER") || 0) + (Number(r.count) || 0)));
        } else if (plotGroupBy === "severity") {
          dimTitle = "Severity";
          (d.bySeverity || []).forEach((r) => gMap.set(r.severity || "INFO", (gMap.get(r.severity || "INFO") || 0) + (Number(r.count) || 0)));
        } else if (plotGroupBy === "source") {
          dimTitle = "Source / Channel";
          (d.byActorIp || []).forEach((r) => gMap.set(r.source || "SYSTEM", (gMap.get(r.source || "SYSTEM") || 0) + (Number(r.count) || 0)));
        } else if (plotGroupBy === "subject") {
          dimTitle = "User / Subject";
          (d.byActorIp || []).forEach((r) => gMap.set(r.subject || "(none)", (gMap.get(r.subject || "(none)") || 0) + (Number(r.count) || 0)));
        } else {
          dimTitle = "Event Type";
          (d.byEventType || []).forEach((r) => gMap.set(r.typeName || "Event", (gMap.get(r.typeName || "Event") || 0) + (Number(r.count) || 0)));
        }
        const values = Array.from(gMap.entries())
          .sort((a, b) => b[1] - a[1])
          .slice(0, 15)
          .map(([label, count]) => ({ label, count }));
        if (mark === "donut" || mark === "pie") {
          return {
            spec: {
              data: { values },
              mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
              encoding: {
                theta: { field: "count", type: "quantitative", stack: true },
                color: { field: "label", type: "nominal", title: dimTitle },
                tooltip: [
                  { field: "label", type: "nominal", title: dimTitle },
                  { field: "count", type: "quantitative", title: "Events" },
                ],
              },
            },
            emptyMessage: "No matching events recorded in this window yet.",
          };
        }
        return {
          spec: {
            data: { values },
            mark: { type: "bar" },
            encoding: {
              y: { field: "label", type: "nominal", sort: "-x", title: dimTitle },
              x: { field: "count", type: "quantitative", title: "Events" },
              color: { field: "label", type: "nominal", legend: null },
              tooltip: [
                { field: "label", type: "nominal", title: dimTitle },
                { field: "count", type: "quantitative", title: "Events" },
              ],
            },
          },
          emptyMessage: "No matching events recorded in this window yet.",
        };
      }

      if (trackMode === "user") {
        const subject = String(cfg.subject || "").trim();
        const isAdmin = Boolean(cfg.isAdminFilter);
        if (mark === "donut" || mark === "pie") {
          const values = (d.byEventType || []).slice(0, 15).map((r) => ({ label: r.typeName, count: r.count }));
          return {
            spec: {
              data: { values },
              mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
              encoding: {
                theta: { field: "count", type: "quantitative", stack: true },
                color: { field: "label", type: "nominal", title: "Action / Event" },
                tooltip: [
                  { field: "label", type: "nominal", title: "Action" },
                  { field: "count", type: "quantitative", title: "Count" },
                ],
              },
            },
            emptyMessage: "No recorded activity for this user in the selected window.",
          };
        }

        if (mark === "heatmap") {
          const actorRows = d.byActorIp || [];
          const hmMap = new Map();
          actorRows.forEach((r) => {
            const xField = isAdmin ? (r.ipAddress || "(local)") : (r.source || "SYSTEM");
            const yField = subject ? (r.typeName || "Event") : (r.subject || "(none)");
            const k = `${xField}|${yField}`;
            hmMap.set(k, (hmMap.get(k) || 0) + (Number(r.count) || 0));
          });
          const values = Array.from(hmMap.entries()).slice(0, 80).map(([k, count]) => {
            const sep = k.indexOf("|");
            return { colKey: k.slice(0, sep), rowKey: k.slice(sep + 1), count };
          });
          return {
            spec: {
              data: { values },
              mark: "rect",
              encoding: {
                x: { field: "colKey", type: "nominal", title: isAdmin ? "IP Address" : "Channel", axis: { labelAngle: -25 } },
                y: { field: "rowKey", type: "nominal", title: subject ? "Event Type" : "User" },
                color: { field: "count", type: "quantitative", title: "Events" },
                tooltip: [
                  { field: "rowKey", type: "nominal", title: subject ? "Event Type" : "User" },
                  { field: "colKey", type: "nominal", title: isAdmin ? "IP Address" : "Channel" },
                  { field: "count", type: "quantitative", title: "Events" },
                ],
              },
            },
            emptyMessage: "No recorded user activity in this window.",
          };
        }

        if (mark === "line" || mark === "area" || mark === "step" || mark === "point") {
          const aggMap = new Map();
          (d.timeline || []).forEach((row) => {
            const gVal = row.typeName || row.category || "Event";
            const k = row.time + "|" + gVal;
            aggMap.set(k, (aggMap.get(k) || 0) + (Number(row.count) || 0));
          });
          const values = Array.from(aggMap.entries()).map(([k, count]) => {
            const sep = k.indexOf("|");
            return { time: k.slice(0, sep), group: k.slice(sep + 1), count };
          });
          return {
            spec: {
              data: { values },
              mark: mark === "area"
                ? { type: "area", line: true, opacity: 0.7 }
                : mark === "point"
                ? { type: "point", filled: true, size: 75 }
                : { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 },
              encoding: {
                x: { field: "time", type: "temporal", title: "Time" },
                y: { field: "count", type: "quantitative", title: "Events" },
                color: { field: "group", type: "nominal", title: "Action / Event" },
                tooltip: [
                  { field: "time", type: "temporal", title: "Time" },
                  { field: "group", type: "nominal", title: "Action" },
                  { field: "count", type: "quantitative", title: "Count" },
                ],
              },
            },
            emptyMessage: "No recorded user activity in this window.",
          };
        }

        // Default bar: if a specific user is chosen show their event types (with IP for Admin); if All Users show per-user counts
        if (!subject) {
          const uMap = new Map();
          (d.byActorIp || []).forEach((r) => {
            const label = r.subject || "(none)";
            uMap.set(label, (uMap.get(label) || 0) + (Number(r.count) || 0));
          });
          const values = Array.from(uMap.entries())
            .sort((a, b) => b[1] - a[1])
            .slice(0, 15)
            .map(([user, count]) => ({ user, count }));
          return {
            spec: {
              data: { values },
              mark: { type: "bar" },
              encoding: {
                y: { field: "user", type: "nominal", sort: "-x", title: "User" },
                x: { field: "count", type: "quantitative", title: "Events" },
                color: { field: "user", type: "nominal", legend: null },
                tooltip: [
                  { field: "user", type: "nominal", title: "User" },
                  { field: "count", type: "quantitative", title: "Events" },
                ],
              },
            },
            emptyMessage: "No user activity recorded in this window.",
          };
        }
        const values = (d.byEventType || []).slice(0, 15).map((r) => ({ typeName: r.typeName, count: r.count }));
        return {
          spec: {
            data: { values },
            mark: { type: "bar" },
            encoding: {
              y: { field: "typeName", type: "nominal", sort: "-x", title: "Action / Event" },
              x: { field: "count", type: "quantitative", title: "Count" },
              color: { field: "typeName", type: "nominal", legend: null },
              tooltip: [
                { field: "typeName", type: "nominal", title: "Action" },
                { field: "count", type: "quantitative", title: "Count" },
              ],
            },
          },
          emptyMessage: "No recorded activity for this user in the selected window.",
        };
      }

      // trackMode === "target" or "system"
      if (mark === "donut" || mark === "pie") {
        const values = (d.byEventType || []).slice(0, 15).map((r) => ({ label: r.typeName, count: r.count }));
        return {
          spec: {
            data: { values },
            mark: { type: "arc", innerRadius: mark === "donut" ? 60 : 0 },
            encoding: {
              theta: { field: "count", type: "quantitative", stack: true },
              color: { field: "label", type: "nominal", title: "Event Type" },
              tooltip: [
                { field: "label", type: "nominal", title: "Event Type" },
                { field: "count", type: "quantitative", title: "Events" },
              ],
            },
          },
          emptyMessage: "No events recorded for this selection yet.",
        };
      }
      if (mark === "heatmap") {
        const hmMap = new Map();
        (d.byActorIp || []).forEach((r) => {
          const k = `${r.subject || "(none)"}|${r.typeName || "Event"}`;
          hmMap.set(k, (hmMap.get(k) || 0) + (Number(r.count) || 0));
        });
        const values = Array.from(hmMap.entries()).slice(0, 80).map(([k, count]) => {
          const sep = k.indexOf("|");
          return { user: k.slice(0, sep), event: k.slice(sep + 1), count };
        });
        return {
          spec: {
            data: { values },
            mark: "rect",
            encoding: {
              x: { field: "event", type: "nominal", title: "Event Type", axis: { labelAngle: -25 } },
              y: { field: "user", type: "nominal", title: "User" },
              color: { field: "count", type: "quantitative", title: "Events" },
              tooltip: [
                { field: "user", type: "nominal", title: "User" },
                { field: "event", type: "nominal", title: "Event" },
                { field: "count", type: "quantitative", title: "Count" },
              ],
            },
          },
          emptyMessage: "No activity recorded in this window yet.",
        };
      }
      const tlField = plotGroupBy === "category" ? "category" : "typeName";
      const tlTitle = tlField === "category" ? "Event Category" : "Event Type";
      const aggMap = new Map();
      (d.timeline || []).forEach((row) => {
        const gVal = row[tlField] || row.typeName || row.category || "Event";
        const k = row.time + "|" + gVal;
        aggMap.set(k, (aggMap.get(k) || 0) + (Number(row.count) || 0));
      });
      const values = Array.from(aggMap.entries()).map(([k, count]) => {
        const sep = k.indexOf("|");
        return { time: k.slice(0, sep), group: k.slice(sep + 1), count };
      });
      return {
        spec: {
          data: { values },
          mark: mark === "area"
            ? { type: "area", line: true, opacity: 0.7 }
            : mark === "line" || mark === "step"
            ? { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 }
            : mark === "point"
            ? { type: "point", filled: true, size: 75 }
            : { type: "bar" },
          encoding: {
            x: { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time", axis: mark === "bar" ? { labelAngle: -30 } : undefined },
            y: { field: "count", type: "quantitative", title: "Events" },
            color: { field: "group", type: "nominal", title: tlTitle },
            tooltip: [
              { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time" },
              { field: "group", type: "nominal", title: tlTitle },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        },
        emptyMessage: "No events recorded in this time window yet.",
      };
    }

    const role = String(cfg.chartRole || cfg.role || "timeline");

    if (role === "timeline") {
      const mark = String(cfg.chartType || cfg.mark || "bar");
      const group = String(cfg.groupBy || "category");
      const title = group === "category" ? "Category" : "Event Type";
      const aggMap = new Map();
      (d.timeline || []).forEach((row) => {
        const gVal = row[group] || "Other";
        const k = row.time + "|" + gVal;
        aggMap.set(k, (aggMap.get(k) || 0) + (Number(row.count) || 0));
      });
      const values = Array.from(aggMap.entries()).map(([k, count]) => {
        const sep = k.indexOf("|");
        return { time: k.slice(0, sep), group: k.slice(sep + 1), count };
      });
      let spec;
      if (mark === "line") {
        spec = {
          data: { values },
          mark: { type: "line", point: true, strokeWidth: 2.2 },
          encoding: {
            x: { field: "time", type: "temporal", title: "Time" },
            y: { field: "count", type: "quantitative", title: "Events" },
            color: { field: "group", type: "nominal", title },
            tooltip: [
              { field: "time", type: "temporal", title: "Bucket" },
              { field: "group", type: "nominal", title },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      } else if (mark === "area") {
        spec = {
          data: { values },
          mark: { type: "area", line: true, opacity: 0.7 },
          encoding: {
            x: { field: "time", type: "temporal", title: "Time" },
            y: { field: "count", type: "quantitative", title: "Events", stack: true },
            color: { field: "group", type: "nominal", title },
            tooltip: [
              { field: "time", type: "temporal", title: "Bucket" },
              { field: "group", type: "nominal", title },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      } else {
        spec = {
          data: { values },
          mark: { type: "bar" },
          encoding: {
            x: { field: "time", type: "ordinal", title: "Time Bucket", axis: { labelAngle: -30 } },
            y: { field: "count", type: "quantitative", title: "Events" },
            color: { field: "group", type: "nominal", title },
            tooltip: [
              { field: "time", type: "ordinal", title: "Bucket" },
              { field: "group", type: "nominal", title },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      }
      return { spec, emptyMessage: "No events recorded in this time window yet." };
    }

    if (role === "distribution") {
      const mark = String(cfg.chartType || cfg.mark || "donut");
      const dim = String(cfg.groupBy || cfg.dimension || "category");
      let source = [];
      let labelTitle = "Category";
      if (dim === "typeName") {
        source = (d.byEventType || []).slice(0, 15).map((r) => ({ label: r.typeName, count: r.count }));
        labelTitle = "Event Type";
      } else if (dim === "severity") {
        source = (d.bySeverity || []).map((r) => ({ label: r.severity, count: r.count }));
        labelTitle = "Severity";
      } else {
        source = (d.byCategory || []).map((r) => ({ label: r.category, count: r.count }));
        labelTitle = "Category";
      }
      const spec = mark === "bar"
        ? {
            data: { values: source },
            mark: { type: "bar" },
            encoding: {
              y: { field: "label", type: "nominal", sort: "-x", title: labelTitle },
              x: { field: "count", type: "quantitative", title: "Count" },
              color: { field: "label", type: "nominal", legend: null },
              tooltip: [
                { field: "label", type: "nominal", title: labelTitle },
                { field: "count", type: "quantitative", title: "Events" },
              ],
            },
          }
        : {
            data: { values: source },
            mark: { type: "arc", innerRadius: mark === "donut" ? 62 : 0 },
            encoding: {
              theta: { field: "count", type: "quantitative", stack: true },
              color: { field: "label", type: "nominal", title: labelTitle },
              tooltip: [
                { field: "label", type: "nominal", title: labelTitle },
                { field: "count", type: "quantitative", title: "Events" },
              ],
            },
          };
      return { spec, emptyMessage: "No event distribution data available for this window." };
    }

    if (role === "actorIp") {
      const mark = String(cfg.chartType || cfg.mark || "bar");
      const actorRows = d.byActorIp || [];
      let spec;
      if (mark === "heatmap") {
        const hmMap = new Map();
        actorRows.forEach((r) => {
          const k = r.subject + "|" + r.ipAddress;
          hmMap.set(k, (hmMap.get(k) || 0) + (Number(r.count) || 0));
        });
        const values = Array.from(hmMap.entries()).slice(0, 80).map(([k, count]) => {
          const sep = k.indexOf("|");
          return { subject: k.slice(0, sep), ipAddress: k.slice(sep + 1), count };
        });
        spec = {
          data: { values },
          mark: "rect",
          encoding: {
            x: { field: "ipAddress", type: "nominal", title: "Client IP Address", axis: { labelAngle: -25 } },
            y: { field: "subject", type: "nominal", title: "User / Subject" },
            color: { field: "count", type: "quantitative", title: "Events" },
            tooltip: [
              { field: "subject", type: "nominal", title: "Subject" },
              { field: "ipAddress", type: "nominal", title: "IP Address" },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      } else if (mark === "donut") {
        const ipMap = new Map();
        actorRows.forEach((r) => {
          ipMap.set(r.ipAddress, (ipMap.get(r.ipAddress) || 0) + (Number(r.count) || 0));
        });
        const values = Array.from(ipMap.entries())
          .sort((a, b) => b[1] - a[1])
          .slice(0, 12)
          .map(([ipAddress, count]) => ({ ipAddress, count }));
        spec = {
          data: { values },
          mark: { type: "arc", innerRadius: 60 },
          encoding: {
            theta: { field: "count", type: "quantitative", stack: true },
            color: { field: "ipAddress", type: "nominal", title: "Client IP" },
            tooltip: [
              { field: "ipAddress", type: "nominal", title: "Client IP" },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      } else {
        const barMap = new Map();
        actorRows.forEach((r) => {
          const actorLabel = `${r.subject} @ ${r.ipAddress}`;
          barMap.set(actorLabel, (barMap.get(actorLabel) || 0) + (Number(r.count) || 0));
        });
        const values = Array.from(barMap.entries())
          .sort((a, b) => b[1] - a[1])
          .slice(0, 15)
          .map(([actor, count]) => ({ actor, count }));
        spec = {
          data: { values },
          mark: { type: "bar" },
          encoding: {
            y: { field: "actor", type: "nominal", sort: "-x", title: "Subject @ IP" },
            x: { field: "count", type: "quantitative", title: "Events" },
            color: { field: "actor", type: "nominal", legend: null },
            tooltip: [
              { field: "actor", type: "nominal", title: "Subject @ IP" },
              { field: "count", type: "quantitative", title: "Events" },
            ],
          },
        };
      }
      return { spec, emptyMessage: "No user, delegate, or IP activity recorded in this window." };
    }

    // "elements"
    const mark = String(cfg.chartType || cfg.mark || "step");
    const elemFilter = String(cfg.elementFilter || "").trim();
    const allTrans = d.elementTransitions || [];
    const filtered = elemFilter ? allTrans.filter((t) => t.element === elemFilter) : allTrans;

    let spec;
    if (mark === "bar") {
      const cntMap = new Map();
      filtered.forEach((t) => {
        cntMap.set(t.element, (cntMap.get(t.element) || 0) + 1);
      });
      const values = Array.from(cntMap.entries())
        .sort((a, b) => b[1] - a[1])
        .slice(0, 15)
        .map(([element, count]) => ({ element, count }));
      spec = {
        data: { values },
        mark: { type: "bar" },
        encoding: {
          y: { field: "element", type: "nominal", sort: "-x", title: "Monitored Element" },
          x: { field: "count", type: "quantitative", title: "State Changes" },
          color: { field: "element", type: "nominal", legend: null },
          tooltip: [
            { field: "element", type: "nominal", title: "Element" },
            { field: "count", type: "quantitative", title: "Changes" },
          ],
        },
      };
    } else {
      const values = filtered.filter((t) => t.numericValue !== null && t.numericValue !== undefined);
      const isStep = mark === "step";
      const isPoint = mark === "point";
      spec = {
        data: { values },
        mark: isPoint
          ? { type: "point", filled: true, size: 75 }
          : { type: "line", interpolate: isStep ? "step-after" : "linear", point: true, strokeWidth: 2 },
        encoding: {
          x: { field: "time", type: "temporal", title: "Timestamp" },
          y: { field: "numericValue", type: "quantitative", title: "Numeric / State Value" },
          color: { field: "element", type: "nominal", title: "Element" },
          tooltip: [
            { field: "time", type: "temporal", title: "Time" },
            { field: "element", type: "nominal", title: "Element" },
            { field: "value", type: "nominal", title: "Transition" },
            { field: "numericValue", type: "quantitative", title: "Value" },
          ],
        },
      };
    }
    return {
      spec,
      emptyMessage: "No monitored element state transitions recorded in this window yet.",
    };
  }

  async function renderVegaPlot(hostOrId, spec, options = {}) {
    const host = typeof hostOrId === "string" ? document.getElementById(hostOrId) : hostOrId;
    if (!host) return;
    const vals = spec && spec.data && Array.isArray(spec.data.values) ? spec.data.values : [];
    const targetHeight = Math.max(40, Number(options.height) || 260);
    if (vals.length === 0) {
      host.innerHTML = `<div style="display:flex;align-items:center;justify-content:center;min-height:${options.compact ? Math.min(targetHeight, 64) : targetHeight}px;color:var(--text-muted,#8b949e);font-size:12px;text-align:center;padding:${options.compact ? 6 : 16}px;">${escHtml(options.emptyMessage || "No data available.")}</div>`;
      return;
    }
    if (typeof global.vegaEmbed !== "function") {
      host.innerHTML = `<div style="padding:16px;color:var(--danger,#f85149);font-size:12px;">Vega-Lite library failed to load.</div>`;
      return;
    }
    const resolvedWidth = (typeof options.width === "number" && options.width > 0)
      ? Math.floor(options.width)
      : "container";
    const fullSpec = Object.assign({
      $schema: "https://vega.github.io/schema/vega-lite/v5.json",
      width: resolvedWidth,
      height: targetHeight,
      autosize: { type: "fit", contains: "padding" },
      config: resolveThemeConfig(options.theme || "ggplot2", options),
    }, spec);

    if (options.compactStacked && fullSpec.encoding) {
      const enc = Object.assign({}, fullSpec.encoding);
      if (enc.x && Object.prototype.hasOwnProperty.call(enc.x, "title")) {
        enc.x = Object.assign({}, enc.x, { title: null });
      }
      if (enc.y && Object.prototype.hasOwnProperty.call(enc.y, "title")) {
        enc.y = Object.assign({}, enc.y, { title: null });
      }
      if (targetHeight < 70 && enc.color) {
        enc.color = Object.assign({}, enc.color, { legend: null });
      }
      fullSpec.encoding = enc;
    }

    try {
      await global.vegaEmbed(host, fullSpec, {
        actions: options.actions !== undefined ? options.actions : { export: true, source: false, compiled: false, editor: false },
        renderer: "svg",
      });
      const svgEl = host.querySelector("svg");
      if (svgEl) {
        const rawW = parseFloat(svgEl.getAttribute("width"));
        const rawH = parseFloat(svgEl.getAttribute("height"));
        if (!svgEl.getAttribute("viewBox") && rawW > 0 && rawH > 0) {
          svgEl.setAttribute("viewBox", `0 0 ${rawW} ${rawH}`);
          svgEl.setAttribute("preserveAspectRatio", "xMidYMid meet");
        }
        const hostW = host.clientWidth || (host.parentElement ? host.parentElement.clientWidth : 0);
        if (options.compact && hostW > 0 && rawW > hostW) {
          svgEl.style.width = "100%";
          svgEl.style.height = "auto";
        } else {
          svgEl.style.maxWidth = "100%";
        }
      }
    } catch (err) {
      host.innerHTML = `<div style="padding:16px;color:var(--danger,#f85149);font-size:12px;">Chart error: ${escHtml(err.message)}</div>`;
    }
  }

  global.ForgeAnalyticsCharts = {
    resolveThemeConfig,
    buildAnalyticsSpec,
    renderVegaPlot,
  };
})(window);
