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
    if (key === "cyber_glass" || isDarkDash || key === "dark") {
      return {
        background: "transparent",
        view: { fill: "rgba(6, 12, 26, 0.56)", stroke: "rgba(56, 189, 248, 0.28)", strokeWidth: 1 },
        title: { color: "#f1f5f9", fontSize: 13, fontWeight: 700 },
        axis: {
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
        },
        legend: {
          labelColor: "#cbd5e1",
          titleColor: "#f1f5f9",
          labelFontSize: 11,
          symbolSize: 64,
        },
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
        view: { fill: "#f2f6fc", stroke: "#d9e3f0", strokeWidth: 1 },
        title: { color: "#151b26", fontSize: 13, fontWeight: 700 },
        axis: {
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
        },
        legend: {
          labelColor: "#334155",
          titleColor: "#151b26",
          labelFontSize: 11,
          symbolSize: 60,
        },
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
    const xLbl = String(cfg.xAxisTitle || "").trim();
    const yLbl = String(cfg.yAxisTitle || "").trim();
    if (res && res.spec && res.spec.encoding) {
      if (xLbl && res.spec.encoding.x) {
        res.spec.encoding.x = Object.assign({}, res.spec.encoding.x, { title: xLbl });
      }
      if (yLbl && res.spec.encoding.y) {
        res.spec.encoding.y = Object.assign({}, res.spec.encoding.y, { title: yLbl });
      }
    }
    return res;
  }

  function _buildRawAnalyticsSpec(analyticsData, cfg = {}) {
    const d = analyticsData || {};
    const trackMode = String(cfg.trackMode || "").toLowerCase();

    if (trackMode) {
      const mark = String(cfg.chartType || (trackMode === "element" ? "step" : "bar"));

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

        if (mark === "donut" || mark === "pie") {
          const valMap = new Map();
          filtered.forEach((t) => {
            const label = isSingleElem ? (t.newValue || "(empty)") : `${t.element}: ${t.newValue || "(empty)"}`;
            valMap.set(label, (valMap.get(label) || 0) + 1);
          });
          const values = Array.from(valMap.entries())
            .sort((a, b) => b[1] - a[1])
            .slice(0, 15)
            .map(([label, count]) => ({ label, count }));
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
          const cntMap = new Map();
          filtered.forEach((t) => {
            cntMap.set(t.element, (cntMap.get(t.element) || 0) + 1);
          });
          const values = Array.from(cntMap.entries())
            .sort((a, b) => b[1] - a[1])
            .slice(0, 15)
            .map(([element, count]) => ({ element, count }));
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
            : mark === "line" || mark === "step"
            ? { type: "line", interpolate: mark === "step" ? "step-after" : "linear", point: true, strokeWidth: 2.2 }
            : mark === "point"
            ? { type: "point", filled: true, size: 75 }
            : { type: "bar" },
          encoding: {
            x: { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time", axis: mark === "bar" ? { labelAngle: -30 } : undefined },
            y: { field: "count", type: "quantitative", title: "Events" },
            color: { field: "group", type: "nominal", title: "Event Type" },
            tooltip: [
              { field: "time", type: mark === "bar" ? "ordinal" : "temporal", title: "Time" },
              { field: "group", type: "nominal", title: "Event Type" },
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
    if (vals.length === 0) {
      host.innerHTML = `<div style="display:flex;align-items:center;justify-content:center;min-height:${Number(options.height) || 240}px;color:var(--text-muted,#8b949e);font-size:12px;text-align:center;padding:16px;">${escHtml(options.emptyMessage || "No data available.")}</div>`;
      return;
    }
    if (typeof global.vegaEmbed !== "function") {
      host.innerHTML = `<div style="padding:16px;color:var(--danger,#f85149);font-size:12px;">Vega-Lite library failed to load.</div>`;
      return;
    }
    const fullSpec = Object.assign({
      $schema: "https://vega.github.io/schema/vega-lite/v5.json",
      width: "container",
      height: Number(options.height) || 260,
      autosize: { type: "fit", contains: "padding" },
      config: resolveThemeConfig(options.theme || "ggplot2", options),
    }, spec);

    try {
      await global.vegaEmbed(host, fullSpec, {
        actions: options.actions !== undefined ? options.actions : { export: true, source: false, compiled: false, editor: false },
        renderer: "svg",
      });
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
