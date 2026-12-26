/**
 * Forge Node Static Website Interactive Effects
 * 1. Scroll-triggered cascading animations for images 1..4 and paired text paragraphs
 * 2. Automated & interactive side-by-side interchanging animation for Modular & Monolithic architectures
 * 3. Diagram lightbox viewer
 */

document.addEventListener('DOMContentLoaded', () => {
  /* ========================================================================
     1. Cascading Scroll Reveal Observer
     ======================================================================== */
  const revealElements = document.querySelectorAll('.reveal-item, .reveal-left, .reveal-right');

  if ('IntersectionObserver' in window) {
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
          }
        });
      },
      {
        threshold: 0.14,
        rootMargin: '0px 0px -40px 0px',
      }
    );

    revealElements.forEach((el) => observer.observe(el));
  } else {
    revealElements.forEach((el) => el.classList.add('is-visible'));
  }

  /* ========================================================================
     2. Modular & Monolithic Architecture Interchanging Animation
     ======================================================================== */
  const archStage = document.getElementById('archStage');
  const swapArchBtn = document.getElementById('swapArchBtn');
  const toggleAutoSwapBtn = document.getElementById('toggleAutoSwapBtn');
  const autoSwapDot = document.getElementById('autoSwapDot');
  const autoSwapLabel = document.getElementById('autoSwapLabel');
  const archCycleBar = document.getElementById('archCycleBar');
  const badgeModular = document.getElementById('badgeModular');
  const badgeMonolithic = document.getElementById('badgeMonolithic');

  const SWAP_INTERVAL_MS = 4800;
  const TICK_MS = 60;
  let elapsedMs = 0;
  let autoSwapEnabled = true;
  let isHoverPaused = false;

  function performInterchange() {
    if (!archStage) return;
    const currentState = archStage.getAttribute('data-state');
    const nextState = currentState === 'modular-left' ? 'monolithic-left' : 'modular-left';
    archStage.setAttribute('data-state', nextState);

    if (badgeModular && badgeMonolithic) {
      if (nextState === 'modular-left') {
        badgeModular.textContent = 'Spotlight View';
        badgeMonolithic.textContent = 'Companion View';
      } else {
        badgeModular.textContent = 'Companion View';
        badgeMonolithic.textContent = 'Spotlight View';
      }
    }
    elapsedMs = 0;
    if (archCycleBar) {
      archCycleBar.style.width = '0%';
    }
  }

  setInterval(() => {
    if (!autoSwapEnabled || isHoverPaused) return;
    elapsedMs += TICK_MS;
    const pct = Math.min(100, (elapsedMs / SWAP_INTERVAL_MS) * 100);
    if (archCycleBar) {
      archCycleBar.style.width = `${pct}%`;
    }
    if (elapsedMs >= SWAP_INTERVAL_MS) {
      performInterchange();
    }
  }, TICK_MS);

  if (swapArchBtn) {
    swapArchBtn.addEventListener('click', () => {
      performInterchange();
    });
  }

  if (toggleAutoSwapBtn) {
    toggleAutoSwapBtn.addEventListener('click', () => {
      autoSwapEnabled = !autoSwapEnabled;
      toggleAutoSwapBtn.setAttribute('aria-pressed', String(autoSwapEnabled));
      if (autoSwapDot) {
        autoSwapDot.classList.toggle('paused', !autoSwapEnabled);
      }
      if (autoSwapLabel) {
        autoSwapLabel.textContent = autoSwapEnabled
          ? 'Auto-Interchange: ON'
          : 'Auto-Interchange: PAUSED';
      }
    });
  }

  if (archStage) {
    archStage.addEventListener('mouseenter', () => {
      isHoverPaused = true;
    });
    archStage.addEventListener('mouseleave', () => {
      isHoverPaused = false;
    });
  }

  /* ========================================================================
     3. Lightbox Modal for Expanding Architecture Diagrams
     ======================================================================== */
  const lightbox = document.getElementById('archLightbox');
  const lightboxImg = document.getElementById('lightboxImg');
  const lightboxTitle = document.getElementById('lightboxTitle');
  const lightboxClose = document.getElementById('lightboxClose');
  const lightboxBackdrop = document.getElementById('lightboxBackdrop');

  function openLightbox(src, title) {
    if (!lightbox || !lightboxImg) return;
    lightboxImg.src = src;
    if (lightboxTitle) {
      lightboxTitle.textContent = title || 'Architecture Diagram';
    }
    lightbox.classList.add('open');
    lightbox.setAttribute('aria-hidden', 'false');
  }

  function closeLightbox() {
    if (!lightbox) return;
    lightbox.classList.remove('open');
    lightbox.setAttribute('aria-hidden', 'true');
  }

  document.querySelectorAll('.zoom-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      const src = btn.getAttribute('data-zoom-src');
      const title = btn.getAttribute('data-zoom-title');
      if (src) openLightbox(src, title);
    });
  });

  document.querySelectorAll('.arch-img-container').forEach((container) => {
    container.addEventListener('click', () => {
      const img = container.querySelector('img');
      if (img) {
        openLightbox(img.getAttribute('src'), img.getAttribute('alt'));
      }
    });
  });

  if (lightboxClose) lightboxClose.addEventListener('click', closeLightbox);
  if (lightboxBackdrop) lightboxBackdrop.addEventListener('click', closeLightbox);
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && lightbox && lightbox.classList.contains('open')) {
      closeLightbox();
    }
  });

  /* ========================================================================
     4. Load Settings from ./meta.conf & Setup Install / Tutorials Actions
     ======================================================================== */
  const githubLinkBtn = document.getElementById('githubLinkBtn');
  const githubUrlDisplay = document.getElementById('githubUrlDisplay');
  const dockerPullCommandText = document.getElementById('dockerPullCommandText');
  const copyDockerCmdBtn = document.getElementById('copyDockerCmdBtn');
  const copyBtnLabel = document.getElementById('copyBtnLabel');
  const copyStatus = document.getElementById('copyStatus');
  const downloadComposeBtn = document.getElementById('downloadComposeBtn');
  const copyComposeBtn = document.getElementById('copyComposeBtn');
  const copyComposeBtnLabel = document.getElementById('copyComposeBtnLabel');
  const tutorialsLinkBtn = document.getElementById('tutorialsLinkBtn');

  const FALLBACK_DOCKER_COMPOSE = `services:
  forge-node:
    image: kindspirittechnology/forge-node:latest
    container_name: forge-node
    restart: unless-stopped
    working_dir: /home/FORGE-NODE
    environment:
      - FN_ADMIN_USER=admin1
      - FN_ADMIN_PASSWORD=password
      - FN_EXPOSE_MQTT=true
      - FN_EXPOSE_AU=true
      - FN_RUN_ON_PRECONFIGURED=true
      # SSL mode for Nginx on port 10011: none | self-signed
      - FN_SSL_MODE=none
    ports:
      # Nginx reverse proxy port (HTTP if FN_SSL_MODE=none, HTTPS if FN_SSL_MODE=self-signed)
      - "10011:10011"
      # AU TCP port (expose only if FN_EXPOSE_AU=true)
      - "10010:10010"
      # Local Mosquitto MQTT TLS port (expose only if FN_EXPOSE_MQTT=true)
      - "8883:8883"
    volumes:
      - ./shared:/home/FORGE-NODE/SHARED
      - ./scripts:/home/FORGE-NODE/AAU/script
`;

  async function copyTextToClipboard(text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      await navigator.clipboard.writeText(text);
    } else {
      const textarea = document.createElement('textarea');
      textarea.value = text;
      textarea.style.position = 'fixed';
      textarea.style.opacity = '0';
      document.body.appendChild(textarea);
      textarea.select();
      document.execCommand('copy');
      document.body.removeChild(textarea);
    }
  }

  // Dynamically sync with ./static_page_resources/meta.conf if served over HTTP/HTTPS
  fetch('./static_page_resources/meta.conf')
    .then((res) => (res.ok ? res.text() : Promise.reject(new Error('Failed to load meta.conf'))))
    .then((text) => {
      const config = {};
      text.split(/\r?\n/).forEach((line) => {
        const trimmed = line.trim();
        if (!trimmed || trimmed.startsWith('#')) return;
        const eqIdx = trimmed.indexOf('=');
        if (eqIdx > 0) {
          const key = trimmed.slice(0, eqIdx).trim();
          const val = trimmed.slice(eqIdx + 1).trim();
          config[key] = val;
        }
      });

      if (config.github) {
        if (githubLinkBtn) githubLinkBtn.href = config.github;
        if (githubUrlDisplay) githubUrlDisplay.textContent = config.github;
      }
      if (config.docker_pull_command && dockerPullCommandText) {
        dockerPullCommandText.textContent = config.docker_pull_command;
      }
      if (config.docker_compose && downloadComposeBtn) {
        downloadComposeBtn.href = config.docker_compose;
      }
      if (config.tutorials && tutorialsLinkBtn) {
        tutorialsLinkBtn.href = config.tutorials;
      }
    })
    .catch(() => {
      // Defaults from meta.conf are already pre-rendered in index.html
    });

  // Copy Docker Pull Command to Clipboard
  if (copyDockerCmdBtn && dockerPullCommandText) {
    copyDockerCmdBtn.addEventListener('click', async () => {
      const cmd = dockerPullCommandText.textContent.trim();
      try {
        await copyTextToClipboard(cmd);

        copyDockerCmdBtn.classList.add('copied');
        if (copyBtnLabel) copyBtnLabel.textContent = 'Copied!';
        if (copyStatus) {
          copyStatus.textContent = 'Copied to clipboard';
          copyStatus.classList.add('copied');
        }

        setTimeout(() => {
          copyDockerCmdBtn.classList.remove('copied');
          if (copyBtnLabel) copyBtnLabel.textContent = 'Copy Command';
          if (copyStatus) {
            copyStatus.textContent = 'Ready to copy';
            copyStatus.classList.remove('copied');
          }
        }, 2400);
      } catch (err) {
        if (copyStatus) copyStatus.textContent = 'Press Ctrl+C to copy';
      }
    });
  }

  // Ensure clicking Download docker-compose.yml downloads the file ONCE
  if (downloadComposeBtn) {
    let isDownloading = false;
    downloadComposeBtn.addEventListener('click', async (e) => {
      // On file:// protocol, let native <a download="docker-compose.yml"> handle it once
      if (window.location.protocol === 'file:') {
        return;
      }

      // Prevent native anchor navigation/download synchronously BEFORE await fetch()
      // so the browser never triggers a duplicate download
      e.preventDefault();
      if (isDownloading) return;
      isDownloading = true;

      const targetUrl = downloadComposeBtn.getAttribute('href') || './static_page_resources/docker-compose.yml';
      try {
        const response = await fetch(targetUrl);
        if (!response.ok) throw new Error('Failed to fetch compose file');
        const blob = await response.blob();
        const blobUrl = URL.createObjectURL(blob);
        const tempLink = document.createElement('a');
        tempLink.href = blobUrl;
        tempLink.download = 'docker-compose.yml';
        document.body.appendChild(tempLink);
        tempLink.click();
        document.body.removeChild(tempLink);
        setTimeout(() => URL.revokeObjectURL(blobUrl), 1500);
      } catch (_) {
        // Fallback single download if fetch fails
        const fallbackLink = document.createElement('a');
        fallbackLink.href = targetUrl;
        fallbackLink.download = 'docker-compose.yml';
        document.body.appendChild(fallbackLink);
        fallbackLink.click();
        document.body.removeChild(fallbackLink);
      } finally {
        isDownloading = false;
      }
    });
  }

  // Copy docker-compose.yml contents directly to clipboard
  if (copyComposeBtn) {
    let copyComposeTimer = null;
    copyComposeBtn.addEventListener('click', async () => {
      const targetUrl =
        (downloadComposeBtn && downloadComposeBtn.getAttribute('href')) ||
        './static_page_resources/docker-compose.yml';

      let composeContent = FALLBACK_DOCKER_COMPOSE;
      try {
        const response = await fetch(targetUrl);
        if (response.ok) {
          composeContent = await response.text();
        }
      } catch (_) {
        // Use FALLBACK_DOCKER_COMPOSE when opened via file://
      }

      try {
        await copyTextToClipboard(composeContent);
        copyComposeBtn.classList.add('copied');
        if (copyComposeBtnLabel) {
          copyComposeBtnLabel.textContent = 'Copied to Clipboard!';
        }

        if (copyComposeTimer) clearTimeout(copyComposeTimer);
        copyComposeTimer = setTimeout(() => {
          copyComposeBtn.classList.remove('copied');
          if (copyComposeBtnLabel) {
            copyComposeBtnLabel.textContent = 'Copy docker-compose.yml';
          }
        }, 2400);
      } catch (_) {
        if (copyComposeBtnLabel) {
          copyComposeBtnLabel.textContent = 'Copy Failed';
        }
      }
    });
  }

  /* ========================================================================
     5. Dynamic Typewriter News Segment (from static_page_resources/news.md)
     ======================================================================== */
  const newsSection = document.getElementById('newsSection');
  const newsContent = document.getElementById('newsContent');
  const NEWS_RELATIVE_PATH = 'static_page_resources/news.md';

  // Fallback used only when index.html is opened directly via file:// in browsers
  // (like Chromium) that block local file:// fetch/XHR/iframe inspection via CORS.
  const FALLBACK_NEWS_MD = `- December 26: Added User Dashboard Studio and /u/<slug> runtime with drag-and-drop layouts, themes, SHA-256 multi-user credentials, Numpad PIN overrides, dashboard-isolated AI Assistant, and compact Single Element widgets (switches, sensors, signals, transmitters, and range sliders or dropdown lists).
- December 26: Added Telemetry and Analytics (SHARED/monitor.sql) with configurable event/IP/element tracking, interactive ggplot-style multi-plot Vega-Lite charts, real-time Analytic Tables, and local Spark-only CPU, RAM, Disk, and Internal (Docker) vs External network breakdown monitoring with always-visible table persistence and service deactivation controls.
- December 26: Updated DelegateAndroid (FN Delegate) to mirror User Dashboards, Single Elements, Numpad gates, multi-plot analytics, and Spark network tables alongside SHA-256 / ETag static payload caching.`;

  function loadNewsViaIframe(url) {
    return new Promise((resolve) => {
      const probe = document.createElement('iframe');
      probe.style.display = 'none';
      probe.setAttribute('aria-hidden', 'true');
      let settled = false;

      const cleanup = () => {
        if (probe.parentNode) {
          probe.parentNode.removeChild(probe);
        }
      };

      const timer = setTimeout(() => {
        if (settled) return;
        settled = true;
        cleanup();
        resolve(window.location.protocol === 'file:' ? FALLBACK_NEWS_MD : '');
      }, 1200);

      probe.onload = () => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        try {
          const doc = probe.contentDocument || (probe.contentWindow && probe.contentWindow.document);
          if (doc && doc.body) {
            const text = doc.body.innerText || doc.body.textContent || '';
            cleanup();
            resolve(text);
            return;
          }
        } catch (_) {
          // Cross-origin restriction on file:// in Chromium-based browsers
        }
        cleanup();
        resolve(window.location.protocol === 'file:' ? FALLBACK_NEWS_MD : '');
      };

      probe.onerror = () => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        cleanup();
        resolve('');
      };

      probe.src = url;
      document.body.appendChild(probe);
    });
  }

  function loadNewsMarkdown(url) {
    return fetch(url, { cache: 'no-cache' })
      .then((res) => {
        if (!res.ok) {
          const notFoundErr = new Error('news.md HTTP error');
          notFoundErr.isHttpStatusError = true;
          throw notFoundErr;
        }
        const contentType = (res.headers.get('content-type') || '').toLowerCase();
        if (contentType.includes('text/html')) {
          const htmlErr = new Error('Unexpected HTML response for news.md');
          htmlErr.isHttpStatusError = true;
          throw htmlErr;
        }
        return res.text();
      })
      .catch((err) => {
        // If served over HTTP/HTTPS and the server returned 404/error, the file doesn't exist
        if (err && err.isHttpStatusError) {
          return '';
        }
        return new Promise((resolve) => {
          try {
            const xhr = new XMLHttpRequest();
            xhr.open('GET', url, true);
            xhr.onload = () => {
              if (xhr.status === 200 || (xhr.status === 0 && xhr.responseText)) {
                resolve(xhr.responseText);
              } else if (xhr.status >= 400) {
                resolve('');
              } else {
                loadNewsViaIframe(url).then(resolve);
              }
            };
            xhr.onerror = () => {
              loadNewsViaIframe(url).then(resolve);
            };
            xhr.send();
          } catch (_) {
            loadNewsViaIframe(url).then(resolve);
          }
        });
      });
  }

  if (newsSection && newsContent) {
    loadNewsMarkdown(NEWS_RELATIVE_PATH)
      .then((rawText) => {
        const trimmed = (rawText || '').trim();
        if (!trimmed || /^<!doctype\s+html/i.test(trimmed) || /^<html/i.test(trimmed)) {
          newsSection.hidden = true;
          return;
        }

        const lines = rawText
          .split(/\r?\n/)
          .map((l) => l.replace(/\s+$/, ''))
          .filter((l) => l.trim().length > 0);

        if (lines.length === 0) {
          newsSection.hidden = true;
          return;
        }

        newsContent.innerHTML = '';
        newsSection.hidden = false;

        const cursor = document.createElement('span');
        cursor.className = 'news-cursor';
        cursor.setAttribute('aria-hidden', 'true');

        let lineIdx = 0;
        let charIdx = 0;
        let currentLineEl = null;
        let currentTextNode = null;
        let typingTimer = null;
        let finished = false;

        function finishImmediately() {
          if (finished) return;
          finished = true;
          if (typingTimer) clearTimeout(typingTimer);
          newsContent.innerHTML = '';
          lines.forEach((lineText, idx) => {
            const p = document.createElement('div');
            p.className = 'news-line';
            p.textContent = lineText;
            if (idx === lines.length - 1) {
              p.appendChild(cursor);
            }
            newsContent.appendChild(p);
          });
        }

        function typeNextChar() {
          if (finished) return;
          if (lineIdx >= lines.length) {
            finished = true;
            return;
          }

          const lineText = lines[lineIdx];
          if (!currentLineEl) {
            currentLineEl = document.createElement('div');
            currentLineEl.className = 'news-line';
            currentTextNode = document.createTextNode('');
            currentLineEl.appendChild(currentTextNode);
            currentLineEl.appendChild(cursor);
            newsContent.appendChild(currentLineEl);
          }

          if (charIdx < lineText.length) {
            currentTextNode.nodeValue += lineText.charAt(charIdx);
            charIdx += 1;
            typingTimer = setTimeout(typeNextChar, 18);
          } else {
            lineIdx += 1;
            charIdx = 0;
            currentLineEl = null;
            currentTextNode = null;
            typingTimer = setTimeout(typeNextChar, 160);
          }
        }

        newsSection.addEventListener('click', finishImmediately, { once: true });
        typeNextChar();
      })
      .catch(() => {
        newsSection.hidden = true;
      });
  }
});
