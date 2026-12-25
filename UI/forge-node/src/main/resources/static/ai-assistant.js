/**
 * Spark (UI/forge-node) AI Assistant Drawer & Provider Settings
 * Loaded automatically by /theme.js across authenticated Spark web pages.
 */
(function () {
  if (window.__fnWebAiInitialized) return;
  const path = String(window.location.pathname || "").toLowerCase();
  if (path === "/login" || path.endsWith("/login.html")) return;
  if (window.__fnDisableWebAi || window.__fnAndroidFetchPatched) return;
  window.__fnWebAiInitialized = true;

  const PROVIDERS = {
    GEMINI: { label: "Google Gemini", baseUrl: "https://generativelanguage.googleapis.com", model: "gemini-2.5-flash", needsKey: true },
    OPENAI: { label: "ChatGPT (OpenAI)", baseUrl: "https://api.openai.com/v1", model: "gpt-4o-mini", needsKey: true },
    GROK: { label: "Grok (xAI)", baseUrl: "https://api.x.ai/v1", model: "grok-3-mini", needsKey: true },
    ANTHROPIC: { label: "Claude (Anthropic)", baseUrl: "https://api.anthropic.com", model: "claude-sonnet-4-20250514", needsKey: true },
    LM_STUDIO: { label: "LM Studio / Local OpenAI", baseUrl: "http://host.docker.internal:1234/v1", model: "local-model", needsKey: false }
  };

  const ACCESS_MODES = {
    PRIVACY: { short: "🔒 Private", label: "🔒 Full Privacy (No System Access)", desc: "AI cannot inspect or touch Spark. Pure Q&A & offline help." },
    READ_ONLY: { short: "👁 Read-Only", label: "👁 Read-Only Diagnostics", desc: "AI can inspect Spark status, logs, scripts & AU, but cannot modify anything." },
    FULL_ADMIN: { short: "⚡ Admin", label: "⚡ Full Admin (Approval Required)", desc: "AI can run any Spark admin job after you approve each action." }
  };

  let aiConfig = { accessMode: "PRIVACY", activeProfileId: "", profiles: [], configured: false };
  let sessionId = "";
  let messages = []; // { role: 'user'|'assistant'|'error', text, steps?, approval?, approvalState? }
  let busy = false;
  let speakReplies = false;
  let speechRec = null;
  let listening = false;
  let editingProfileId = "";

  function getScopedCfg() {
    return window.__fnScopedAiConfig && window.__fnScopedAiConfig.slug ? window.__fnScopedAiConfig : null;
  }

  function isScopedMode() {
    return Boolean(getScopedCfg());
  }

  function aiEndpoint(suffix) {
    const sc = getScopedCfg();
    if (sc) return `/api/u/${encodeURIComponent(sc.slug)}/ai${suffix}`;
    return `/api/ai${suffix}`;
  }

  function aiHeaders(extra = {}) {
    const headers = Object.assign({}, extra);
    const sc = getScopedCfg();
    if (sc && typeof sc.authHeaders === "function") {
      Object.assign(headers, sc.authHeaders() || {});
    }
    return headers;
  }

  function injectStyles() {
    if (document.getElementById("fn-ai-assistant-styles")) return;
    const st = document.createElement("style");
    st.id = "fn-ai-assistant-styles";
    st.textContent = `
      .fn-ai-trigger-btn {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        padding: 6px 11px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--primary, #2f81f7);
        background: color-mix(in srgb, var(--primary, #2f81f7) 16%, var(--bg-panel, #161b22));
        color: var(--text-main, #e6edf3);
        font-size: 12px;
        font-weight: 600;
        cursor: pointer;
        white-space: nowrap;
        transition: background 0.15s, transform 0.1s;
      }
      .fn-ai-trigger-btn:hover {
        background: color-mix(in srgb, var(--primary, #2f81f7) 28%, var(--bg-panel, #161b22));
      }
      .fn-ai-trigger-btn.fixed-corner {
        position: fixed;
        top: 12px;
        right: 14px;
        z-index: 9500;
        box-shadow: 0 4px 16px rgba(0, 0, 0, 0.35);
      }
      .fn-ai-mode-pill {
        font-size: 10.5px;
        padding: 2px 6px;
        border-radius: 999px;
        background: var(--bg-app, #0d1117);
        border: 1px solid var(--border, #30363d);
        color: var(--text-muted, #8b949e);
        font-weight: 600;
      }
      .fn-ai-backdrop {
        position: fixed;
        inset: 0;
        background: rgba(0, 0, 0, 0.48);
        z-index: 9900;
        display: none;
      }
      .fn-ai-backdrop.open { display: block; }
      .fn-ai-drawer {
        position: fixed;
        top: 0;
        right: 0;
        height: 100vh;
        width: min(460px, 100vw);
        background: var(--bg-panel, #161b22);
        border-left: 1px solid var(--border, #30363d);
        box-shadow: -8px 0 32px rgba(0, 0, 0, 0.45);
        z-index: 9950;
        display: flex;
        flex-direction: column;
        transform: translateX(102%);
        transition: transform 0.2s ease;
        color: var(--text-main, #e6edf3);
        font-family: inherit;
      }
      .fn-ai-drawer.open { transform: translateX(0); }
      .fn-ai-head {
        display: flex;
        flex-direction: column;
        gap: 8px;
        padding: 12px 14px;
        border-bottom: 1px solid var(--border, #30363d);
        background: var(--bg-card, #1c2128);
      }
      .fn-ai-head-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
      }
      .fn-ai-title-wrap {
        display: flex;
        align-items: center;
        gap: 8px;
        min-width: 0;
      }
      .fn-ai-title {
        font-size: 14.5px;
        font-weight: 700;
        color: var(--text-main, #e6edf3);
      }
      .fn-ai-sub {
        font-size: 11px;
        color: var(--text-muted, #8b949e);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }
      .fn-ai-head-actions {
        display: flex;
        align-items: center;
        gap: 6px;
        flex-shrink: 0;
      }
      .fn-ai-icon-btn {
        border: 1px solid var(--border, #30363d);
        background: var(--bg-hover, #21262d);
        color: var(--text-main, #e6edf3);
        border-radius: var(--radius-sm, 6px);
        padding: 5px 8px;
        font-size: 12px;
        cursor: pointer;
        line-height: 1;
      }
      .fn-ai-icon-btn.active {
        background: var(--primary, #2f81f7);
        border-color: var(--primary, #2f81f7);
        color: #fff;
      }
      .fn-ai-access-bar {
        display: flex;
        align-items: center;
        gap: 8px;
      }
      .fn-ai-access-select {
        flex: 1;
        min-width: 0;
        padding: 5px 8px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--border, #30363d);
        background: var(--bg-input, #0d1117);
        color: var(--text-main, #e6edf3);
        font-size: 12px;
        font-weight: 600;
      }
      .fn-ai-feed {
        flex: 1;
        overflow-y: auto;
        padding: 14px;
        display: flex;
        flex-direction: column;
        gap: 10px;
        background: var(--bg-app, #0d1117);
      }
      .fn-ai-welcome {
        background: var(--bg-card, #1c2128);
        border: 1px solid var(--border, #30363d);
        border-radius: var(--radius-md, 10px);
        padding: 14px;
        display: flex;
        flex-direction: column;
        gap: 8px;
      }
      .fn-ai-welcome h4 { margin: 0; font-size: 14px; color: var(--text-main, #e6edf3); }
      .fn-ai-welcome p { margin: 0; font-size: 12px; color: var(--text-muted, #8b949e); line-height: 1.5; }
      .fn-ai-sug {
        text-align: left;
        padding: 7px 10px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--border, #30363d);
        background: var(--bg-input, #0d1117);
        color: var(--primary, #58a6ff);
        font-size: 12px;
        cursor: pointer;
      }
      .fn-ai-sug:hover { background: var(--bg-hover, #21262d); }
      .fn-ai-msg {
        max-width: 90%;
        padding: 10px 12px;
        border-radius: var(--radius-md, 10px);
        font-size: 13px;
        line-height: 1.5;
        word-break: break-word;
      }
      .fn-ai-msg.user {
        align-self: flex-end;
        background: var(--primary, #2f81f7);
        color: #fff;
      }
      .fn-ai-msg.assistant {
        align-self: flex-start;
        background: var(--bg-card, #1c2128);
        border: 1px solid var(--border, #30363d);
        color: var(--text-main, #e6edf3);
      }
      .fn-ai-msg.error {
        align-self: flex-start;
        background: rgba(248, 81, 73, 0.14);
        border: 1px solid var(--danger, #f85149);
        color: var(--danger, #f85149);
      }
      .fn-ai-msg pre {
        margin: 8px 0;
        padding: 8px 10px;
        border-radius: 6px;
        background: var(--bg-app, #0d1117);
        border: 1px solid var(--border, #30363d);
        overflow-x: auto;
        font-family: var(--font-mono, monospace);
        font-size: 11.5px;
      }
      .fn-ai-msg code {
        font-family: var(--font-mono, monospace);
        font-size: 12px;
        padding: 1px 4px;
        border-radius: 4px;
        background: rgba(110, 118, 129, 0.22);
      }
      .fn-ai-msg pre code { padding: 0; background: transparent; }
      .fn-ai-steps-details {
        margin-top: 8px;
        border-top: 1px dashed var(--border, #30363d);
        padding-top: 6px;
        font-size: 11.5px;
        color: var(--text-muted, #8b949e);
      }
      .fn-ai-steps-details summary {
        cursor: pointer;
        color: var(--cyan, #39c5cf);
        font-family: var(--font-mono, monospace);
        font-size: 11px;
      }
      .fn-ai-step-item {
        margin-top: 6px;
        padding: 6px 8px;
        border-radius: 6px;
        background: var(--bg-app, #0d1117);
        border: 1px solid var(--border, #30363d);
        font-family: var(--font-mono, monospace);
        font-size: 11px;
      }
      .fn-ai-approval-card {
        align-self: stretch;
        background: color-mix(in srgb, var(--warning, #d29922) 10%, var(--bg-card, #1c2128));
        border: 1px solid var(--warning, #d29922);
        border-radius: var(--radius-md, 10px);
        padding: 12px;
        display: flex;
        flex-direction: column;
        gap: 8px;
      }
      .fn-ai-approval-title {
        font-size: 13px;
        font-weight: 700;
        color: var(--warning, #d29922);
      }
      .fn-ai-approval-summary {
        font-size: 12px;
        font-family: var(--font-mono, monospace);
        color: var(--text-main, #e6edf3);
      }
      .fn-ai-approval-args {
        max-height: 180px;
        overflow: auto;
        margin: 0;
        padding: 8px;
        border-radius: 6px;
        background: var(--bg-app, #0d1117);
        border: 1px solid var(--border, #30363d);
        font-size: 11px;
        font-family: var(--font-mono, monospace);
        color: var(--text-muted, #8b949e);
      }
      .fn-ai-approval-btns {
        display: flex;
        gap: 8px;
        justify-content: flex-end;
      }
      .fn-ai-btn-approve {
        padding: 6px 12px;
        border-radius: var(--radius-sm, 6px);
        border: none;
        background: var(--success, #3fb950);
        color: #fff;
        font-size: 12px;
        font-weight: 700;
        cursor: pointer;
      }
      .fn-ai-btn-deny {
        padding: 6px 12px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--danger, #f85149);
        background: transparent;
        color: var(--danger, #f85149);
        font-size: 12px;
        font-weight: 700;
        cursor: pointer;
      }
      .fn-ai-composer {
        padding: 10px 12px;
        border-top: 1px solid var(--border, #30363d);
        background: var(--bg-panel, #161b22);
        display: flex;
        align-items: flex-end;
        gap: 8px;
      }
      .fn-ai-input {
        flex: 1;
        min-height: 38px;
        max-height: 120px;
        resize: vertical;
        padding: 8px 10px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--border, #30363d);
        background: var(--bg-input, #0d1117);
        color: var(--text-main, #e6edf3);
        font-size: 13px;
        font-family: inherit;
      }
      .fn-ai-send-btn {
        padding: 8px 14px;
        border-radius: var(--radius-sm, 6px);
        border: none;
        background: var(--primary, #2f81f7);
        color: #fff;
        font-size: 12.5px;
        font-weight: 700;
        cursor: pointer;
      }
      .fn-ai-send-btn:disabled { opacity: 0.55; cursor: not-allowed; }
      .fn-ai-modal-wrap {
        position: fixed;
        inset: 0;
        background: rgba(0, 0, 0, 0.62);
        z-index: 9980;
        display: none;
        align-items: center;
        justify-content: center;
        padding: 16px;
      }
      .fn-ai-modal-wrap.open { display: flex; }
      .fn-ai-modal {
        width: min(520px, 100%);
        max-height: 90vh;
        overflow-y: auto;
        background: var(--bg-panel, #161b22);
        border: 1px solid var(--border, #30363d);
        border-radius: var(--radius-md, 10px);
        padding: 16px;
        color: var(--text-main, #e6edf3);
        display: flex;
        flex-direction: column;
        gap: 10px;
      }
      .fn-ai-field-lbl {
        display: block;
        font-size: 11.5px;
        font-weight: 700;
        color: var(--text-muted, #8b949e);
        margin-bottom: 4px;
      }
      .fn-ai-field-inp {
        width: 100%;
        box-sizing: border-box;
        padding: 7px 10px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--border, #30363d);
        background: var(--bg-input, #0d1117);
        color: var(--text-main, #e6edf3);
        font-size: 12.5px;
      }
      .fn-ai-prof-row {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        padding: 7px 10px;
        border-radius: var(--radius-sm, 6px);
        border: 1px solid var(--border, #30363d);
        background: var(--bg-input, #0d1117);
        cursor: pointer;
        font-size: 12px;
      }
      .fn-ai-prof-row.active {
        border-color: var(--primary, #2f81f7);
        background: color-mix(in srgb, var(--primary, #2f81f7) 14%, var(--bg-input, #0d1117));
      }
    `;
    document.head.appendChild(st);
  }

  function escapeHtml(s) {
    return String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function formatRichText(text) {
    let html = escapeHtml(text || "");
    const codeBlocks = [];
    html = html.replace(/```([a-zA-Z0-9_-]*)\n?([\s\S]*?)```/g, (_, _lang, code) => {
      const idx = codeBlocks.length;
      codeBlocks.push(`<pre><code>${code.trim()}</code></pre>`);
      return `__FN_CODE_BLOCK_${idx}__`;
    });
    html = html.replace(/`([^`\n]+)`/g, "<code>$1</code>");
    html = html.replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>");
    html = html.replace(/\n/g, "<br/>");
    for (let i = 0; i < codeBlocks.length; i++) {
      html = html.replace(`__FN_CODE_BLOCK_${i}__`, codeBlocks[i]);
    }
    return html;
  }

  function createTriggerButton() {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.id = "btnOpenSparkAi";
    const inHeader = Boolean(document.querySelector(".hub-header"));
    const isStudio = path.includes("/script-editor") || path.includes("/mqtt-monitor") || Boolean(document.querySelector(".topbar-actions")) || inHeader;
    if (isStudio) {
      btn.className = inHeader
        ? "btn btn-sm btn-secondary btn-icon-action"
        : "btn btn-secondary btn-icon-action";
      btn.setAttribute("data-tooltip", "Spark AI Assistant");
      btn.setAttribute("aria-label", "Spark AI Assistant");
      btn.innerHTML = `<span data-fn-icon="assistant">✨</span>`;
    } else {
      btn.className = "fn-ai-trigger-btn";
      btn.title = "Open Spark AI Assistant";
      btn.innerHTML = `<span data-fn-icon="assistant">✨</span><span>AI Assistant</span><span class="fn-ai-mode-pill" id="fnAiTriggerModePill">🔒 Private</span>`;
    }
    btn.addEventListener("click", () => toggleDrawer(true));

    const bannerAiHost = document.getElementById("udBannerAiHost");
    if (bannerAiHost) {
      btn.className = "fn-ai-trigger-btn";
      bannerAiHost.innerHTML = "";
      bannerAiHost.appendChild(btn);
      return btn;
    }

    const topbarActions = document.querySelector(".topbar-actions");
    if (topbarActions) {
      topbarActions.appendChild(btn);
      return btn;
    }

    const logoutBtn = document.querySelector('.hub-header button[onclick*="logout"]');
    if (logoutBtn && logoutBtn.parentElement) {
      logoutBtn.parentElement.insertBefore(btn, logoutBtn);
      return btn;
    }

    btn.classList.add("fixed-corner");
    document.body.appendChild(btn);
    return btn;
  }

  function buildDrawerDom() {
    if (document.getElementById("fnAiDrawer")) return;

    const backdrop = document.createElement("div");
    backdrop.id = "fnAiBackdrop";
    backdrop.className = "fn-ai-backdrop";
    backdrop.addEventListener("click", () => toggleDrawer(false));

    const drawer = document.createElement("aside");
    drawer.id = "fnAiDrawer";
    drawer.className = "fn-ai-drawer";
    drawer.innerHTML = `
      <div class="fn-ai-head">
        <div class="fn-ai-head-row">
          <div class="fn-ai-title-wrap">
            <span style="font-size:18px;">✨</span>
            <div style="min-width:0;">
              <div class="fn-ai-title" id="fnAiMainTitle">Spark AI Assistant</div>
              <div class="fn-ai-sub" id="fnAiProviderSubtitle">Not configured</div>
            </div>
          </div>
          <div class="fn-ai-head-actions">
            <button type="button" class="fn-ai-icon-btn" id="fnAiTtsBtn" title="Toggle spoken replies">🔇</button>
            <button type="button" class="fn-ai-icon-btn" id="fnAiSettingsBtn" title="AI Provider & Privacy Settings">⚙</button>
            <button type="button" class="fn-ai-icon-btn" id="fnAiClearBtn" title="Clear chat">🗑</button>
            <button type="button" class="fn-ai-icon-btn" id="fnAiCloseBtn" title="Close">✕</button>
          </div>
        </div>
        <div class="fn-ai-access-bar">
          <select id="fnAiAccessModeSelect" class="fn-ai-access-select" title="Control whether AI can access Spark">
            <option value="PRIVACY">🔒 Full Privacy (No System Access)</option>
            <option value="READ_ONLY">👁 Read-Only Diagnostics</option>
            <option value="FULL_ADMIN">⚡ Full Admin (Approval Required)</option>
          </select>
          <div id="fnAiScopedBadge" class="fn-ai-access-select" style="display:none;cursor:default;">🔒 Scoped to This Dashboard</div>
        </div>
      </div>
      <div class="fn-ai-feed" id="fnAiFeed"></div>
      <div class="fn-ai-composer">
        <button type="button" class="fn-ai-icon-btn" id="fnAiMicBtn" title="Voice input" style="padding:9px 10px;display:none;">🎤</button>
        <textarea id="fnAiInput" class="fn-ai-input" rows="1" placeholder="Ask Spark AI… (Enter to send)"></textarea>
        <button type="button" id="fnAiSendBtn" class="fn-ai-send-btn">Send</button>
      </div>
    `;

    const modalWrap = document.createElement("div");
    modalWrap.id = "fnAiSettingsModal";
    modalWrap.className = "fn-ai-modal-wrap";
    modalWrap.innerHTML = `
      <div class="fn-ai-modal">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <strong style="font-size:15px;">Spark AI Provider &amp; Privacy Settings</strong>
          <button type="button" class="fn-ai-icon-btn" id="fnAiModalClose">✕</button>
        </div>
        <div id="fnAiSavedProfilesWrap" style="display:none;flex-direction:column;gap:6px;"></div>
        <div>
          <label class="fn-ai-field-lbl">Access &amp; Privacy Mode</label>
          <select id="fnAiCfgAccessMode" class="fn-ai-field-inp">
            <option value="PRIVACY">🔒 Full Privacy — AI cannot enter Spark at all</option>
            <option value="READ_ONLY">👁 Read-Only — AI can inspect status, scripts, logs &amp; AU</option>
            <option value="FULL_ADMIN">⚡ Full Admin — AI can perform all admin jobs (with your approval)</option>
          </select>
        </div>
        <div>
          <label class="fn-ai-field-lbl">AI Provider</label>
          <select id="fnAiCfgProvider" class="fn-ai-field-inp">
            <option value="GEMINI">Google Gemini</option>
            <option value="OPENAI">ChatGPT (OpenAI)</option>
            <option value="GROK">Grok (xAI)</option>
            <option value="ANTHROPIC">Claude (Anthropic)</option>
            <option value="LM_STUDIO">LM Studio / Local OpenAI-Compatible</option>
          </select>
        </div>
        <div>
          <label class="fn-ai-field-lbl">Configuration Name</label>
          <input type="text" id="fnAiCfgName" class="fn-ai-field-inp" placeholder="e.g. Home Gemini / LM Studio" />
        </div>
        <div>
          <label class="fn-ai-field-lbl">API Base URL</label>
          <input type="text" id="fnAiCfgUrl" class="fn-ai-field-inp" />
        </div>
        <div>
          <label class="fn-ai-field-lbl">API Key <span id="fnAiCfgKeyHint" style="font-weight:400;"></span></label>
          <div style="display:flex;gap:6px;">
            <input type="password" id="fnAiCfgKey" class="fn-ai-field-inp" placeholder="Paste API key (optional for LM Studio)" style="flex:1;" />
            <button type="button" class="fn-ai-icon-btn" id="fnAiToggleKeyVis">👁</button>
          </div>
        </div>
        <div>
          <label class="fn-ai-field-lbl">Model</label>
          <div style="display:flex;gap:6px;">
            <input type="text" id="fnAiCfgModel" class="fn-ai-field-inp" style="flex:1;" />
            <button type="button" class="fn-ai-send-btn" id="fnAiFetchModels" style="padding:7px 11px;">Fetch</button>
          </div>
          <select id="fnAiFetchedModelsSelect" class="fn-ai-field-inp" style="margin-top:6px;display:none;"></select>
        </div>
        <div id="fnAiCfgError" style="color:var(--danger,#f85149);font-size:12px;display:none;"></div>
        <div style="display:flex;justify-content:flex-end;gap:8px;margin-top:4px;">
          <button type="button" class="fn-ai-icon-btn" id="fnAiCfgSaveNew" style="padding:8px 12px;display:none;">Save as New</button>
          <button type="button" class="fn-ai-send-btn" id="fnAiCfgSave">Save &amp; Apply</button>
        </div>
      </div>
    `;

    document.body.appendChild(backdrop);
    document.body.appendChild(drawer);
    document.body.appendChild(modalWrap);

    document.getElementById("fnAiCloseBtn").addEventListener("click", () => toggleDrawer(false));
    document.getElementById("fnAiSettingsBtn").addEventListener("click", openSettingsModal);
    document.getElementById("fnAiModalClose").addEventListener("click", () => modalWrap.classList.remove("open"));
    document.getElementById("fnAiClearBtn").addEventListener("click", clearChatSession);
    document.getElementById("fnAiSendBtn").addEventListener("click", handleSend);

    const ttsBtn = document.getElementById("fnAiTtsBtn");
    if (!("speechSynthesis" in window)) {
      ttsBtn.style.display = "none";
    } else {
      ttsBtn.addEventListener("click", () => {
        speakReplies = !speakReplies;
        ttsBtn.textContent = speakReplies ? "🔊" : "🔇";
        ttsBtn.classList.toggle("active", speakReplies);
        if (!speakReplies) window.speechSynthesis.cancel();
      });
    }

    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    const micBtn = document.getElementById("fnAiMicBtn");
    if (SpeechRec) {
      micBtn.style.display = "inline-flex";
      micBtn.addEventListener("click", () => toggleVoiceInput(SpeechRec));
    }

    const inp = document.getElementById("fnAiInput");
    inp.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        handleSend();
      }
    });

    document.getElementById("fnAiAccessModeSelect").addEventListener("change", async (e) => {
      const nextMode = e.target.value;
      await saveAccessMode(nextMode);
    });

    const selProv = document.getElementById("fnAiCfgProvider");
    selProv.addEventListener("change", () => {
      const pInfo = PROVIDERS[selProv.value] || PROVIDERS.GEMINI;
      document.getElementById("fnAiCfgUrl").value = pInfo.baseUrl;
      document.getElementById("fnAiCfgModel").value = pInfo.model;
      if (!editingProfileId) {
        document.getElementById("fnAiCfgName").value = pInfo.label;
      }
      document.getElementById("fnAiFetchedModelsSelect").style.display = "none";
    });

    document.getElementById("fnAiToggleKeyVis").addEventListener("click", () => {
      const kInp = document.getElementById("fnAiCfgKey");
      kInp.type = kInp.type === "password" ? "text" : "password";
    });

    document.getElementById("fnAiFetchModels").addEventListener("click", fetchProviderModels);
    document.getElementById("fnAiCfgSave").addEventListener("click", () => saveProviderSettings(false));
    document.getElementById("fnAiCfgSaveNew").addEventListener("click", () => saveProviderSettings(true));
  }

  function toggleDrawer(open) {
    const d = document.getElementById("fnAiDrawer");
    const b = document.getElementById("fnAiBackdrop");
    if (!d || !b) return;
    d.classList.toggle("open", open);
    b.classList.toggle("open", open);
    if (open) {
      loadConfigFromServer();
      setTimeout(() => document.getElementById("fnAiInput")?.focus(), 120);
    }
  }

  async function loadConfigFromServer() {
    try {
      const endpoint = isScopedMode() ? aiEndpoint("/status") : "/api/ai/config";
      const res = await fetch(endpoint, { headers: aiHeaders(), cache: "no-store" });
      if (!res.ok) return;
      const data = await res.json();
      if (data && data.ok) {
        aiConfig = data;
        updateHeaderUi();
        renderMessages();
      }
    } catch (_) {}
  }

  function getActiveProfile() {
    if (isScopedMode()) {
      return aiConfig.configured ? { provider: aiConfig.provider, providerDisplay: aiConfig.providerDisplay, model: aiConfig.model } : null;
    }
    if (!aiConfig.profiles || aiConfig.profiles.length === 0) return null;
    return aiConfig.profiles.find((p) => p.id === aiConfig.activeProfileId) || aiConfig.profiles[0];
  }

  function updateHeaderUi() {
    const scoped = isScopedMode();
    const settingsBtn = document.getElementById("fnAiSettingsBtn");
    const sel = document.getElementById("fnAiAccessModeSelect");
    const scopedBadge = document.getElementById("fnAiScopedBadge");
    const titleEl = document.getElementById("fnAiMainTitle");
    if (settingsBtn) settingsBtn.style.display = scoped ? "none" : "";
    if (sel) sel.style.display = scoped ? "none" : "";
    if (scopedBadge) scopedBadge.style.display = scoped ? "block" : "none";
    if (titleEl) titleEl.textContent = scoped ? "Dashboard AI Assistant" : "Spark AI Assistant";

    const modeInfo = ACCESS_MODES[aiConfig.accessMode] || ACCESS_MODES.PRIVACY;
    const scopedShort = aiConfig.accessMode === "PRIVACY"
      ? "🔒 Private"
      : (aiConfig.allowControl ? "🎛️ Scoped AI" : "👁 Scoped Read-Only");
    const pill = document.getElementById("fnAiTriggerModePill");
    if (pill) pill.textContent = scoped ? scopedShort : modeInfo.short;
    const triggerBtn = document.getElementById("btnOpenSparkAi");
    if (triggerBtn && triggerBtn.hasAttribute("data-tooltip")) {
      triggerBtn.setAttribute("data-tooltip", scoped ? `Dashboard AI (${scopedShort})` : `Spark AI Assistant (${modeInfo.short.replace(/^[^\w]+/, "").trim()})`);
    }
    if (sel && !scoped) sel.value = aiConfig.accessMode || "PRIVACY";
    if (scopedBadge && scoped) {
      const slug = getScopedCfg()?.slug || "";
      const modeDesc = aiConfig.accessMode === "PRIVACY"
        ? "🔒 Private Mode (No Dashboard Data)"
        : (aiConfig.allowControl
            ? `🎛️ Scoped to /u/${slug} (Controls Require Approval)`
            : `👁 Scoped Read-Only (/u/${slug})`);
      scopedBadge.textContent = modeDesc;
    }

    const sub = document.getElementById("fnAiProviderSubtitle");
    const active = getActiveProfile();
    if (sub) {
      if (scoped) {
        sub.textContent = active && aiConfig.configured
          ? `${active.providerDisplay || active.provider || "AI"} · ${active.model || ""}`
          : "Not configured by administrator";
      } else {
        sub.textContent = active && aiConfig.configured
          ? `${active.providerDisplay || active.provider} · ${active.model}`
          : "Not configured — click ⚙";
      }
    }
  }

  function renderMessages() {
    const feed = document.getElementById("fnAiFeed");
    if (!feed) return;
    feed.innerHTML = "";

    if (messages.length === 0) {
      const scoped = isScopedMode();
      const modeInfo = ACCESS_MODES[aiConfig.accessMode] || ACCESS_MODES.PRIVACY;
      const active = getActiveProfile();
      const welcome = document.createElement("div");
      welcome.className = "fn-ai-welcome";
      let heading = modeInfo.label;
      let desc = modeInfo.desc;
      let suggestions;
      if (scoped) {
        const slug = getScopedCfg()?.slug || "";
        const tools = Array.isArray(aiConfig.availableTools) ? aiConfig.availableTools : [];
        if (aiConfig.accessMode === "PRIVACY") {
          heading = `🔒 Scoped Dashboard AI (/u/${slug}) — Private`;
          desc = "Spark AI is currently in Full Privacy mode and cannot read widgets or live states.";
          suggestions = [
            "What can this dashboard show me?",
            "How do switches and sensors work in Forge Node?"
          ];
        } else {
          heading = aiConfig.allowControl
            ? `🎛️ Scoped Dashboard AI (/u/${slug})`
            : `👁 Read-Only Dashboard AI (/u/${slug})`;
          desc = aiConfig.allowControl
            ? "Limited strictly to the widgets on THIS User Dashboard. Cannot access Spark scripts, services, or other nodes. Control actions require your approval."
            : "Limited strictly to reading the widgets shown on THIS User Dashboard.";
          suggestions = ["Summarize what widgets are on this dashboard and their current state"];
          if (tools.includes("ud_read_delegate_widgets") || tools.includes("ud_read_viz2d_widgets")) {
            suggestions.push("Check the current status of controls and readings shown here");
          }
          if (tools.includes("ud_read_analytics") || tools.includes("ud_read_analytics_table")) {
            suggestions.push("Summarize recent events and changes shown on this dashboard");
          }
        }
      } else {
        suggestions = aiConfig.accessMode === "PRIVACY"
          ? [
              "Explain how a [DELEGATE] node works in .fn scripts",
              "Write an example valCondition + timeLim script for hallway lights",
              "What is the difference between programmable and force variables?"
            ]
          : [
              "Check Spark service status (AAU, AU, MQTT, Bridge)",
              "Show me the active .fn script and explain what each node does",
              "Inspect recent AAU logs for any errors"
            ];
      }
      welcome.innerHTML = `
        <h4>${escapeHtml(heading)}</h4>
        <p>${escapeHtml(desc)}</p>
        ${(!active || !aiConfig.configured)
          ? (scoped
              ? `<div style="font-size:12px;color:var(--text-muted,#8b949e);">Ask your Spark administrator to configure an AI provider.</div>`
              : `<button type="button" class="fn-ai-send-btn" id="fnAiQuickConfigBtn" style="align-self:flex-start;">Configure AI Provider ⚙</button>`)
          : ""}
      `;
      if (active && aiConfig.configured) {
        for (const s of suggestions) {
          const btn = document.createElement("button");
          btn.type = "button";
          btn.className = "fn-ai-sug";
          btn.textContent = "→ " + s;
          btn.addEventListener("click", () => {
            document.getElementById("fnAiInput").value = s;
            handleSend();
          });
          welcome.appendChild(btn);
        }
      }
      feed.appendChild(welcome);
      if (!scoped) {
        document.getElementById("fnAiQuickConfigBtn")?.addEventListener("click", openSettingsModal);
      }
      return;
    }

    for (const msg of messages) {
      if (msg.role === "approval") {
        const card = document.createElement("div");
        card.className = "fn-ai-approval-card";
        const ap = msg.approval;
        card.innerHTML = `
          <div class="fn-ai-approval-title">⚠ Approval Required: ${escapeHtml(ap.title)}</div>
          <div class="fn-ai-approval-summary">${escapeHtml(ap.summary)}</div>
          <pre class="fn-ai-approval-args">${escapeHtml(JSON.stringify(ap.args || {}, null, 2))}</pre>
        `;
        if (msg.approvalState === "pending") {
          const btns = document.createElement("div");
          btns.className = "fn-ai-approval-btns";
          const btnDeny = document.createElement("button");
          btnDeny.type = "button";
          btnDeny.className = "fn-ai-btn-deny";
          btnDeny.textContent = "Deny";
          btnDeny.disabled = busy;
          btnDeny.addEventListener("click", () => resolveApproval(msg, false));

          const btnAllow = document.createElement("button");
          btnAllow.type = "button";
          btnAllow.className = "fn-ai-btn-approve";
          btnAllow.textContent = "Approve & Execute";
          btnAllow.disabled = busy;
          btnAllow.addEventListener("click", () => resolveApproval(msg, true));

          btns.appendChild(btnDeny);
          btns.appendChild(btnAllow);
          card.appendChild(btns);
        } else {
          const badge = document.createElement("div");
          badge.style.fontSize = "11.5px";
          badge.style.fontWeight = "700";
          badge.style.color = msg.approvalState === "approved" ? "var(--success,#3fb950)" : "var(--danger,#f85149)";
          badge.textContent = msg.approvalState === "approved" ? "✓ Approved & executed" : "✕ Denied by user";
          card.appendChild(badge);
        }
        feed.appendChild(card);
        continue;
      }

      const div = document.createElement("div");
      div.className = `fn-ai-msg ${msg.role}`;
      div.innerHTML = msg.role === "user" ? escapeHtml(msg.text).replace(/\n/g, "<br/>") : formatRichText(msg.text);

      if (msg.steps && msg.steps.length > 0) {
        const det = document.createElement("details");
        det.className = "fn-ai-steps-details";
        det.innerHTML = `<summary>⚙ ${msg.steps.length} ${isScopedMode() ? "Dashboard" : "Spark"} tool step(s)</summary>`;
        for (const st of msg.steps) {
          const stEl = document.createElement("div");
          stEl.className = "fn-ai-step-item";
          stEl.textContent = `${st.allowed ? "✓" : "✕"} ${st.summary}\n${String(st.output || "").slice(0, 600)}`;
          det.appendChild(stEl);
        }
        div.appendChild(det);
      }
      feed.appendChild(div);
    }

    if (busy) {
      const thinking = document.createElement("div");
      thinking.className = "fn-ai-msg assistant";
      thinking.style.color = "var(--text-muted,#8b949e)";
      thinking.textContent = "Thinking…";
      feed.appendChild(thinking);
    }

    feed.scrollTop = feed.scrollHeight;
  }

  async function saveAccessMode(mode) {
    if (isScopedMode()) return;
    try {
      const res = await fetch("/api/ai/config", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ accessMode: mode })
      });
      const data = await res.json();
      if (res.ok && data.ok) {
        aiConfig = data;
        sessionId = "";
        updateHeaderUi();
        renderMessages();
      }
    } catch (_) {}
  }

  async function handleSend() {
    if (busy) return;
    const inp = document.getElementById("fnAiInput");
    const text = (inp.value || "").trim();
    if (!text) return;

    if (!aiConfig.configured) {
      if (isScopedMode()) {
        messages.push({ role: "error", text: "AI Assistant has not been configured by the Spark administrator yet." });
        renderMessages();
      } else {
        openSettingsModal();
      }
      return;
    }

    inp.value = "";
    messages.push({ role: "user", text });
    busy = true;
    document.getElementById("fnAiSendBtn").disabled = true;
    renderMessages();

    try {
      const res = await fetch(aiEndpoint("/chat"), {
        method: "POST",
        headers: aiHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({
          sessionId,
          message: text,
          pageContext: `${document.title} (${window.location.pathname})`
        })
      });
      const data = await res.json();
      handleAgentResponse(res.ok, data);
    } catch (err) {
      messages.push({ role: "error", text: err.message || "Network error" });
    } finally {
      busy = false;
      document.getElementById("fnAiSendBtn").disabled = false;
      renderMessages();
    }
  }

  async function resolveApproval(msgObj, approved) {
    if (busy) return;
    msgObj.approvalState = approved ? "approved" : "denied";
    busy = true;
    document.getElementById("fnAiSendBtn").disabled = true;
    renderMessages();

    try {
      const res = await fetch(aiEndpoint("/approve"), {
        method: "POST",
        headers: aiHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({
          sessionId,
          approvalId: msgObj.approval.approvalId,
          approved
        })
      });
      const data = await res.json();
      handleAgentResponse(res.ok, data);
    } catch (err) {
      messages.push({ role: "error", text: err.message || "Approval request failed" });
    } finally {
      busy = false;
      document.getElementById("fnAiSendBtn").disabled = false;
      renderMessages();
    }
  }

  function handleAgentResponse(ok, data) {
    if (!ok || !data || !data.ok) {
      messages.push({ role: "error", text: (data && data.error) ? data.error : "AI request failed" });
      return;
    }
    if (data.sessionId) sessionId = data.sessionId;
    if (data.status === "approval_required" && data.approval) {
      if (data.steps && data.steps.length > 0) {
        messages.push({ role: "assistant", text: "Completed read checks. Waiting for your approval to proceed:", steps: data.steps });
      }
      messages.push({ role: "approval", approval: data.approval, approvalState: "pending" });
      return;
    }
    const reply = data.reply || "(No response)";
    messages.push({ role: "assistant", text: reply, steps: data.steps || [] });
    if (speakReplies && "speechSynthesis" in window) {
      window.speechSynthesis.cancel();
      window.speechSynthesis.speak(new SpeechSynthesisUtterance(reply));
    }
  }

  async function clearChatSession() {
    if (busy) return;
    if (sessionId) {
      fetch(aiEndpoint("/session/clear"), {
        method: "POST",
        headers: aiHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({ sessionId })
      }).catch(() => {});
    }
    sessionId = "";
    messages = [];
    if ("speechSynthesis" in window) window.speechSynthesis.cancel();
    renderMessages();
  }

  function toggleVoiceInput(SpeechRec) {
    const micBtn = document.getElementById("fnAiMicBtn");
    if (listening && speechRec) {
      speechRec.stop();
      listening = false;
      micBtn.classList.remove("active");
      return;
    }
    try {
      speechRec = new SpeechRec();
      speechRec.lang = navigator.language || "en-US";
      speechRec.interimResults = false;
      speechRec.onstart = () => {
        listening = true;
        micBtn.classList.add("active");
      };
      speechRec.onend = () => {
        listening = false;
        micBtn.classList.remove("active");
      };
      speechRec.onerror = () => {
        listening = false;
        micBtn.classList.remove("active");
      };
      speechRec.onresult = (evt) => {
        const transcript = evt.results?.[0]?.[0]?.transcript?.trim();
        if (transcript) {
          document.getElementById("fnAiInput").value = transcript;
          handleSend();
        }
      };
      speechRec.start();
    } catch (_) {
      listening = false;
      micBtn.classList.remove("active");
    }
  }

  function openSettingsModal() {
    const modal = document.getElementById("fnAiSettingsModal");
    const errEl = document.getElementById("fnAiCfgError");
    errEl.style.display = "none";
    document.getElementById("fnAiFetchedModelsSelect").style.display = "none";
    document.getElementById("fnAiCfgAccessMode").value = aiConfig.accessMode || "PRIVACY";

    const active = getActiveProfile();
    fillSettingsForm(active);
    renderSavedProfilesInModal();
    modal.classList.add("open");
  }

  function fillSettingsForm(prof) {
    if (prof) {
      editingProfileId = prof.id;
      document.getElementById("fnAiCfgProvider").value = prof.provider || "GEMINI";
      document.getElementById("fnAiCfgName").value = prof.name || "";
      document.getElementById("fnAiCfgUrl").value = prof.baseUrl || "";
      document.getElementById("fnAiCfgModel").value = prof.model || "";
      document.getElementById("fnAiCfgKey").value = "";
      document.getElementById("fnAiCfgKeyHint").textContent = prof.hasApiKey
        ? `(saved: ${prof.apiKeyMasked}; leave blank to keep)`
        : "(optional for LM Studio)";
      document.getElementById("fnAiCfgSaveNew").style.display = "inline-block";
    } else {
      editingProfileId = "";
      const pInfo = PROVIDERS.GEMINI;
      document.getElementById("fnAiCfgProvider").value = "GEMINI";
      document.getElementById("fnAiCfgName").value = pInfo.label;
      document.getElementById("fnAiCfgUrl").value = pInfo.baseUrl;
      document.getElementById("fnAiCfgModel").value = pInfo.model;
      document.getElementById("fnAiCfgKey").value = "";
      document.getElementById("fnAiCfgKeyHint").textContent = "";
      document.getElementById("fnAiCfgSaveNew").style.display = "none";
    }
  }

  function renderSavedProfilesInModal() {
    const wrap = document.getElementById("fnAiSavedProfilesWrap");
    wrap.innerHTML = "";
    if (!aiConfig.profiles || aiConfig.profiles.length === 0) {
      wrap.style.display = "none";
      return;
    }
    wrap.style.display = "flex";
    const lbl = document.createElement("label");
    lbl.className = "fn-ai-field-lbl";
    lbl.textContent = "Saved AI Configurations (click to load)";
    wrap.appendChild(lbl);

    for (const p of aiConfig.profiles) {
      const row = document.createElement("div");
      row.className = "fn-ai-prof-row" + (p.id === aiConfig.activeProfileId ? " active" : "");
      const txt = document.createElement("span");
      txt.textContent = `${p.id === aiConfig.activeProfileId ? "★ " : ""}${p.name} (${p.model})`;
      row.appendChild(txt);

      const del = document.createElement("button");
      del.type = "button";
      del.className = "fn-ai-icon-btn";
      del.textContent = "✕";
      del.style.color = "var(--danger,#f85149)";
      del.addEventListener("click", async (e) => {
        e.stopPropagation();
        const res = await fetch("/api/ai/config", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ deleteProfileId: p.id })
        });
        const data = await res.json();
        if (res.ok && data.ok) {
          aiConfig = data;
          fillSettingsForm(getActiveProfile());
          renderSavedProfilesInModal();
          updateHeaderUi();
          renderMessages();
        }
      });
      row.appendChild(del);

      row.addEventListener("click", async () => {
        const res = await fetch("/api/ai/config", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ selectProfileId: p.id })
        });
        const data = await res.json();
        if (res.ok && data.ok) {
          aiConfig = data;
          fillSettingsForm(getActiveProfile());
          renderSavedProfilesInModal();
          updateHeaderUi();
          renderMessages();
        }
      });
      wrap.appendChild(row);
    }
  }

  async function fetchProviderModels() {
    const btn = document.getElementById("fnAiFetchModels");
    const errEl = document.getElementById("fnAiCfgError");
    const sel = document.getElementById("fnAiFetchedModelsSelect");
    errEl.style.display = "none";
    btn.disabled = true;
    btn.textContent = "…";
    try {
      const res = await fetch("/api/ai/models", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          provider: document.getElementById("fnAiCfgProvider").value,
          baseUrl: document.getElementById("fnAiCfgUrl").value.trim(),
          apiKey: document.getElementById("fnAiCfgKey").value.trim(),
          profileId: editingProfileId
        })
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to fetch models");
      }
      const models = data.models || [];
      if (models.length === 0) {
        throw new Error("No models returned by endpoint");
      }
      sel.innerHTML = models.map((m) => `<option value="${escapeHtml(m)}">${escapeHtml(m)}</option>`).join("");
      sel.style.display = "block";
      sel.onchange = () => {
        document.getElementById("fnAiCfgModel").value = sel.value;
      };
      if (!document.getElementById("fnAiCfgModel").value.trim()) {
        document.getElementById("fnAiCfgModel").value = models[0];
      }
    } catch (err) {
      errEl.textContent = err.message || "Failed to fetch models";
      errEl.style.display = "block";
    } finally {
      btn.disabled = false;
      btn.textContent = "Fetch";
    }
  }

  async function saveProviderSettings(asNew) {
    const errEl = document.getElementById("fnAiCfgError");
    errEl.style.display = "none";
    const accessMode = document.getElementById("fnAiCfgAccessMode").value;
    const provider = document.getElementById("fnAiCfgProvider").value;
    const name = document.getElementById("fnAiCfgName").value.trim();
    const baseUrl = document.getElementById("fnAiCfgUrl").value.trim();
    const apiKey = document.getElementById("fnAiCfgKey").value.trim();
    const model = document.getElementById("fnAiCfgModel").value.trim();

    try {
      const res = await fetch("/api/ai/config", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          accessMode,
          saveProfile: {
            id: asNew ? "" : editingProfileId,
            provider,
            name,
            baseUrl,
            apiKey,
            model
          }
        })
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to save AI configuration");
      }
      aiConfig = data;
      document.getElementById("fnAiSettingsModal").classList.remove("open");
      updateHeaderUi();
      renderMessages();
    } catch (err) {
      errEl.textContent = err.message || "Save error";
      errEl.style.display = "block";
    }
  }

  function init() {
    if (window.__fnDisableWebAi || window.__fnAndroidFetchPatched) return;
    injectStyles();
    createTriggerButton();
    buildDrawerDom();
    window.__fnRefreshScopedAiStatus = () => {
      sessionId = "";
      messages = [];
      loadConfigFromServer();
    };
    loadConfigFromServer();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => setTimeout(init, 60));
  } else {
    setTimeout(init, 60);
  }
})();
