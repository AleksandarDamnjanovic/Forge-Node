/**
 * Forge Node — Global Open-Source Themes, UI Styles & Icon Packs Engine
 * Persists selected Color Palette, UI Style, and Icon Pack in AAU/script/themes/theme-config.conf
 * (and localStorage for instant first paint) across the entire Forge Node Web UI.
 */
(function () {
  const COLOR_STORAGE_KEY = "forge_node_color_theme_v1";
  const STYLE_STORAGE_KEY = "forge_node_ui_style_v1";
  const ICON_STORAGE_KEY = "forge_node_icon_pack_v1";

  const THEMES = {
    "frosted-light": {
      label: "Frosted Bento (Light · Default)",
      scheme: "light",
      vars: {
        "--bg-canvas-1": "#eef3fb",
        "--bg-canvas-2": "#f4effa",
        "--bg-canvas-3": "#faefe8",
        "--bg-app": "rgba(241, 245, 252, 0.85)",
        "--bg-panel": "rgba(255, 255, 255, 0.72)",
        "--bg-card": "rgba(255, 255, 255, 0.82)",
        "--bg-card-solid": "#ffffff",
        "--bg-input": "rgba(255, 255, 255, 0.92)",
        "--bg-hover": "rgba(47, 129, 247, 0.08)",
        "--bg-selected": "rgba(47, 129, 247, 0.14)",
        "--border": "rgba(24, 39, 75, 0.10)",
        "--border-strong": "rgba(24, 39, 75, 0.16)",
        "--border-focus": "#2f81f7",
        "--text-main": "#151b26",
        "--text-muted": "#566376",
        "--text-dim": "#818fa3",
        "--primary": "#2f81f7",
        "--primary-hover": "#1f6feb",
        "--success": "#2ea043",
        "--warning": "#c68611",
        "--danger": "#e5484d",
        "--purple": "#8957e5",
        "--cyan": "#1b9aaa",
        "--orange": "#d96b27",
        "--fn-shadow-card": "0 8px 28px rgba(20, 35, 66, 0.055), 0 1px 3px rgba(20, 35, 66, 0.04)",
        "--fn-shadow-subcard": "0 4px 16px rgba(20, 35, 66, 0.045), 0 1px 2px rgba(20, 35, 66, 0.03)",
        "--fn-shadow-btn": "0 2px 6px rgba(15, 23, 42, 0.05)"
      }
    },
    "forge-dark": {
      label: "Frosted Twilight (Dark)",
      scheme: "dark",
      vars: {
        "--bg-canvas-1": "#0b1018",
        "--bg-canvas-2": "#111625",
        "--bg-canvas-3": "#171422",
        "--bg-app": "rgba(13, 17, 23, 0.80)",
        "--bg-panel": "rgba(22, 27, 34, 0.76)",
        "--bg-card": "rgba(28, 33, 42, 0.84)",
        "--bg-card-solid": "#1c2128",
        "--bg-input": "rgba(13, 17, 23, 0.88)",
        "--bg-hover": "rgba(88, 166, 255, 0.11)",
        "--bg-selected": "rgba(47, 129, 247, 0.20)",
        "--border": "rgba(230, 237, 243, 0.10)",
        "--border-strong": "rgba(230, 237, 243, 0.17)",
        "--border-focus": "#58a6ff",
        "--text-main": "#e6edf3",
        "--text-muted": "#8b949e",
        "--text-dim": "#6e7681",
        "--primary": "#2f81f7",
        "--primary-hover": "#58a6ff",
        "--success": "#3fb950",
        "--warning": "#d29922",
        "--danger": "#f85149",
        "--purple": "#a371f7",
        "--cyan": "#39c5cf",
        "--orange": "#db6d28",
        "--fn-shadow-card": "0 12px 34px rgba(0, 0, 0, 0.34), 0 1px 3px rgba(0, 0, 0, 0.24)",
        "--fn-shadow-subcard": "0 6px 20px rgba(0, 0, 0, 0.24), 0 1px 2px rgba(0, 0, 0, 0.18)",
        "--fn-shadow-btn": "0 2px 8px rgba(0, 0, 0, 0.22)"
      }
    },
    "github-dark": {
      label: "GitHub Dark",
      scheme: "dark",
      vars: {
        "--bg-app": "#0d1117",
        "--bg-panel": "#161b22",
        "--bg-card": "#1c2128",
        "--bg-input": "#0d1117",
        "--bg-hover": "#21262d",
        "--bg-selected": "#1f2937",
        "--border": "#30363d",
        "--border-focus": "#58a6ff",
        "--text-main": "#e6edf3",
        "--text-muted": "#8b949e",
        "--text-dim": "#6e7681",
        "--primary": "#2f81f7",
        "--primary-hover": "#388bfd",
        "--success": "#3fb950",
        "--warning": "#d29922",
        "--danger": "#f85149",
        "--purple": "#a371f7",
        "--cyan": "#39c5cf",
        "--orange": "#db6d28"
      }
    },
    "github-light": {
      label: "GitHub Light",
      scheme: "light",
      vars: {
        "--bg-app": "#f6f8fa",
        "--bg-panel": "#ffffff",
        "--bg-card": "#ffffff",
        "--bg-input": "#f6f8fa",
        "--bg-hover": "#eaeef2",
        "--bg-selected": "#ddf4ff",
        "--border": "#d0d7de",
        "--border-focus": "#0969da",
        "--text-main": "#1f2328",
        "--text-muted": "#59636e",
        "--text-dim": "#818b98",
        "--primary": "#0969da",
        "--primary-hover": "#0550ae",
        "--success": "#1a7f37",
        "--warning": "#9a6700",
        "--danger": "#cf222e",
        "--purple": "#8250df",
        "--cyan": "#1b7c83",
        "--orange": "#bc4c00"
      }
    },
    "darcula": {
      label: "JetBrains Darcula",
      scheme: "dark",
      vars: {
        "--bg-app": "#2b2b2b",
        "--bg-panel": "#3c3f41",
        "--bg-card": "#313335",
        "--bg-input": "#232525",
        "--bg-hover": "#4b4eaf",
        "--bg-selected": "#214283",
        "--border": "#515151",
        "--border-focus": "#cc7832",
        "--text-main": "#a9b7c6",
        "--text-muted": "#808080",
        "--text-dim": "#606366",
        "--primary": "#cc7832",
        "--primary-hover": "#e08942",
        "--success": "#6a8759",
        "--warning": "#bbb529",
        "--danger": "#bc3f3c",
        "--purple": "#9876aa",
        "--cyan": "#6897bb",
        "--orange": "#cc7832"
      }
    },
    "dracula": {
      label: "Dracula",
      scheme: "dark",
      vars: {
        "--bg-app": "#282a36",
        "--bg-panel": "#21222c",
        "--bg-card": "#343746",
        "--bg-input": "#191a21",
        "--bg-hover": "#44475a",
        "--bg-selected": "#44475a",
        "--border": "#6272a4",
        "--border-focus": "#bd93f9",
        "--text-main": "#f8f8f2",
        "--text-muted": "#bfbfbf",
        "--text-dim": "#6272a4",
        "--primary": "#bd93f9",
        "--primary-hover": "#ff79c6",
        "--success": "#50fa7b",
        "--warning": "#f1fa8c",
        "--danger": "#ff5555",
        "--purple": "#ff79c6",
        "--cyan": "#8be9fd",
        "--orange": "#ffb86c"
      }
    },
    "monokai": {
      label: "Monokai Pro",
      scheme: "dark",
      vars: {
        "--bg-app": "#272822",
        "--bg-panel": "#1e1f1c",
        "--bg-card": "#2d2e27",
        "--bg-input": "#1b1c18",
        "--bg-hover": "#3e3d32",
        "--bg-selected": "#49483e",
        "--border": "#49483e",
        "--border-focus": "#a6e22e",
        "--text-main": "#f8f8f2",
        "--text-muted": "#a59f85",
        "--text-dim": "#75715e",
        "--primary": "#66d9ef",
        "--primary-hover": "#a6e22e",
        "--success": "#a6e22e",
        "--warning": "#e6db74",
        "--danger": "#f92672",
        "--purple": "#ae81ff",
        "--cyan": "#66d9ef",
        "--orange": "#fd971f"
      }
    },
    "nord": {
      label: "Nord",
      scheme: "dark",
      vars: {
        "--bg-app": "#2e3440",
        "--bg-panel": "#242933",
        "--bg-card": "#3b4252",
        "--bg-input": "#242933",
        "--bg-hover": "#434c5e",
        "--bg-selected": "#4c566a",
        "--border": "#4c566a",
        "--border-focus": "#88c0d0",
        "--text-main": "#eceff4",
        "--text-muted": "#d8dee9",
        "--text-dim": "#9099ab",
        "--primary": "#88c0d0",
        "--primary-hover": "#81a1c1",
        "--success": "#a3be8c",
        "--warning": "#ebcb8b",
        "--danger": "#bf616a",
        "--purple": "#b48ead",
        "--cyan": "#8fbcbb",
        "--orange": "#d08770"
      }
    },
    "tokyo-night": {
      label: "Tokyo Night",
      scheme: "dark",
      vars: {
        "--bg-app": "#1a1b26",
        "--bg-panel": "#16161e",
        "--bg-card": "#24283b",
        "--bg-input": "#15161e",
        "--bg-hover": "#292e42",
        "--bg-selected": "#33467c",
        "--border": "#3b4261",
        "--border-focus": "#7aa2f7",
        "--text-main": "#c0caf5",
        "--text-muted": "#a9b1d6",
        "--text-dim": "#565f89",
        "--primary": "#7aa2f7",
        "--primary-hover": "#89ddff",
        "--success": "#9ece6a",
        "--warning": "#e0af68",
        "--danger": "#f7768e",
        "--purple": "#bb9af7",
        "--cyan": "#7dcfff",
        "--orange": "#ff9e64"
      }
    },
    "catppuccin-mocha": {
      label: "Catppuccin Mocha",
      scheme: "dark",
      vars: {
        "--bg-app": "#1e1e2e",
        "--bg-panel": "#181825",
        "--bg-card": "#313244",
        "--bg-input": "#11111b",
        "--bg-hover": "#45475a",
        "--bg-selected": "#585b70",
        "--border": "#45475a",
        "--border-focus": "#cba6f7",
        "--text-main": "#cdd6f4",
        "--text-muted": "#a6adc8",
        "--text-dim": "#6c7086",
        "--primary": "#89b4fa",
        "--primary-hover": "#b4befe",
        "--success": "#a6e3a1",
        "--warning": "#f9e2af",
        "--danger": "#f38ba8",
        "--purple": "#cba6f7",
        "--cyan": "#94e2d5",
        "--orange": "#fab387"
      }
    },
    "catppuccin-latte": {
      label: "Catppuccin Latte",
      scheme: "light",
      vars: {
        "--bg-app": "#eff1f5",
        "--bg-panel": "#e6e9ef",
        "--bg-card": "#ffffff",
        "--bg-input": "#dce0e8",
        "--bg-hover": "#ccd0da",
        "--bg-selected": "#bcc0cc",
        "--border": "#bcc0cc",
        "--border-focus": "#1e66f5",
        "--text-main": "#4c4f69",
        "--text-muted": "#5c5f77",
        "--text-dim": "#7c7f93",
        "--primary": "#1e66f5",
        "--primary-hover": "#7287fd",
        "--success": "#40a02b",
        "--warning": "#df8e1d",
        "--danger": "#d20f39",
        "--purple": "#8839ef",
        "--cyan": "#179299",
        "--orange": "#fe640b"
      }
    },
    "gruvbox-dark": {
      label: "Gruvbox Dark",
      scheme: "dark",
      vars: {
        "--bg-app": "#282828",
        "--bg-panel": "#1d2021",
        "--bg-card": "#32302f",
        "--bg-input": "#1d2021",
        "--bg-hover": "#3c3836",
        "--bg-selected": "#504945",
        "--border": "#504945",
        "--border-focus": "#fabd2f",
        "--text-main": "#ebdbb2",
        "--text-muted": "#bdae93",
        "--text-dim": "#928374",
        "--primary": "#83a598",
        "--primary-hover": "#8ec07c",
        "--success": "#b8bb26",
        "--warning": "#fabd2f",
        "--danger": "#fb4934",
        "--purple": "#d3869b",
        "--cyan": "#8ec07c",
        "--orange": "#fe8019"
      }
    },
    "solarized-dark": {
      label: "Solarized Dark",
      scheme: "dark",
      vars: {
        "--bg-app": "#002b36",
        "--bg-panel": "#073642",
        "--bg-card": "#0b3c49",
        "--bg-input": "#00212b",
        "--bg-hover": "#134b5b",
        "--bg-selected": "#185a6d",
        "--border": "#2aa198",
        "--border-focus": "#268bd2",
        "--text-main": "#eee8d5",
        "--text-muted": "#93a1a1",
        "--text-dim": "#657b83",
        "--primary": "#268bd2",
        "--primary-hover": "#2aa198",
        "--success": "#859900",
        "--warning": "#b58900",
        "--danger": "#dc322f",
        "--purple": "#6c71c4",
        "--cyan": "#2aa198",
        "--orange": "#cb4b16"
      }
    },
    "one-dark": {
      label: "Atom One Dark",
      scheme: "dark",
      vars: {
        "--bg-app": "#282c34",
        "--bg-panel": "#21252b",
        "--bg-card": "#2c313a",
        "--bg-input": "#1b1d23",
        "--bg-hover": "#323842",
        "--bg-selected": "#3e4451",
        "--border": "#3e4451",
        "--border-focus": "#61afef",
        "--text-main": "#abb2bf",
        "--text-muted": "#828997",
        "--text-dim": "#5c6370",
        "--primary": "#61afef",
        "--primary-hover": "#56b6c2",
        "--success": "#98c379",
        "--warning": "#e5c07b",
        "--danger": "#e06c75",
        "--purple": "#c678dd",
        "--cyan": "#56b6c2",
        "--orange": "#d19a66"
      }
    },
    "rose-pine": {
      label: "Rosé Pine",
      scheme: "dark",
      vars: {
        "--bg-app": "#191724",
        "--bg-panel": "#1f1d2e",
        "--bg-card": "#26233a",
        "--bg-input": "#14121d",
        "--bg-hover": "#312e47",
        "--bg-selected": "#403d52",
        "--border": "#403d52",
        "--border-focus": "#c4a7e7",
        "--text-main": "#e0def4",
        "--text-muted": "#908caa",
        "--text-dim": "#6e6a86",
        "--primary": "#c4a7e7",
        "--primary-hover": "#ebbcba",
        "--success": "#9ccfd8",
        "--warning": "#f6c177",
        "--danger": "#eb6f92",
        "--purple": "#c4a7e7",
        "--cyan": "#9ccfd8",
        "--orange": "#ea9a97"
      }
    },
    "kanagawa": {
      label: "Kanagawa Wave",
      scheme: "dark",
      vars: {
        "--bg-app": "#1f1f28",
        "--bg-panel": "#16161d",
        "--bg-card": "#2a2a37",
        "--bg-input": "#16161d",
        "--bg-hover": "#363646",
        "--bg-selected": "#2d4f67",
        "--border": "#54546d",
        "--border-focus": "#7e9cd8",
        "--text-main": "#dcd7ba",
        "--text-muted": "#c8c093",
        "--text-dim": "#727169",
        "--primary": "#7e9cd8",
        "--primary-hover": "#7fb4ca",
        "--success": "#98bb6c",
        "--warning": "#e6c384",
        "--danger": "#e46876",
        "--purple": "#957fb8",
        "--cyan": "#7aa89f",
        "--orange": "#ffa066"
      }
    },
    "everforest": {
      label: "Everforest Dark",
      scheme: "dark",
      vars: {
        "--bg-app": "#2d353b",
        "--bg-panel": "#232a2e",
        "--bg-card": "#343f44",
        "--bg-input": "#232a2e",
        "--bg-hover": "#3d484d",
        "--bg-selected": "#475258",
        "--border": "#4f585e",
        "--border-focus": "#a7c080",
        "--text-main": "#d3c6aa",
        "--text-muted": "#9da9a0",
        "--text-dim": "#7a8478",
        "--primary": "#a7c080",
        "--primary-hover": "#83c092",
        "--success": "#a7c080",
        "--warning": "#dbbc7f",
        "--danger": "#e67e80",
        "--purple": "#d699b6",
        "--cyan": "#83c092",
        "--orange": "#e69875"
      }
    }
  };

  const UI_STYLES = {
    "frosted-bento": {
      label: "Frosted Bento (Default)",
      vars: {
        "--fn-radius-xs": "8px",
        "--fn-radius-sm": "10px",
        "--fn-radius-md": "16px",
        "--fn-radius-lg": "20px",
        "--fn-radius-pill": "999px",
        "--fn-border-width": "1px",
        "--font-sans": '"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Oxygen, Ubuntu, Cantarell, sans-serif',
        "--font-mono": '"JetBrains Mono", "Fira Code", "Cascadia Code", ui-monospace, Consolas, monospace'
      }
    },
    "compact-radius": {
      label: "Frosted Compact (8px)",
      vars: {
        "--fn-radius-xs": "6px",
        "--fn-radius-sm": "8px",
        "--fn-radius-md": "10px",
        "--fn-radius-lg": "12px",
        "--fn-radius-pill": "999px",
        "--fn-border-width": "1px",
        "--font-sans": '"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Oxygen, Ubuntu, Cantarell, sans-serif',
        "--font-mono": '"JetBrains Mono", "Fira Code", "Cascadia Code", ui-monospace, Consolas, monospace'
      }
    },
    "forge-classic": {
      label: "Forge Classic",
      vars: {
        "--fn-radius-xs": "4px",
        "--fn-radius-sm": "6px",
        "--fn-radius-md": "8px",
        "--fn-radius-lg": "10px",
        "--fn-radius-pill": "999px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "none",
        "--fn-shadow-btn": "none",
        "--font-sans": '-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Oxygen, Ubuntu, Cantarell, sans-serif',
        "--font-mono": '"JetBrains Mono", "Fira Code", "Cascadia Code", Consolas, monospace'
      }
    },
    "windows": {
      label: "Windows theme",
      vars: {
        "--fn-radius-xs": "3px",
        "--fn-radius-sm": "4px",
        "--fn-radius-md": "8px",
        "--fn-radius-lg": "8px",
        "--fn-radius-pill": "4px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "0 4px 16px rgba(0, 0, 0, 0.22), 0 1px 2px rgba(0, 0, 0, 0.14)",
        "--fn-shadow-btn": "inset 0 -1px 0 rgba(0, 0, 0, 0.22)",
        "--font-sans": '"Segoe UI Variable", "Segoe UI", system-ui, -apple-system, sans-serif',
        "--font-mono": '"Cascadia Code", "Cascadia Mono", Consolas, monospace'
      }
    },
    "ios": {
      label: "IOS theme",
      vars: {
        "--fn-radius-xs": "8px",
        "--fn-radius-sm": "12px",
        "--fn-radius-md": "16px",
        "--fn-radius-lg": "20px",
        "--fn-radius-pill": "999px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "0 10px 30px rgba(0, 0, 0, 0.24), 0 1px 3px rgba(0, 0, 0, 0.12)",
        "--fn-shadow-btn": "0 1px 2px rgba(0, 0, 0, 0.14)",
        "--font-sans": '-apple-system, BlinkMacSystemFont, "SF Pro Text", "SF Pro Display", "Helvetica Neue", sans-serif',
        "--font-mono": '"SF Mono", ui-monospace, Menlo, Monaco, monospace'
      }
    },
    "aws": {
      label: "AWS theme",
      vars: {
        "--fn-radius-xs": "2px",
        "--fn-radius-sm": "4px",
        "--fn-radius-md": "8px",
        "--fn-radius-lg": "8px",
        "--fn-radius-pill": "16px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "0 1px 4px rgba(0, 0, 0, 0.2)",
        "--fn-shadow-btn": "none",
        "--font-sans": '"Open Sans", "Helvetica Neue", Roboto, Arial, sans-serif',
        "--font-mono": 'Monaco, Menlo, Consolas, "Courier New", monospace'
      }
    },
    "android": {
      label: "Android theme",
      vars: {
        "--fn-radius-xs": "8px",
        "--fn-radius-sm": "12px",
        "--fn-radius-md": "16px",
        "--fn-radius-lg": "24px",
        "--fn-radius-pill": "999px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "0 2px 10px rgba(0, 0, 0, 0.2), 0 1px 3px rgba(0, 0, 0, 0.14)",
        "--fn-shadow-btn": "0 1px 3px rgba(0, 0, 0, 0.18)",
        "--font-sans": 'Roboto, "Google Sans", system-ui, -apple-system, sans-serif',
        "--font-mono": '"Roboto Mono", "JetBrains Mono", Consolas, monospace'
      }
    },
    "ide-compact": {
      label: "IDE Compact",
      vars: {
        "--fn-radius-xs": "2px",
        "--fn-radius-sm": "3px",
        "--fn-radius-md": "4px",
        "--fn-radius-lg": "4px",
        "--fn-radius-pill": "3px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "none",
        "--fn-shadow-btn": "none",
        "--font-sans": 'Inter, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
        "--font-mono": '"JetBrains Mono", "Fira Code", Consolas, monospace'
      }
    },
    "sharp-terminal": {
      label: "Sharp Terminal",
      vars: {
        "--fn-radius-xs": "0px",
        "--fn-radius-sm": "0px",
        "--fn-radius-md": "0px",
        "--fn-radius-lg": "0px",
        "--fn-radius-pill": "0px",
        "--fn-border-width": "1px",
        "--fn-shadow-card": "none",
        "--fn-shadow-btn": "none",
        "--font-sans": '"JetBrains Mono", "Fira Code", Consolas, monospace',
        "--font-mono": '"JetBrains Mono", "Fira Code", Consolas, monospace'
      }
    },
    "neubrutalist": {
      label: "Neubrutalist",
      vars: {
        "--fn-radius-xs": "2px",
        "--fn-radius-sm": "2px",
        "--fn-radius-md": "2px",
        "--fn-radius-lg": "2px",
        "--fn-radius-pill": "2px",
        "--fn-border-width": "2px",
        "--fn-shadow-card": "4px 4px 0 var(--border)",
        "--fn-shadow-btn": "2px 2px 0 var(--border)",
        "--font-sans": 'Inter, "Segoe UI", Roboto, sans-serif',
        "--font-mono": '"JetBrains Mono", Consolas, monospace'
      }
    }
  };

  // Canonical icon key lookup from existing UI emojis
  const EMOJI_TO_KEY = {
    "📝": "script",
    "📡": "signal",
    "⚙️": "settings",
    "⚙": "settings",
    "🔌": "plug",
    "🔐": "lock",
    "🔒": "lock",
    "📜": "log",
    "🤖": "robot",
    "🏠": "home",
    "📂": "folder",
    "🗄": "server",
    "🗄️": "server",
    "💾": "save",
    "⬆": "upload",
    "⬆️": "upload",
    "⬇": "download",
    "⬇️": "download",
    "▶": "play",
    "▶️": "play",
    "⏹": "stop",
    "⏹️": "stop",
    "⏸": "pause",
    "⏸️": "pause",
    "🗑": "trash",
    "🗑️": "trash",
    "🔍": "search",
    "📦": "archive",
    "♻️": "restore",
    "♻": "restore",
    "🔄": "refresh",
    "↺": "refresh",
    "🔗": "link",
    "✓": "check",
    "✔": "check",
    "✕": "close",
    "⚠️": "warn",
    "⚠": "warn",
    "＋": "plus",
    "⇄": "sync",
    "📋": "copy",
    "←": "back",
    "🎥": "camera",
    "🎬": "camera",
    "🧭": "guide",
    "🌐": "globe",
    "🕸": "map",
    "🕸️": "map",
    "📄": "file",
    "⚡": "bolt",
    "⏱": "clock",
    "⏱️": "clock",
    "⏳": "clock",
    "🔴": "error_dot",
    "🟢": "ok_dot",
    "✅": "ok",
    "↻": "refresh",
    "－": "minus",
    "➕": "plus",
    "🔥": "spark",
    "🖥": "desktop",
    "🖥️": "desktop",
    "🛡": "shield",
    "🛡️": "shield",
    "✨": "sparkles",
    "🎤": "mic",
    "🔊": "volume_on",
    "🔇": "volume_off",
    "👁": "eye",
    "👁️": "eye",
    "🚪": "logout"
  };

  const KEY_TO_EMOJI = {
    script: "📝",
    signal: "📡",
    settings: "⚙️",
    plug: "🔌",
    lock: "🔐",
    log: "📜",
    robot: "🤖",
    home: "🏠",
    folder: "📂",
    server: "🗄",
    save: "💾",
    upload: "⬆",
    download: "⬇",
    play: "▶",
    stop: "⏹",
    pause: "⏸",
    trash: "🗑",
    search: "🔍",
    archive: "📦",
    restore: "♻️",
    refresh: "🔄",
    link: "🔗",
    check: "✓",
    close: "✕",
    warn: "⚠️",
    plus: "＋",
    sync: "⇄",
    copy: "📋",
    back: "←",
    camera: "🎥",
    guide: "🧭",
    globe: "🌐",
    map: "🕸",
    file: "📄",
    bolt: "⚡",
    clock: "⏱",
    error_dot: "🔴",
    ok_dot: "🟢",
    ok: "✅",
    minus: "－",
    spark: "🔥",
    desktop: "🖥",
    shield: "🛡",
    sparkles: "✨",
    mic: "🎤",
    volume_on: "🔊",
    volume_off: "🔇",
    eye: "👁",
    youtube: "▶️",
    new_file: "📄",
    template: "↺",
    open_computer: "📂",
    open_storage: "🗄",
    star: "★",
    add_node: "＋",
    variable: "𝑥",
    array_var: "▦",
    sensor: "🌡",
    sensor_preset: "🌡",
    switch_el: "⇄",
    list_el: "☰",
    condition: "⎇",
    serial_prog: "☷",
    counter_prog: "#",
    timer_prog: "⏱",
    assistant: "✨",
    logout: "🚪",
    disconnect: "⏹",
    send: "⬆",
    notes: "📝",
    code_editor: "💻"
  };

  const KEY_TO_ASCII = {
    script: "[FN]",
    signal: "[RF]",
    settings: "[CFG]",
    plug: "[IO]",
    lock: "[KEY]",
    log: "[LOG]",
    robot: "[AU]",
    home: "[HUB]",
    folder: "[DIR]",
    server: "[SRV]",
    save: "[SAV]",
    upload: "[UP]",
    download: "[DN]",
    play: "[>]",
    stop: "[#]",
    pause: "[||]",
    trash: "[DEL]",
    search: "[?]",
    archive: "[BAK]",
    restore: "[RST]",
    refresh: "[R]",
    link: "[LNK]",
    check: "[OK]",
    close: "[X]",
    warn: "[!]",
    plus: "[+]",
    sync: "[<>]",
    copy: "[CP]",
    back: "[<-]",
    camera: "[CAM]",
    guide: "[GUIDE]",
    globe: "[NET]",
    map: "[MAP]",
    file: "[FILE]",
    bolt: "[!]",
    clock: "[T]",
    error_dot: "(x)",
    ok_dot: "(o)",
    ok: "[OK]",
    minus: "[-]",
    spark: "[SPK]",
    desktop: "[UI]",
    shield: "[AU]",
    sparkles: "[AI]",
    mic: "[MIC]",
    volume_on: "[VOL]",
    volume_off: "[MUTE]",
    eye: "[VIEW]",
    youtube: "[YT]",
    new_file: "[NEW]",
    template: "[SMP]",
    open_computer: "[PC]",
    open_storage: "[DRV]",
    star: "[*]",
    add_node: "[+N]",
    variable: "[VAR]",
    array_var: "[ARR]",
    sensor: "[SEN]",
    sensor_preset: "[SV]",
    switch_el: "[SW]",
    list_el: "[LST]",
    condition: "[IF]",
    serial_prog: "[SEQ]",
    counter_prog: "[CNT]",
    timer_prog: "[TMR]",
    assistant: "[AI]",
    logout: "[OUT]",
    disconnect: "[OFF]",
    send: "[SND]",
    notes: "[NOTE]",
    code_editor: "[CODE]"
  };

  // Official open-source SVG icon packs (bundled offline; see /icons/LICENSES.txt)
  const REAL_SVG_PACKS = {"papirus":{"new_file":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path fill=\"#e4e4e4\" d=\"m40 42v-36c0-1.108-0.892-2-2-2h-28c-1.108 0-2 0.892-2 2v36c0 1.108 0.892 2 2 2h28c1.108 0 2-0.892 2-2z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m10 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h28c1.108 0 2 0.892 2 2v-1c0-1.108-0.892-2-2-2z\"/><path opacity=\".2\" d=\"m8 42v1c0 1.108 0.892 2 2 2h28c1.108 0 2-0.892 2-2v-1c0 1.108-0.892 2-2 2h-28c-1.108 0-2-0.892-2-2z\"/><circle opacity=\".2\" cx=\"36\" cy=\"37\" r=\"11\"/><circle fill=\"#f34235\" cx=\"36\" cy=\"36\" r=\"11\"/><path fill=\"#fff\" d=\"m30 39.327v2.673h2.6728l6.7507-6.7507-2.6728-2.6728zm11.788-6.4337c0.28271-0.28271 0.28271-0.72818 0-1.0109l-1.6705-1.6705c-0.28271-0.28271-0.72818-0.28271-1.0109 0l-1.3964 1.405 2.6728 2.6728z\"/><rect style=\"opacity:0.2\" width=\"24\" height=\"3\" x=\"12\" y=\"8\"/><rect style=\"opacity:0.2\" width=\"24\" height=\"3\" x=\"12\" y=\"15\"/><rect style=\"opacity:0.2\" width=\"14\" height=\"3\" x=\"12\" y=\"22\"/></svg>","template":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 10,5 C 8.892,5 8,5.892 8,7 v 36 c 0,1.108 0.892,2 2,2 h 28 c 1.108,0 2,-0.892 2,-2 V 17 L 29,16 28,5 Z\"/><path opacity=\".1\" transform=\"translate(-135.61 -237.72)\" d=\"m163.22 242.45v11c0 1.1046 0.89543 2 2 2h10l-1-1-10-9z\"/><path fill=\"#e4e4e4\" d=\"m10 4c-1.108 0-2 0.892-2 2v36c0 1.108 0.892 2 2 2h28c1.108 0 2-0.892 2-2v-26l-11-1-1-11z\"/><path style=\"opacity:0.2\" d=\"m 28,5 v 10 c 0,1.1046 0.89543,2 2,2 h 10 z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m10 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h18l11 11h1l-12-12z\"/><path fill=\"#fafafa\" d=\"m28 4v10c0 1.1046 0.89543 2 2 2h10l-12-12z\"/><path opacity=\".5\" d=\"m15 23v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm-10 4v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm-14 4v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm-10 4v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2zm4 0v2h2v-2h-2z\"/></svg>","open_computer":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"fill:#5294e2\" width=\"28\" height=\"24\" x=\"10\" y=\"4\" rx=\"1.5\" ry=\"1.5\"/><rect style=\"fill:#89e058\" width=\"32\" height=\"24\" x=\"8\" y=\"8\" rx=\"1.5\" ry=\"1.5\"/><rect style=\"fill:#ffcd54\" width=\"36\" height=\"24\" x=\"6\" y=\"12\" rx=\"1.5\" ry=\"1.5\"/><rect style=\"opacity:.2\" width=\"40\" height=\"28\" x=\"4\" y=\"17\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#8e8e8e\" width=\"40\" height=\"28\" x=\"4\" y=\"16\" rx=\"2\" ry=\"2\"/><rect style=\"opacity:.2\" width=\"14\" height=\"4\" x=\"17\" y=\"28\" rx=\"1\" ry=\"1\"/><rect style=\"fill:#ececec\" width=\"14\" height=\"4\" x=\"17\" y=\"27\" rx=\"1\" ry=\"1\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 11.5 4 C 10.669 4 10 4.669 10 5.5 L 10 6.5 C 10 5.669 10.669 5 11.5 5 L 36.5 5 C 37.331 5 38 5.669 38 6.5 L 38 5.5 C 38 4.669 37.331 4 36.5 4 L 11.5 4 z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 9.5 8 C 8.669 8 8 8.669 8 9.5 L 8 10.5 C 8 9.669 8.669 9 9.5 9 L 38.5 9 C 39.331 9 40 9.669 40 10.5 L 40 9.5 C 40 8.669 39.331 8 38.5 8 L 9.5 8 z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 7.5 12 C 6.669 12 6 12.669 6 13.5 L 6 14.5 C 6 13.669 6.669 13 7.5 13 L 40.5 13 C 41.331 13 42 13.669 42 14.5 L 42 13.5 C 42 12.669 41.331 12 40.5 12 L 7.5 12 z\"/><path style=\"opacity:0.1\" d=\"M 9.5,7 C 8.669,7 8,7.669 8,8.5 v 1 C 8,8.669 8.669,8 9.5,8 h 29 C 39.331,8 40,8.669 40,9.5 v -1 C 40,7.669 39.331,7 38.5,7 Z\"/><path style=\"opacity:0.1\" d=\"M 7.5,11 C 6.669,11 6,11.669 6,12.5 v 1 C 6,12.669 6.669,12 7.5,12 h 33 c 0.831,0 1.5,0.669 1.5,1.5 v -1 C 42,11.669 41.331,11 40.5,11 Z\"/></svg>","open_storage":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"32\" x=\"-45\" y=\"-40\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"40\" height=\"32\" x=\"-44\" y=\"-40\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5\" d=\"m24 10c5.5228 0 10 4.4772 10 10s-4.4772 10-10 10h-10v-10c0-5.5228 4.4772-10 10-10zm0 5c-2.7614 0-5 2.2386-5 5s2.2386 5 5 5 5-2.2386 5-5-2.2386-5-5-5z\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"m10 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h28c1.108 0 2 0.892 2 2v-1c0-1.108-0.892-2-2-2h-28z\"/></svg>","star":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"M 29.076427,13 C 27.07099,13 25.265015,13.849486 24.000489,15.400018 22.735638,13.849486 20.929717,13 18.924226,13 c -3.824028,0 -6.924056,3.527699 -6.924056,7.879464 0,1.169239 0.181517,2.294438 0.499416,3.368916 0,0 0.288262,0.969489 0.543625,1.503181 C 15.961777,32.575228 24.000001,37 24.000001,37 c 0,0 8.038277,-4.42489 10.956789,-11.248439 0,0 0.376573,-0.909192 0.543625,-1.503181 0.303543,-1.079444 0.499415,-2.199677 0.499415,-3.368916 C 35.99983,16.527699 32.899802,13 29.075774,13 Z\"/></svg>","add_node":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><g transform=\"matrix(2,0,0,2,2,2)\"><rect x=\"1\" y=\"1.5\" width=\"20\" height=\"20\" rx=\"2\" ry=\"2\" style=\"opacity:.2\"/><rect x=\"1\" y=\"1\" width=\"20\" height=\"20\" rx=\"2\" ry=\"2\" style=\"fill:#8f0000\"/><path d=\"m16 4.5c-1.089917 0-1.965678 0.8644607-1.994141 1.9472656-0.259877 0.00303-0.536293 0.014784-0.828125 0.056641-0.483779 0.0693912-0.991221 0.2037792-1.421875 0.5117184-0.430653 0.3079392-0.756364 0.8384928-0.755859 1.484375 4.67e-4 0.5972023-0.233059 0.9469493-0.652344 1.2519531-0.4192839 0.3050039-1.0411899 0.5137349-1.6855466 0.6308599-0.2951134 0.053642-0.5648036 0.094607-0.8476563 0.117187h-0.8144531v-1c0-1.108-0.892-2-2-2h-4v1h4c0.554 0 1 0.446 1 1v3c0 0.554-0.446 1-1 1h-4v1h4c1.108 0 2-0.892 2-2v-1h0.8105469c0.2869259 0.02115 0.561609 0.05025 0.8613281 0.103516 0.6456253 0.11475 1.2680526 0.32094 1.6875 0.626953 0.419447 0.306012 0.655506 0.659036 0.654297 1.267578-0.0022 1.114463 0.398236 1.988208 0.998047 2.589844 0.59981 0.601635 1.368446 0.942138 2.109375 1.144531 0.686045 0.187401 1.349086 0.253379 1.878906 0.27539 0.004251 1.104317 0.894649 1.992188 2 1.992188h3v-1h-3c-0.664752 0-1-0.357368-1-1v-3c0-0.554 0.446-1 1-1h3v-1h-3c-1.108 0-2 0.892-2 2v2.001953c-0.466202-0.02149-1.038762-0.07691-1.615234-0.234375-0.631888-0.172607-1.235752-0.457104-1.664063-0.886719-0.428311-0.429614-0.708791-0.993369-0.707031-1.878906 0.0018-0.911113-0.450833-1.630452-1.064453-2.078125-0.247895-0.180853-0.523042-0.318229-0.806641-0.435547 0.278474-0.116306 0.549059-0.250304 0.792969-0.427734 0.611745-0.445007 1.065159-1.1576923 1.064453-2.060547-2.77e-4 -0.3541178 0.112441-0.510667 0.337891-0.671875 0.225449-0.161208 0.591006-0.2778434 0.982421-0.3339844 0.232773-0.0333866 0.462065-0.0441 0.679688-0.046875v2.0527344c0 1.108 0.892 2 2 2h5v-1h-5c-0.554 0-1-0.446-1-1v-3c0-0.6608856 0.379021-1 1-1h5v-1z\" style=\"opacity:.2\"/><path d=\"m16 4c-1.089917 0-1.965678 0.8644607-1.994141 1.9472656-0.259877 0.00303-0.536293 0.014784-0.828125 0.056641-0.483779 0.0693912-0.991221 0.2037792-1.421875 0.5117184-0.430653 0.3079392-0.756364 0.8384928-0.755859 1.484375 4.67e-4 0.5972023-0.233059 0.9469493-0.652344 1.2519531-0.4192839 0.3050038-1.0411899 0.5137353-1.6855466 0.6308594-0.2951134 0.0536425-0.5648036 0.094608-0.8476563 0.1171875h-0.8144531v-1c0-1.108-0.892-2-2-2h-4v1h4c0.554 0 1 0.446 1 1v3c0 0.554-0.446 1-1 1h-4v1h4c1.108 0 2-0.892 2-2v-1h0.8105469c0.2869259 0.02115 0.561609 0.05025 0.8613281 0.103516 0.6456253 0.11475 1.2680526 0.32094 1.6875 0.626953 0.419447 0.306012 0.655506 0.659036 0.654297 1.267578-0.0022 1.114463 0.398236 1.988208 0.998047 2.589844 0.59981 0.601635 1.368446 0.942138 2.109375 1.144531 0.686045 0.187401 1.349086 0.253379 1.878906 0.27539 0.004251 1.104317 0.894649 1.992188 2 1.992188h3v-1h-3c-0.664752 0-1-0.357368-1-1v-3c0-0.554 0.446-1 1-1h3v-1h-3c-1.108 0-2 0.892-2 2v2.001953c-0.466202-0.02149-1.038762-0.07691-1.615234-0.234375-0.631888-0.172607-1.235752-0.457104-1.664063-0.886719-0.428311-0.429614-0.708791-0.993369-0.707031-1.878906 0.0018-0.911113-0.450833-1.630452-1.064453-2.078125-0.247895-0.180853-0.523042-0.318229-0.806641-0.435547 0.278474-0.116306 0.549059-0.250304 0.792969-0.427734 0.611745-0.4450072 1.065159-1.1576923 1.064453-2.060547-2.77e-4 -0.3541178 0.112441-0.510667 0.337891-0.671875 0.225449-0.161208 0.591006-0.2778434 0.982421-0.3339844 0.232773-0.0333866 0.462065-0.0441 0.679688-0.046875v2.0527344c0 1.108 0.892 2 2 2h5v-1h-5c-0.554 0-1-0.446-1-1v-3c0-0.6608856 0.379021-1 1-1h5v-1z\" style=\"fill:#ffffff\"/><path d=\"m3 1c-1.108 0-2 0.892-2 2v0.5c0-1.108 0.892-2 2-2h16c1.108 0 2 0.892 2 2v-0.5c0-1.108-0.892-2-2-2z\" style=\"fill:#ffffff;opacity:.1\"/></g></svg>","variable":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path fill=\"#e44545\" d=\"m24 4h-18c-1.108 0-2 0.892-2 2v18h20z\"/><path fill=\"#38ac52\" d=\"m24 4h18c1.108 0 2 0.892 2 2v18h-20z\"/><path fill=\"#f2ae37\" d=\"m24 44h-18c-1.108 0-2-0.892-2-2v-18h20z\"/><path fill=\"#3776f2\" d=\"m24 44h18c1.108 0 2-0.892 2-2v-18h-20z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m6 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h36c1.108 0 2 0.892 2 2v-1c0-1.108-0.892-2-2-2h-36z\"/><path opacity=\".2\" d=\"m6 45c-1.108 0-2-0.892-2-2v-1c0 1.108 0.892 2 2 2h36c1.108 0 2-0.892 2-2v1c0 1.108-0.892 2-2 2h-36z\"/></svg>","array_var":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 14,5 H 28 L 40,17 V 39 C 40,42.32 37.32,45 34,45 H 14 C 10.68,45 8,42.32 8,39 V 11 C 8,7.68 10.68,5 14,5 Z\"/><path style=\"fill:#4ba425\" d=\"m 14,4 h 14 l 12,12 v 22 c 0,3.32 -2.68,6 -6,6 H 14 C 10.68,44 8,41.32 8,38 V 10 C 8,6.68 10.68,4 14,4 Z\"/><rect style=\"opacity:0.2\" width=\"13\" height=\"10\" x=\"24\" y=\"27\" rx=\"1\"/><path style=\"fill:#419021\" d=\"M 30,4 H 40 V 14 Z\"/><path style=\"opacity:0.2\" d=\"M 14,20 C 13.446,20 13,20.446 13,21 V 31 C 13,31.554 13.446,32 14,32 H 31 C 31.554,32 32,31.554 32,31 V 21 C 32,20.446 31.554,20 31,20 Z M 15,22 H 19 V 24 H 15 Z M 20,22 H 25 V 24 H 20 Z M 26,22 H 30 V 24 H 26 Z M 15,25 H 19 V 27 H 15 Z M 20,25 H 25 V 27 H 20 Z M 26,25 H 30 V 27 H 26 Z M 15,28 H 19 V 30 H 15 Z M 20,28 H 25 V 30 H 20 Z M 26,28 H 30 V 30 H 26 Z\"/><path style=\"fill:#dff6d4\" d=\"M 14,19 C 13.446,19 13,19.446 13,20 V 30 C 13,30.554 13.446,31 14,31 H 31 C 31.554,31 32,30.554 32,30 V 20 C 32,19.446 31.554,19 31,19 Z M 15,21 H 19 V 23 H 15 Z M 20,21 H 25 V 23 H 20 Z M 26,21 H 30 V 23 H 26 Z M 15,24 H 19 V 26 H 15 Z M 20,24 H 25 V 26 H 20 Z M 26,24 H 30 V 26 H 26 Z M 15,27 H 19 V 29 H 15 Z M 20,27 H 25 V 29 H 20 Z M 26,27 H 30 V 29 H 26 Z\"/><rect style=\"fill:#b1e59b\" width=\"13\" height=\"10\" x=\"24\" y=\"26\" rx=\"1\"/><path style=\"fill:#5aba30\" d=\"m 28,27 v 8 h 2 v -8 z m -3,2 v 6 h 2 v -6 z m 6,4 v 2 h 2 v -2 z m 3,-2 v 4 h 2 v -4 z\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 14 4 C 10.68 4 8 6.68 8 10 L 8 11 C 8 7.68 10.68 5 14 5 L 28 5 L 40 17 L 40 16 L 28 4 L 14 4 z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 30 4 L 31 5 L 40 5 L 40 4 L 30 4 z\"/></svg>","sensor":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><g fill=\"#8e8e8e\"><g><rect width=\"2\" height=\"40\" x=\"27\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"23\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"19\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"15\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"31\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"35\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"39\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"11\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"7\" y=\"-44\" transform=\"rotate(90)\"/></g><rect width=\"2\" height=\"40\" x=\"23\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"19\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"15\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"11\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"27\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"31\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"35\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"7\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"39\" y=\"4\"/></g><rect fill=\"#b7b7b7\" width=\"36\" height=\"36\" x=\"-42\" y=\"-42\" rx=\"1.8\" ry=\"2.25\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path fill=\"#fff\" opacity=\".2\" d=\"m8.25 6c-1.2465 0-2.25 0.8036-2.25 1.8008v1c0-0.9972 1.0035-1.8008 2.25-1.8008h31.5c1.246 0 2.25 0.8036 2.25 1.8008v-1c0-0.9972-1.004-1.8008-2.25-1.8008h-31.5z\"/><path opacity=\".2\" d=\"m6 40.199v1c0 0.997 1.0035 1.801 2.25 1.801h31.5c1.246 0 2.25-0.804 2.25-1.801v-1c0 0.997-1.004 1.801-2.25 1.801h-31.5c-1.2465 0-2.25-0.804-2.25-1.801z\"/><path style=\"fill-rule:evenodd;opacity:0.5\" d=\"m 24.0001,9.99987 c -2.216,0 -4,1.784 -4,4 v 10 c 0,0.027 0.007,0.051 0.008,0.078 a 8,8 0 0 0 -4.008,6.922 8,8 0 0 0 8,8 8,8 0 0 0 8,-8 8,8 0 0 0 -4.008,-6.926 c 10e-4,-0.025 0.008,-0.049 0.008,-0.074 v -10 c 0,-2.216 -1.784,-4 -4,-4 z m 0,2 c 1.108,0 2,0.892 2,2 v 11.352 a 6,6 0 0 1 4,5.648 6,6 0 0 1 -6,6 6,6 0 0 1 -6,-6 6,6 0 0 1 4,-5.65 v -11.35 c 0,-1.108 0.892,-2 2,-2 z\"/><path style=\"opacity:0.2\" d=\"M 22.0001,21.0004 V 26.35 c -2.395,0.846 -3.997,3.11 -4,5.65 0,3.3137 2.6863,6 6,6 3.3137,0 6,-2.6863 6,-6 -0.0036,-2.5396 -1.6056,-4.8019 -4,-5.6484 v -5.352 z\"/><path style=\"fill:#f75f5f\" d=\"m 22.0001,19.99987 v 5.3496 c -2.395,0.846 -3.997,3.11 -4,5.65 0,3.3137 2.6863,6 6,6 3.3137,0 6,-2.6863 6,-6 -0.0036,-2.5396 -1.6056,-4.8019 -4,-5.6484 v -5.352 z\"/></svg>","sensor_preset":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><g fill=\"#8e8e8e\"><g><rect width=\"2\" height=\"40\" x=\"27\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"23\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"19\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"15\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"31\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"35\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"39\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"11\" y=\"-44\" transform=\"rotate(90)\"/><rect width=\"2\" height=\"40\" x=\"7\" y=\"-44\" transform=\"rotate(90)\"/></g><rect width=\"2\" height=\"40\" x=\"23\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"19\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"15\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"11\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"27\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"31\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"35\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"7\" y=\"4\"/><rect width=\"2\" height=\"40\" x=\"39\" y=\"4\"/></g><rect fill=\"#b7b7b7\" width=\"36\" height=\"36\" x=\"-42\" y=\"-42\" rx=\"1.8\" ry=\"2.25\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path fill=\"#fff\" opacity=\".2\" d=\"m8.25 6c-1.2465 0-2.25 0.8036-2.25 1.8008v1c0-0.9972 1.0035-1.8008 2.25-1.8008h31.5c1.246 0 2.25 0.8036 2.25 1.8008v-1c0-0.9972-1.004-1.8008-2.25-1.8008h-31.5z\"/><path opacity=\".2\" d=\"m6 40.199v1c0 0.997 1.0035 1.801 2.25 1.801h31.5c1.246 0 2.25-0.804 2.25-1.801v-1c0 0.997-1.004 1.801-2.25 1.801h-31.5c-1.2465 0-2.25-0.804-2.25-1.801z\"/><path style=\"fill-rule:evenodd;opacity:0.5\" d=\"m 24.0001,9.99987 c -2.216,0 -4,1.784 -4,4 v 10 c 0,0.027 0.007,0.051 0.008,0.078 a 8,8 0 0 0 -4.008,6.922 8,8 0 0 0 8,8 8,8 0 0 0 8,-8 8,8 0 0 0 -4.008,-6.926 c 10e-4,-0.025 0.008,-0.049 0.008,-0.074 v -10 c 0,-2.216 -1.784,-4 -4,-4 z m 0,2 c 1.108,0 2,0.892 2,2 v 11.352 a 6,6 0 0 1 4,5.648 6,6 0 0 1 -6,6 6,6 0 0 1 -6,-6 6,6 0 0 1 4,-5.65 v -11.35 c 0,-1.108 0.892,-2 2,-2 z\"/><path style=\"opacity:0.2\" d=\"M 22.0001,21.0004 V 26.35 c -2.395,0.846 -3.997,3.11 -4,5.65 0,3.3137 2.6863,6 6,6 3.3137,0 6,-2.6863 6,-6 -0.0036,-2.5396 -1.6056,-4.8019 -4,-5.6484 v -5.352 z\"/><path style=\"fill:#f75f5f\" d=\"m 22.0001,19.99987 v 5.3496 c -2.395,0.846 -3.997,3.11 -4,5.65 0,3.3137 2.6863,6 6,6 3.3137,0 6,-2.6863 6,-6 -0.0036,-2.5396 -1.6056,-4.8019 -4,-5.6484 v -5.352 z\"/></svg>","switch_el":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2;stroke:#4285f4;stroke-width:0;stroke-linecap:round;stroke-linejoin:round\" width=\"40\" height=\"36\" x=\"4\" y=\"7\" rx=\"2.435\" ry=\"2.378\"/><rect style=\"fill:#00d093;stroke:#4285f4;stroke-width:0;stroke-linecap:round;stroke-linejoin:round\" width=\"40\" height=\"36\" x=\"4\" y=\"6\" rx=\"2.435\" ry=\"2.378\"/><rect style=\"opacity:0.3\" width=\"32\" height=\"6\" x=\"8\" y=\"34\" rx=\"1\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"8\" y=\"13\" rx=\"1\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"6\" x=\"8\" y=\"12\" rx=\"1\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"8\" y=\"23\" rx=\"1\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"6\" x=\"8\" y=\"22\" rx=\"1\"/><path style=\"opacity:0.2;fill:#ffffff;stroke:#4285f4;stroke-width:0;stroke-linecap:round;stroke-linejoin:round\" d=\"M 6.4355469 6 C 5.0865932 6 4 7.0612789 4 8.3789062 L 4 9.3789062 C 4 8.0612789 5.0865932 7 6.4355469 7 L 41.564453 7 C 42.913407 7 44 8.0612789 44 9.3789062 L 44 8.3789062 C 44 7.0612789 42.913407 6 41.564453 6 L 6.4355469 6 z\"/></svg>","list_el":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"32\" height=\"35\" x=\"8\" y=\"10\" rx=\"3.171\" ry=\"3.115\"/><path style=\"fill:#989898\" d=\"M 24 3 A 4 4 0 0 0 20 7 A 4 4 0 0 0 24 11 A 4 4 0 0 0 28 7 A 4 4 0 0 0 24 3 z M 24 5 A 2 2 0 0 1 26 7 A 2 2 0 0 1 24 9 A 2 2 0 0 1 22 7 A 2 2 0 0 1 24 5 z\"/><rect style=\"fill:#c48f61\" width=\"32\" height=\"35\" x=\"8\" y=\"9\" rx=\"3.171\" ry=\"3.115\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 11.171875 9 C 9.4149158 9 8 10.389649 8 12.115234 L 8 13.115234 C 8 11.389649 9.4149158 10 11.171875 10 L 36.828125 10 C 38.585084 10 40 11.389649 40 13.115234 L 40 12.115234 C 40 10.389649 38.585084 9 36.828125 9 L 11.171875 9 z\"/><rect style=\"fill:#ffffff\" width=\"26\" height=\"30\" x=\"11\" y=\"11\"/><path style=\"fill:#989898\" d=\"M 17.333984 7 C 16.595317 7 16 7.6363054 16 8.4277344 L 16 10.572266 L 16 12 L 32 12 L 32 10.572266 L 32 8.4277344 C 32 7.6363054 31.404683 7 30.666016 7 L 26 7 A 2 2 0 0 1 24 9 A 2 2 0 0 1 22 7 L 17.333984 7 z\"/><path style=\"fill:none;stroke:#5f5f5f;stroke-width:3;stroke-linecap:round\" d=\"M 15.419966,26.499995 17.526319,28.007057 20.5,24.496472\"/><path style=\"fill:none;stroke:#c8c8c8;stroke-width:3;stroke-linecap:round\" d=\"m 25.5,17.49985 h 7.9\"/><path style=\"fill:none;stroke:#5f5f5f;stroke-width:3;stroke-linecap:round\" d=\"m 15.419966,17.499995 2.106352,1.507062 2.973681,-3.510585\"/><path style=\"fill:none;stroke:#5f5f5f;stroke-width:3;stroke-linecap:round\" d=\"m 15.419966,35.500005 2.106352,1.507053 2.973681,-3.510586\"/><path style=\"fill:none;stroke:#c8c8c8;stroke-width:3;stroke-linecap:round\" d=\"m 25.5,26.49985 h 7.9\"/><path style=\"fill:none;stroke:#c8c8c8;stroke-width:3;stroke-linecap:round\" d=\"m 25.5,35.49985 h 7.9\"/><rect style=\"opacity:0.2\" width=\"26\" height=\"1\" x=\"11\" y=\"41\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 24 3 A 4 4 0 0 0 20 7 L 17.333984 7 C 16.595317 7 16 7.6363054 16 8.4277344 L 16 9.4277344 C 16 8.6363054 16.595317 8 17.333984 8 L 20 8 A 4 4 0 0 1 24 4 A 4 4 0 0 1 28 8 L 30.666016 8 C 31.404683 8 32 8.6363054 32 9.4277344 L 32 8.4277344 C 32 7.6363054 31.404683 7 30.666016 7 L 28 7 A 4 4 0 0 0 24 3 z M 25.935547 7.4960938 A 2 2 0 0 1 24 9 A 2 2 0 0 1 22.064453 7.5039062 A 2 2 0 0 0 22 8 A 2 2 0 0 0 24 10 A 2 2 0 0 0 26 8 A 2 2 0 0 0 25.935547 7.4960938 z\"/></svg>","condition":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"fill:#3c7fb0\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"2\" ry=\"2\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 6,4 C 4.892,4 4,4.892 4,6 V 7 C 4,5.892 4.892,5 6,5 h 36 c 1.108,0 2,0.892 2,2 V 6 C 44,4.892 43.108,4 42,4 Z\"/><path style=\"opacity:0.2\" d=\"m 4,42 v 1 c 0,1.108 0.892,2 2,2 h 36 c 1.108,0 2,-0.892 2,-2 v -1 c 0,1.108 -0.892,2 -2,2 H 6 C 4.892,44 4,43.108 4,42 Z\"/><rect style=\"opacity:0.4;fill:#ffffff\" width=\"13\" height=\"4\" x=\"23\" y=\"22\" rx=\"2\" ry=\"2\"/><rect style=\"opacity:0.4;fill:#ffffff\" width=\"22\" height=\"4\" x=\"14\" y=\"30\" rx=\"2\" ry=\"2\"/><rect style=\"opacity:0.4;fill:#ffffff\" width=\"22\" height=\"4\" x=\"14\" y=\"14\" rx=\"2\" ry=\"2\"/><circle style=\"opacity:0.2\" cx=\"16\" cy=\"17\" r=\"4\"/><circle style=\"fill:#ffffff\" cx=\"16\" cy=\"16\" r=\"4\"/><circle style=\"opacity:0.2\" cx=\"16\" cy=\"33\" r=\"4\"/><circle style=\"fill:#ffffff\" cx=\"16\" cy=\"32\" r=\"4\"/><circle style=\"opacity:0.2\" cx=\"22\" cy=\"25\" r=\"4\"/><circle style=\"fill:#ffffff\" cx=\"22\" cy=\"24\" r=\"4\"/></svg>","serial_prog":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"fill:#e4e4e4\" d=\"M 4,15.9 4,40 c 0,1.108 0.892,2 2,2 l 36,0 c 1.108,0 2,-0.892 2,-2 l 0,-24.1 z\"/><path style=\"opacity:0.2\" d=\"M 44,17 44,9 C 44,7.892 43.108,7 42,7 L 6,7 C 4.892,7 4,7.892 4,9 l 0,8 z\"/><path style=\"fill:#f54b3e\" d=\"M 44,16 44,8 C 44,6.892 43.108,6 42,6 L 6,6 C 4.892,6 4,6.892 4,8 l 0,8 z\"/><path fill=\"#fff\" style=\"opacity:0.2\" d=\"m6 6c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h36c1.108 0 2 0.892 2 2v-1c0-1.108-0.892-2-2-2h-36z\"/><path opacity=\".2\" d=\"m4 40v1c0 1.108 0.892 2 2 2h36c1.108 0 2-0.892 2-2v-1c0 1.108-0.892 2-2 2h-36c-1.108 0-2-0.892-2-2z\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"33\" y=\"26\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"17\" y=\"26\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"9\" y=\"26\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"25\" y=\"34\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"33\" y=\"34\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"17\" y=\"34\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"9\" y=\"34\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"25\" y=\"18\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"33\" y=\"18\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"17\" y=\"18\"/><rect style=\"opacity:0.2\" width=\"6\" height=\"6\" x=\"9\" y=\"18\"/><circle style=\"opacity:0.2\" cx=\"28\" cy=\"30\" r=\"3\"/><circle style=\"fill:#f54b3e\" cx=\"28\" cy=\"29\" r=\"3\"/><circle style=\"opacity:0.2\" cx=\"12\" cy=\"12\" r=\"2\"/><circle style=\"fill:#ffffff\" cx=\"12\" cy=\"11\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"36\" cy=\"12\" r=\"2\"/><circle style=\"fill:#ffffff\" cx=\"36\" cy=\"11\" r=\"2\"/></svg>","counter_prog":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 6,5 h 36 c 1.108,0 2,0.892 2,2 v 29.30703 l -2.223816,4.54089 c -0.487322,0.995078 -1.025365,1.47298 -2,2 L 35.79627,45 H 6 C 4.892,45 4,44.108 4,43 V 7 C 4,5.892 4.892,5 6,5 Z\"/><path style=\"fill:#666666\" d=\"M 42,44 C 43.108,44 44,43.108 44,42 V 24 H 23 V 44 Z\"/><path style=\"fill:#8c8c8c\" d=\"M 6,44 C 4.892,44 4,43.108 4,42 V 23 H 24 V 44 Z\"/><path style=\"fill:#a6a6a6\" d=\"M 4,24 V 6 C 4,4.892 4.892,4 6,4 H 25 V 24 Z\"/><path style=\"fill:#595959\" d=\"M 24,4 V 24 H 44 V 6 C 44,4.892 43.108,4 42,4 Z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 6,4 C 4.892,4 4,4.892 4,6 V 7 C 4,5.892 4.892,5 6,5 H 42 C 43.108,5 44,5.892 44,7 V 6 C 44,4.892 43.108,4 42,4 Z\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"36\" r=\"12\"/><circle style=\"fill:#07ce8e\" cx=\"35\" cy=\"35\" r=\"12\"/><path style=\"fill:#ffffff\" d=\"M 31,32 V 34 H 39 V 32 Z M 31,36 V 38 H 39 V 36 Z\"/><path style=\"opacity:0.2\" d=\"m 14,11.999938 v 3 h -3 v 2 h 3 v 3 h 2 v -3 h 3 v -2 h -3 v -3 z m 17,3 v 2 h 8 v -2 z m -20,15.585938 -1.4140625,1.414062 0.7070315,0.707031 2.292969,2.292969 -2.292969,2.292969 L 9.5859375,37.999938 11,39.414 11.707031,38.706969 14,36.414 16.292969,38.706969 17,39.414 18.414062,37.999938 17.707031,37.292907 15.414062,34.999938 17.707031,32.706969 18.414062,31.999938 17,30.585876 16.292969,31.292907 14,33.585876 11.707031,31.292907 Z\"/><path style=\"fill:#ffffff\" d=\"M 14 11 L 14 14 L 11 14 L 11 16 L 14 16 L 14 19 L 16 19 L 16 16 L 19 16 L 19 14 L 16 14 L 16 11 L 14 11 z M 31 14 L 31 16 L 39 16 L 39 14 L 31 14 z M 11 29.585938 L 9.5859375 31 L 10.292969 31.707031 L 12.585938 34 L 10.292969 36.292969 L 9.5859375 37 L 11 38.414062 L 11.707031 37.707031 L 14 35.414062 L 16.292969 37.707031 L 17 38.414062 L 18.414062 37 L 17.707031 36.292969 L 15.414062 34 L 17.707031 31.707031 L 18.414062 31 L 17 29.585938 L 16.292969 30.292969 L 14 32.585938 L 11.707031 30.292969 L 11 29.585938 z\"/></svg>","timer_prog":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect opacity=\".2\" width=\"12\" height=\"12\" x=\"-6.7\" y=\"11.18\" rx=\"2\" ry=\"2\" transform=\"rotate(-45)\"/><rect fill=\"#048ede\" width=\"12\" height=\"12\" x=\"-5.99\" y=\"10.48\" rx=\"2\" ry=\"2\" transform=\"rotate(-45)\"/><path fill=\"#fff\" opacity=\".1\" d=\"m11.658 3.9824c-0.51124 0-1.0223 0.19615-1.4141 0.58789l-5.6561 5.6567c-0.52079 0.52079-0.6872 1.2516-0.51562 1.9141 0.086649-0.33366 0.25327-0.6517 0.51562-0.91406l5.6561-5.6567c0.78347-0.78347 2.0446-0.78347 2.8281 0l5.6582 5.6562c0.2624 0.2624 0.42899 0.58034 0.51562 0.91406 0.1715-0.66238 0.0051-1.3933-0.51562-1.9141l-5.658-5.6557c-0.391-0.3917-0.903-0.5879-1.414-0.5879z\"/><rect opacity=\".2\" width=\"40\" height=\"40\" x=\"4\" y=\"5\" rx=\"20\" ry=\"20\"/><rect fill=\"#07aef5\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"20\" ry=\"20\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.08 0-20 8.92-20 20 0 0.168 0.0076 0.333 0.0117 0.5 0.2647-10.846 9.0763-19.5 19.988-19.5s19.724 8.654 19.988 19.5c0.004-0.167 0.012-0.332 0.012-0.5 0-11.08-8.92-20-20-20z\"/><circle opacity=\".2\" cx=\"24\" cy=\"25\" r=\"15\"/><circle fill=\"#ffffff\" cx=\"24\" cy=\"24\" r=\"15\"/><rect fill=\"#ff8b29\" width=\"4\" height=\"14\" x=\"30.79\" y=\"-3.22\" rx=\"2\" ry=\"2\" transform=\"rotate(30)\"/><g opacity=\".1\" transform=\"translate(0,1)\"><circle cx=\"24\" cy=\"36\" r=\"2\"/><circle cx=\"24\" cy=\"12\" r=\"2\"/><circle cx=\"24\" cy=\"-12\" r=\"2\" transform=\"rotate(90)\"/><circle cx=\"24\" cy=\"-36\" r=\"2\" transform=\"rotate(90)\"/></g><ellipse opacity=\".1\" cx=\"24\" cy=\"25\" rx=\"3.999\" ry=\"4\"/><ellipse fill=\"#4d4d4d\" cx=\"24\" cy=\"24\" rx=\"4\" ry=\"4\"/><g fill=\"#4d4d4d\"><circle cx=\"24\" cy=\"36\" r=\"2\"/><circle cx=\"24\" cy=\"12\" r=\"2\"/><circle cx=\"24\" cy=\"-12\" r=\"2\" transform=\"rotate(90)\"/><circle cx=\"24\" cy=\"-36\" r=\"2\" transform=\"rotate(90)\"/></g></svg>","assistant":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 9.7441409,8.9998446 C 9.3618111,9.0002684 8.9962814,9.1597313 8.7324222,9.4392977 L 3.3867189,15.097501 c -0.1555286,0.164932 -0.2619908,0.365106 -0.3242188,0.580077 -0.037059,0.128023 -0.062529,0.258862 -0.0625,0.394533 -10e-7,6.48e-4 -10e-8,0.0013 0,0.002 v 21.625 c 0,1.414577 0.9064454,2.511554 1.7070313,2.916016 0.8005859,0.40446 1.5585938,0.384766 1.5585938,0.384766 H 38.253908 c 0.38233,-4.25e-4 0.749812,-0.159887 1.013671,-0.439454 l 5.345703,-5.658203 c 0.06954,-0.07374 0.128021,-0.154516 0.179688,-0.240235 0.052,-0.08627 0.09238,-0.178279 0.125,-0.273436 C 44.9686,34.240863 45.00003,34.086741 45,33.927626 v -21.627 C 45,10.886048 44.091602,9.7890708 43.291015,9.3846102 42.490431,8.9801488 41.732424,8.9998446 41.732424,8.9998446 Z\"/><path style=\"fill:#4cdb5d\" d=\"M 9.7447924,8.000151 C 9.3624626,8.0005748 8.9969328,8.1589564 8.7330735,8.4385228 L 3.3864583,14.096833 c -0.2481512,0.263155 -0.3865365,0.612722 -0.3864582,0.976204 l 4.1155867,10.76782 C 7.6206224,27.162207 4.9582755,36.408161 5.7588613,36.812623 6.5594472,37.217083 10,35 10,35 l 26,1 c 0.38233,-4.25e-4 1.736141,-0.720433 2,-1 l 6.613542,-1.097 C 44.861693,33.639844 45.000079,33.290275 45,32.926793 V 11.300832 C 45,9.8862537 44.092514,8.7895682 43.291927,8.3851077 42.491341,7.9806463 41.733334,8.000151 41.733334,8.000151 Z\"/><path style=\"fill:#31ae3e\" d=\"m 3.061524,14.678274 c -0.036822,0.127641 -0.061552,0.259992 -0.061523,0.395218 v 21.624887 c 0,1.414577 0.9071556,2.512802 1.7077414,2.917264 0.8005859,0.40446 1.5585938,0.384189 1.5585938,0.384189 H 38.254794 c 0.382331,-4.25e-4 0.748481,-0.15977 1.012341,-0.439336 l 5.346945,-5.658059 c 0.139276,-0.147697 0.238841,-0.323544 0.303888,-0.512865 z\"/><path style=\"opacity:0.1\" d=\"M 3.0625,14.677734 C 3.0256783,14.805376 2.9999709,14.938992 3,15.074219 v 1 c -2.91e-5,-0.135227 0.025678,-0.268843 0.0625,-0.396485 l 41.318359,18.470704 0.232422,-0.246094 c 0.139276,-0.147697 0.23964,-0.324351 0.304688,-0.513672 z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 9.7441406,8 C 9.3618108,8.0004238 8.9962812,8.1598867 8.7324219,8.4394531 L 3.3867188,14.097656 C 3.1385675,14.360811 2.9999217,14.708784 3,15.072266 l 0.1464844,0.382812 C 3.208991,15.325486 3.2865665,15.203864 3.3867188,15.097656 L 8.7324219,9.4394531 C 8.9962812,9.1598867 9.3618108,9.0004238 9.7441406,9 H 41.732422 c 0,0 0.758008,-0.019696 1.558594,0.3847656 C 44.091603,9.7892261 45,10.886203 45,12.300781 v -1 C 45,9.8862029 44.091603,8.7892261 43.291016,8.3847656 42.49043,7.9803042 41.732422,8 41.732422,8 Z\"/><path style=\"opacity:0.2\" d=\"M 21.822432,16 17,34 h 3.015675 l 1.070812,-4 h 5.827026 l 1.070812,4 H 31 L 26.177568,16 Z M 24,19.125 26.10946,27 h -4.21892 z\"/><path style=\"fill:#ffffff\" d=\"M 21.822432,15 17,33 h 3.015675 l 1.070812,-4 h 5.827026 l 1.070812,4 H 31 L 26.177568,15 Z M 24,18.125 26.10946,26 h -4.21892 z\"/></svg>","youtube":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 20.710958,38.974835 c -6.61137,-0.125659 -9.29483,-0.236612 -10.9357502,-0.452161 -1.20335,-0.158076 -1.79431,-0.312183 -2.46082,-0.641719 -1.10082,-0.544259 -1.78544,-1.303201 -2.27951,-2.526969 -0.45172,-1.118836 -0.63565,-2.007476 -0.80445,-3.886686 -0.19049,-2.120698 -0.20538,-2.504621 -0.22516,-5.80883 -0.0233,-3.88576 0.0236,-5.15909 0.28455,-7.738247 0.13684,-1.352125 0.33628,-2.250726 0.71103,-3.203634 0.34129,-0.867795 0.65288,-1.346721 1.21955,-1.874493 0.7122,-0.663311 1.49437,-1.066538 2.48179,-1.2794 1.4738402,-0.317725 8.1353702,-0.562695 15.3012502,-0.562695 7.165881,0 13.827411,0.24497 15.301251,0.562695 1.06587,0.229777 1.84815,0.654198 2.61141,1.416801 0.59738,0.596864 0.90506,1.139213 1.27121,2.240835 0.37728,1.135093 0.52197,2.139642 0.73635,5.112325 0.1018,1.411685 0.10178,7.910134 0,9.321124 -0.11911,1.650636 -0.26528,3.12057 -0.36261,3.64654 -0.25022,1.352245 -0.74166,2.618321 -1.29573,3.338169 -0.38014,0.493871 -1.13056,1.082328 -1.75807,1.378621 -0.63541,0.300025 -1.2408,0.448768 -2.21675,0.544677 -3.02421,0.297189 -12.259171,0.51418 -17.579501,0.413047 z\"/><path style=\"fill:#fa2235\" d=\"m 20.710958,37.974834 c -6.61137,-0.125659 -9.29483,-0.236612 -10.9357502,-0.452161 -1.20335,-0.158076 -1.79431,-0.312183 -2.46082,-0.641719 -1.10082,-0.544259 -1.78544,-1.303201 -2.27951,-2.526969 -0.45172,-1.118836 -0.63565,-2.007476 -0.80445,-3.886686 -0.19049,-2.120698 -0.20538,-2.504621 -0.22516,-5.80883 -0.0233,-3.88576 0.0236,-5.15909 0.28455,-7.738247 0.13684,-1.352125 0.33628,-2.250726 0.71103,-3.203634 0.34129,-0.867795 0.65288,-1.346721 1.21955,-1.874493 0.7122,-0.663311 1.49437,-1.066538 2.48179,-1.2794 C 10.176028,10.24497 16.837558,10 24.003438,10 c 7.165881,0 13.827411,0.24497 15.301251,0.562695 1.06587,0.229777 1.84815,0.654198 2.61141,1.416801 0.59738,0.596864 0.90506,1.139213 1.27121,2.240835 0.37728,1.135093 0.52197,2.139642 0.73635,5.112325 0.1018,1.411685 0.10178,7.910134 0,9.321124 -0.11911,1.650636 -0.26528,3.12057 -0.36261,3.64654 -0.25022,1.352245 -0.74166,2.618321 -1.29573,3.338169 -0.38014,0.493871 -1.13056,1.082328 -1.75807,1.378621 -0.63541,0.300025 -1.2408,0.448768 -2.21675,0.544677 -3.02421,0.297189 -12.259171,0.51418 -17.579501,0.413047 z\"/><path style=\"opacity:0.2\" d=\"m 24.452263,28.397685 c 5.669439,-3.386921 5.547539,-3.312636 5.547539,-3.380633 0,-0.06363 -9.92357,-6.051366 -9.971956,-6.016909 -0.03268,0.02329 -0.03876,11.951433 -0.0066,11.989072 0.01208,0.01392 0.04644,0.01445 0.0763,0.0011 0.02987,-0.01327 1.98932,-1.17997 4.354226,-2.59276 z\"/><path style=\"fill:#ffffff\" d=\"m 24.452263,27.397687 c 5.669439,-3.386921 5.547539,-3.312636 5.547539,-3.380633 0,-0.06363 -9.92357,-6.051366 -9.971956,-6.016909 -0.03268,0.02329 -0.03876,11.951433 -0.0066,11.989072 0.01208,0.01392 0.04644,0.01445 0.0763,0.0011 0.02987,-0.01327 1.98932,-1.17997 4.354226,-2.59276 z\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 24.003906 10 C 16.838026 10 10.176965 10.244775 8.703125 10.5625 C 7.715705 10.775362 6.9329031 11.178486 6.2207031 11.841797 C 5.6540331 12.369569 5.34129 12.849002 5 13.716797 C 4.62525 14.669705 4.4259025 15.567797 4.2890625 16.919922 C 4.0281125 19.499079 3.9825594 20.772443 4.0058594 24.658203 C 4.0069096 24.833636 4.0106691 24.854007 4.0117188 25.013672 C 4.0004811 21.753034 4.0474033 20.308414 4.2890625 17.919922 C 4.4259025 16.567797 4.62525 15.669705 5 14.716797 C 5.34129 13.849002 5.6540331 13.369569 6.2207031 12.841797 C 6.9329031 12.178486 7.715705 11.775362 8.703125 11.5625 C 10.176965 11.244775 16.838026 11 24.003906 11 C 31.169787 11 37.830848 11.244775 39.304688 11.5625 C 40.370557 11.792277 41.152756 12.217866 41.916016 12.980469 C 42.513396 13.577333 42.82135 14.119081 43.1875 15.220703 C 43.56478 16.355796 43.709448 17.359348 43.923828 20.332031 C 43.970197 20.975045 43.991969 22.701878 43.996094 24.494141 C 44.001034 22.351559 43.979262 20.100747 43.923828 19.332031 C 43.709448 16.359348 43.56478 15.355796 43.1875 14.220703 C 42.82135 13.119081 42.513396 12.577333 41.916016 11.980469 C 41.152756 11.217866 40.370557 10.792277 39.304688 10.5625 C 37.830848 10.244775 31.169787 10 24.003906 10 z\"/></svg>","script":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 10,5 C 8.892,5 8,5.892 8,7 v 36 c 0,1.108 0.892,2 2,2 h 28 c 1.108,0 2,-0.892 2,-2 V 17 L 29,16 28,5 Z\"/><path fill=\"#4f4f4f\" d=\"m10 4c-1.108 0-2 0.892-2 2v36c0 1.108 0.892 2 2 2h28c1.108 0 2-0.892 2-2v-26l-11-1-1-11z\"/><path fill=\"#fff\" opacity=\".1\" d=\"m10 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h18l11 11h1l-12-12z\"/><path style=\"opacity:0.2\" d=\"m 28,5 v 10 c 0,1.1046 0.89543,2 2,2 h 10 z\"/><path fill=\"#696969\" d=\"m28 4v10c0 1.1046 0.89543 2 2 2h10l-12-12z\"/><path style=\"opacity:0.2\" d=\"m 18.984691,22.999626 c -0.551387,0.0086 -0.99174,0.461192 -0.984346,1.01169 v 2.98819 h -2.988193 c -1.349536,-0.0192 -1.349536,2.019064 0,1.999941 h 2.988193 v 3.99988 h -2.988193 c -1.349536,-0.0192 -1.349536,2.019064 0,1.99994 h 2.988193 v 2.988191 c -0.0192,1.350056 2.019063,1.350056 1.99994,0 v -2.988191 h 3.99988 v 2.988191 c -0.0192,1.350056 2.019064,1.350056 1.999941,0 v -2.988191 h 2.98791 c 1.349536,0.0192 1.349536,-2.019065 0,-1.99994 h -2.98791 v -3.99988 h 2.98791 c 1.349536,0.0192 1.349536,-2.019064 0,-1.999941 h -2.98791 v -2.98819 c 0.0076,-0.562716 -0.451971,-1.020478 -1.015594,-1.01169 -0.55139,0.0086 -0.991741,0.461192 -0.984347,1.01169 v 2.98819 h -3.99988 v -2.98819 c 0.0076,-0.562716 -0.451971,-1.020478 -1.015594,-1.01169 z m 13.999582,0 c -0.55153,0.0086 -0.991938,0.461248 -0.984347,1.01169 v 9.975982 c -0.0192,1.349579 2.019064,1.349579 1.99994,0 v -9.975982 c 0.0078,-0.562656 -0.451828,-1.020478 -1.015593,-1.01169 z m -12.983988,5.999821 h 3.99988 v 3.99988 h -3.99988 z m 12.999612,7.999761 c -0.55227,0 -0.999971,0.4477 -0.999971,0.99997 0,0.552267 0.447701,0.99997 0.999971,0.99997 0.552267,0 0.999969,-0.447703 0.999969,-0.99997 0,-0.55227 -0.447702,-0.99997 -0.999969,-0.99997 z\"/><path style=\"fill:#ffffff\" d=\"m 18.984691,21.999626 c -0.551387,0.0086 -0.99174,0.461192 -0.984346,1.01169 v 2.98819 h -2.988193 c -1.349536,-0.0192 -1.349536,2.019064 0,1.999941 h 2.988193 v 3.99988 h -2.988193 c -1.349536,-0.0192 -1.349536,2.019064 0,1.99994 h 2.988193 v 2.988191 c -0.0192,1.350056 2.019063,1.350056 1.99994,0 v -2.988191 h 3.99988 v 2.988191 c -0.0192,1.350056 2.019064,1.350056 1.999941,0 v -2.988191 h 2.98791 c 1.349536,0.0192 1.349536,-2.019065 0,-1.99994 h -2.98791 v -3.99988 h 2.98791 c 1.349536,0.0192 1.349536,-2.019064 0,-1.999941 h -2.98791 v -2.98819 c 0.0076,-0.562716 -0.451971,-1.020478 -1.015594,-1.01169 -0.55139,0.0086 -0.991741,0.461192 -0.984347,1.01169 v 2.98819 h -3.99988 v -2.98819 c 0.0076,-0.562716 -0.451971,-1.020478 -1.015594,-1.01169 z m 13.999582,0 c -0.55153,0.0086 -0.991938,0.461248 -0.984347,1.01169 v 9.975982 c -0.0192,1.349579 2.019064,1.349579 1.99994,0 v -9.975982 c 0.0078,-0.562656 -0.451828,-1.020478 -1.015593,-1.01169 z m -12.983988,5.999821 h 3.99988 v 3.99988 h -3.99988 z m 12.999612,7.999761 c -0.55227,0 -0.999971,0.4477 -0.999971,0.99997 0,0.552267 0.447701,0.99997 0.999971,0.99997 0.552267,0 0.999969,-0.447703 0.999969,-0.99997 0,-0.55227 -0.447702,-0.99997 -0.999969,-0.99997 z\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"40\" x=\"4\" y=\"5\" rx=\"12\" ry=\"12\"/><rect style=\"fill:#4f4f4f\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"12\" ry=\"12\"/><path style=\"opacity:0.15\" d=\"M 7.0605469 8 C 6.51133 8.6137751 6.0217989 9.2815683 5.6074219 10 L 42.392578 10 C 41.978201 9.2815683 41.48867 8.6137751 40.939453 8 L 7.0605469 8 z M 4.1679688 14 C 4.0596319 14.650532 4 15.31779 4 16 L 44 16 C 44 15.31779 43.940368 14.650532 43.832031 14 L 4.1679688 14 z M 4 20 L 4 22 L 44 22 L 44 20 L 4 20 z M 4 26 L 4 28 L 44 28 L 44 26 L 4 26 z M 4 32 C 4 32.68221 4.0596319 33.349468 4.1679688 34 L 43.832031 34 C 43.940368 33.349468 44 32.68221 44 32 L 4 32 z M 5.6074219 38 C 6.0217989 38.718432 6.51133 39.386225 7.0605469 40 L 40.939453 40 C 41.48867 39.386225 41.978201 38.718432 42.392578 38 L 5.6074219 38 z\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 16 4 C 9.352 4 4 9.352 4 16 L 4 17 C 4 10.352 9.352 5 16 5 L 32 5 C 38.648 5 44 10.352 44 17 L 44 16 C 44 9.352 38.648 4 32 4 L 16 4 z\"/><path style=\"opacity:0.2;fill:none;stroke:#000000;stroke-width:4;stroke-linejoin:round\" d=\"m 4,25.000451 h 6 l 5,-10 4,18 7,-22 5,26 6,-12 h 7\"/><path style=\"fill:none;stroke:#00e441;stroke-width:4;stroke-linejoin:round\" d=\"m 4,24 h 6 l 5,-10 4,18 7,-22 5,26 6,-12 h 7\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 26.117188 8.0039062 A 2.0002 2.0002 0 0 0 24.09375 9.3945312 L 19.34375 24.324219 L 16.953125 13.566406 A 2.0002 2.0002 0 0 0 13.210938 13.105469 L 8.7636719 22 L 4 22 L 4 23 L 8.7636719 23 L 13.210938 14.105469 A 2.0002 2.0002 0 0 1 16.953125 14.566406 L 19.34375 25.324219 L 24.09375 10.394531 A 2.0002 2.0002 0 0 1 26.117188 9.0039062 A 2.0002 2.0002 0 0 1 27.964844 10.623047 L 31.849609 30.826172 L 35.210938 24.105469 A 2.0002 2.0002 0 0 1 37 23 L 44 23 L 44 22 L 37 22 A 2.0002 2.0002 0 0 0 35.210938 23.105469 L 31.849609 29.826172 L 27.964844 9.6230469 A 2.0002 2.0002 0 0 0 26.117188 8.0039062 z\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 25.747647,5.0005266 c -0.3455,-0.002 -0.48017,0.27174 -1.18109,2.405 l -0.696345,2.11951 -1.064512,0.0962 c -0.585471,0.0529 -1.260479,0.13684 -1.500039,0.18662 -0.316711,0.0658 -0.464457,0.0665 -0.541477,0.002 -0.05824,-0.0484 -0.551446,-0.84785 -1.096079,-1.7766 -1.088427,-1.85607 -1.311635,-2.15299 -1.617706,-2.15299 -0.321655,0 -2.476043,0.85836 -2.633,1.04904 -0.07702,0.0936 -0.138975,0.28314 -0.137676,0.42143 9.99e-4,0.13829 0.194697,1.1526 0.429742,2.25388 0.235056,1.1012904 0.41342,2.0383904 0.396308,2.0824404 -0.01708,0.044 -0.273515,0.23092 -0.569767,0.41533 -0.296252,0.18441 -0.832543,0.57187 -1.19172,0.86101 -0.359166,0.28914 -0.687204,0.52577 -0.729001,0.52577 -0.04176,0 -0.882052,-0.45538 -1.867266,-1.01197 -2.0257619,-1.14443 -2.1228109,-1.188 -2.4085934,-1.07923 -0.3087587,0.11751 -1.8230525,2.04075 -1.8230525,2.31536 0,0.29762 0.072425,0.39201 1.6173965,2.11107 0.7386612,0.82186 1.3429924,1.5524 1.3429924,1.62346 0,0.071 -0.156627,0.4439 -0.348018,0.82847 -0.1913908,0.38457 -0.4454963,0.95783 -0.5647621,1.27399 -0.1192659,0.31615 -0.261378,0.61194 -0.3158213,0.65717 -0.060837,0.0506 -0.9522789,0.0913 -2.313582,0.10591 -2.7311473,0.0293 -2.4910173,-0.10371 -2.7484793,1.52193 -0.099696,0.62967 -0.1833592,1.24001 -0.1858066,1.35627 -0.00899,0.43313 0.1751877,0.53007 2.3978143,1.26195 l 2.1160475,0.69675 0.093802,1.03965 c 0.051646,0.57178 0.1326919,1.25003 0.1801825,1.50723 0.04755,0.25721 0.066631,0.49966 0.042556,0.53876 -0.024175,0.0391 -0.8427029,0.54435 -1.8191366,1.12287 -0.9764437,0.57853 -1.8563978,1.13911 -1.9554148,1.24568 -0.098997,0.10658 -0.1800226,0.28887 -0.1800226,0.40516 0,0.34021 0.8725518,2.48853 1.0657607,2.62401 0.2525971,0.1771 0.4711696,0.15115 2.6539377,-0.31506 1.0996955,-0.23488 2.0358116,-0.4116 2.0802746,-0.39265 0.04445,0.019 0.231729,0.27584 0.416307,0.57083 0.184568,0.29498 0.575091,0.8349 0.867767,1.19968 0.364161,0.45389 0.516043,0.70529 0.480999,0.79671 -0.02817,0.0735 -0.481129,0.89753 -1.006542,1.83121 -1.076899,1.91372 -1.138046,2.04689 -1.067789,2.32709 0.07183,0.28656 2.053213,1.87057 2.338896,1.86985 0.294653,-7.4e-4 0.434767,-0.10814 2.086049,-1.60125 0.803853,-0.72685 1.522215,-1.33204 1.596298,-1.34485 0.07412,-0.0128 0.457494,0.1365 0.852143,0.33195 0.394649,0.19545 0.996633,0.45399 1.337678,0.57442 0.341045,0.12042 0.627167,0.22324 0.635858,0.22855 0.009,0.005 0.03566,1.04501 0.06004,2.31035 0.05434,2.82575 -0.07612,2.57947 1.502386,2.83504 1.186155,0.19204 1.654448,0.19255 1.84477,0.002 0.06633,-0.0664 0.43235,-1.06944 0.813233,-2.22886 l 0.69243,-2.10793 0.796041,-0.0613 c 0.437864,-0.0337 1.120234,-0.11458 1.516292,-0.17974 0.716954,-0.11796 0.72075,-0.11766 0.869175,0.0613 0.08202,0.0989 0.593882,0.93663 1.137646,1.86171 0.543764,0.92508 1.065781,1.74504 1.159993,1.82213 0.257971,0.21109 0.442739,0.17847 1.688662,-0.29738 1.188214,-0.45382 1.425666,-0.61927 1.424867,-0.99304 -2.4e-4,-0.11626 -0.194917,-1.13012 -0.432709,-2.2531 -0.237793,-1.12298 -0.415158,-2.06979 -0.39412,-2.10387 0.02108,-0.0341 0.296731,-0.23661 0.612742,-0.45021 0.316001,-0.2136 0.844641,-0.60958 1.174677,-0.87978 0.330047,-0.2702 0.633201,-0.4913 0.673689,-0.49135 0.04046,-6e-5 0.904599,0.46305 1.920242,1.02917 2.076338,1.15733 2.064571,1.15199 2.339215,1.08298 0.292236,-0.0734 1.867736,-2.05607 1.867736,-2.3504 0,-0.27535 -0.06663,-0.36124 -1.637865,-2.11247 -0.705426,-0.78624 -1.293674,-1.49463 -1.3072,-1.57434 -0.01359,-0.0797 0.121793,-0.43636 0.300667,-0.79249 0.178864,-0.35613 0.435707,-0.92709 0.570696,-1.26883 0.13498,-0.34174 0.280468,-0.65739 0.323324,-0.70144 0.04635,-0.0476 0.983486,-0.0963 2.312333,-0.12014 2.131901,-0.0382 2.242016,-0.0477 2.401401,-0.20743 0.130823,-0.1311 0.209032,-0.42634 0.360824,-1.3616 0.106599,-0.6568 0.194388,-1.27142 0.195027,-1.36565 0.003,-0.38072 -0.225545,-0.49672 -2.399063,-1.21893 l -2.120273,-0.70442 -0.09021,-1.03511 c -0.04965,-0.56928 -0.130235,-1.24649 -0.179084,-1.50489 -0.04885,-0.2584 -0.06883,-0.5021 -0.04435,-0.54173 0.02448,-0.0396 0.843183,-0.5443 1.819297,-1.12146 0.976114,-0.57716 1.855778,-1.13732 1.954785,-1.24474 0.099,-0.10742 0.180023,-0.28526 0.180023,-0.39531 0,-0.31559 -0.859126,-2.45753 -1.048569,-2.6143 -0.240689,-0.19917 -0.406387,-0.1831 -2.319835,0.2251 -2.246672,0.4793 -2.367826,0.50119 -2.45016,0.44412 -0.03856,-0.0267 -0.242658,-0.31072 -0.453648,-0.63121 -0.21099,-0.32049 -0.596189,-0.8431 -0.856049,-1.16136 -0.25986,-0.31825 -0.472508,-0.61128 -0.472568,-0.65107 -5e-5,-0.0398 0.464067,-0.9048 1.031546,-1.92225 0.56747,-1.01744 1.054443,-1.92625 1.082164,-2.01955 0.0959,-0.32274 -0.10599,-0.57356 -1.112322,-1.3816104 -1.072454,-0.86115 -1.260798,-0.93861 -1.643809,-0.67579 -0.108807,0.0747 -0.869905,0.74144 -1.69131,1.4817304 -0.821415,0.74029 -1.551196,1.3461 -1.621782,1.3461 -0.07063,0 -0.442649,-0.15747 -0.82682,-0.34994 -0.38417,-0.19246 -0.932559,-0.43184 -1.218601,-0.53187 -0.838018,-0.29306 -0.800087,-0.17012 -0.800417,-2.5911504 -2.7e-4,-1.92457 -0.01279,-2.11392 -0.15423,-2.34618 -0.0927,-0.1522 -0.243686,-0.27177 -0.379744,-0.30067 -0.34575,-0.0734 -2.288748,-0.36603 -2.437184,-0.36699 z\"/><path style=\"fill:#9d60ff\" d=\"m 25.747647,4.0005334 c -0.3455,-0.002 -0.48017,0.27174 -1.18109,2.405 l -0.696345,2.11951 -1.064512,0.0962 c -0.585471,0.0529 -1.260479,0.13684 -1.500039,0.18662 -0.316711,0.0658 -0.464457,0.0665 -0.541477,0.002 -0.05824,-0.0484 -0.551446,-0.84785 -1.096079,-1.7766 -1.088427,-1.85607 -1.311635,-2.15299 -1.617706,-2.15299 -0.321655,0 -2.476043,0.85836 -2.633,1.04904 -0.07702,0.0936 -0.138975,0.28314 -0.137676,0.42143 9.99e-4,0.13829 0.194697,1.1526 0.429742,2.25388 0.235056,1.10129 0.41342,2.0383906 0.396308,2.0824406 -0.01708,0.044 -0.273515,0.23092 -0.569767,0.41533 -0.296252,0.18441 -0.832543,0.57187 -1.19172,0.86101 -0.359166,0.28914 -0.687204,0.52577 -0.729001,0.52577 -0.04176,0 -0.882052,-0.45538 -1.867266,-1.01197 -2.0257619,-1.14443 -2.1228109,-1.188 -2.4085934,-1.07923 -0.3087587,0.11751 -1.8230525,2.04075 -1.8230525,2.31536 0,0.29762 0.072425,0.39201 1.6173965,2.11107 0.7386612,0.82186 1.3429924,1.5524 1.3429924,1.62346 0,0.071 -0.156627,0.4439 -0.348018,0.82847 -0.1913908,0.38457 -0.4454963,0.95783 -0.5647621,1.27399 -0.1192659,0.31615 -0.261378,0.61194 -0.3158213,0.65717 -0.060837,0.0506 -0.9522789,0.0913 -2.313582,0.10591 -2.7311473,0.0293 -2.4910173,-0.10371 -2.7484793,1.52193 -0.099696,0.62967 -0.1833592,1.24001 -0.1858066,1.35627 -0.00899,0.43313 0.1751877,0.53007 2.3978143,1.26195 l 2.1160475,0.69675 0.093802,1.03965 c 0.051646,0.57178 0.1326919,1.25003 0.1801825,1.50723 0.04755,0.25721 0.066631,0.49966 0.042556,0.53876 -0.024175,0.0391 -0.8427029,0.54435 -1.8191366,1.12287 -0.9764437,0.57853 -1.8563978,1.13911 -1.9554148,1.24568 -0.098997,0.10658 -0.1800226,0.28887 -0.1800226,0.40516 0,0.34021 0.8725518,2.48853 1.0657607,2.62401 0.2525971,0.1771 0.4711696,0.15115 2.6539377,-0.31506 1.0996955,-0.23488 2.0358116,-0.4116 2.0802746,-0.39265 0.04445,0.019 0.231729,0.27584 0.416307,0.57083 0.184568,0.29498 0.575091,0.8349 0.867767,1.19968 0.364161,0.45389 0.516043,0.70529 0.480999,0.79671 -0.02817,0.0735 -0.481129,0.89753 -1.006542,1.83121 -1.076899,1.91372 -1.138046,2.04689 -1.067789,2.32709 0.07183,0.28656 2.053213,1.87057 2.338896,1.86985 0.294653,-7.4e-4 0.434767,-0.10814 2.086049,-1.60125 0.803853,-0.72685 1.522215,-1.33204 1.596298,-1.34485 0.07412,-0.0128 0.457494,0.1365 0.852143,0.33195 0.394649,0.19545 0.996633,0.45399 1.337678,0.57442 0.341045,0.12042 0.627167,0.22324 0.635858,0.22855 0.009,0.005 0.03566,1.04501 0.06004,2.31035 0.05434,2.82575 -0.07612,2.57947 1.502386,2.83504 1.186155,0.19204 1.654448,0.19255 1.84477,0.002 0.06633,-0.0664 0.43235,-1.06944 0.813233,-2.22886 l 0.69243,-2.10793 0.796041,-0.0613 c 0.437864,-0.0337 1.120234,-0.11458 1.516292,-0.17974 0.716954,-0.11796 0.72075,-0.11766 0.869175,0.0613 0.08202,0.0989 0.593882,0.93663 1.137646,1.86171 0.543764,0.92508 1.065781,1.74504 1.159993,1.82213 0.257971,0.21109 0.442739,0.17847 1.688662,-0.29738 1.188214,-0.45382 1.425666,-0.61927 1.424867,-0.99304 -2.4e-4,-0.11626 -0.194917,-1.13012 -0.432709,-2.2531 -0.237793,-1.12298 -0.415158,-2.06979 -0.39412,-2.10387 0.02108,-0.0341 0.296731,-0.23661 0.612742,-0.45021 0.316001,-0.2136 0.844641,-0.60958 1.174677,-0.87978 0.330047,-0.2702 0.633201,-0.4913 0.673689,-0.49135 0.04046,-6e-5 0.904599,0.46305 1.920242,1.02917 2.076338,1.15733 2.064571,1.15199 2.339215,1.08298 0.292236,-0.0734 1.867736,-2.05607 1.867736,-2.3504 0,-0.27535 -0.06663,-0.36124 -1.637865,-2.11247 -0.705426,-0.78624 -1.293674,-1.49463 -1.3072,-1.57434 -0.01359,-0.0797 0.121793,-0.43636 0.300667,-0.79249 0.178864,-0.35613 0.435707,-0.92709 0.570696,-1.26883 0.13498,-0.34174 0.280468,-0.65739 0.323324,-0.70144 0.04635,-0.0476 0.983486,-0.0963 2.312333,-0.12014 2.131901,-0.0382 2.242016,-0.0477 2.401401,-0.20743 0.130823,-0.1311 0.209032,-0.42634 0.360824,-1.3616 0.106599,-0.6568 0.194388,-1.27142 0.195027,-1.36565 0.003,-0.38072 -0.225545,-0.49672 -2.399063,-1.21893 l -2.120273,-0.70442 -0.09021,-1.03511 c -0.04965,-0.56928 -0.130235,-1.24649 -0.179084,-1.50489 -0.04885,-0.2584 -0.06883,-0.5021 -0.04435,-0.54173 0.02448,-0.0396 0.843183,-0.5443 1.819297,-1.12146 0.976114,-0.57716 1.855778,-1.13732 1.954785,-1.24474 0.099,-0.10742 0.180023,-0.28526 0.180023,-0.39531 0,-0.31559 -0.859126,-2.45753 -1.048569,-2.6143 -0.240689,-0.19917 -0.406387,-0.1831 -2.319835,0.2251 -2.246672,0.4793 -2.367826,0.50119 -2.45016,0.44412 -0.03856,-0.0267 -0.242658,-0.31072 -0.453648,-0.63121 -0.21099,-0.32049 -0.596189,-0.8431 -0.856049,-1.16136 -0.25986,-0.31825 -0.472508,-0.61128 -0.472568,-0.65107 -5e-5,-0.0398 0.464067,-0.9048 1.031546,-1.92225 0.56747,-1.01744 1.054443,-1.9262506 1.082164,-2.0195506 0.0959,-0.32274 -0.10599,-0.57356 -1.112322,-1.38161 -1.072454,-0.86115 -1.260798,-0.93861 -1.643809,-0.67579 -0.108807,0.0747 -0.869905,0.74144 -1.69131,1.48173 -0.821415,0.74029 -1.551196,1.3461006 -1.621782,1.3461006 -0.07063,0 -0.442649,-0.15747 -0.82682,-0.34994 -0.38417,-0.1924606 -0.932559,-0.4318406 -1.218601,-0.5318706 -0.838018,-0.29306 -0.800087,-0.17012 -0.800417,-2.59115 -2.7e-4,-1.92457 -0.01279,-2.11392 -0.15423,-2.34618 -0.0927,-0.1522 -0.243686,-0.27177 -0.379744,-0.30067 -0.34575,-0.0734 -2.288748,-0.36603 -2.437184,-0.36699 z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 25.748047 4 C 25.402547 3.998 25.267326 4.27299 24.566406 6.40625 L 23.871094 8.5253906 L 22.806641 8.6210938 C 22.22117 8.6739937 21.544247 8.7588137 21.304688 8.8085938 C 20.987976 8.8743937 20.840692 8.8750469 20.763672 8.8105469 C 20.705432 8.7621469 20.212602 7.9619531 19.667969 7.0332031 C 18.579542 5.1771331 18.356852 4.8808594 18.050781 4.8808594 C 17.729126 4.8808594 15.574926 5.7390075 15.417969 5.9296875 C 15.340949 6.0232875 15.277998 6.2132725 15.279297 6.3515625 C 15.279571 6.3895408 15.370278 6.8169286 15.396484 6.9707031 C 15.404283 6.9587447 15.409771 6.9396498 15.417969 6.9296875 C 15.574926 6.7390075 17.729126 5.8808594 18.050781 5.8808594 C 18.356852 5.8808594 18.579542 6.1771331 19.667969 8.0332031 C 20.212602 8.9619531 20.705432 9.7621469 20.763672 9.8105469 C 20.840692 9.8750469 20.987976 9.8743937 21.304688 9.8085938 C 21.544247 9.7588138 22.22117 9.6739937 22.806641 9.6210938 L 23.871094 9.5253906 L 24.566406 7.40625 C 25.267326 5.27299 25.402547 4.998 25.748047 5 C 25.896483 5.00096 27.839797 5.2937875 28.185547 5.3671875 C 28.321605 5.3960875 28.471753 5.5157688 28.564453 5.6679688 C 28.705893 5.9002287 28.71848 6.0891019 28.71875 8.0136719 C 28.71908 10.434702 28.681513 10.312409 29.519531 10.605469 C 29.805573 10.705499 30.354111 10.944259 30.738281 11.136719 C 31.122452 11.329189 31.493823 11.486328 31.564453 11.486328 C 31.635039 11.486328 32.366085 10.880915 33.1875 10.140625 C 34.008905 9.4003346 34.768146 8.7329031 34.876953 8.6582031 C 35.259964 8.3953831 35.44903 8.4728344 36.521484 9.3339844 C 36.97064 9.694641 37.240365 9.9343215 37.414062 10.128906 C 37.454741 10.04797 37.629109 9.735834 37.634766 9.7167969 C 37.730666 9.3940569 37.527816 9.1420344 36.521484 8.3339844 C 35.44903 7.4728344 35.259964 7.3953831 34.876953 7.6582031 C 34.768146 7.7329031 34.008905 8.400335 33.1875 9.140625 C 32.366085 9.880915 31.635039 10.486328 31.564453 10.486328 C 31.493823 10.486328 31.122452 10.329189 30.738281 10.136719 C 30.354111 9.9442581 29.805573 9.7054988 29.519531 9.6054688 C 28.681513 9.3124087 28.71908 9.4347019 28.71875 7.0136719 C 28.71848 5.0891019 28.705893 4.9002288 28.564453 4.6679688 C 28.471753 4.5157688 28.321605 4.3960875 28.185547 4.3671875 C 27.839797 4.2937875 25.896483 4.00096 25.748047 4 z M 9.5507812 10.359375 C 9.4698422 10.352704 9.4112894 10.371245 9.3398438 10.398438 C 9.031085 10.515947 7.515625 12.438281 7.515625 12.712891 C 7.515625 12.862972 7.5414407 12.968885 7.7578125 13.25 C 8.198459 12.587606 9.1084044 11.486521 9.3398438 11.398438 C 9.6256262 11.289667 9.722285 11.332133 11.748047 12.476562 C 12.733261 13.033153 13.573474 13.488281 13.615234 13.488281 C 13.657031 13.488281 13.984584 13.252031 14.34375 12.962891 C 14.702927 12.673751 15.238904 12.285972 15.535156 12.101562 C 15.831408 11.917153 16.088389 11.7315 16.105469 11.6875 C 16.112693 11.668902 15.989517 11.090706 15.9375 10.808594 C 15.838277 10.890108 15.744367 10.971333 15.535156 11.101562 C 15.238904 11.285972 14.702927 11.673751 14.34375 11.962891 C 13.984584 12.252031 13.657031 12.488281 13.615234 12.488281 C 13.573474 12.488281 12.733261 12.033153 11.748047 11.476562 C 10.228725 10.61824 9.7935984 10.379387 9.5507812 10.359375 z M 35.828125 14.083984 C 35.754902 14.225243 35.519516 14.646313 35.519531 14.658203 C 35.519591 14.697993 35.732327 14.990344 35.992188 15.308594 C 36.252047 15.626854 36.638619 16.150213 36.849609 16.470703 C 37.060599 16.791193 37.264174 17.074862 37.302734 17.101562 C 37.385068 17.158632 37.505281 17.137503 39.751953 16.658203 C 41.665401 16.250003 41.831577 16.232471 42.072266 16.431641 C 42.209011 16.544802 42.689599 17.683297 42.949219 18.431641 C 43.044596 18.323524 43.121094 18.153985 43.121094 18.046875 C 43.121094 17.731285 42.261709 15.588411 42.072266 15.431641 C 41.831577 15.232471 41.665401 15.250003 39.751953 15.658203 C 37.505281 16.137503 37.385068 16.158633 37.302734 16.101562 C 37.264174 16.074862 37.060599 15.791193 36.849609 15.470703 C 36.638619 15.150213 36.252047 14.626854 35.992188 14.308594 C 35.902288 14.198494 35.899876 14.178606 35.828125 14.083984 z M 10.207031 17.087891 C 10.168712 17.170314 10.172191 17.188416 10.128906 17.275391 C 9.9375154 17.659961 9.6837189 18.234621 9.5644531 18.550781 C 9.4451872 18.866931 9.3024902 19.161801 9.2480469 19.207031 C 9.1872099 19.257631 8.29685 19.29789 6.9355469 19.3125 C 4.2043996 19.3418 4.4430089 19.210297 4.1855469 20.835938 C 4.0858509 21.465608 4.0024474 22.075146 4 22.191406 C 3.9974002 22.316661 4.0194146 22.413348 4.09375 22.505859 C 4.1273216 22.26141 4.1362726 22.147149 4.1855469 21.835938 C 4.4430089 20.210297 4.2043996 20.3418 6.9355469 20.3125 C 8.29685 20.29789 9.1872099 20.257631 9.2480469 20.207031 C 9.3024902 20.161801 9.4451872 19.866931 9.5644531 19.550781 C 9.6837189 19.234621 9.9375154 18.659961 10.128906 18.275391 C 10.320297 17.890821 10.476562 17.518266 10.476562 17.447266 C 10.476562 17.423089 10.328434 17.242372 10.207031 17.087891 z M 39.259766 21.751953 C 39.254428 21.756371 39.16727 21.806565 39.166016 21.808594 C 39.141536 21.848224 39.162087 22.091209 39.210938 22.349609 C 39.259787 22.608009 39.340975 23.286189 39.390625 23.855469 L 39.480469 24.890625 L 41.601562 25.59375 C 43.171441 26.115385 43.710304 26.321761 43.896484 26.539062 C 43.935789 26.266847 43.99966 25.862574 44 25.8125 C 44.003 25.43178 43.77508 25.31596 41.601562 24.59375 L 39.480469 23.890625 L 39.390625 22.855469 C 39.354244 22.438328 39.304709 22.077758 39.259766 21.751953 z M 8.7402344 27.291016 C 8.6443785 27.370909 7.9401 27.809325 7.0117188 28.359375 C 6.0352751 28.937905 5.1556576 29.498899 5.0566406 29.605469 C 4.9576436 29.712049 4.8769531 29.893476 4.8769531 30.009766 C 4.8769531 30.102603 4.9465085 30.338572 5.0449219 30.623047 C 5.0496022 30.617575 5.0518698 30.608652 5.0566406 30.603516 C 5.1556576 30.496946 6.0352751 29.937905 7.0117188 29.359375 C 7.9881524 28.780855 8.8059031 28.275428 8.8300781 28.236328 C 8.8541531 28.197228 8.8366125 27.954476 8.7890625 27.697266 C 8.7762675 27.62797 8.7566696 27.41112 8.7402344 27.291016 z M 37.783203 31.957031 C 37.636056 32.267422 37.523184 32.560645 37.535156 32.630859 C 37.548682 32.710569 38.138324 33.418838 38.84375 34.205078 C 39.619175 35.069333 40.019017 35.516976 40.234375 35.792969 C 40.384036 35.567842 40.480469 35.391202 40.480469 35.318359 C 40.480469 35.043009 40.414985 34.956308 38.84375 33.205078 C 38.359351 32.665186 38.008952 32.245157 37.783203 31.957031 z M 12.171875 34.986328 C 12.002931 35.301206 11.819773 35.641433 11.435547 36.324219 C 10.358648 38.237939 10.296931 38.372144 10.367188 38.652344 C 10.377924 38.695177 10.496052 38.807252 10.580078 38.898438 C 10.735279 38.581978 10.958116 38.172645 11.435547 37.324219 C 11.96096 36.390539 12.413236 35.567641 12.441406 35.494141 C 12.466948 35.42751 12.35474 35.23938 12.171875 34.986328 z M 32.056641 38.255859 C 32.018488 38.286204 31.898232 38.367806 31.892578 38.376953 C 31.87154 38.411033 32.049316 39.357489 32.287109 40.480469 C 32.453814 41.267735 32.517657 41.652208 32.589844 42.060547 C 32.671467 41.962658 32.71902 41.860671 32.71875 41.734375 C 32.71851 41.618115 32.524901 40.603449 32.287109 39.480469 C 32.148657 38.826625 32.126889 38.644876 32.056641 38.255859 z\"/><path style=\"opacity:0.2\" d=\"m 29.681283,16.00094 c 0.300582,0.0051 0.600008,0.02908 0.887965,0.05741 1.366994,0.08525 0.515943,1.103723 -0.318233,1.306846 -1.366293,0.389765 -1.358647,1.941227 -0.546962,2.915161 0.742782,1.261249 1.858766,0.06298 2.725242,-0.349616 1.291773,-0.214141 0.0441,1.580664 -0.36647,2.020602 -0.615366,0.951536 -1.662696,1.407933 -2.739648,1.243784 -1.352034,-0.193545 -2.302892,0.958432 -3.195342,1.826838 -2.514148,2.343712 -5.073382,4.908193 -7.602556,7.479475 -0.37181,0.318261 -0.777839,0.681204 -1.064082,1.088407 -1.389444,1.305141 -3.461423,-0.776134 -1.909317,-2.443402 3.214653,-2.96043 6.517965,-6.368988 9.488287,-9.266302 0.486143,-0.476125 0.94007,-0.97957 1.250408,-1.599396 0.524672,-1.086712 -0.03483,-2.53849 0.937783,-3.408543 0.639567,-0.729264 1.551176,-0.88618 2.452925,-0.871264 z\"/><path style=\"fill:#f1f1f1\" d=\"m 29.681283,15.000941 c 0.300582,0.0051 0.600008,0.02908 0.887965,0.05741 1.366994,0.08525 0.515943,1.103723 -0.318233,1.306846 -1.366293,0.389765 -1.358647,1.941227 -0.546962,2.915161 0.742782,1.261249 1.858766,0.06298 2.725242,-0.349616 1.291773,-0.214141 0.0441,1.580664 -0.36647,2.020602 -0.615366,0.951536 -1.662696,1.407933 -2.739648,1.243784 -1.352034,-0.193545 -2.302892,0.958432 -3.195342,1.826838 -2.514148,2.343712 -5.073382,4.908193 -7.602556,7.479475 -0.37181,0.318261 -0.777839,0.681204 -1.064082,1.088407 -1.389444,1.305141 -3.461423,-0.776134 -1.909317,-2.443402 3.214653,-2.96043 6.517965,-6.368988 9.488287,-9.266302 0.486143,-0.476125 0.94007,-0.97957 1.250408,-1.599396 0.524672,-1.086712 -0.03483,-2.53849 0.937783,-3.408543 0.639567,-0.729264 1.551176,-0.88618 2.452925,-0.871264 z\"/><path style=\"opacity:0.2\" d=\"m 21.683862,16.026205 c 0.949538,-0.125972 1.964318,0.205704 2.65449,0.92 -0.1834,0.386239 -1.305679,0.194507 -1.710349,0.733077 -0.602642,0.519102 -1.639079,1.656909 -0.867232,2.44242 3.001306,2.934133 6.625175,6.535247 9.607344,9.49336 0.543923,0.686866 1.487092,1.142858 1.631885,2.09831 -0.177842,0.952028 -1.009955,1.632779 -1.670776,2.205948 -0.295228,0.158835 -0.698638,0.07392 -0.930657,-0.173853 -3.954957,-4.227042 -6.755527,-7.777866 -10.37411,-11.833642 -0.443369,-0.38231 -1.203702,-0.343128 -1.191403,0.457875 0.500349,0.870383 -0.765933,1.381286 -1.166923,2.021174 -0.460526,0.341408 -0.778336,-0.323266 -1.116452,-0.566286 C 16.051981,23.163884 15.023256,22.751129 15,21.815286 c 0.570094,-0.569146 1.042702,-1.965379 1.905101,-1.604515 0.855966,-0.394979 0.498239,-1.837101 1.408438,-2.330289 0.718324,-0.594094 1.650794,-0.730582 2.308916,-1.491692 0.328225,-0.193938 0.689848,-0.31329 1.061407,-0.362585 z\"/><path style=\"fill:#ffffff\" d=\"m 21.683862,15.026206 c 0.949538,-0.125972 1.964318,0.205704 2.65449,0.92 -0.1834,0.386239 -1.305679,0.194507 -1.710349,0.733077 -0.602642,0.519102 -1.639079,1.656909 -0.867232,2.44242 3.001306,2.934133 6.625175,6.535247 9.607344,9.49336 0.543923,0.686866 1.487092,1.142858 1.631885,2.09831 -0.177842,0.952028 -1.009955,1.632779 -1.670776,2.205948 -0.295228,0.158835 -0.698638,0.07392 -0.930657,-0.173853 -3.954957,-4.227042 -6.755527,-7.777866 -10.37411,-11.833642 -0.443369,-0.38231 -1.203702,-0.343128 -1.191403,0.457875 0.500349,0.870383 -0.765933,1.381286 -1.166923,2.021174 -0.460526,0.341408 -0.778336,-0.323266 -1.116452,-0.566286 C 16.051981,22.163885 15.023256,21.75113 15,20.815287 c 0.570094,-0.569146 1.042702,-1.965379 1.905101,-1.604515 0.855966,-0.394979 0.498239,-1.837101 1.408438,-2.330289 0.718324,-0.594094 1.650794,-0.730582 2.308916,-1.491692 0.328225,-0.193938 0.689848,-0.31329 1.061407,-0.362585 z\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect x=\"4\" y=\"5\" width=\"40\" height=\"40\" ry=\"12\" style=\"opacity:.2\"/><rect x=\"4\" y=\"4\" width=\"40\" height=\"40\" ry=\"12\" style=\"fill:#7d54c6\"/><path d=\"m25 17.000216h4v-4l10 8-10 8v-4h-10v-4l-10 8 10 8v-4h4\" style=\"fill:none;opacity:.1;stroke-linecap:round;stroke-linejoin:round;stroke-width:4;stroke:#000000\"/><path d=\"m25 16h4v-4l10 8-10 8v-4h-10v-4l-10 8 10 8v-4h4\" style=\"fill:none;stroke-linecap:round;stroke-linejoin:round;stroke-width:4;stroke:#5f20c7\"/><path d=\"m16 4c-6.648 0-12 5.352-12 12v1c0-6.648 5.352-12 12-12h16c6.648 0 12 5.352 12 12v-1c0-6.648-5.352-12-12-12h-16z\" style=\"fill:#ffffff;opacity:.1\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 10.328125,4.999714 c -0.7541694,2.448e-4 -1.3979087,0.5567195 -1.5175781,1.3125 -1.3962944,8.813711 -0.8682954,15.753019 0.6679687,21.167969 0.022885,0.08066 0.050647,0.144817 0.074219,0.222656 0.8612316,2.956984 2.0173876,5.463449 3.3300776,7.556641 0.694813,1.107932 1.428432,2.100531 2.177735,2.990234 9.22e-4,0.0011 0.001,0.0028 0.002,0.0039 3.27427,3.886296 6.833543,5.791186 8.613281,6.607422 0.371195,0.170216 0.794692,0.185024 1.175781,0.03906 2.93267,-1.123993 7.265355,-4.333774 10.607422,-10.509766 2.7033,-4.995627 4.67978,-11.910407 4.533204,-21.109375 -5.73e-4,-0.03595 -0.0045,-0.06998 -0.0059,-0.105469 C 39.948748,11.03138 39.79934,8.7691207 39.513672,6.3727609 A 1.5362629,1.5593002 0 0 0 37.990234,4.999714 H 31.84375 31.738281 Z\"/><path style=\"fill:#3f51b5\" d=\"M 10.32719,4.0000001 C 9.5730206,4.0002449 8.9305515,4.5560945 8.8108821,5.311875 c -1.3962944,8.813711 -0.8693082,15.75411 0.6669559,21.16906 0.867701,3.05843 2.236499,4.044239 3.583457,6.192073 0.694923,1.108108 1.250337,3.687704 1.999767,4.577516 3.275032,3.888506 6.834437,5.794718 8.614676,6.611184 0.371195,0.170216 0.793795,0.183841 1.174885,0.03788 2.93267,-1.123993 7.266689,-4.333608 10.608756,-10.5096 2.7033,-4.995627 4.679549,-11.91051 4.532972,-21.109478 C 39.957716,10.106903 38.389498,8.7890008 38.099406,6.3555301 38.006162,5.5726021 38.480989,4.934138 37.704012,4.9339065 L 31.843431,4.0001012 Z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 10.328125 4 C 9.5739556 4.0002448 8.9302163 4.5567195 8.8105469 5.3125 C 8.227233 8.994503 7.9845012 12.344941 8.0058594 15.398438 C 8.0394834 12.617201 8.2904233 9.5956319 8.8105469 6.3125 C 8.9302163 5.5567195 9.5739556 5.0002448 10.328125 5 L 31.84375 5 L 37.703125 5.9335938 C 37.908931 5.9336551 38.02392 5.9820562 38.087891 6.0625 C 38.107747 5.4197835 38.380159 4.9337955 37.703125 4.9335938 L 31.84375 4 L 10.328125 4 z M 38.132812 6.5742188 C 38.103996 6.8017193 38.064495 7.0606157 38.099609 7.3554688 C 38.389701 9.7889394 39.957547 11.107643 39.992188 13.28125 C 39.996373 13.543908 39.993384 13.797699 39.994141 14.056641 C 40.00235 13.473872 40.001784 12.883497 39.992188 12.28125 C 39.95862 10.174646 38.487742 8.8678344 38.132812 6.5742188 z\"/><path style=\"opacity:0.2\" d=\"M 31.738281 5 L 9.671875 27.066406 C 10.541743 29.659761 11.806982 30.674917 13.060547 32.673828 C 13.75547 33.781936 14.311117 36.360188 15.060547 37.25 C 15.216028 37.434605 15.372755 37.611344 15.529297 37.787109 L 39.990234 13.326172 C 39.98227 12.799717 39.96727 12.265761 39.945312 11.724609 C 39.686478 9.8672158 38.36404 8.5736761 38.099609 6.3554688 C 38.023574 5.7170368 38.313202 5.1824841 38.005859 5.0039062 A 1.5362629 1.5593002 0 0 0 37.990234 5 L 31.738281 5 z\"/><path style=\"fill:#ffffff\" d=\"M 31.738281 4 L 9.4335938 26.304688 C 10.305178 29.438519 11.510783 32.071954 12.882812 34.259766 C 13.578462 35.369033 14.312255 36.363381 15.0625 37.253906 L 39.990234 12.326172 C 39.957133 10.138167 39.805943 7.8247979 39.513672 5.3730469 A 1.5362629 1.5593002 0 0 0 37.990234 4 L 31.738281 4 z\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 10,5 C 8.892,5 8,5.892 8,7 V 43 C 8,44.108 8.892,45 10,45 H 38 C 39.108,45 40,44.108 40,43 V 17 L 28,5 Z\"/><path style=\"fill:#e4e4e4\" d=\"M 10,4 C 8.892,4 8,4.892 8,6 V 42 C 8,43.108 8.892,44 10,44 H 38 C 39.108,44 40,43.108 40,42 V 16 L 28,4 Z\"/><path style=\"opacity:0.2\" d=\"M 40,17 28,5 V 15 C 28,16.108 28.892,17 30,17 Z\"/><path style=\"fill:#fafafa\" d=\"M 40,16 28,4 V 14 C 28,15.108 28.892,16 30,16 Z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 10 4 C 8.892 4 8 4.892 8 6 L 8 7 C 8 5.892 8.892 5 10 5 L 28 5 L 28 4 L 10 4 z\"/><path style=\"fill:none;stroke:#000000;stroke-width:2;stroke-linejoin:round;opacity:0.5\" d=\"M 8,30 H 16 L 20,22 28,38 32,30 H 40\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect fill=\"#4f4f4f\" width=\"32\" height=\"12\" x=\"8\" y=\"18\"/><path fill=\"#e4e4e4\" d=\"m24 4c-9.349 0-17.137 6.36-19.35 15h38.7c-2.213-8.64-10.001-15-19.35-15zm-19.35 25c2.2124 8.64 10.001 15 19.35 15s17.137-6.36 19.35-15h-38.7z\"/><path opacity=\".2\" d=\"m4.9512 19c-0.1038 0.332-0.2139 0.661-0.3008 1h38.7c-0.087-0.339-0.197-0.668-0.301-1h-38.098zm-0.3008 11c2.2124 8.64 10.001 15 19.35 15s17.137-6.36 19.35-15h-0.301c-2.54 8.123-10.067 14-19.049 14s-16.509-5.877-19.049-14h-0.3006z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-9.349 0-17.137 6.36-19.35 15h0.3012c2.5402-8.123 10.067-14 19.049-14s16.509 5.877 19.049 14h0.301c-2.213-8.64-10.001-15-19.35-15zm-19.35 25c0.0869 0.339 0.197 0.668 0.3008 1h38.098c0.104-0.332 0.214-0.661 0.301-1h-38.7z\"/><circle opacity=\".2\" cx=\"24\" cy=\"25\" r=\"4\"/><circle fill=\"#ff6363\" cx=\"24\" cy=\"24\" r=\"4\"/><circle opacity=\".2\" cx=\"34\" cy=\"25\" r=\"4\"/><circle fill=\"#ff6363\" cx=\"34\" cy=\"24\" r=\"4\"/><circle opacity=\".2\" cx=\"14\" cy=\"25\" r=\"4\"/><circle fill=\"#ff6363\" cx=\"14\" cy=\"24\" r=\"4\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"26\" x=\"4\" y=\"17\" rx=\"2\" ry=\"2\"/><path style=\"fill:#4877b1\" d=\"M 4,34 C 4,35.108 4.892,36 6,36 H 42 C 43.108,36 44,35.108 44,34 V 12 C 44,10.892 43.108,10 42,10 H 24 C 21,10 20,6 17,6 H 6 C 4.892,6 4,6.892 4,8\"/><rect style=\"opacity:0.2\" width=\"40\" height=\"26\" x=\"4\" y=\"15\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#e4e4e4\" width=\"36\" height=\"16\" x=\"6\" y=\"13\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#5294e2\" width=\"40\" height=\"26\" x=\"4\" y=\"16\" rx=\"2\" ry=\"2\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 6,6 C 4.892,6 4,6.892 4,8 V 9 C 4,7.892 4.892,7 6,7 H 17 C 20,7 21,11 24,11 H 42 C 43.108,11 44,11.892 44,13 V 12 C 44,10.892 43.108,10 42,10 H 24 C 21,10 20,6 17,6 Z\"/><path style=\"fill:#1d344f\" d=\"M 17.5,29 H 19 V 35 H 23 V 31 H 26 V 35 H 30 V 29 H 31.5 L 24.5,22 Z\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"22\" x=\"4\" y=\"21\" rx=\"2\" ry=\"2\"/><path style=\"fill:#4877b1\" d=\"M 4,34 C 4,35.108 4.892,36 6,36 H 42 C 43.108,36 44,35.108 44,34 V 12 C 44,10.892 43.108,10 42,10 H 24 C 21,10 20,6 17,6 H 6 C 4.892,6 4,6.892 4,8\"/><rect style=\"opacity:0.2\" width=\"40\" height=\"22\" x=\"4\" y=\"19\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#e4e4e4\" width=\"36\" height=\"16\" x=\"6\" y=\"13\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#5294e2\" width=\"40\" height=\"22\" x=\"4\" y=\"20\" rx=\"2\" ry=\"2\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 6,6 C 4.892,6 4,6.892 4,8 V 9 C 4,7.892 4.892,7 6,7 H 17 C 20,7 21,11 24,11 H 42 C 43.108,11 44,11.892 44,13 V 12 C 44,10.892 43.108,10 42,10 H 24 C 21,10 20,6 17,6 Z\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-45\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-44\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,35 16,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,35 12,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,35 8,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,35 20,40\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"36\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"36\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"36\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"35\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"35\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"35\" r=\"2\"/></g><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-32\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-31\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,22 16,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,22 12,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,22 8,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,22 20,27\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"23\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"23\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"23\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"22\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"22\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"22\" r=\"2\"/></g><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-19\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-18\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,9 16,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,9 12,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,9 8,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,9 20,14\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"10\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"10\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"10\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"9\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"9\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"9\" r=\"2\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 6,5 C 4.892,5 4,5.892 4,7 V 8 C 4,6.892 4.892,6 6,6 H 42 C 43.108,6 44,6.892 44,8 V 7 C 44,5.892 43.108,5 42,5 Z\"/></g></svg>","save":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"40\" x=\"-45\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect fill=\"#4f4f4f\" width=\"40\" height=\"40\" x=\"-44\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"opacity:0.2\" width=\"32\" height=\"18\" x=\"8\" y=\"24\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#ffffff\" width=\"32\" height=\"18\" x=\"8\" y=\"23\" rx=\"2\" ry=\"2\"/><path fill=\"#ffae3f\" d=\"m40 36v3c0 1.108-0.892 2-2 2h-28c-1.108 0-2-0.892-2-2v-3z\"/><path style=\"opacity:0.2\" d=\"M 16,5 V 18 C 16,19.108 16.892,20 18,20 H 38 C 39.108,20 40,19.108 40,18 V 5 Z M 31,8 H 36 C 36.554,8 37,8.446 37,9 V 16 C 37,16.554 36.554,17 36,17 H 31 C 30.446,17 30,16.554 30,16 V 9 C 30,8.446 30.446,8 31,8 Z\"/><path style=\"fill:#b7b7b7\" d=\"M 16,4 V 17 C 16,18.108 16.892,19 18,19 H 38 C 39.108,19 40,18.108 40,17 V 4 Z M 31,7 H 36 C 36.554,7 37,7.446 37,8 V 15 C 37,15.554 36.554,16 36,16 H 31 C 30.446,16 30,15.554 30,15 V 8 C 30,7.446 30.446,7 31,7 Z\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"m6 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h36c1.108 0 2 0.892 2 2v-1c0-1.108-0.892-2-2-2h-36z\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path opacity=\".05\" d=\"m6 5c-1.108 0-2 0.892-2 2v17h40v-17c0-1.108-0.892-2-2-2h-36z\"/><rect fill=\"#687df9\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"2\" ry=\"2\"/><path style=\"opacity:0.2\" d=\"m 22,39 c -0.554,0 -1,-0.446 -1,-1 V 22 h -4 l 7,-9 7,9 h -4 v 16 c 0,0.554 -0.446,1 -1,1 z\"/><path style=\"fill:#ffffff\" d=\"m 22,38 c -0.554,0 -1,-0.446 -1,-1 V 21 h -4 l 7,-9 7,9 h -4 v 16 c 0,0.554 -0.446,1 -1,1 z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m4 7v-1c0-1.108 0.892-2 2-2h36c1.108 0 2 0.892 2 2v1c0-1.108-0.892-2-2-2h-36c-1.108 0-2 0.892-2 2z\"/><path opacity=\".2\" d=\"m4 42v1c0 1.108 0.892 2 2 2h36c1.108 0 2-0.892 2-2v-1c0 1.108-0.892 2-2 2h-36c-1.108 0-2-0.892-2-2z\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"m 21,10 0,13 -4,0 7,8 7,-8 -4,0 0,-13 z\"/><rect style=\"fill:#ffffff\" width=\"4\" height=\"16\" x=\"32\" y=\"-32\" transform=\"matrix(0,1,-1,0,0,0)\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path fill=\"#4f4f4f\" d=\"m38 24a14 14 0 0 1 -14 14 14 14 0 0 1 -14 -14 14 14 0 0 1 14 -14 14 14 0 0 1 14 14z\"/><path fill=\"#e4e4e4\" d=\"m24 4c-11.08 0-20 8.92-20 20s8.92 20 20 20 20-8.92 20-20-8.92-20-20-20zm0 3a6 6 0 0 1 6 6 6 6 0 0 1 -6 6 6 6 0 0 1 -6 -6 6 6 0 0 1 6 -6zm-11 11a6 6 0 0 1 6 6 6 6 0 0 1 -6 6 6 6 0 0 1 -6 -6 6 6 0 0 1 6 -6zm22 0a6 6 0 0 1 6 6 6 6 0 0 1 -6 6 6 6 0 0 1 -6 -6 6 6 0 0 1 6 -6zm-11 11a6 6 0 0 1 6 6 6 6 0 0 1 -6 6 6 6 0 0 1 -6 -6 6 6 0 0 1 6 -6z\"/><path fill=\"#4f4f4f\" d=\"m23.366 20.9a1 1 0 0 1 -0.366 1.366 1 1 0 0 1 -1.366 -0.366 1 1 0 0 1 0.366 -1.366 1 1 0 0 1 1.366 0.366z\"/><path fill=\"#4f4f4f\" d=\"m26.366 26.1a1 1 0 0 1 -0.366 1.366 1 1 0 0 1 -1.366 -0.366 1 1 0 0 1 0.366 -1.366 1 1 0 0 1 1.366 0.366z\"/><path fill=\"#4f4f4f\" d=\"m27.098 23.3a1 1 0 0 1 -1.366 -0.366 1 1 0 0 1 0.366 -1.366 1 1 0 0 1 1.366 0.366 1 1 0 0 1 -0.366 1.366z\"/><path fill=\"#4f4f4f\" d=\"m21.902 26.3a1 1 0 0 1 -1.366 -0.366 1 1 0 0 1 0.366 -1.366 1 1 0 0 1 1.366 0.366 1 1 0 0 1 -0.366 1.366z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.08 0-20 8.92-20 20 0 0.168 0.0076 0.333 0.0117 0.5 0.2647-10.846 9.0763-19.5 19.988-19.5s19.724 8.654 19.988 19.5c0.004-0.167 0.012-0.332 0.012-0.5 0-11.08-8.92-20-20-20zm-5.9746 9.498a6 6 0 0 0 -0.025 0.502 6 6 0 0 0 6 6 6 6 0 0 0 6 -6 6 6 0 0 0 -0.025 -0.498 6 6 0 0 1 -5.975 5.498 6 6 0 0 1 -5.975 -5.502zm-11 11a6 6 0 0 0 -0.0246 0.502 6 6 0 0 0 6 6 6 6 0 0 0 6 -6 6 6 0 0 0 -0.025 -0.498 6 6 0 0 1 -5.975 5.498 6 6 0 0 1 -5.9742 -5.502zm22 0a6 6 0 0 0 -0.025 0.502 6 6 0 0 0 6 6 6 6 0 0 0 6 -6 6 6 0 0 0 -0.025 -0.498 6 6 0 0 1 -5.975 5.498 6 6 0 0 1 -5.975 -5.502zm-11 11a6 6 0 0 0 -0.025 0.502 6 6 0 0 0 6 6 6 6 0 0 0 6 -6 6 6 0 0 0 -0.025 -0.498 6 6 0 0 1 -5.975 5.498 6 6 0 0 1 -5.975 -5.502z\"/><path opacity=\".2\" d=\"m24 7a6 6 0 0 0 -6 6 6 6 0 0 0 0.02539 0.4981 6 6 0 0 1 5.975 -5.498 6 6 0 0 1 5.975 5.502 6 6 0 0 0 0.025 -0.502 6 6 0 0 0 -6 -6zm-11 11a6 6 0 0 0 -6 6 6 6 0 0 0 0.0254 0.498 6 6 0 0 1 5.9746 -5.498 6 6 0 0 1 5.975 5.502 6 6 0 0 0 0.025 -0.502 6 6 0 0 0 -6 -6zm22 0a6 6 0 0 0 -6 6 6 6 0 0 0 0.02539 0.4981 6 6 0 0 1 5.975 -5.498 6 6 0 0 1 5.975 5.502 6 6 0 0 0 0.025 -0.502 6 6 0 0 0 -6 -6zm-30.988 6.5c-0.0041 0.167-0.0117 0.332-0.0117 0.5 0 11.08 8.92 20 20 20s20-8.92 20-20c0-0.1679-0.0076-0.3331-0.01172-0.5-0.264 10.846-9.076 19.5-19.988 19.5s-19.724-8.654-19.988-19.5zm19.988 4.5a6 6 0 0 0 -6 6 6 6 0 0 0 0.02539 0.4981 6 6 0 0 1 5.975 -5.498 6 6 0 0 1 5.975 5.502 6 6 0 0 0 0.025 -0.502 6 6 0 0 0 -6 -6z\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#f44336\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 23.9995,5 20,20 0 0 1 43.9785,24.418 20,20 0 0 0 43.9995,24 a 20,20 0 0 0 -20,-20 z\"/><path style=\"opacity:0.2\" d=\"M 23.970703,8.999807 A 2.0002,1.9932184 0 0 0 22,11.019338 v 11.958985 a 2.0002,1.9932184 0 1 0 4,0 V 11.019338 A 2.0002,1.9932184 0 0 0 23.970703,8.999807 Z m -6.712891,4.001953 a 2.0003216,2.0020443 0 0 0 -1.066406,0.353516 c -5.094853,3.426548 -7.367909,9.800278 -5.59375,15.68164 1.77416,5.881363 7.189922,9.930723 13.328125,9.962891 6.138203,0.03217 11.597995,-3.959821 13.433594,-9.822266 1.835598,-5.862446 -0.370966,-12.258523 -5.429687,-15.738281 a 2.0003216,2.0020443 0 1 0 -2.265626,3.296875 c 3.625243,2.493708 5.194355,7.042926 3.878907,11.244141 -1.315449,4.201216 -5.196872,7.038677 -9.595703,7.015625 -4.398833,-0.02305 -8.248112,-2.900463 -9.519532,-7.115235 -1.271419,-4.214773 0.343006,-8.747552 3.994141,-11.203125 A 2.0003216,2.0020443 0 0 0 17.257812,13.00176 Z\"/><path style=\"fill:#ffffff\" d=\"M 23.970703,8 A 2.0002,1.9932184 0 0 0 22,10.019531 v 11.958985 a 2.0002,1.9932184 0 1 0 4,0 V 10.019531 A 2.0002,1.9932184 0 0 0 23.970703,8 Z m -6.712891,4.001953 a 2.0003216,2.0020443 0 0 0 -1.066406,0.353516 c -5.094853,3.426548 -7.367909,9.800278 -5.59375,15.68164 1.77416,5.881363 7.189922,9.930723 13.328125,9.962891 6.138203,0.03217 11.597995,-3.959821 13.433594,-9.822266 1.835598,-5.862446 -0.370966,-12.258523 -5.429687,-15.738281 a 2.0003216,2.0020443 0 1 0 -2.265626,3.296875 c 3.625243,2.493708 5.194355,7.042926 3.878907,11.244141 -1.315449,4.201216 -5.196872,7.038677 -9.595703,7.015625 -4.398833,-0.02305 -8.248112,-2.900463 -9.519532,-7.115235 -1.271419,-4.214773 0.343006,-8.747552 3.994141,-11.203125 a 2.0003216,2.0020443 0 0 0 -1.164063,-3.675781 z\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"20\" x=\"16\" y=\"14\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"20\" x=\"26\" y=\"14\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"30\" height=\"35\" x=\"9\" y=\"10\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#8e8e8e\" width=\"30\" height=\"35\" x=\"9\" y=\"9\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#9f9f9f\" width=\"12\" height=\"4\" x=\"18\" y=\"4\"/><rect style=\"opacity:0.2\" width=\"36\" height=\"8\" x=\"6\" y=\"7\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#9f9f9f\" width=\"36\" height=\"8\" x=\"6\" y=\"6\" rx=\"2\" ry=\"2\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 8,6 C 6.892,6 6,6.892 6,8 V 9 C 6,7.892 6.892,7 8,7 h 32 c 1.108,0 2,0.892 2,2 V 8 C 42,6.892 41.108,6 40,6 Z\"/><path style=\"opacity:0.3;fill:none;stroke:#000000;stroke-width:4;stroke-linecap:round\" d=\"M 32,21 V 37 M 24,21 V 37 M 16,21 V 37\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect fill=\"#0090ef\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"20\" ry=\"20\"/><path style=\"opacity:0.2\" d=\"m 26,15.000284 a 8,8 0 0 0 -8,8 8,8 0 0 0 1.382812,4.496094 l -4.943359,4.943359 a 1.50015,1.50015 0 1 0 2.121094,2.121094 l 4.949219,-4.949219 A 8,8 0 0 0 26,31.000284 a 8,8 0 0 0 8,-8 8,8 0 0 0 -8,-8 z m 0,3 a 5,5 0 0 1 5,5 5,5 0 0 1 -5,5 5,5 0 0 1 -5,-5 5,5 0 0 1 5,-5 z\"/><path style=\"fill:#ffffff\" d=\"M 26 14 A 8 8 0 0 0 18 22 A 8 8 0 0 0 19.382812 26.496094 L 14.439453 31.439453 A 1.50015 1.50015 0 1 0 16.560547 33.560547 L 21.509766 28.611328 A 8 8 0 0 0 26 30 A 8 8 0 0 0 34 22 A 8 8 0 0 0 26 14 z M 26 17 A 5 5 0 0 1 31 22 A 5 5 0 0 1 26 27 A 5 5 0 0 1 21 22 A 5 5 0 0 1 26 17 z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.079 0-19.998 8.92-19.998 20 0 0.16772-0.004 0.33329 0 0.5 0.2642-10.846 9.087-19.5 19.998-19.5s19.734 8.6536 19.998 19.5c0.004-0.16671 0-0.33228 0-0.5 0-11.08-8.919-20-19.998-20z\"/><path opacity=\".2\" d=\"m4.0117 24.5c-0.0041 0.167-0.0117 0.332-0.0117 0.5 0 11.08 8.92 20 20 20s20-8.92 20-20c0-0.168-0.008-0.333-0.012-0.5-0.264 10.846-9.076 19.5-19.988 19.5s-19.724-8.654-19.988-19.5z\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><g transform=\"translate(0,-2)\"><path style=\"fill:#ffffff\" d=\"m 17,14 -5,6 h 11 v -6 z\"/><path style=\"fill:#ffffff\" d=\"m 25,14 v 6 h 11 l -5,-6 z\"/><path style=\"fill:#ffffff\" d=\"M 12,22 V 36 H 36 V 22 Z\"/></g></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"m 24.026,11.002844 c 2.735,0.006 5.5083,0.85839 7.6746,2.5456 1.5229,1.7544 -1.3789,3.6333 -2.6858,1.9226 -3.9343,-2.3806 -9.4829,-1.5424 -12.443,2.0167 -1.5749,1.7662 -2.4622,4.1231 -2.4518,6.4891 l 2.6,0 -4.16,6.24 -4.16,-6.24 2.6,0 c -0.083,-5.649 3.98,-11.023 9.435,-12.486 1.17,-0.321 2.376,-0.5006 3.591,-0.488 z m 11.414,6.76 4.16,6.24 -2.6,0 c 0.0737,5.7169 -4.093,11.151 -9.6433,12.537 -3.7452,1.0459 -7.9801,0.2827 -11.058,-2.1101 -1.5705,-1.7837 1.3716,-3.6445 2.6907,-1.9181 3.8119,2.3127 9.1499,1.5792 12.159,-1.724 1.742,-1.795 2.744,-4.283 2.731,-6.785 l -2.6,0 4.16,-6.24 z\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"m 24.026,11.002844 c 2.735,0.006 5.5083,0.85839 7.6746,2.5456 1.5229,1.7544 -1.3789,3.6333 -2.6858,1.9226 -3.9343,-2.3806 -9.4829,-1.5424 -12.443,2.0167 -1.5749,1.7662 -2.4622,4.1231 -2.4518,6.4891 l 2.6,0 -4.16,6.24 -4.16,-6.24 2.6,0 c -0.083,-5.649 3.98,-11.023 9.435,-12.486 1.17,-0.321 2.376,-0.5006 3.591,-0.488 z m 11.414,6.76 4.16,6.24 -2.6,0 c 0.0737,5.7169 -4.093,11.151 -9.6433,12.537 -3.7452,1.0459 -7.9801,0.2827 -11.058,-2.1101 -1.5705,-1.7837 1.3716,-3.6445 2.6907,-1.9181 3.8119,2.3127 9.1499,1.5792 12.159,-1.724 1.742,-1.795 2.744,-4.283 2.731,-6.785 l -2.6,0 4.16,-6.24 z\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path opacity=\".2\" d=\"m43.979 24.418a20 20 0 0 1 -19.979 19.582 20 20 0 0 1 -19.978 -19.418 20 20 0 0 0 -0.022 0.418 20 20 0 0 0 20 20 20 20 0 0 0 20 -20 20 20 0 0 0 -0.021 -0.582z\"/><path fill=\"#8034a9\" d=\"m44 24a20 20 0 0 1 -20 20 20 20 0 0 1 -20 -20 20 20 0 0 1 20 -20 20 20 0 0 1 20 20z\"/><path style=\"opacity:0.2\" d=\"M 35.160156 15.003906 C 33.180742 14.934666 31.318465 16.84554 30.099609 17.701172 C 28.640133 17.259383 26.527542 17.014494 24.941406 17 C 23.372281 16.98566 21.331372 17.196607 19.599609 17.701172 C 17.98855 16.943468 16.389805 14.962414 14.580078 15.046875 C 13.549378 17.731075 14.201264 19.713731 14.396484 20.207031 C 13.185684 21.569427 13 23.310853 13 25.439453 C 13 32.912453 16.867313 34.586025 21.070312 35.078125 C 20.529972 35.565395 20.201297 36.428 20.029297 37.6875 C 18.950997 38.18674 16.448166 39.046206 14.759766 36.066406 C 14.759766 36.066406 13.759255 34.192287 11.859375 34.054688 C 11.859375 34.054687 10.011879 34.031048 11.730469 35.240234 C 11.730469 35.240234 12.971031 35.84059 13.832031 38.09375 C 13.832031 38.09375 14.727086 41.887084 19.992188 40.708984 C 19.994044 41.031287 19.994729 42.370383 19.996094 43.59375 A 20 20 0 0 0 24 44 A 20 20 0 0 0 30.003906 43.054688 C 30.006796 41.25872 30.009766 39.415092 30.009766 38.675781 C 30.009766 36.857181 29.336843 35.666653 28.658203 35.064453 C 32.874003 34.581973 37 32.931653 37 25.439453 C 37 23.310853 36.865474 21.569431 35.652344 20.207031 C 35.846404 19.713781 36.497864 17.731075 35.464844 15.046875 C 35.464844 15.046875 35.365314 15.013526 35.160156 15.003906 z\"/><path style=\"fill:#ffffff\" d=\"M 35.160156 14.003906 C 33.180742 13.934666 31.318465 15.84554 30.099609 16.701172 C 28.640133 16.259383 26.527542 16.014494 24.941406 16 C 23.372281 15.98566 21.331372 16.196607 19.599609 16.701172 C 17.98855 15.943468 16.389805 13.962414 14.580078 14.046875 C 13.549378 16.731075 14.201264 18.713731 14.396484 19.207031 C 13.185684 20.569427 13 22.310853 13 24.439453 C 13 31.912453 16.867313 33.586025 21.070312 34.078125 C 20.529972 34.565395 20.201297 35.428 20.029297 36.6875 C 18.950997 37.18674 16.448166 38.046206 14.759766 35.066406 C 14.759766 35.066406 13.759255 33.192287 11.859375 33.054688 C 11.859375 33.054687 10.011879 33.031048 11.730469 34.240234 C 11.730469 34.240234 12.971031 34.84059 13.832031 37.09375 C 13.832031 37.09375 14.727087 40.887084 19.992188 39.708984 C 19.994656 40.143013 19.995892 41.823179 19.998047 43.59375 A 20 20 0 0 0 24 44 A 20 20 0 0 0 30.001953 43.054688 C 30.005222 40.773198 30.009766 38.583926 30.009766 37.675781 C 30.009766 35.857181 29.336843 34.666653 28.658203 34.064453 C 32.874003 33.581973 37 31.931653 37 24.439453 C 37 22.310853 36.865474 20.569431 35.652344 19.207031 C 35.846404 18.713781 36.497864 16.731075 35.464844 14.046875 C 35.464844 14.046875 35.365314 14.013526 35.160156 14.003906 z\"/><path fill=\"#fff\" opacity=\".1\" d=\"m24 4c-11.079 0-19.998 8.92-19.998 20 0 0.16772-0.004 0.33329 0 0.5 0.2642-10.846 9.087-19.5 19.998-19.5s19.734 8.6536 19.998 19.5c0.004-0.16671 0-0.33228 0-0.5 0-11.08-8.919-20-19.998-20z\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"M 11,27.221826 15.24264,31.464467 18.778174,35 37.16295,16.615224 33.627417,13.07969 18.778174,27.928933 14.535533,23.686292 11,27.221826 Z\"/></svg>","ok":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"M 11,27.221826 15.24264,31.464467 18.778174,35 37.16295,16.615224 33.627417,13.07969 18.778174,27.928933 14.535533,23.686292 11,27.221826 Z\"/></svg>","close":"<svg class=\"fn-svg-icon\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2.4\" stroke-linecap=\"round\"><path d=\"M18 6 6 18M6 6l12 12\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path d=\"m23.999021 5.0000001c-1.790461 1.349e-4 -3.444886 1.0623262-4.340207 2.7865463l-7.490135 14.426908-7.4901351 14.426907c-1.9282198 3.715374 0.4826092 8.358854 4.3402065 8.359639h29.9625c3.857597-7.85e-4 6.268427-4.644265 4.340207-8.359639l-7.492094-14.426907-7.490136-14.426908c-0.89532-1.7242201-2.549745-2.7864114-4.340206-2.7865463z\" style=\"opacity:.2\"/><path d=\"m23.999021 4.0000001c-1.790461 1.349e-4 -3.444886 1.0623262-4.340207 2.7865463l-7.490135 14.426908-7.4901351 14.426907c-1.9282198 3.715374 0.4826092 8.358854 4.3402065 8.359639h29.9625c3.857597-7.85e-4 6.268427-4.644265 4.340207-8.359639l-7.492094-14.426907-7.490136-14.426908c-0.89532-1.7242201-2.549745-2.7864114-4.340206-2.7865463z\" style=\"fill:#ffb300\"/><path d=\"m23.998047 4c-1.790461 1.349e-4 -3.444523 1.0628893-4.339844 2.7871094l-7.490234 14.425782-7.4902346 14.427734c-0.5502517 1.060248-0.7454837 2.195395-0.65625 3.277344 0.0634992-0.766868 0.2736011-1.54004 0.65625-2.277344l7.4902346-14.427734 7.490234-14.425782c0.895321-1.7242201 2.549383-2.7869745 4.339844-2.7871094 1.790461 1.349e-4 3.446477 1.0628893 4.341797 2.7871094l7.490234 14.425782 7.492188 14.427734c0.382648 0.737304 0.59275 1.510477 0.65625 2.277344 0.089233-1.081949-0.105999-2.217096-0.65625-3.277344l-7.492188-14.427734-7.490234-14.425782c-0.89532-1.7242201-2.551336-2.7869745-4.341797-2.7871094z\" style=\"fill:#ffffff;opacity:.2\"/><path d=\"m23.5 18c-0.831 0-1.5 0.669-1.5 1.5v10c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-10c0-0.831-0.669-1.5-1.5-1.5zm0 16c-0.831 0-1.5 0.669-1.5 1.5v1c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-1c0-0.831-0.669-1.5-1.5-1.5z\" style=\"opacity:.1\"/><path d=\"m23.5 17c-0.831 0-1.5 0.669-1.5 1.5v10c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-10c0-0.831-0.669-1.5-1.5-1.5zm0 16c-0.831 0-1.5 0.669-1.5 1.5v1c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-1c0-0.831-0.669-1.5-1.5-1.5z\" style=\"fill:#525252\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"24\" x=\"-27\" y=\"12\" transform=\"rotate(-90)\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"24\" x=\"21\" y=\"12\"/></svg>","minus":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><rect style=\"fill:#ffffff\" width=\"6\" height=\"24\" x=\"-27\" y=\"12\" transform=\"rotate(-90)\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"m 24.026,11.002844 c 2.735,0.006 5.5083,0.85839 7.6746,2.5456 1.5229,1.7544 -1.3789,3.6333 -2.6858,1.9226 -3.9343,-2.3806 -9.4829,-1.5424 -12.443,2.0167 -1.5749,1.7662 -2.4622,4.1231 -2.4518,6.4891 l 2.6,0 -4.16,6.24 -4.16,-6.24 2.6,0 c -0.083,-5.649 3.98,-11.023 9.435,-12.486 1.17,-0.321 2.376,-0.5006 3.591,-0.488 z m 11.414,6.76 4.16,6.24 -2.6,0 c 0.0737,5.7169 -4.093,11.151 -9.6433,12.537 -3.7452,1.0459 -7.9801,0.2827 -11.058,-2.1101 -1.5705,-1.7837 1.3716,-3.6445 2.6907,-1.9181 3.8119,2.3127 9.1499,1.5792 12.159,-1.724 1.742,-1.795 2.744,-4.283 2.731,-6.785 l -2.6,0 4.16,-6.24 z\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 27.634685,19.210055 C 25.231856,20.515469 21.215326,24.769031 19.737108,26.14972 10.072629,35.176557 18.188644,45 18.188644,45 21.466367,38.39737 31.406745,22.474633 31.406745,22.474633 c 0,0 -2.77398,-2.191942 -3.77206,-3.264578 z\"/><path style=\"fill:#d8d8d8\" d=\"M 27.634685,18.210055 C 25.231856,19.515469 21.215326,23.769031 19.737108,25.14972 10.072629,34.176557 18.188644,44 18.188644,44 21.466367,37.39737 31.406745,21.474633 31.406745,21.474633 c 0,0 -2.77398,-2.191942 -3.77206,-3.264578 z\"/><path style=\"opacity:0.2\" d=\"m 20.40806,19.210055 c 2.402829,1.305414 6.419359,5.558976 7.897577,6.939665 C 37.970116,35.176557 29.854101,45 29.854101,45 26.576377,38.39737 16.636,22.474633 16.636,22.474633 c 0,0 2.773979,-2.191942 3.77206,-3.264578 z\"/><path style=\"fill:#e4e4e4\" d=\"m 20.40806,18.210055 c 2.402829,1.305414 6.419359,5.558976 7.897577,6.939665 C 37.970116,34.176557 29.854101,44 29.854101,44 26.576377,37.39737 16.636,21.474633 16.636,21.474633 c 0,0 2.773979,-2.191942 3.77206,-3.264578 z\"/><path style=\"opacity:0.2\" d=\"M 34,4.996094 C 28.510261,4.996094 23.99858,9.5102588 24,15 23.999441,20.489034 28.510784,25 34,25 39.489738,25 44.00142,20.487788 44,14.998047 44.000559,9.5090132 39.489214,4.9960939 34,4.996094 Z m 0,6 c 2.242443,0 4.000579,1.759508 4,4.001953 a 2.7606835,2.7606835 0 0 0 0,0.002 c 5.79e-4,2.242443 -1.757557,4 -4,4 -2.242443,0 -4.00058,-1.757557 -4,-4 a 2.7606835,2.7606835 0 0 0 0,-0.002 c -5.8e-4,-2.242445 1.757557,-4.001953 4,-4.001953 z\"/><path style=\"fill:#37e079\" d=\"M 34,3.996094 C 28.510261,3.996094 23.99858,8.5102588 24,14 23.999441,19.489034 28.510784,24 34,24 39.489738,24 44.00142,19.487788 44,13.998047 44.000559,8.5090132 39.489214,3.9960939 34,3.996094 Z m 0,6 c 2.242443,0 4.000579,1.759508 4,4.001953 a 2.7606835,2.7606835 0 0 0 0,0.002 c 5.79e-4,2.242443 -1.757557,4 -4,4 -2.242443,0 -4.00058,-1.757557 -4,-4 a 2.7606835,2.7606835 0 0 0 0,-0.002 c -5.8e-4,-2.242445 1.757557,-4.0019531 4,-4.001953 z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"m 34,3.9960938 c -5.489739,0 -10.00142,4.514165 -10,10.0039062 -1.7e-5,0.163681 0.0058,0.326433 0.01367,0.488281 C 24.282206,9.2325102 28.681815,4.9960938 34,4.9960938 c 5.317676,-10e-8 9.717031,4.2351795 9.986328,9.4902342 0.0079,-0.16187 0.01371,-0.324579 0.01367,-0.488281 C 44.000559,8.5090131 39.489214,3.9960937 34,3.9960938 Z M 30.033203,14.5 C 30.01371,14.663394 29.999956,14.828586 30,14.998047 A 2.7606835,2.7606835 0 0 0 30,15 c -5.8e-4,2.242443 1.757557,4 4,4 2.242443,0 4.000579,-1.757557 4,-4 a 2.7606835,2.7606835 0 0 0 0,-0.002 C 38.000044,14.828586 37.98629,14.663394 37.966797,14.5 37.727501,16.497556 36.072317,18 34,18 31.927683,18 30.272498,16.497556 30.033203,14.5 Z\"/><path style=\"opacity:0.2\" d=\"M 14,4.9960938 C 8.5102612,4.9960938 3.9985805,9.5102586 4,15 3.9994409,20.489034 8.5107843,25 14,25 19.489738,25 24.00142,20.487788 24,14.998047 24.000559,9.509013 19.489214,4.9960937 14,4.9960938 Z m 0,6.0000002 c 2.242443,0 4.000579,1.759508 4,4.001953 A 2.7606835,2.7606835 0 0 0 18,15 c 5.79e-4,2.242443 -1.757557,4 -4,4 -2.242443,0 -4.0005801,-1.757557 -4,-4 a 2.7606835,2.7606835 0 0 0 0,-0.002 c -5.801e-4,-2.242445 1.757557,-4.001953 4,-4.001953 z\"/><path style=\"fill:#37e079\" d=\"M 14 3.9960938 C 8.5102612 3.9960938 3.9985805 8.5102586 4 14 C 3.9994409 19.489034 8.5107843 24 14 24 C 19.489738 24 24.00142 19.487788 24 13.998047 C 24.000559 8.509013 19.489214 3.9960937 14 3.9960938 z M 14 9.9960938 C 16.242443 9.9960938 18.000579 11.755602 18 13.998047 A 2.7606835 2.7606835 0 0 0 18 14 C 18.000579 16.242443 16.242443 18 14 18 C 11.757557 18 9.9994199 16.242443 10 14 A 2.7606835 2.7606835 0 0 0 10 13.998047 C 9.9994199 11.755602 11.757557 9.9960937 14 9.9960938 z\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 14 3.9960938 C 8.5102612 3.9960938 3.9985805 8.5102586 4 14 C 3.9999833 14.163681 4.0057581 14.326433 4.0136719 14.488281 C 4.2822065 9.23251 8.6818155 4.9960938 14 4.9960938 C 19.317676 4.9960937 23.717031 9.2312731 23.986328 14.486328 C 23.994218 14.324458 24.000042 14.161749 24 13.998047 C 24.000559 8.5090129 19.489214 3.9960936 14 3.9960938 z M 10.033203 14.5 C 10.01371 14.663394 9.9999562 14.828586 10 14.998047 A 2.7606835 2.7606835 0 0 0 10 15 C 9.9994199 17.242443 11.757557 19 14 19 C 16.242443 19 18.000579 17.242443 18 15 A 2.7606835 2.7606835 0 0 0 18 14.998047 C 18.000044 14.828586 17.98629 14.663394 17.966797 14.5 C 17.727501 16.497556 16.072317 18 14 18 C 11.927683 18 10.272498 16.497556 10.033203 14.5 z\"/><circle style=\"opacity:0.2\" cx=\"24\" cy=\"26\" r=\"2\"/></svg>","back":"<svg class=\"fn-svg-icon\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2.4\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M19 12H5m6 6-6-6 6-6\"/></svg>","camera":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"40\" height=\"40\" x=\"-45\" y=\"-44\" rx=\"20\" ry=\"20\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#e4e4e4\" width=\"40\" height=\"40\" x=\"-44\" y=\"-44\" rx=\"20\" ry=\"20\" transform=\"matrix(0,-1,-1,0,0,0)\"/><circle style=\"fill:#3f3f3f\" cx=\"24\" cy=\"24\" r=\"12\"/><circle style=\"opacity:0.2\" cx=\"24\" cy=\"-25\" r=\"9\" transform=\"scale(1,-1)\"/><circle style=\"fill:#ba174e\" cx=\"24\" cy=\"-24\" r=\"9\" transform=\"scale(1,-1)\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 24,4 C 12.92,4 4,12.92 4,24 4,24.168 4.0076,24.333 4.0117,24.5 4.2764,13.654 13.088,5 23.9997,5 c 10.9117,0 19.724,8.654 19.988,19.5 0.004,-0.167 0.012,-0.332 0.012,-0.5 0,-11.08 -8.92,-20 -20,-20 z\"/><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"6\"/><circle style=\"fill:#d67495\" cx=\"24\" cy=\"24\" r=\"6\"/></svg>","guide":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 24.123047,5.9997511 C 21.655908,5.9871162 19.143033,6.4595107 16.714844,7.4685011 7.0020879,11.504652 2.4322183,22.572151 6.46875,32.284907 10.504806,41.997663 21.5724,46.567533 31.285156,42.531001 40.997912,38.49542 45.567781,27.427351 41.53125,17.714595 38.504563,10.429933 31.522563,6.0377509 24.123047,5.9997511 Z M 24,14.999751 a 9.9999999,9.9999999 0 0 1 10,10 9.9999999,9.9999999 0 0 1 -10,10 9.9999999,9.9999999 0 0 1 -10,-10 9.9999999,9.9999999 0 0 1 10,-10 z\"/><path style=\"fill:#e4e4e4\" d=\"M 24.123047 5 C 21.655908 4.9873651 19.143033 5.4597596 16.714844 6.46875 C 7.0020879 10.504901 2.4322183 21.5724 6.46875 31.285156 C 10.504806 40.997912 21.5724 45.567782 31.285156 41.53125 C 40.997912 37.495669 45.567781 26.4276 41.53125 16.714844 C 38.504563 9.430182 31.522563 5.0379998 24.123047 5 z M 24 14 A 9.9999999 9.9999999 0 0 1 34 24 A 9.9999999 9.9999999 0 0 1 24 34 A 9.9999999 9.9999999 0 0 1 14 24 A 9.9999999 9.9999999 0 0 1 24 14 z\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 24.123047 5 C 21.655908 4.9873651 19.143033 5.4597596 16.714844 6.46875 C 9.2515358 9.5701393 4.8441501 16.823973 5.0253906 24.423828 C 5.2374641 17.195184 9.5804408 10.433462 16.714844 7.46875 C 19.143033 6.4597596 21.655908 5.9873651 24.123047 6 C 31.522563 6.0379998 38.504563 10.430182 41.53125 17.714844 C 42.466287 19.964742 42.92014 22.287036 42.974609 24.578125 C 43.051324 21.965511 42.602856 19.293356 41.53125 16.714844 C 38.504563 9.4301817 31.522563 5.0379998 24.123047 5 z M 33.978516 24.414062 A 9.9999999 9.9999999 0 0 1 24 34 A 9.9999999 9.9999999 0 0 1 14.021484 24.585938 A 9.9999999 9.9999999 0 0 0 14 25 A 9.9999999 9.9999999 0 0 0 24 35 A 9.9999999 9.9999999 0 0 0 34 25 A 9.9999999 9.9999999 0 0 0 33.978516 24.414062 z\"/><path style=\"opacity:0.2\" d=\"M 24.121094,3.9997511 C 21.789756,3.9877321 19.423288,4.4109457 17.130859,5.294673 A 1.7560226,1.7729305 0 0 0 16.115234,7.5817823 L 19.234375,15.84936 A 1.7560226,1.7729305 0 0 0 21.5,16.876704 c 0.797118,-0.307334 1.644804,-0.465648 2.498047,-0.466797 0.852646,0.0032 1.69631,0.163728 2.492187,0.472656 a 1.7560226,1.7729305 0 0 0 2.269532,-1.023437 l 3.125,-8.2792968 A 1.7560226,1.7729305 0 0 0 30.867188,5.2907667 C 28.737761,4.47195 26.458673,4.0118014 24.121094,3.9997511 Z M 5.9414062,16.999751 A 1.7729305,1.7560226 0 0 0 4.2949219,18.13061 C 3.4111949,20.423039 2.98798,22.789507 3,25.120845 c 0.012051,2.337579 0.4721986,4.616667 1.2910156,6.746094 a 1.7729305,1.7560226 0 0 0 2.2890625,1.017578 L 14.859375,29.76147 a 1.7729305,1.7560226 0 0 0 1.023437,-2.271485 c -0.308927,-0.795877 -0.469456,-1.639541 -0.472656,-2.492187 0.0011,-0.853243 0.159463,-1.700929 0.466797,-2.498047 A 1.7729305,1.7560226 0 0 0 14.849609,20.234126 L 6.5820312,17.114985 a 1.7729305,1.7560226 0 0 0 -0.640625,-0.115234 z m 36.1171878,0 a 1.7729305,1.7560226 0 0 0 -0.640625,0.115234 l -8.267578,3.119141 a 1.7729305,1.7560226 0 0 0 -1.027344,2.265625 c 0.307334,0.797118 0.465648,1.644804 0.466797,2.498047 -0.0032,0.852646 -0.163729,1.69631 -0.472656,2.492187 a 1.7729305,1.7560226 0 0 0 1.023437,2.271485 l 8.279297,3.123047 a 1.7729305,1.7560226 0 0 0 2.289062,-1.017578 C 44.5278,29.737513 44.98795,27.458424 45,25.120845 45.01202,22.789507 44.588805,20.423039 43.705078,18.13061 a 1.7729305,1.7560226 0 0 0 -1.646484,-1.130859 z m -14.88086,16.001953 a 1.7560226,1.7729305 0 0 0 -0.6875,0.115235 c -0.795877,0.308927 -1.639541,0.469456 -2.492187,0.472656 C 23.144804,33.588446 22.297118,33.430132 21.5,33.122798 a 1.7560226,1.7729305 0 0 0 -2.265625,1.027344 l -3.119141,8.267578 a 1.7560226,1.7729305 0 0 0 1.015625,2.287109 c 2.292429,0.883727 4.658897,1.306942 6.990235,1.294922 2.337579,-0.01205 4.616668,-0.472199 6.746094,-1.291016 a 1.7560226,1.7729305 0 0 0 1.017578,-2.289062 l -3.125,-8.279297 a 1.7560226,1.7729305 0 0 0 -1.582032,-1.138672 z\"/><path style=\"fill:#e74c3c\" d=\"M 24.121094 3 C 21.789756 2.987981 19.423288 3.4111946 17.130859 4.2949219 A 1.7560226 1.7729305 0 0 0 16.115234 6.5820312 L 19.234375 14.849609 A 1.7560226 1.7729305 0 0 0 21.5 15.876953 C 22.297118 15.569619 23.144804 15.411305 23.998047 15.410156 C 24.850693 15.413356 25.694357 15.573884 26.490234 15.882812 A 1.7560226 1.7729305 0 0 0 28.759766 14.859375 L 31.884766 6.5800781 A 1.7560226 1.7729305 0 0 0 30.867188 4.2910156 C 28.737761 3.4721989 26.458673 3.0120503 24.121094 3 z M 5.9414062 16 A 1.7729305 1.7560226 0 0 0 4.2949219 17.130859 C 3.4111949 19.423288 2.98798 21.789756 3 24.121094 C 3.012051 26.458673 3.4721986 28.737761 4.2910156 30.867188 A 1.7729305 1.7560226 0 0 0 6.5800781 31.884766 L 14.859375 28.761719 A 1.7729305 1.7560226 0 0 0 15.882812 26.490234 C 15.573885 25.694357 15.413356 24.850693 15.410156 23.998047 C 15.411305 23.144804 15.569619 22.297118 15.876953 21.5 A 1.7729305 1.7560226 0 0 0 14.849609 19.234375 L 6.5820312 16.115234 A 1.7729305 1.7560226 0 0 0 5.9414062 16 z M 42.058594 16 A 1.7729305 1.7560226 0 0 0 41.417969 16.115234 L 33.150391 19.234375 A 1.7729305 1.7560226 0 0 0 32.123047 21.5 C 32.430381 22.297118 32.588695 23.144804 32.589844 23.998047 C 32.586644 24.850693 32.426115 25.694357 32.117188 26.490234 A 1.7729305 1.7560226 0 0 0 33.140625 28.761719 L 41.419922 31.884766 A 1.7729305 1.7560226 0 0 0 43.708984 30.867188 C 44.5278 28.737762 44.98795 26.458673 45 24.121094 C 45.01202 21.789756 44.588805 19.423288 43.705078 17.130859 A 1.7729305 1.7560226 0 0 0 42.058594 16 z M 27.177734 32.001953 A 1.7560226 1.7729305 0 0 0 26.490234 32.117188 C 25.694357 32.426115 24.850693 32.586644 23.998047 32.589844 C 23.144804 32.588695 22.297118 32.430381 21.5 32.123047 A 1.7560226 1.7729305 0 0 0 19.234375 33.150391 L 16.115234 41.417969 A 1.7560226 1.7729305 0 0 0 17.130859 43.705078 C 19.423288 44.588805 21.789756 45.01202 24.121094 45 C 26.458673 44.987949 28.737762 44.527801 30.867188 43.708984 A 1.7560226 1.7729305 0 0 0 31.884766 41.419922 L 28.759766 33.140625 A 1.7560226 1.7729305 0 0 0 27.177734 32.001953 z\"/></svg>","globe":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#4354cb\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 24,5 20,20 0 0 1 43.979,24.418 20,20 0 0 0 44,24 20,20 0 0 0 24,4 Z\"/><circle style=\"fill:#ffffff\" cx=\"24\" cy=\"24\" r=\"10\"/><path style=\"opacity:0.1\" d=\"M 30.642578 19.849609 C 28.493783 19.84961 25.697348 20.42242 22.986328 21.419922 C 20.275301 22.409989 17.79522 23.781045 16.185547 25.158203 C 14.745312 26.393923 14.438716 27.272038 14.523438 27.480469 C 14.541086 27.523894 14.598504 27.579742 14.683594 27.638672 C 14.702 27.685771 14.725044 27.730598 14.744141 27.777344 C 14.980173 27.3692 15.418298 26.816502 16.185547 26.158203 C 17.79522 24.781045 20.275301 23.409989 22.986328 22.419922 C 25.697348 21.42242 28.493783 20.84961 30.642578 20.849609 C 31.938817 20.849609 32.72647 21.059472 33.134766 21.259766 L 33.136719 21.251953 L 33.191406 21.287109 C 33.266919 21.327556 33.328296 21.367275 33.373047 21.404297 L 33.712891 21.623047 C 33.641526 21.330973 33.559165 21.043134 33.462891 20.761719 C 33.491321 20.65155 33.495512 20.566161 33.476562 20.519531 C 33.391835 20.311094 32.568026 19.849609 30.642578 19.849609 z M 37.962891 20.728516 C 37.809609 21.916782 37.079614 23.473299 34.974609 25.28125 C 34.654404 25.55594 34.302547 25.826123 33.939453 26.09375 C 33.896552 26.482464 33.831666 26.864131 33.746094 27.238281 C 34.180256 26.923881 34.596878 26.605288 34.974609 26.28125 C 37.736025 23.90952 38.136539 21.969971 37.962891 20.728516 z M 10.037109 28.271484 C 9.940398 29.021214 10.070621 29.624999 10.238281 30.050781 C 10.671673 31.151397 12.081063 33 16.669922 33 C 17.079479 33 17.504166 32.980012 17.9375 32.951172 C 17.555571 32.659528 17.197166 32.338529 16.861328 31.996094 C 16.797931 31.996991 16.732633 32 16.669922 32 C 12.081063 32 10.671673 30.151397 10.238281 29.050781 C 10.153484 28.835435 10.07935 28.573475 10.037109 28.271484 z\"/><path style=\"fill:#3ea0f4\" d=\"M 31.330078 16 C 28.500282 16 25.058145 16.698405 21.625 17.955078 C 18.191854 19.211752 15.141365 20.903555 13.025391 22.71875 C 9.5922444 25.667415 9.8048904 27.950165 10.238281 29.050781 C 10.671673 30.151397 12.081063 32 16.669922 32 C 17.079479 32 17.504166 31.980006 17.9375 31.951172 C 16.49189 30.847294 15.356212 29.35976 14.683594 27.638672 C 14.598504 27.579742 14.541087 27.523894 14.523438 27.480469 C 14.438717 27.272038 14.745312 26.393923 16.185547 25.158203 C 17.79522 23.781045 20.275301 22.409989 22.986328 21.419922 C 25.697348 20.42242 28.493783 19.84961 30.642578 19.849609 C 32.568026 19.849609 33.391835 20.311094 33.476562 20.519531 C 33.495516 20.566161 33.491326 20.65155 33.462891 20.761719 C 33.810367 21.777408 34 22.866566 34 24 C 34 24.76966 33.910708 25.518525 33.746094 26.238281 C 34.180256 25.923881 34.596878 25.605288 34.974609 25.28125 C 38.407754 22.332584 38.195112 20.049835 37.761719 18.949219 C 37.336825 17.848603 35.927434 16 31.330078 16 z\"/><path style=\"opacity:0.2\" d=\"M 33.976562,24.341797 C 33.792581,29.721645 29.382984,33.990528 24,34 19.841579,33.9906 16.25792,31.437491 14.764398,27.785414 l -0.232879,-0.539803 c -0.118765,0.750515 0.1097,1.36259 0.393513,1.960721 0.09764,0.210304 0.202382,0.416646 0.313909,0.618717 C 16.94173,32.910271 20.226823,35 24,35 c 5.522847,0 10,-4.477153 10,-10 -5.83e-4,-0.219599 -0.0084,-0.439119 -0.02344,-0.658203 z\"/></svg>","map":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect fill=\"#a041cf\" width=\"40\" height=\"40\" x=\"-44\" y=\"-44\" rx=\"20\" ry=\"20\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.08 0-20 8.92-20 20 0 0.168 0.0076 0.333 0.0117 0.5 0.2647-10.846 9.0763-19.5 19.988-19.5s19.724 8.654 19.988 19.5c0.004-0.167 0.012-0.332 0.012-0.5 0-11.08-8.92-20-20-20z\"/><path opacity=\".2\" d=\"m4.0117 24.5c-0.0041 0.167-0.0117 0.332-0.0117 0.5 0 11.08 8.92 20 20 20s20-8.92 20-20c0-0.16787-0.0076-0.33314-0.01172-0.5-0.264 10.846-9.076 19.5-19.988 19.5s-19.724-8.654-19.988-19.5z\"/><path style=\"opacity:0.2\" d=\"m 24,11 c -7.732,0 -14,6.268 -14,14 0,7.732 6.268,14 14,14 7.732,0 14,-6.268 14,-14 0,-7.732 -6.268,-14 -14,-14 z m -1.402344,2.675782 c 0.16322,-0.017 0.370476,0.0098 0.535156,0 0.0196,0.07808 -0.11852,0.355178 -0.304688,0.761718 -1.185386,2.589588 -1.25249,5.625102 -0.15234,7.246094 0.19908,0.293896 0.378906,0.573014 0.378906,0.609374 0,0.03634 -0.214272,0.07422 -0.457032,0.07422 -0.569884,0 -1.109058,-0.34621 -2.210938,-1.21875 -0.489494,-0.38761 -1.124554,-0.71244 -1.371094,-0.76172 -0.387146,-0.07734 -0.491348,-0.04386 -0.992186,0.457032 -0.465986,0.465902 -0.609376,0.71801 -0.609376,1.144532 0,1.617432 1.919072,2.899672 5.488282,3.65625 4.84712,1.02732 6.042082,1.951206 6.17578,4.5 0.16786,3.196116 -1.534702,5.606954 -5.261718,7.472656 -0.444844,0.222758 -0.727422,0.306926 -0.914062,0.378906 -0.0827,-0.0074 -0.1441,0.0074 -0.226562,0 -0.03172,-0.09882 -0.07812,-0.32734 -0.07812,-0.761718 0,-1.697554 -0.66754,-3.444742 -1.67578,-4.421876 -0.270646,-0.262326 -1.030754,-0.81704 -1.679688,-1.21875 -0.64891,-0.401686 -1.30332,-0.867326 -1.44922,-1.066406 -0.24178,-0.330372 -0.259978,-0.534218 -0.07422,-1.144532 0.338544,-1.114664 0.740072,-1.737112 1.523438,-2.441406 0.410688,-0.369236 0.823082,-0.676194 0.914062,-0.683594 0.091,-0.0074 -0.521608,-0.19386 -1.445312,-0.382812 -0.923652,-0.18932 -2.277978,-0.58701 -2.976562,-0.839844 -1.277422,-0.462218 -2.998728,-1.430544 -3.656252,-2.132812 -0.02782,-0.02976 -0.05396,-0.05176 -0.07812,-0.07812 0.942074,-3.752632 3.585094,-6.826424 7.089844,-8.308594 0.733326,-0.31017 1.491058,-0.52428 2.289062,-0.6875 0.39749,-0.08124 0.80833,-0.11062 1.21875,-0.15234 z m 11.4375,5.71875 c 0.286552,0.17712 1.366928,2.518338 1.675782,3.660156 0.398758,1.474094 0.369894,4.02392 0,5.48828 -0.14078,0.557344 -0.318886,1.079632 -0.378906,1.144532 -0.06002,0.0649 -0.279126,-0.307992 -0.535156,-0.761718 -0.256058,-0.453654 -1.07421,-1.419546 -1.753908,-2.13672 -1.961928,-2.07023 -2.271036,-3.148558 -1.449218,-4.80078 0.414446,-0.83316 2.21963,-2.73063 2.441406,-2.59375 z\"/><path style=\"fill:#ffffff\" d=\"m 24,10 c -7.732,0 -14,6.268 -14,14 0,7.732 6.268,14 14,14 7.732,0 14,-6.268 14,-14 0,-7.732 -6.268,-14 -14,-14 z m -1.402344,2.675782 c 0.16322,-0.017 0.370476,0.0098 0.535156,0 0.0196,0.07808 -0.11852,0.355178 -0.304688,0.761718 -1.185386,2.589588 -1.25249,5.625102 -0.15234,7.246094 0.19908,0.293896 0.378906,0.573014 0.378906,0.609374 0,0.03634 -0.214272,0.07422 -0.457032,0.07422 -0.569884,0 -1.109058,-0.34621 -2.210938,-1.21875 -0.489494,-0.38761 -1.124554,-0.71244 -1.371094,-0.76172 -0.387146,-0.07734 -0.491348,-0.04386 -0.992186,0.457032 -0.465986,0.465902 -0.609376,0.71801 -0.609376,1.144532 0,1.617432 1.919072,2.899672 5.488282,3.65625 4.84712,1.02732 6.042082,1.951206 6.17578,4.5 0.16786,3.196116 -1.534702,5.606954 -5.261718,7.472656 -0.444844,0.222758 -0.727422,0.306926 -0.914062,0.378906 -0.0827,-0.0074 -0.1441,0.0074 -0.226562,0 -0.03172,-0.09882 -0.07812,-0.32734 -0.07812,-0.761718 0,-1.697554 -0.66754,-3.444742 -1.67578,-4.421876 -0.270646,-0.262326 -1.030754,-0.81704 -1.679688,-1.21875 -0.64891,-0.401686 -1.30332,-0.867326 -1.44922,-1.066406 -0.24178,-0.330372 -0.259978,-0.534218 -0.07422,-1.144532 0.338544,-1.114664 0.740072,-1.737112 1.523438,-2.441406 0.410688,-0.369236 0.823082,-0.676194 0.914062,-0.683594 0.091,-0.0074 -0.521608,-0.19386 -1.445312,-0.382812 -0.923652,-0.18932 -2.277978,-0.58701 -2.976562,-0.839844 -1.277422,-0.462218 -2.998728,-1.430544 -3.656252,-2.132812 -0.02782,-0.02976 -0.05396,-0.05176 -0.07812,-0.07812 0.942074,-3.752632 3.585094,-6.826424 7.089844,-8.308594 0.733326,-0.31017 1.491058,-0.52428 2.289062,-0.6875 0.39749,-0.08124 0.80833,-0.11062 1.21875,-0.15234 z m 11.4375,5.71875 c 0.286552,0.17712 1.366928,2.518338 1.675782,3.660156 0.398758,1.474094 0.369894,4.02392 0,5.48828 -0.14078,0.557344 -0.318886,1.079632 -0.378906,1.144532 -0.06002,0.0649 -0.279126,-0.307992 -0.535156,-0.761718 -0.256058,-0.453654 -1.07421,-1.419546 -1.753908,-2.13672 -1.961928,-2.07023 -2.271036,-3.148558 -1.449218,-4.80078 0.414446,-0.83316 2.21963,-2.73063 2.441406,-2.59375 z\"/></svg>","file":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 10,5 C 8.892,5 8,5.892 8,7 v 36 c 0,1.108 0.892,2 2,2 h 28 c 1.108,0 2,-0.892 2,-2 V 17 L 29,16 28,5 Z\"/><path fill=\"#e4e4e4\" d=\"m10 4c-1.108 0-2 0.892-2 2v36c0 1.108 0.892 2 2 2h28c1.108 0 2-0.892 2-2v-26l-11-1-1-11z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m10 4c-1.108 0-2 0.892-2 2v1c0-1.108 0.892-2 2-2h18l11 11h1l-12-12z\"/><path style=\"opacity:0.2\" d=\"m 28,5 v 10 c 0,1.1046 0.89543,2 2,2 h 10 z\"/><path fill=\"#fafafa\" d=\"m28 4v10c0 1.1046 0.89543 2 2 2h10l-12-12z\"/><path style=\"opacity:0.5\" d=\"m 15,37 v -2 h 11 v 2 z m 0,-4 v -2 h 18 v 2 z m 0,-4 v -2 h 18 v 2 z m 0,-4 v -2 h 18 v 2 z\"/></svg>","bolt":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#127bca\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 24,5 20,20 0 0 1 43.979,24.418 20,20 0 0 0 44,24 20,20 0 0 0 24,4 Z\"/><path style=\"opacity:0.2\" d=\"m 23.847835,3 -9.184329,22 h 9.098318 L 18.49147,35.293181 15.877253,32.17403 14.623494,47 26.170258,37.362454 21.844985,36.912777 33.06783,20 H 23.514121 L 33.376506,3 Z\"/><path style=\"fill:#ffffff\" d=\"m 23.847835,2 -9.184329,22 h 9.098318 L 18.49147,34.293181 15.877253,31.17403 14.623494,46 26.170258,36.362454 21.844985,35.912777 33.06783,19 H 23.514121 L 33.376506,2 Z\"/></svg>","clock":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"M 24,5.0000004 C 12.964693,5.0000004 4,13.96469 4,25 4,36.03531 12.964693,45.000003 24,45 35.035307,45 44.00001,36.03531 44,25 44,13.96469 35.035307,5.0000004 24,5.0000004 Z\"/><path style=\"fill:#ff9800\" d=\"M 24,4.0000004 C 12.964693,4.0000004 4,12.96469 4,24 4,35.03531 12.964693,44.000003 24,44 35.035307,44 44.00001,35.03531 44,24 44,12.96469 35.035307,4.0000004 24,4.0000004 Z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 C 12.964693,4 4,12.96469 4,24 4,24.167832 4.0076,24.33315 4.011719,24.5 4.2786829,13.696117 13.132525,5 24,5 34.867475,5 43.721317,13.696117 43.988281,24.5 43.992404,24.33315 44,24.167832 44,24 44,12.96469 35.035307,4 24,4 Z\"/><path style=\"opacity:0.2\" d=\"M 24.000001,9.0000001 C 15.171752,9.0000001 8,16.171751 8,24.999999 8,33.828248 15.171752,41.000002 24.000001,41 32.828248,41 40.000006,33.828248 40,24.999999 40,16.171751 32.828248,9.0000001 24.000001,9.0000001 Z\"/><path style=\"fill:#ffffff\" d=\"M 24.000001,8.0000001 C 15.171752,8.0000001 8,15.171751 8,23.999999 8,32.828248 15.171752,40.000002 24.000001,40 32.828248,40 40.000006,32.828248 40,23.999999 40,15.171751 32.828248,8.0000001 24.000001,8.0000001 Z\"/><path style=\"font-variation-settings:normal;inline-size:0;opacity:0.1;stop-color:#000000\" d=\"m 29.462891,13.999844 a 1.5,1.5 0 0 0 -1.261719,0.748047 l -5.5,9.5 a 1.5,1.5 0 0 0 -0.150391,0.357422 l -10.998047,5.5 a 1,1 0 0 0 -0.447265,1.341797 1,1 0 0 0 1.341797,0.447265 l 11,-5.5 a 1.5,1.5 0 0 0 1.851562,-0.642578 l 5.5,-9.5 a 1.5,1.5 0 0 0 -0.546875,-2.050781 1.5,1.5 0 0 0 -0.789062,-0.201172 z\"/><path style=\"font-variation-settings:normal;inline-size:0;fill:#ff4747;stop-color:#000000\" d=\"M 24.339844 23.632812 L 23.660156 24.367188 L 35.404297 35.207031 C 35.637872 34.969375 35.857677 34.718584 36.076172 34.466797 L 24.339844 23.632812 z\"/><path style=\"fill:none;stroke:#4f4f4f;stroke-width:2;stroke-linecap:round;stroke-linejoin:round\" d=\"M 12,30 24,24\"/><path style=\"fill:none;stroke:#4f4f4f;stroke-width:3;stroke-linecap:round;stroke-linejoin:round\" d=\"m 24,24 5.5,-9.5\"/><circle style=\"opacity:0.1\" cx=\"24\" cy=\"25\" r=\"3\"/><circle style=\"fill:#4f4f4f\" cx=\"24\" cy=\"24\" r=\"3\"/><circle style=\"opacity:0.1\" cx=\"24\" cy=\"25\" r=\"2\"/><circle style=\"fill:#ffffff\" cx=\"24\" cy=\"24\" r=\"2\"/></svg>","error_dot":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle cx=\"24\" cy=\"25\" r=\"20\" style=\"opacity:.2\"/><circle cx=\"24\" cy=\"24\" r=\"20\" style=\"fill:#f44336\"/><path d=\"m23.5 14c-0.831 0-1.5 0.669-1.5 1.5v12c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-12c0-0.831-0.669-1.5-1.5-1.5zm0 18c-0.831 0-1.5 0.669-1.5 1.5v1c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-1c0-0.831-0.669-1.5-1.5-1.5z\" style=\"opacity:.2\"/><path d=\"m23.5 13c-0.831 0-1.5 0.669-1.5 1.5v12c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-12c0-0.831-0.669-1.5-1.5-1.5zm0 18c-0.831 0-1.5 0.669-1.5 1.5v1c0 0.831 0.669 1.5 1.5 1.5h1c0.831 0 1.5-0.669 1.5-1.5v-1c0-0.831-0.669-1.5-1.5-1.5z\" style=\"fill:#ffffff\"/><path d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0332031,24.5 20,20 0 0 1 24,5 20,20 0 0 1 43.966797,24.5 20,20 0 0 0 44,24 20,20 0 0 0 24,4 Z\" style=\"fill:#ffffff;opacity:.2\"/></svg>","ok_dot":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"fill:#455a64\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"fill:#ffffff\" d=\"M 11,27.221826 15.24264,31.464467 18.778174,35 37.16295,16.615224 33.627417,13.07969 18.778174,27.928933 14.535533,23.686292 11,27.221826 Z\"/></svg>","spark":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-45\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-44\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,35 16,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,35 12,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,35 8,40\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,35 20,40\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"36\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"36\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"36\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"35\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"35\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"35\" r=\"2\"/></g><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-32\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-31\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,22 16,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,22 12,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,22 8,27\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,22 20,27\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"23\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"23\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"23\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"22\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"22\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"22\" r=\"2\"/></g><g><rect style=\"opacity:0.2\" width=\"13\" height=\"40\" x=\"-19\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><rect style=\"fill:#8e8e8e\" width=\"13\" height=\"40\" x=\"-18\" y=\"-44\" rx=\"2\" ry=\"2\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 19,9 16,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 15,9 12,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 11,9 8,14\"/><path style=\"opacity:0.5;stroke:#000000;stroke-width:2;stroke-linecap:round\" d=\"M 23,9 20,14\"/><circle style=\"opacity:0.2\" cx=\"30\" cy=\"10\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"35\" cy=\"10\" r=\"2\"/><circle style=\"opacity:0.2\" cx=\"40\" cy=\"10\" r=\"2\"/><circle style=\"fill:#76ff03\" cx=\"30\" cy=\"9\" r=\"2\"/><circle style=\"fill:#ffff00\" cx=\"35\" cy=\"9\" r=\"2\"/><circle style=\"fill:#ffcd40\" cx=\"40\" cy=\"9\" r=\"2\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 6,5 C 4.892,5 4,5.892 4,7 V 8 C 4,6.892 4.892,6 6,6 H 42 C 43.108,6 44,6.892 44,8 V 7 C 44,5.892 43.108,5 42,5 Z\"/></g></svg>","desktop":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"24\" height=\"32\" x=\"12\" y=\"11\" rx=\"2\" ry=\"2\"/><rect style=\"fill:#8e8e8e\" width=\"24\" height=\"32\" x=\"12\" y=\"10\" rx=\"2\" ry=\"2\"/><rect style=\"opacity:0.2\" width=\"40\" height=\"32\" x=\"4\" y=\"7\" rx=\"2\" ry=\"2\"/><path style=\"fill:#595959\" d=\"M 4 34 L 4 36 C 4 37.108 4.892 38 6 38 L 42 38 C 43.108 38 44 37.108 44 36 L 44 34 L 4 34 z\"/><path style=\"fill:#333333\" d=\"M 6,6 C 4.892,6 4,6.892 4,8 V 34 H 44 V 8 C 44,6.892 43.108,6 42,6 Z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 6 6 C 4.892 6 4 6.892 4 8 L 4 9 C 4 7.892 4.892 7 6 7 L 42 7 C 43.108 7 44 7.892 44 9 L 44 8 C 44 6.892 43.108 6 42 6 L 6 6 z\"/><rect style=\"opacity:0.1;fill:#ffffff\" width=\"40\" height=\"1\" x=\"4\" y=\"34\"/></svg>","shield":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 10.328125,4.999714 c -0.7541694,2.448e-4 -1.3979087,0.5567195 -1.5175781,1.3125 -1.3962944,8.813711 -0.8682954,15.753019 0.6679687,21.167969 0.022885,0.08066 0.050647,0.144817 0.074219,0.222656 0.8612316,2.956984 2.0173876,5.463449 3.3300776,7.556641 0.694813,1.107932 1.428432,2.100531 2.177735,2.990234 9.22e-4,0.0011 0.001,0.0028 0.002,0.0039 3.27427,3.886296 6.833543,5.791186 8.613281,6.607422 0.371195,0.170216 0.794692,0.185024 1.175781,0.03906 2.93267,-1.123993 7.265355,-4.333774 10.607422,-10.509766 2.7033,-4.995627 4.67978,-11.910407 4.533204,-21.109375 -5.73e-4,-0.03595 -0.0045,-0.06998 -0.0059,-0.105469 C 39.948748,11.03138 39.79934,8.7691207 39.513672,6.3727609 A 1.5362629,1.5593002 0 0 0 37.990234,4.999714 H 31.84375 31.738281 Z\"/><path style=\"fill:#3f51b5\" d=\"M 10.32719,4.0000001 C 9.5730206,4.0002449 8.9305515,4.5560945 8.8108821,5.311875 c -1.3962944,8.813711 -0.8693082,15.75411 0.6669559,21.16906 0.867701,3.05843 2.236499,4.044239 3.583457,6.192073 0.694923,1.108108 1.250337,3.687704 1.999767,4.577516 3.275032,3.888506 6.834437,5.794718 8.614676,6.611184 0.371195,0.170216 0.793795,0.183841 1.174885,0.03788 2.93267,-1.123993 7.266689,-4.333608 10.608756,-10.5096 2.7033,-4.995627 4.679549,-11.91051 4.532972,-21.109478 C 39.957716,10.106903 38.389498,8.7890008 38.099406,6.3555301 38.006162,5.5726021 38.480989,4.934138 37.704012,4.9339065 L 31.843431,4.0001012 Z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 10.328125 4 C 9.5739556 4.0002448 8.9302163 4.5567195 8.8105469 5.3125 C 8.227233 8.994503 7.9845012 12.344941 8.0058594 15.398438 C 8.0394834 12.617201 8.2904233 9.5956319 8.8105469 6.3125 C 8.9302163 5.5567195 9.5739556 5.0002448 10.328125 5 L 31.84375 5 L 37.703125 5.9335938 C 37.908931 5.9336551 38.02392 5.9820562 38.087891 6.0625 C 38.107747 5.4197835 38.380159 4.9337955 37.703125 4.9335938 L 31.84375 4 L 10.328125 4 z M 38.132812 6.5742188 C 38.103996 6.8017193 38.064495 7.0606157 38.099609 7.3554688 C 38.389701 9.7889394 39.957547 11.107643 39.992188 13.28125 C 39.996373 13.543908 39.993384 13.797699 39.994141 14.056641 C 40.00235 13.473872 40.001784 12.883497 39.992188 12.28125 C 39.95862 10.174646 38.487742 8.8678344 38.132812 6.5742188 z\"/><path style=\"opacity:0.2\" d=\"M 31.738281 5 L 9.671875 27.066406 C 10.541743 29.659761 11.806982 30.674917 13.060547 32.673828 C 13.75547 33.781936 14.311117 36.360188 15.060547 37.25 C 15.216028 37.434605 15.372755 37.611344 15.529297 37.787109 L 39.990234 13.326172 C 39.98227 12.799717 39.96727 12.265761 39.945312 11.724609 C 39.686478 9.8672158 38.36404 8.5736761 38.099609 6.3554688 C 38.023574 5.7170368 38.313202 5.1824841 38.005859 5.0039062 A 1.5362629 1.5593002 0 0 0 37.990234 5 L 31.738281 5 z\"/><path style=\"fill:#ffffff\" d=\"M 31.738281 4 L 9.4335938 26.304688 C 10.305178 29.438519 11.510783 32.071954 12.882812 34.259766 C 13.578462 35.369033 14.312255 36.363381 15.0625 37.253906 L 39.990234 12.326172 C 39.957133 10.138167 39.805943 7.8247979 39.513672 5.3730469 A 1.5362629 1.5593002 0 0 0 37.990234 4 L 31.738281 4 z\"/></svg>","sparkles":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#127bca\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 24,5 20,20 0 0 1 43.979,24.418 20,20 0 0 0 44,24 20,20 0 0 0 24,4 Z\"/><path style=\"opacity:0.2\" d=\"m 23.847835,3 -9.184329,22 h 9.098318 L 18.49147,35.293181 15.877253,32.17403 14.623494,47 26.170258,37.362454 21.844985,36.912777 33.06783,20 H 23.514121 L 33.376506,3 Z\"/><path style=\"fill:#ffffff\" d=\"m 23.847835,2 -9.184329,22 h 9.098318 L 18.49147,34.293181 15.877253,31.17403 14.623494,46 26.170258,36.362454 21.844985,35.912777 33.06783,19 H 23.514121 L 33.376506,2 Z\"/></svg>","mic":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"24\" height=\"20\" x=\"-29\" y=\"-34\" rx=\"10\" ry=\"10\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"opacity:0.2\" d=\"m 11,18 a 2,2 0 0 0 -2,2 l 0,2.5 c 0,6.358104 5.644991,11.564906 13,12.376953 L 22,41 14,41 a 2,2 0 0 0 -2,2 2,2 0 0 0 2,2 l 20,0 a 2,2 0 0 0 2,-2 2,2 0 0 0 -2,-2 l -8,0 0,-6.123047 C 33.355009,34.064906 39,28.858104 39,22.5 L 39,20 a 2,2 0 0 0 -2,-2 2,2 0 0 0 -2,2 l 0,1.833984 C 35,26.911984 30.094,31 24,31 17.906,31 13,26.911984 13,21.833984 L 13,20 a 2,2 0 0 0 -2,-2 z\"/><path style=\"fill:#c4c4c4\" d=\"M 11 17 A 2 2 0 0 0 9 19 L 9 21.5 C 9 27.858104 14.644991 33.064906 22 33.876953 L 22 40 L 14 40 A 2 2 0 0 0 12 42 A 2 2 0 0 0 14 44 L 34 44 A 2 2 0 0 0 36 42 A 2 2 0 0 0 34 40 L 26 40 L 26 33.876953 C 33.355009 33.064906 39 27.858104 39 21.5 L 39 19 A 2 2 0 0 0 37 17 A 2 2 0 0 0 35 19 L 35 20.833984 C 35 25.911984 30.094 30 24 30 C 17.906 30 13 25.911984 13 20.833984 L 13 19 A 2 2 0 0 0 11 17 z\"/><rect style=\"fill:#c4c4c4\" width=\"24\" height=\"20\" x=\"-28\" y=\"-34\" rx=\"10\" ry=\"10\" transform=\"matrix(0,-1,-1,0,0,0)\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 11 17 A 2 2 0 0 0 9 19 L 9 20 A 2 2 0 0 1 11 18 A 2 2 0 0 1 13 20 L 13 19 A 2 2 0 0 0 11 17 z M 37 17 A 2 2 0 0 0 35 19 L 35 20 A 2 2 0 0 1 37 18 A 2 2 0 0 1 39 20 L 39 19 A 2 2 0 0 0 37 17 z M 13 20.833984 L 13 21.833984 C 13 26.911984 17.906 31 24 31 C 30.094 31 35 26.911984 35 21.833984 L 35 20.833984 C 35 25.911984 30.094 30 24 30 C 17.906 30 13 25.911984 13 20.833984 z M 14 40 A 2 2 0 0 0 12 42 A 2 2 0 0 0 12.064453 42.496094 A 2 2 0 0 1 14 41 L 22 41 L 22 40 L 14 40 z M 26 40 L 26 41 L 34 41 A 2 2 0 0 1 35.935547 42.503906 A 2 2 0 0 0 36 42 A 2 2 0 0 0 34 40 L 26 40 z\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 24 4 C 18.46 4 14 8.46 14 14 L 14 15 C 14 9.46 18.46 5 24 5 C 29.54 5 34 9.46 34 15 L 34 14 C 34 8.46 29.54 4 24 4 z\"/></svg>","volume_on":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path fill=\"#e4e4e4\" d=\"m29 4v4c6.3273 2.1143 11 8.6571 11 16s-4.6727 13.886-11 16v4c8.591-2.229 15-10.286 15-20s-6.409-17.771-15-20z\"/><path fill=\"#e4e4e4\" d=\"m4 14v20h9.0912l10.909 10v-40l-10.909 10z\"/><path fill=\"#e4e4e4\" d=\"m34 24c0-3.9-2.011-7.26-5-9v18c2.9609-1.74 5-5.1 5-9z\"/><path opacity=\".2\" d=\"m29 8v1c6.1827 2.066 10.773 8.3626 10.98 15.5 0.005-0.167 0.02-0.332 0.02-0.5 0-7.343-4.673-13.886-11-16zm4.9668 16.494c-0.166 3.686-2.133 6.841-4.967 8.506v1c2.9609-1.74 5-5.1 5-9 0-0.1718-0.02549-0.33624-0.0332-0.50586zm10.012 0.006c-0.218 9.488-6.537 17.31-14.979 19.5v1c8.5909-2.2286 15-10.286 15-20 0-0.16859-0.01765-0.33243-0.02148-0.5zm-39.979 9.5v1h9.092l10.908 10v-1l-10.908-10h-9.092z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4l-10.908 10h-9.092v1h9.092l10.908-10v-1zm5 0v1c8.442 2.1899 14.761 10.012 14.979 19.5 0.003-0.168 0.021-0.331 0.021-0.5 0-9.714-6.409-17.771-15-20zm0 11v1c2.857 1.663 4.799 4.813 4.967 8.494 0.007-0.166 0.033-0.326 0.033-0.494 0-3.9-2.011-7.26-5-9zm10.98 9.5c-0.207 7.137-4.797 13.434-10.98 15.5v1c6.327-2.114 11-8.657 11-16 0-0.168-0.015-0.333-0.02-0.5z\"/></svg>","volume_off":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path fill=\"#e4e4e4\" d=\"m4 14v20h9.0912l10.909 10v-40l-10.909 10z\"/><path opacity=\".2\" d=\"m4 34v1h9.0918l10.908 10v-1l-10.908-10z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4-10.908 10h-9.092v1h9.092l10.908-10z\"/><circle fill=\"#db3c30\" cx=\"28\" cy=\"36\" r=\"10\"/><path opacity=\".2\" d=\"m37.979 36.414a10 10 0 0 1 -9.979 9.586 10 10 0 0 1 -9.979 -9.414 10 10 0 0 0 -0.021 0.414 10 10 0 0 0 10 10 10 10 0 0 0 10 -10 10 10 0 0 0 -0.021 -0.586z\"/><g fill=\"#fff\" transform=\"matrix(.70711 -.70711 .70711 .70711 -21.497 34.846)\"><rect width=\"12\" height=\"2\" x=\"28\" y=\"35\"/><rect width=\"12\" height=\"2\" x=\"-42\" y=\"33\" transform=\"rotate(-90)\"/></g></svg>","eye":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect fill=\"#0090ef\" width=\"40\" height=\"40\" x=\"4\" y=\"4\" rx=\"20\" ry=\"20\"/><path style=\"opacity:0.2\" d=\"m 26,15.000284 a 8,8 0 0 0 -8,8 8,8 0 0 0 1.382812,4.496094 l -4.943359,4.943359 a 1.50015,1.50015 0 1 0 2.121094,2.121094 l 4.949219,-4.949219 A 8,8 0 0 0 26,31.000284 a 8,8 0 0 0 8,-8 8,8 0 0 0 -8,-8 z m 0,3 a 5,5 0 0 1 5,5 5,5 0 0 1 -5,5 5,5 0 0 1 -5,-5 5,5 0 0 1 5,-5 z\"/><path style=\"fill:#ffffff\" d=\"M 26 14 A 8 8 0 0 0 18 22 A 8 8 0 0 0 19.382812 26.496094 L 14.439453 31.439453 A 1.50015 1.50015 0 1 0 16.560547 33.560547 L 21.509766 28.611328 A 8 8 0 0 0 26 30 A 8 8 0 0 0 34 22 A 8 8 0 0 0 26 14 z M 26 17 A 5 5 0 0 1 31 22 A 5 5 0 0 1 26 27 A 5 5 0 0 1 21 22 A 5 5 0 0 1 26 17 z\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.079 0-19.998 8.92-19.998 20 0 0.16772-0.004 0.33329 0 0.5 0.2642-10.846 9.087-19.5 19.998-19.5s19.734 8.6536 19.998 19.5c0.004-0.16671 0-0.33228 0-0.5 0-11.08-8.919-20-19.998-20z\"/><path opacity=\".2\" d=\"m4.0117 24.5c-0.0041 0.167-0.0117 0.332-0.0117 0.5 0 11.08 8.92 20 20 20s20-8.92 20-20c0-0.168-0.008-0.333-0.012-0.5-0.264 10.846-9.076 19.5-19.988 19.5s-19.724-8.654-19.988-19.5z\"/></svg>","logout":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#4caf50\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 23.9995,5 20,20 0 0 1 43.9785,24.418 20,20 0 0 0 43.9995,24 a 20,20 0 0 0 -20,-20 z\"/><path style=\"opacity:0.2\" d=\"m 23.636719,11.005402 c -0.418068,0.01156 -0.834932,0.04139 -1.25,0.08985 -3.320545,0.387712 -6.502274,1.949858 -8.863281,4.609474 -4.7220147,5.31923 -4.6946101,13.374386 0.06445,18.660556 4.759073,5.286169 12.774362,6.167624 18.568359,2.039106 a 2.0037307,2.0016465 0 1 0 -2.326172,-3.259835 c -4.161534,2.965304 -9.845472,2.343629 -13.263672,-1.453157 -3.418199,-3.796786 -3.438458,-9.50983 -0.04687,-13.330363 3.391581,-3.820531 9.071752,-4.48507 13.253907,-1.548862 a 2.0034271,2.0013432 0 1 0 2.304687,-3.273508 C 29.53069,11.750155 26.563197,10.924528 23.636719,11.005402 Z M 33,17.999693 V 22.9998 h -7 a 2,2.0000429 0 0 0 -2,2.000043 2,2.0000429 0 0 0 2,2.000043 h 7 v 5.000107 l 9,-7.00015 z\"/><path style=\"fill:#ffffff\" d=\"m 23.636719,10.005259 c -0.418068,0.01156 -0.834932,0.04139 -1.25,0.08985 -3.320545,0.387712 -6.502274,1.949858 -8.863281,4.609474 -4.7220147,5.31923 -4.6946101,13.374386 0.06445,18.660556 4.759073,5.286169 12.774362,6.167624 18.568359,2.039106 A 2.0037307,2.0016465 0 1 0 29.830075,32.14441 c -4.161534,2.965304 -9.845472,2.343629 -13.263672,-1.453157 -3.418199,-3.796786 -3.438458,-9.50983 -0.04687,-13.330363 3.391581,-3.820531 9.071752,-4.48507 13.253907,-1.548862 A 2.0034271,2.0013432 0 1 0 32.078127,12.53852 C 29.53069,10.750012 26.563197,9.9243845 23.636719,10.005259 Z M 33,16.99955 v 5.000107 h -7 a 2,2.0000429 0 0 0 -2,2.000043 2,2.0000429 0 0 0 2,2.000043 h 7 v 5.000107 l 9,-7.00015 z\"/></svg>","disconnect":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:0.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle style=\"fill:#f44336\" cx=\"24\" cy=\"24\" r=\"20\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"M 24,4 A 20,20 0 0 0 4,24 20,20 0 0 0 4.0215,24.582 20,20 0 0 1 23.9995,5 20,20 0 0 1 43.9785,24.418 20,20 0 0 0 43.9995,24 a 20,20 0 0 0 -20,-20 z\"/><path style=\"opacity:0.2\" d=\"M 23.970703,8.999807 A 2.0002,1.9932184 0 0 0 22,11.019338 v 11.958985 a 2.0002,1.9932184 0 1 0 4,0 V 11.019338 A 2.0002,1.9932184 0 0 0 23.970703,8.999807 Z m -6.712891,4.001953 a 2.0003216,2.0020443 0 0 0 -1.066406,0.353516 c -5.094853,3.426548 -7.367909,9.800278 -5.59375,15.68164 1.77416,5.881363 7.189922,9.930723 13.328125,9.962891 6.138203,0.03217 11.597995,-3.959821 13.433594,-9.822266 1.835598,-5.862446 -0.370966,-12.258523 -5.429687,-15.738281 a 2.0003216,2.0020443 0 1 0 -2.265626,3.296875 c 3.625243,2.493708 5.194355,7.042926 3.878907,11.244141 -1.315449,4.201216 -5.196872,7.038677 -9.595703,7.015625 -4.398833,-0.02305 -8.248112,-2.900463 -9.519532,-7.115235 -1.271419,-4.214773 0.343006,-8.747552 3.994141,-11.203125 A 2.0003216,2.0020443 0 0 0 17.257812,13.00176 Z\"/><path style=\"fill:#ffffff\" d=\"M 23.970703,8 A 2.0002,1.9932184 0 0 0 22,10.019531 v 11.958985 a 2.0002,1.9932184 0 1 0 4,0 V 10.019531 A 2.0002,1.9932184 0 0 0 23.970703,8 Z m -6.712891,4.001953 a 2.0003216,2.0020443 0 0 0 -1.066406,0.353516 c -5.094853,3.426548 -7.367909,9.800278 -5.59375,15.68164 1.77416,5.881363 7.189922,9.930723 13.328125,9.962891 6.138203,0.03217 11.597995,-3.959821 13.433594,-9.822266 1.835598,-5.862446 -0.370966,-12.258523 -5.429687,-15.738281 a 2.0003216,2.0020443 0 1 0 -2.265626,3.296875 c 3.625243,2.493708 5.194355,7.042926 3.878907,11.244141 -1.315449,4.201216 -5.196872,7.038677 -9.595703,7.015625 -4.398833,-0.02305 -8.248112,-2.900463 -9.519532,-7.115235 -1.271419,-4.214773 0.343006,-8.747552 3.994141,-11.203125 a 2.0003216,2.0020443 0 0 0 -1.164063,-3.675781 z\"/></svg>","send":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><circle style=\"opacity:.2\" cx=\"24\" cy=\"25\" r=\"20\"/><circle fill=\"#28a4e2\" cx=\"24\" cy=\"24\" r=\"20\"/><path fill=\"#fff\" opacity=\".2\" d=\"m24 4c-11.079 0-19.998 8.92-19.998 20 0 0.16772-4e-3 0.33329 0 0.5 0.2642-10.846 9.087-19.5 19.998-19.5s19.734 8.6536 19.998 19.5c4e-3 -0.16671 0-0.33228 0-0.5 0-11.08-8.919-20-19.998-20z\"/><path style=\"opacity:.2\" d=\"m31.079 34.13c0.38-0.738 2.566-13.352 2.879-16.612 0.338-3.232-1.425-2.631-3.047-2.085-3.979 1.344-16.562 6.791-20.006 8.588-0.847 0.352-1.214 0.948-0.597 1.465 0.531 0.437 2.475 1.039 4.042 1.344 1.337 0.404 2.375 0.017 3.333-0.524 2.302-1.365 9.163-5.707 9.533-5.949 0.369-0.242 0.773 0.208 0.567 0.425-0.207 0.217-5.066 4.575-6.662 6.545-0.845 1.083-0.819 1.662 0.049 2.345 1.948 1.527 7.152 5.009 7.926 5.22 0.988 0.268 1.566 0.046 1.983-0.762z\"/><path style=\"fill:#e1f5fe\" d=\"m31.079 33.13c0.38-0.738 2.566-13.352 2.879-16.612 0.338-3.232-1.425-2.631-3.047-2.085-3.979 1.344-16.562 6.791-20.006 8.588-0.847 0.352-1.214 0.948-0.597 1.465 0.531 0.437 2.475 1.039 4.042 1.344 1.337 0.404 2.375 0.017 3.333-0.524 2.302-1.365 9.163-5.707 9.533-5.949 0.369-0.242 0.773 0.208 0.567 0.425-0.207 0.217-5.066 4.575-6.662 6.545-0.845 1.083-0.819 1.662 0.049 2.345 1.948 1.527 7.152 5.009 7.926 5.22 0.988 0.268 1.566 0.046 1.983-0.762z\"/></svg>","notes":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><rect style=\"opacity:0.2\" width=\"36\" height=\"36\" x=\"6\" y=\"9\" rx=\"3\" ry=\"3\"/><rect style=\"fill:#795548\" width=\"36\" height=\"36\" x=\"6\" y=\"8\" rx=\"3\" ry=\"3\"/><path style=\"fill:#ffffff;opacity:0.1\" d=\"M 9 8 C 7.338 8 6 9.338 6 11 L 6 12 C 6 10.338 7.338 9 9 9 L 20.296875 9 L 20.296875 8 L 9 8 z M 27.585938 8 L 27.585938 9 L 39 9 C 40.662 9 42 10.338 42 12 L 42 11 C 42 9.338 40.662 8 39 8 L 27.585938 8 z\"/><path style=\"opacity:0.2\" d=\"M 10,13 H 38 V 41 H 10 Z\"/><path style=\"fill:#ffffff\" d=\"M 10,12 H 38 V 40 H 10 Z\"/><path style=\"opacity:0.1\" d=\"m 23.810547,5 c -0.950811,0.010677 -1.98647,0.3110658 -3.109375,1.2539062 L 14,11.333984 V 17 H 24 34 V 11.333984 L 27.298828,6.2539062 C 26.101063,5.2482099 25.002142,4.9737993 24,5.0019531 23.937367,5.0001931 23.873935,4.9992901 23.810547,5 Z M 24,9 a 2,2 0 0 1 2,2 2,2 0 0 1 -2,2 2,2 0 0 1 -2,-2 2,2 0 0 1 2,-2 z\"/><path style=\"fill:#b5b5b5\" d=\"M 23.810547 4 C 22.859736 4.010677 21.824077 4.3110658 20.701172 5.2539062 L 14 10.333984 L 14 16 L 24 16 L 34 16 L 34 10.333984 L 27.298828 5.2539062 C 26.101063 4.2482099 25.002142 3.9737993 24 4.0019531 C 23.937367 4.0001931 23.873935 3.9992901 23.810547 4 z M 24 8 A 2 2 0 0 1 26 10 A 2 2 0 0 1 24 12 A 2 2 0 0 1 22 10 A 2 2 0 0 1 24 8 z\"/><rect style=\"fill:#b5b5b5\" width=\"12\" height=\"2\" x=\"18\" y=\"20\"/><rect style=\"fill:#b5b5b5\" width=\"12\" height=\"2\" x=\"18\" y=\"24\"/><rect style=\"fill:#b5b5b5\" width=\"12\" height=\"2\" x=\"18\" y=\"28\"/><rect style=\"fill:#b5b5b5\" width=\"7\" height=\"2\" x=\"18\" y=\"32\"/><path style=\"fill:#ffffff;opacity:0.2\" d=\"M 23.810547 4 C 22.859736 4.010677 21.824077 4.3110658 20.701172 5.2539062 L 14 10.333984 L 14 11.333984 L 20.701172 6.2539062 C 21.824077 5.3110658 22.859736 5.010677 23.810547 5 C 23.873935 4.9992901 23.937367 5.0001931 24 5.0019531 C 25.002142 4.9737993 26.101063 5.2482099 27.298828 6.2539062 L 34 11.333984 L 34 10.333984 L 27.298828 5.2539062 C 26.101063 4.2482099 25.002142 3.9737993 24 4.0019531 C 23.937367 4.0001931 23.873935 3.9992901 23.810547 4 z M 22.066406 10.5 A 2 2 0 0 0 22 11 A 2 2 0 0 0 24 13 A 2 2 0 0 0 26 11 A 2 2 0 0 0 25.933594 10.5 A 2 2 0 0 1 24 12 A 2 2 0 0 1 22.066406 10.5 z\"/></svg>","code_editor":"<svg class=\"fn-svg-icon fn-svg-papirus\" aria-hidden=\"true\" viewBox=\"0 0 48 48\"><path style=\"opacity:0.2\" d=\"m 42.585238,9.2375782 -8.236691,-3.98884 c -0.953325,-0.46171 -2.092785,-0.26695 -2.841079,0.48562 L 4.5434118,30.162018 c -0.7252652,0.66515 -0.7244313,1.81357 0.0018,2.47762 l 2.2025103,2.01382 c 0.5937314,0.54296 1.4878888,0.58285 2.1271392,0.0952 L 41.345838,10.272378 c 1.089335,-0.8311898 2.654005,-0.0497 2.654005,1.32556 v -0.0962 c 0,-0.96537 -0.54982,-1.8453898 -1.414605,-2.2641698 z\"/><path style=\"opacity:0.2\" d=\"m 34.349015,44.752347 c -0.953637,0.46128 -2.093097,0.26637 -2.841391,-0.48626 0.921938,0.92728 2.498475,0.27046 2.498475,-1.04099 v -36.4502 c 0,-1.31145 -1.576537,-1.96824 -2.498475,-1.0409 0.748294,-0.75263 1.887754,-0.94767 2.841391,-0.48637 l 8.235286,3.98336 C 43.44971,9.649547 44,10.529887 44,11.495677 v 27.00883 c 0,0.96576 -0.55029,1.84608 -1.415699,2.26464 z\"/><path style=\"fill:#0072b0\" d=\"M 42.585238,8.23724 34.348547,4.2484 C 33.395222,3.78669 32.255762,3.98145 31.507468,4.73402 L 4.5434118,29.16168 c -0.7252652,0.66515 -0.7244313,1.81357 0.0018,2.47762 l 2.2025103,2.01382 c 0.5937314,0.54296 1.4878888,0.58285 2.1271392,0.0952 L 41.345838,9.27204 c 1.089335,-0.83119 2.654005,-0.0497 2.654005,1.32556 v -0.0962 c 0,-0.96537 -0.54982,-1.84539 -1.414605,-2.26417 z\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"m 33.228516,4 c -0.63234,0.01048 -1.25302,0.2640188 -1.720704,0.734375 L 4.5429688,29.162109 c -0.4974825,0.456248 -0.6445383,1.13761 -0.4589844,1.736329 0.084912,-0.272382 0.2325864,-0.528696 0.4589844,-0.736329 L 31.507812,5.734375 c 0.748294,-0.75257 1.886519,-0.9480381 2.839844,-0.4863281 l 7.69336,3.7265625 C 42.999538,8.7925926 44,9.4971616 44,10.597656 v -0.0957 C 44,9.5365831 43.450723,8.6551081 42.585938,8.2363281 L 34.347656,4.2480469 C 33.990159,4.0749056 33.607919,3.9937118 33.228516,4 Z\"/><path style=\"opacity:0.2\" d=\"m 7.7949219,14.013672 c -0.3776621,0.01688 -0.7500093,0.162154 -1.046875,0.433594 l -2.203125,2.013672 c -0.7262313,0.66403 -0.7272183,1.813415 -0.00195,2.478515 L 31.507812,44.265625 c 0.921938,0.92728 2.498047,0.270434 2.498047,-1.041016 V 33.992188 L 8.875,14.351562 C 8.5553748,14.107688 8.1725839,13.996788 7.7949219,14.013672 Z\"/><path style=\"fill:#008eda\" d=\"m 42.585238,39.76287 -8.236691,3.98885 c -0.953325,0.4616 -2.092785,0.26684 -2.841079,-0.48563 L 4.5434118,17.9383 c -0.7252652,-0.6651 -0.7244313,-1.81357 0.0018,-2.4776 L 6.7477221,13.4468 C 7.3414535,12.90392 8.2356109,12.86395 8.8748613,13.3517 L 41.345838,38.728 c 1.089335,0.83116 2.654005,0.0498 2.654005,-1.32558 v 0.0963 c 0,0.96529 -0.54982,1.8453 -1.414605,2.26418 z\"/><path style=\"opacity:0.1;fill:#ffffff\" d=\"m 7.7949219,13.013672 c -0.3776621,0.01688 -0.7500093,0.162154 -1.046875,0.433594 l -2.203125,2.013672 c -0.5000274,0.4572 -0.6489097,1.141573 -0.4609375,1.742187 0.084895,-0.274483 0.232597,-0.533404 0.4609375,-0.742187 l 2.203125,-2.013672 C 7.3417783,13.904386 8.2357496,13.863813 8.875,14.351562 l 32.470703,25.376954 c 0.218775,0.166924 0.458624,0.251779 0.699219,0.296875 l 0.541016,-0.261719 C 43.450723,39.344792 44,38.463337 44,37.498047 v -0.0957 c 0,1.37538 -1.564962,2.157332 -2.654297,1.326172 L 8.875,13.351562 C 8.5553748,13.107688 8.1725839,12.996788 7.7949219,13.013672 Z\"/><path style=\"fill:#1eacf8\" d=\"m 34.349015,43.75235 c -0.953637,0.46128 -2.093097,0.26637 -2.841391,-0.48626 0.921938,0.92728 2.498475,0.27046 2.498475,-1.04099 V 5.7749 c 0,-1.31145 -1.576537,-1.96824 -2.498475,-1.0409 0.748294,-0.75263 1.887754,-0.94767 2.841391,-0.48637 l 8.235286,3.98336 C 43.44971,8.64955 44,9.52989 44,10.49568 v 27.00883 c 0,0.96576 -0.55029,1.84608 -1.415699,2.26464 z\"/><path style=\"opacity:0.2;fill:#ffffff\" d=\"m 33.228516,4 c -0.632416,0.010668 -1.25302,0.2639813 -1.720704,0.734375 0.733274,-0.7375703 1.869708,-0.4650267 2.308594,0.3339844 0.181092,0.041077 0.360845,0.096313 0.533203,0.1796875 l 8.234375,3.9824219 C 43.449393,9.6490288 44,10.530304 44,11.496094 v -1 C 44,9.5303037 43.449393,8.6490287 42.583984,8.2304688 L 34.349609,4.2480469 C 33.991996,4.0750594 33.607965,3.9935994 33.228516,4 Z m 0.777343,38.224609 c 0,1.31145 -1.576109,1.968296 -2.498047,1.041016 0.613049,0.616601 1.487727,0.852234 2.308594,0.666016 0.112922,-0.205581 0.189453,-0.438658 0.189453,-0.707032 z\"/></svg>"},"windows":{"script":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M8.75 11.5a.75.75 0 0 0 0 1.5h6.5a.75.75 0 0 0 0-1.5zm0 2.75a.75.75 0 0 0 0 1.5h6.5a.75.75 0 0 0 0-1.5zm0 2.75a.75.75 0 0 0 0 1.5h6.5a.75.75 0 0 0 0-1.5zm4.84-14.41L19.4 8.4A2 2 0 0 1 20 9.83V20a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4c0-1.1.9-2 2-2h6.17c.52 0 1.05.22 1.42.59M18 20.5a.5.5 0 0 0 .5-.5V10H14a2 2 0 0 1-2-2V3.5H6a.5.5 0 0 0-.5.5v16c0 .27.22.5.5.5zm-.62-12L13.5 4.62V8c0 .28.22.5.5.5z\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M17.74 10.75q.9.9 1.5 2.07a.75.75 0 1 1-1.34.68 6.56 6.56 0 0 0-11.71-.02.75.75 0 1 1-1.34-.67q.57-1.14 1.5-2.06a8.06 8.06 0 0 1 11.4 0m-2.1 3.07q.68.7 1.08 1.58a.75.75 0 1 1-1.38.6A3.6 3.6 0 0 0 8.75 16a.75.75 0 1 1-1.37-.6q.4-.89 1.06-1.57a5.1 5.1 0 0 1 7.2 0m4.8-5.54q.79.77 1.42 1.7a.75.75 0 1 1-1.24.85q-.56-.82-1.23-1.5a10.45 10.45 0 0 0-16 1.5.75.75 0 0 1-1.23-.86q.65-.94 1.4-1.7a11.95 11.95 0 0 1 16.89 0m-7.38 8.16a1.5 1.5 0 1 1-2.12 2.12 1.5 1.5 0 0 1 2.12-2.12\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M12.01 2.25q1.11.01 2.18.25c.32.07.55.33.59.65l.17 1.53a1.38 1.38 0 0 0 1.92 1.11l1.4-.61c.3-.13.64-.06.85.17a10 10 0 0 1 2.2 3.8c.1.3 0 .63-.26.82l-1.25.92a1.38 1.38 0 0 0 0 2.22l1.25.92c.26.19.36.52.27.82a10 10 0 0 1-2.2 3.8.75.75 0 0 1-.85.17l-1.4-.62a1.38 1.38 0 0 0-1.93 1.12l-.17 1.52a.75.75 0 0 1-.58.65 9.5 9.5 0 0 1-4.4 0 .75.75 0 0 1-.57-.65l-.17-1.52a1.38 1.38 0 0 0-1.93-1.11l-1.4.62a.75.75 0 0 1-.85-.18 10 10 0 0 1-2.2-3.8c-.1-.3 0-.63.26-.82l1.25-.92a1.38 1.38 0 0 0 0-2.22l-1.24-.92a.75.75 0 0 1-.28-.82 10 10 0 0 1 2.2-3.8c.23-.23.57-.3.86-.17l1.4.62c.4.17.86.15 1.25-.08.38-.22.63-.6.68-1.04l.17-1.53a.75.75 0 0 1 .58-.65q1.08-.24 2.2-.25m0 1.5q-.67 0-1.35.12l-.11.97a2.9 2.9 0 0 1-4.03 2.33l-.9-.4A8 8 0 0 0 4.29 9.1l.8.59a2.88 2.88 0 0 1 0 4.64l-.8.59a8 8 0 0 0 1.35 2.32l.9-.4a2.88 2.88 0 0 1 4.02 2.32l.1.99q1.35.22 2.7 0l.1-.99a2.88 2.88 0 0 1 4.02-2.32l.9.4a8 8 0 0 0 1.35-2.32l-.8-.59a2.88 2.88 0 0 1 0-4.64l.8-.59a8 8 0 0 0-1.35-2.32l-.9.4q-.55.24-1.15.24c-1.47 0-2.7-1.1-2.86-2.57l-.11-.97q-.68-.11-1.34-.12M12 8.25a3.75 3.75 0 1 1 0 7.5 3.75 3.75 0 0 1 0-7.5m0 1.5a2.25 2.25 0 1 0 0 4.5 2.25 2.25 0 0 0 0-4.5\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M19.49 5.57a5.97 5.97 0 0 1-1.9 8.96c-.64.35-1.42.14-1.94-.38l-5.8-5.8c-.52-.52-.73-1.3-.38-1.95a6 6 0 0 1 8.96-1.89l2.29-2.29a.75.75 0 1 1 1.06 1.06zm-2.02 7.26a4.5 4.5 0 1 0-6.3-6.3c-.27.35-.19.83.12 1.14l5.04 5.04c.31.3.8.39 1.14.12M3.28 21.78l2.3-2.29a5.97 5.97 0 0 0 8.95-1.9c.35-.64.14-1.42-.38-1.94l-5.8-5.8c-.52-.52-1.3-.73-1.95-.38a6 6 0 0 0-1.89 8.96l-2.29 2.29a.75.75 0 1 0 1.06 1.06m4.39-10.49 5.04 5.04c.3.31.39.8.12 1.14a4.5 4.5 0 1 1-6.3-6.3c.35-.27.83-.19 1.14.12\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M12 1a5 5 0 0 1 5 5v2.01c1.68.13 3 1.53 3 3.24v7.5c0 1.8-1.46 3.25-3.25 3.25h-9.5A3.25 3.25 0 0 1 4 18.75v-7.5a3.25 3.25 0 0 1 3-3.24V6a5 5 0 0 1 5-5M7.25 9.5c-.97 0-1.75.78-1.75 1.75v7.5c0 .97.78 1.75 1.75 1.75h9.5c.97 0 1.75-.78 1.75-1.75v-7.5c0-.97-.78-1.75-1.75-1.75zM12 13.75a1.25 1.25 0 1 1 0 2.5 1.25 1.25 0 0 1 0-2.5M12 2.5A3.5 3.5 0 0 0 8.5 6v2h7V6A3.5 3.5 0 0 0 12 2.5\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M7 12.25a.75.75 0 1 1 1.5 0 .75.75 0 0 1-1.5 0m.75 2.25a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5M7 18.25a.75.75 0 1 1 1.5 0 .75.75 0 0 1-1.5 0m3.75-6.75a.75.75 0 0 0 0 1.5h5.5a.75.75 0 0 0 0-1.5zM10 15.25c0-.41.34-.75.75-.75h5.5a.75.75 0 0 1 0 1.5h-5.5a.75.75 0 0 1-.75-.75m.75 2.25a.75.75 0 0 0 0 1.5h5.5a.75.75 0 0 0 0-1.5zm8.66-9.09L13.6 2.6c-.37-.37-.9-.59-1.42-.59H6a2 2 0 0 0-2 2v16c0 1.1.9 2 2 2h12a2 2 0 0 0 2-2V9.83a2 2 0 0 0-.59-1.42M18.5 20a.5.5 0 0 1-.5.5H6a.5.5 0 0 1-.5-.5V4c0-.27.22-.5.5-.5h6V8c0 1.1.9 2 2 2h4.5zm-5-15.38 3.88 3.88H14a.5.5 0 0 1-.5-.5z\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M17.75 14C19 14 20 15 20 16.25v.9c0 1.1-.47 2.14-1.3 2.85q-2.36 2-6.7 2t-6.7-2A3.8 3.8 0 0 1 4 17.16v-.91C4 15 5.01 14 6.25 14zm0 1.5H6.25a.75.75 0 0 0-.75.75v.9c0 .66.29 1.29.79 1.71Q8.17 20.5 12 20.5q3.83-.01 5.72-1.64c.5-.43.78-1.05.78-1.7v-.91a.75.75 0 0 0-.75-.75M11.9 2h.1c.38 0 .7.28.74.65l.01.1v.75h3.5c1.24 0 2.25 1 2.25 2.25v4.5c0 1.25-1 2.25-2.25 2.25h-8.5c-1.24 0-2.25-1-2.25-2.25v-4.5c0-1.24 1-2.25 2.25-2.25h3.5v-.75c0-.38.28-.7.65-.74L12 2zm4.35 3h-8.5a.75.75 0 0 0-.75.75v4.5c0 .42.34.75.75.75h8.5c.41 0 .75-.33.75-.75v-4.5a.75.75 0 0 0-.75-.75m-6.5 1.5a1.25 1.25 0 1 1 0 2.5 1.25 1.25 0 0 1 0-2.5m4.5 0a1.25 1.25 0 1 1 0 2.5 1.25 1.25 0 0 1 0-2.5\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M10.55 2.53c.84-.7 2.06-.7 2.9 0l6.75 5.7c.5.42.8 1.05.8 1.71v9.31c0 .97-.78 1.75-1.75 1.75h-3.5c-.97 0-1.75-.78-1.75-1.75v-5a.25.25 0 0 0-.25-.25h-3.5a.25.25 0 0 0-.25.25v5c0 .97-.78 1.75-1.75 1.75h-3.5C3.78 21 3 20.22 3 19.25v-9.3c0-.67.3-1.3.8-1.73zm1.93 1.15a.75.75 0 0 0-.96 0l-6.75 5.7a.8.8 0 0 0-.27.56v9.31c0 .14.11.25.25.25h3.5q.23-.01.25-.25v-5c0-.97.78-1.75 1.75-1.75h3.5c.97 0 1.75.78 1.75 1.75v5q.02.23.25.25h3.5q.23-.01.25-.25v-9.3q0-.36-.27-.58z\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M3.5 6.25c0-.97.78-1.75 1.75-1.75h2.88q.31 0 .53.22l2.06 2.06q.22.22.53.22h5.5c.97 0 1.75.78 1.75 1.75q0 .13.04.25H8.72c-1.34 0-2.58.71-3.25 1.87L3.5 14.28zM2 17.79A3.25 3.25 0 0 0 5.25 21h11.04c1.33 0 2.57-.72 3.24-1.88l3.03-5.25A3.25 3.25 0 0 0 19.96 9a1 1 0 0 0 .04-.25c0-1.8-1.45-3.25-3.25-3.25h-5.19L9.72 3.66c-.42-.42-1-.66-1.6-.66H5.26A3.25 3.25 0 0 0 2 6.25v11.54m6.72-7.3h11.03a1.75 1.75 0 0 1 1.51 2.63l-3.03 5.25c-.4.7-1.14 1.13-1.95 1.13H5.25a1.75 1.75 0 0 1-1.51-2.63l3.03-5.25c.4-.7 1.14-1.12 1.95-1.12\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M9.25 6a.75.75 0 0 0 0 1.5h5.5a.75.75 0 0 0 0-1.5zM8.5 17.75c0-.41.34-.75.75-.75h5.5a.75.75 0 0 1 0 1.5h-5.5a.75.75 0 0 1-.75-.75M9.25 14a.75.75 0 0 0 0 1.5h5.5a.75.75 0 0 0 0-1.5zM6 5a3 3 0 0 1 3-3h6a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3zm3-1.5c-.83 0-1.5.67-1.5 1.5v14c0 .83.67 1.5 1.5 1.5h6c.83 0 1.5-.67 1.5-1.5V5c0-.83-.67-1.5-1.5-1.5z\"/></svg>","save":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M3 5.75A2.75 2.75 0 0 1 5.75 3h9.96c.87 0 1.7.34 2.3.95L20.05 6c.6.6.95 1.43.95 2.3v9.96A2.75 2.75 0 0 1 18.25 21H5.75A2.75 2.75 0 0 1 3 18.25zM5.75 4.5c-.69 0-1.25.56-1.25 1.25v12.5c0 .69.56 1.25 1.25 1.25H6v-5.25C6 13.01 7 12 8.25 12h7.5c1.24 0 2.25 1 2.25 2.25v5.25h.25c.69 0 1.25-.56 1.25-1.25V8.29c0-.47-.18-.91-.51-1.24L16.95 5q-.4-.4-.95-.49v2.73c0 1.24-1 2.25-2.25 2.25h-4.5C8.01 9.5 7 8.5 7 7.25V4.5zm10.75 15v-5.25a.75.75 0 0 0-.75-.75h-7.5a.75.75 0 0 0-.75.75v5.25zm-8-15v2.75c0 .41.34.75.75.75h4.5c.41 0 .75-.34.75-.75V4.5z\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M18.25 3.51a.75.75 0 1 0 0-1.5h-13a.75.75 0 1 0 0 1.5zM11.65 22h.1c.38 0 .7-.28.74-.64l.01-.1V7.56l3.72 3.72c.27.27.68.29.98.07l.08-.07a.75.75 0 0 0 .07-.98l-.07-.08-5-5a.75.75 0 0 0-.97-.07l-.09.07-5 5a.75.75 0 0 0 .98 1.13l.08-.07L11 7.58v13.67c0 .38.28.7.65.75\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M18.25 20.5a.75.75 0 1 1 0 1.5h-13a.75.75 0 1 1 0-1.5zm-6.6-18.49h.1c.38 0 .7.28.74.64l.01.1v13.7l3.72-3.73a.75.75 0 0 1 .98-.07l.08.07c.27.27.3.68.07.98l-.07.08-5 5a.75.75 0 0 1-.97.07l-.09-.07-5-5a.75.75 0 0 1 .98-1.13l.08.07L11 16.43V2.76c0-.38.28-.7.65-.75h.1z\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M7.6 4.61a.75.75 0 0 0-1.1.66v13.46c0 .56.6.93 1.1.65l12.37-6.72a.75.75 0 0 0 0-1.32zM5 5.27c0-1.7 1.83-2.79 3.33-1.97l12.36 6.72a2.25 2.25 0 0 1 0 3.96L8.33 20.7A2.25 2.25 0 0 1 5 18.73z\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M19.25 4.5c.14 0 .25.11.25.25v14.5q-.02.23-.25.25H4.75a.25.25 0 0 1-.25-.25V4.75c0-.14.11-.25.25-.25zM4.75 3C3.78 3 3 3.78 3 4.75v14.5c0 .97.78 1.75 1.75 1.75h14.5c.97 0 1.75-.78 1.75-1.75V4.75C21 3.78 20.22 3 19.25 3z\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M6.25 3C5.01 3 4 4 4 5.25v13.5C4 19.99 5 21 6.25 21h2.5C9.99 21 11 20 11 18.75V5.25C11 4.01 10 3 8.75 3zM5.5 5.25c0-.41.34-.75.75-.75h2.5c.41 0 .75.34.75.75v13.5c0 .41-.34.75-.75.75h-2.5a.75.75 0 0 1-.75-.75zM15.25 3C14.01 3 13 4 13 5.25v13.5c0 1.24 1 2.25 2.25 2.25h2.5c1.24 0 2.25-1 2.25-2.25V5.25C20 4.01 19 3 17.75 3zm-.75 2.25c0-.41.34-.75.75-.75h2.5c.41 0 .75.34.75.75v13.5c0 .41-.34.75-.75.75h-2.5a.75.75 0 0 1-.75-.75z\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M10 5h4a2 2 0 1 0-4 0M8.5 5a3.5 3.5 0 1 1 7 0h5.75a.75.75 0 0 1 0 1.5h-1.32l-1.17 12.11A3.75 3.75 0 0 1 15.03 22H8.97a3.75 3.75 0 0 1-3.73-3.39L4.07 6.5H2.75a.75.75 0 0 1 0-1.5zm2 4.75a.75.75 0 0 0-1.5 0v7.5a.75.75 0 0 0 1.5 0zM14.25 9c.41 0 .75.34.75.75v7.5a.75.75 0 0 1-1.5 0v-7.5c0-.41.34-.75.75-.75m-7.52 9.47a2.25 2.25 0 0 0 2.24 2.03h6.06c1.15 0 2.12-.88 2.24-2.03L18.42 6.5H5.58z\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M16.1 17.16a8 8 0 1 1 1.06-1.06l4.62 4.62a.75.75 0 1 1-1.06 1.06zM17.5 11a6.5 6.5 0 1 0-13 0 6.5 6.5 0 0 0 13 0\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M10.25 11a.75.75 0 0 0 0 1.5h3.5a.75.75 0 0 0 0-1.5zM3 5.25C3 4.01 4 3 5.25 3h13.5C19.99 3 21 4 21 5.25v1.5c0 .78-.4 1.47-1 1.87v8.63A3.75 3.75 0 0 1 16.25 21h-8.5A3.75 3.75 0 0 1 4 17.25V8.62c-.6-.4-1-1.09-1-1.87zM5.5 9v8.25c0 1.24 1 2.25 2.25 2.25h8.5c1.24 0 2.25-1 2.25-2.25V9zm-.25-4.5a.75.75 0 0 0-.75.75v1.5c0 .41.34.75.75.75h13.5c.41 0 .75-.34.75-.75v-1.5a.75.75 0 0 0-.75-.75z\"/></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M12 4.5a7.5 7.5 0 1 1-7.42 6.4c.07-.46-.26-.9-.72-.9-.37 0-.7.26-.76.62Q3 11.3 3 12a9 9 0 1 0 3-6.7V4.24a.75.75 0 0 0-1.5 0v3c0 .41.34.75.75.75h3a.75.75 0 0 0 0-1.5H6.9a7.5 7.5 0 0 1 5.1-2\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M16.25 5.18c-.25.33-.19.8.14 1.05a7.24 7.24 0 0 1-3.6 12.98l.68-.68a.75.75 0 0 0-.98-1.13l-.08.07-2 2a.75.75 0 0 0-.07.98l.07.08 2 2a.75.75 0 0 0 1.13-.98l-.07-.08-.75-.75A8.75 8.75 0 0 0 17.3 5.04a.75.75 0 0 0-1.05.14m-5.72-3.71c-.3.3-.3.77 0 1.06l.75.75a8.75 8.75 0 0 0-4.85 15.47.75.75 0 1 0 .96-1.16A7.23 7.23 0 0 1 11.2 4.8l-.68.68a.75.75 0 1 0 1.06 1.06l2-2c.3-.3.3-.77 0-1.06l-2-2a.75.75 0 0 0-1.06 0\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M9.25 7a.75.75 0 0 1 .11 1.5H7a3.5 3.5 0 0 0-.2 7h2.45a.75.75 0 0 1 .11 1.5H7a5 5 0 0 1-.25-10h2.5M17 7a5 5 0 0 1 .25 10h-2.5a.75.75 0 0 1-.11-1.5H17a3.5 3.5 0 0 0 .2-7h-2.45a.75.75 0 0 1-.11-1.5H17M7 11.25h10a.75.75 0 0 1 .1 1.5H7a.75.75 0 0 1-.1-1.5zh10z\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M4.53 12.97a.75.75 0 0 0-1.06 1.06l4.5 4.5c.3.3.77.3 1.06 0l11-11a.75.75 0 0 0-1.06-1.06L8.5 16.94z\"/></svg>","close":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"m4.4 4.55.07-.08a.75.75 0 0 1 .98-.07l.08.07L12 10.94l6.47-6.47a.75.75 0 1 1 1.06 1.06L13.06 12l6.47 6.47c.27.27.3.68.07.98l-.07.08a.75.75 0 0 1-.98.07l-.08-.07L12 13.06l-6.47 6.47a.75.75 0 0 1-1.06-1.06L10.94 12 4.47 5.53a.75.75 0 0 1-.07-.98l.07-.08z\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M9.14 3.7a3.25 3.25 0 0 1 5.72 0l6.74 12.5a3.25 3.25 0 0 1-2.86 4.8H5.25a3.25 3.25 0 0 1-2.86-4.8zm4.4.72a1.75 1.75 0 0 0-3.08 0L3.7 16.92a1.75 1.75 0 0 0 1.54 2.58h13.5a1.75 1.75 0 0 0 1.53-2.58zM12 15a1 1 0 1 1 0 2 1 1 0 0 1 0-2m0-7.5c.41 0 .75.34.75.75v4.5a.75.75 0 0 1-1.5 0v-4.5c0-.41.34-.75.75-.75\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M12 3.25c.41 0 .75.34.75.75v7.25H20a.75.75 0 0 1 0 1.5h-7.25V20a.75.75 0 0 1-1.5 0v-7.25H4a.75.75 0 0 1 0-1.5h7.25V4c0-.41.34-.75.75-.75\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M9.03 6.47c.3.3.3.77 0 1.06L5.56 11h12.88l-3.47-3.47a.75.75 0 0 1 1.06-1.06l4.75 4.75c.3.3.3.77 0 1.06l-4.75 4.75a.75.75 0 1 1-1.06-1.06l3.47-3.47H5.56l3.47 3.47a.75.75 0 1 1-1.06 1.06l-4.75-4.75a.75.75 0 0 1 0-1.06l4.75-4.75c.3-.3.77-.3 1.06 0\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M8.5 8.5H5.25c-.97 0-1.75.78-1.75 1.75v8.5c0 .97.78 1.75 1.75 1.75h6c.97 0 1.75-.78 1.75-1.75V18h1.5v.75c0 1.8-1.46 3.25-3.25 3.25h-6A3.25 3.25 0 0 1 2 18.75v-8.5C2 8.45 3.46 7 5.25 7H8.5zM18.75 2C20.55 2 22 3.46 22 5.25v8.5c0 1.8-1.46 3.25-3.25 3.25h-6a3.25 3.25 0 0 1-3.25-3.25v-8.5C9.5 3.45 10.96 2 12.75 2zm-6 1.5c-.97 0-1.75.78-1.75 1.75v8.5c0 .97.78 1.75 1.75 1.75h6c.97 0 1.75-.78 1.75-1.75v-8.5c0-.97-.78-1.75-1.75-1.75z\"/></svg>","back":"<svg class=\"fn-svg-icon fn-svg-fluent\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M10.73 19.8a.75.75 0 0 0 1.04-1.1l-6.25-5.95h14.73a.75.75 0 0 0 0-1.5H5.52l6.25-5.95a.75.75 0 0 0-1.04-1.1l-7.42 7.08a1 1 0 0 0 0 1.44z\"/></svg>"},"ios":{"script":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M416 221.25V416a48 48 0 0 1-48 48H144a48 48 0 0 1-48-48V96a48 48 0 0 1 48-48h98.75a32 32 0 0 1 22.62 9.37l141.26 141.26a32 32 0 0 1 9.37 22.62Z\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M256 56v120a32 32 0 0 0 32 32h120M176 288h160M176 368h160\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><circle cx=\"256\" cy=\"256.02\" r=\"32\"/><path d=\"M184.25 192.25a96 96 0 0 0 0 127.52M327.77 319.77a96 96 0 0 0 0-127.52M133.28 141.28a168 168 0 0 0 0 229.44M378.72 370.72a168 168 0 0 0 0-229.44\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M435 416a240.34 240.34 0 0 0 0-320M77 96a240.34 240.34 0 0 0 0 320\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M262.29 192.31a64 64 0 1 0 57.4 57.4 64.13 64.13 0 0 0-57.4-57.4M416.39 256a154 154 0 0 1-1.53 20.79l45.21 35.46a10.81 10.81 0 0 1 2.45 13.75l-42.77 74a10.81 10.81 0 0 1-13.14 4.59l-44.9-18.08a16.11 16.11 0 0 0-15.17 1.75A164.5 164.5 0 0 1 325 400.8a15.94 15.94 0 0 0-8.82 12.14l-6.73 47.89a11.08 11.08 0 0 1-10.68 9.17h-85.54a11.11 11.11 0 0 1-10.69-8.87l-6.72-47.82a16.07 16.07 0 0 0-9-12.22 155 155 0 0 1-21.46-12.57 16 16 0 0 0-15.11-1.71l-44.89 18.07a10.81 10.81 0 0 1-13.14-4.58l-42.77-74a10.8 10.8 0 0 1 2.45-13.75l38.21-30a16.05 16.05 0 0 0 6-14.08c-.36-4.17-.58-8.33-.58-12.5s.21-8.27.58-12.35a16 16 0 0 0-6.07-13.94l-38.19-30A10.81 10.81 0 0 1 49.48 186l42.77-74a10.81 10.81 0 0 1 13.14-4.59l44.9 18.08a16.11 16.11 0 0 0 15.17-1.75A164.5 164.5 0 0 1 187 111.2a15.94 15.94 0 0 0 8.82-12.14l6.73-47.89A11.08 11.08 0 0 1 213.23 42h85.54a11.11 11.11 0 0 1 10.69 8.87l6.72 47.82a16.07 16.07 0 0 0 9 12.22 155 155 0 0 1 21.46 12.57 16 16 0 0 0 15.11 1.71l44.89-18.07a10.81 10.81 0 0 1 13.14 4.58l42.77 74a10.8 10.8 0 0 1-2.45 13.75l-38.21 30a16.05 16.05 0 0 0-6.05 14.08c.33 4.14.55 8.3.55 12.47\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M315.27 33 96 304h128l-31.51 173.23a2.36 2.36 0 0 0 2.33 2.77h0a2.36 2.36 0 0 0 1.89-.95L416 208H288l31.66-173.25a2.45 2.45 0 0 0-2.44-2.75h0a2.42 2.42 0 0 0-1.95 1\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M336 208v-95a80 80 0 0 0-160 0v95\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><rect width=\"320\" height=\"272\" x=\"96\" y=\"208\" rx=\"48\" ry=\"48\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><rect width=\"320\" height=\"416\" x=\"96\" y=\"48\" rx=\"48\" ry=\"48\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M176 128h160M176 208h160M176 288h80\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><rect width=\"352\" height=\"352\" x=\"80\" y=\"80\" rx=\"48\" ry=\"48\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><rect width=\"224\" height=\"224\" x=\"144\" y=\"144\" rx=\"16\" ry=\"16\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M256 80V48M336 80V48M176 80V48M256 464v-32M336 464v-32M176 464v-32M432 256h32M432 336h32M432 176h32M48 256h32M48 336h32M48 176h32\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M80 212v236a16 16 0 0 0 16 16h96V328a24 24 0 0 1 24-24h80a24 24 0 0 1 24 24v136h96a16 16 0 0 0 16-16V212\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M480 256 266.89 52c-5-5.28-16.69-5.34-21.78 0L32 256M400 179V64h-48v69\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M64 192v-72a40 40 0 0 1 40-40h75.89a40 40 0 0 1 22.19 6.72l27.84 18.56a40 40 0 0 0 22.19 6.72H408a40 40 0 0 1 40 40v40\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M479.9 226.55 463.68 392a40 40 0 0 1-39.93 40H88.25a40 40 0 0 1-39.93-40L32.1 226.55A32 32 0 0 1 64 192h384.1a32 32 0 0 1 31.8 34.55\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" fill=\"none\" viewBox=\"0 0 512 512\"><ellipse cx=\"256\" cy=\"112\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32\" rx=\"176\" ry=\"80\"/><path stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32\" d=\"M432 112v288c0 44.183-78.798 80-176 80S80 444.183 80 400V112\"/><path stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32\" d=\"M432 256c0 44.183-78.798 80-176 80S80 300.183 80 256\"/></svg>","save":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M380.93 57.37A32 32 0 0 0 358.3 48H94.22A46.21 46.21 0 0 0 48 94.22v323.56A46.21 46.21 0 0 0 94.22 464h323.56A46.36 46.36 0 0 0 464 417.78V153.7a32 32 0 0 0-9.37-22.63ZM256 416a64 64 0 1 1 64-64 63.92 63.92 0 0 1-64 64m48-224H112a16 16 0 0 1-16-16v-64a16 16 0 0 1 16-16h192a16 16 0 0 1 16 16v64a16 16 0 0 1-16 16\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M320 367.79h76c55 0 100-29.21 100-83.6s-53-81.47-96-83.6c-8.89-85.06-71-136.8-144-136.8-69 0-113.44 45.79-128 91.2-60 5.7-112 43.88-112 106.4s54 106.4 120 106.4h56\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"m320 255.79-64-64-64 64M256 448.21V207.79\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M320 336h76c55 0 100-21.21 100-75.6s-53-73.47-96-75.6C391.11 99.74 329 48 256 48c-69 0-113.44 45.79-128 91.2-60 5.7-112 35.88-112 98.4S70 336 136 336h56M192 400.1l64 63.9 64-63.9M256 224v224.03\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M112 111v290c0 17.44 17 28.52 31 20.16l247.9-148.37c12.12-7.25 12.12-26.33 0-33.58L143 90.84c-14-8.36-31 2.72-31 20.16Z\" fill=\"none\" stroke=\"currentColor\" stroke-miterlimit=\"10\" stroke-width=\"32px\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><rect width=\"320\" height=\"320\" x=\"96\" y=\"96\" rx=\"24\" ry=\"24\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M176 96h16v320h-16zM320 96h16v320h-16z\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"m112 112 20 320c.95 18.49 14.4 32 32 32h184c17.67 0 30.87-13.51 32-32l20-320\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"M80 112h352\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-miterlimit=\"10\" stroke-width=\"32px\"/><path d=\"M192 112V72h0a23.93 23.93 0 0 1 24-24h80a23.93 23.93 0 0 1 24 24h0v40M256 176v224M184 176l8 224M328 176l-8 224\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M221.09 64a157.09 157.09 0 1 0 157.09 157.09A157.1 157.1 0 0 0 221.09 64Z\" fill=\"none\" stroke=\"currentColor\" stroke-miterlimit=\"10\" stroke-width=\"32px\"/><path d=\"M338.29 338.29 448 448\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-miterlimit=\"10\" stroke-width=\"32px\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M80 152v256a40.12 40.12 0 0 0 40 40h272a40.12 40.12 0 0 0 40-40V152\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><rect width=\"416\" height=\"80\" x=\"48\" y=\"64\" rx=\"28\" ry=\"28\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"m320 304-64 64-64-64M256 345.89V224\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M240 424v-96c116.4 0 159.39 33.76 208 96 0-119.23-39.57-240-208-240V88L64 256Z\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M320 146s24.36-12-64-12a160 160 0 1 0 160 160\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-miterlimit=\"10\" stroke-width=\"32px\"/><path d=\"m256 58 80 80-80 80\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M208 352h-64a96 96 0 0 1 0-192h64M304 160h64a96 96 0 0 1 0 192h-64M163.29 256h187.42\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"36px\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M416 128 192 384l-96-96\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","close":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M368 368 144 144M368 144 144 368\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M85.57 446.25h340.86a32 32 0 0 0 28.17-47.17L284.18 82.58c-12.09-22.44-44.27-22.44-56.36 0L57.4 399.08a32 32 0 0 0 28.17 47.17\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"m250.26 195.39 5.74 122 5.73-121.95a5.74 5.74 0 0 0-5.79-6h0a5.74 5.74 0 0 0-5.68 5.95\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path fill=\"currentColor\" d=\"M256 397.25a20 20 0 1 1 20-20 20 20 0 0 1-20 20\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M256 112v288M400 256H112\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"m304 48 112 112-112 112M398.87 160H96M208 464 96 352l112-112M114 352h302\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><rect width=\"336\" height=\"336\" x=\"128\" y=\"128\" rx=\"57\" ry=\"57\" fill=\"none\" stroke=\"currentColor\" stroke-linejoin=\"round\" stroke-width=\"32px\"/><path d=\"m383.5 128 .5-24a56.16 56.16 0 0 0-56-56H112a64.19 64.19 0 0 0-64 64v216a56.16 56.16 0 0 0 56 56h24\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"32px\"/></svg>","back":"<svg class=\"fn-svg-icon fn-svg-ionicon\" aria-hidden=\"true\" viewBox=\"0 0 512 512\" fill=\"currentColor\"><path d=\"M244 400 100 256l144-144M120 256h292\" fill=\"none\" stroke=\"currentColor\" stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"48px\"/></svg>"},"aws":{"script":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M5 4 1 8l4 4M11 4l4 4-4 4\" class=\"stroke-linejoin-round\"/><path d=\"M7 13 9 3\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 5H5v7h10V5Z\" class=\"stroke-linejoin-round awsui-icon-front\"/><path d=\"M11 3V1.01L1.01 1 1 8h1.998\" class=\"stroke-linejoin-round awsui-icon-back\"/><path d=\"M10 12v3M7 15h6\" class=\"stroke-linejoin-round awsui-icon-front\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M6.11 1.729c.07-.42.44-.729.86-.729h2.02c.43 0 .79.31.86.729l.17.999c.05.29.24.529.5.679.06.03.11.06.17.1.25.15.56.2.84.1l.95-.35c.4-.15.85 0 1.07.38l1.01 1.747c.21.37.13.839-.2 1.108l-.78.64c-.23.189-.34.479-.33.768v.2c0 .29.11.579.33.769l.78.639c.33.27.42.739.2 1.108l-1.01 1.748c-.21.37-.66.529-1.06.38l-.95-.35a.966.966 0 0 0-.84.1c-.06.03-.11.07-.17.1-.26.14-.45.389-.5.679l-.17.998A.878.878 0 0 1 9 15H6.98a.87.87 0 0 1-.86-.729l-.17-.998a.988.988 0 0 0-.5-.68c-.06-.03-.11-.06-.17-.1a.996.996 0 0 0-.84-.1l-.95.35c-.4.15-.85 0-1.06-.38l-1.01-1.747a.873.873 0 0 1 .2-1.108l.78-.64c.23-.189.34-.479.33-.768v-.2c0-.3-.11-.579-.33-.769l-.78-.639a.861.861 0 0 1-.2-1.108l1.01-1.748c.21-.37.66-.529 1.07-.38l.95.35c.28.1.58.06.84-.1.06-.03.11-.07.17-.1.26-.14.45-.379.5-.678l.15-1Z\" class=\"stroke-linecap-round stroke-linejoin-round\"/><path d=\"M10 8c0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2 2 .9 2 2Z\" class=\"stroke-linecap-round stroke-linejoin-round\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 1H1v14h14V1Z\" class=\"stroke-linejoin-round\"/><path d=\"M12 11H9\" class=\"stroke-linejoin-round awsui-icon-cursor\"/><path d=\"M4.71 11.3 8 8 4.71 4.71\" class=\"stroke-linejoin-round\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M12 7H4a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1V8a1 1 0 0 0-1-1Z\" class=\"stroke-linejoin-round\"/><g class=\"awsui-icon-clip\"/><path d=\"M5 7V4c0-1.65 1.35-3 3-3s3 1.35 3 3v3\" class=\"stroke-linejoin-round awsui-icon-shackle\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 1H1v14h14V1Z\" class=\"stroke-linejoin-round\"/><path d=\"M9 10H4\" class=\"stroke-linejoin-round awsui-icon-line-bottom\"/><path d=\"M12 6H4\" class=\"stroke-linejoin-round awsui-icon-line-top\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M6.15 10.365 8 15.005l1.86-4.64 4.64-1.86-4.64-1.85L8 2.005l-1.85 4.65-4.65 1.85 4.65 1.86Z\" class=\"stroke-linejoin-round\"/><path d=\"M2.38 4.915c.02.05.07.08.12.08.05 0 .12-.08.12-.08l.66-1.64 1.64-.66a.13.13 0 0 0 .08-.12c0-.05-.08-.12-.08-.12l-1.64-.66-.66-1.64c-.04-.1-.2-.1-.24 0l-.66 1.64-1.64.66a.13.13 0 0 0-.08.12c0 .05.08.12.08.12l1.64.66.66 1.64Z\" class=\"filled no-stroke awsui-icon-sparkle\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M6 10H2v4h4v-4Z\" class=\"stroke-linejoin-round awsui-icon-cell-bl\"/><path d=\"M14 10h-4v4h4v-4Z\" class=\"stroke-linejoin-round awsui-icon-cell-br\"/><path d=\"M6 2H2v4h4V2Z\" class=\"stroke-linejoin-round awsui-icon-cell-tl\"/><path d=\"M14 2h-4v4h4V2Z\" class=\"stroke-linejoin-round awsui-icon-cell-tr\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M2 7V2h6l1 2h5c.55 0 1 .45 1 1v8c0 .55-.45 1-1 1h-1\" class=\"stroke-linejoin-round\"/><path d=\"M1 7h10\" class=\"awsui-icon-flap-top\"/><path d=\"M3 14h11\" class=\"awsui-icon-flap-bottom\"/><path d=\"m1 7 2 7\" class=\"stroke-linecap-round awsui-icon-flap-left\"/><path d=\"m11 7 3 7\" class=\"stroke-linecap-round awsui-icon-flap-right\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 1H1v14h14V1Z\" class=\"stroke-linejoin-round\"/><svg x=\"1\" y=\"1\" width=\"14\" height=\"14\" viewBox=\"1 1 14 14\" overflow=\"hidden\"/><path d=\"M11.5 4h-4a.5.5 0 0 0-.5.5v7a.5.5 0 0 0 .5.5h4a.5.5 0 0 0 .5-.5v-7a.5.5 0 0 0-.5-.5Z\" class=\"filled no-stroke awsui-icon-panel\"/></svg>","save":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"m1 9 4 4L15 2\" class=\"stroke-linejoin-round\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M1 1h14\" class=\"stroke-linejoin-round\"/><path d=\"M13 10 8 5l-5 5M8 6v9\" class=\"stroke-linejoin-round awsui-icon-arrow\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M1 15h14\" class=\"stroke-linejoin-round\"/><path d=\"m13 6-5 5-5-5M8 10V1\" class=\"stroke-linejoin-round awsui-icon-arrow\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"m4 13.03 8-5-8-5v10Z\" class=\"stroke-linejoin-round filled\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><circle cx=\"8\" cy=\"8\" r=\"7\"/><rect x=\"5\" y=\"5\" width=\"6\" height=\"6\" rx=\".5\" class=\"filled no-stroke\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M5 2v12M11 2v12\" class=\"stroke-linejoin-round\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M1 5h14\" class=\"stroke-linejoin-round awsui-icon-lid\"/><path d=\"m13 5-1 10H4L3 5\" class=\"stroke-linejoin-round awsui-icon-side\"/><path d=\"M5 5V2h6v3\" class=\"stroke-linejoin-round awsui-icon-lid\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"m11 11 4 4M7 12A5 5 0 1 0 7 2a5 5 0 0 0 0 10Z\" class=\"stroke-linejoin-round\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M13 15H3V1h6l4 4v10Z\" class=\"stroke-linejoin-round\"/><path d=\"M8 1v5h5\" class=\"stroke-linejoin-round\"/></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M5 2 1 6l4 4\" class=\"stroke-linejoin-round awsui-icon-arrow\"/><path d=\"M1 6h9.5c2.49 0 4.5 2.01 4.5 4.5S12.99 15 10.5 15H8\" pathLength=\"1\" class=\"stroke-linejoin-round awsui-icon-line\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 0v5l-5-.04\" class=\"stroke-linejoin-round\"/><path d=\"M15 8c0 3.87-3.13 7-7 7s-7-3.13-7-7 3.13-7 7-7c2.79 0 5.2 1.63 6.33 4\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M5 8h6\" class=\"stroke-linejoin-round\"/><path d=\"M7 12H5c-2.21 0-4-1.79-4-4s1.79-4 4-4h2\" class=\"stroke-linejoin-round awsui-icon-left\"/><path d=\"M9 12h2c2.21 0 4-1.79 4-4s-1.79-4-4-4H9\" class=\"stroke-linejoin-round awsui-icon-right\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><circle cx=\"8\" cy=\"8\" r=\"7\"/><path d=\"M4.5 7.5 7 10l4-5\" class=\"stroke-linejoin-round\"/></svg>","close":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"m2 1.71 12 12M2 13.71l12-12\" class=\"stroke-linejoin-round\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M8 5v4M8 10v2M6.52 1.88l-5.33 9.76c-.13.23-.19.5-.19.76 0 .88.71 1.59 1.59 1.59H13.4c.88 0 1.59-.71 1.59-1.59 0-.27-.07-.53-.19-.76L9.48 1.88C9.18 1.34 8.62 1 8 1s-1.18.34-1.48.88Z\" class=\"stroke-linejoin-round\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M2.01 8h12M8 14l.01-12\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"m7 7-3 3-3-3M4 9V1\" class=\"stroke-linejoin-round awsui-icon-down\"/><path d=\"m15 9-3-3-3 3M12 7v8\" class=\"stroke-linejoin-round awsui-icon-up\"/><path d=\"M0 14h8M8 2h8\" class=\"stroke-linejoin-round\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M15 5H5v10h10V5Z\" class=\"stroke-linejoin-round awsui-icon-front\"/><path d=\"M13 1H1v11\" class=\"stroke-linejoin-round awsui-icon-back\"/></svg>","back":"<svg class=\"fn-svg-icon fn-svg-cloudscape\" viewBox=\"0 0 16 16\" aria-hidden=\"true\"><path d=\"M7 3 2 8l5 5M2 8h13\" class=\"stroke-linejoin-round awsui-icon-glyph\"/></svg>"},"android":{"script":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M560-110v-81q0-5.57 2-10.78 2-5.22 7-10.22l211.61-210.77q9.11-9.12 20.25-13.18Q812-440 823-440q12 0 23 4.5t20 13.5l37 37q9 9 13 20t4 22q0 11-4.5 22.5t-13.58 20.62L692-89q-5 5-10.22 7-5.21 2-10.78 2h-81q-12.75 0-21.37-8.63Q560-97.25 560-110Zm300-233-37-37 37 37ZM620-140h38l121-122-37-37-122 121v38ZM220-80q-24 0-42-18t-18-42v-680q0-24 18-42t42-18h315q12.44 0 23.72 5T578-862l204 204q8 8 13 19.28 5 11.28 5 23.72v71q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63-8.5-8.62-8.5-21.37v-56H550q-12.75 0-21.37-8.63Q520-617.25 520-630v-190H220v680h250q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32Q482.75-80 470-80H220Zm0-60v-680 680Zm541-141-19-18 37 37-18-19Z\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M140-480q0 63 21 117.5t58 99.5q8 10 8.5 22.5T219-219q-9 9-22.5 8.5T174-222q-45-52-69.5-117.5T80-480q0-75 24.5-140.5T174-738q9-11 22.5-11.5T219-741q9 9 8.5 21.5T219-697q-37 45-58 99.5T140-480Zm160 0q0 29 8.5 55.5T333-376q8 11 7.5 23.5T331-331q-9 9-21 8.5T290-333q-23-30-36.5-67.5T240-480q0-42 13.5-79.5T290-627q8-10 20.5-10.5T332-629q9 9 9.5 21.5T334-584q-16 22-25 48.5t-9 55.5Zm123.5 56.5Q400-447 400-480t23.5-56.5Q447-560 480-560t56.5 23.5Q560-513 560-480t-23.5 56.5Q513-400 480-400t-56.5-23.5ZM660-480q0-29-8.5-55.5T627-584q-8-11-7.5-23.5T629-629q9-9 21-8.5t20 10.5q23 30 36.5 67.5T720-480q0 42-13.5 78.5T670-334q-8 10-20.5 10.5T628-332q-9-9-9.5-21t7.5-23q16-22 25-48.5t9-55.5Zm160 0q0-63-21-117.5T741-697q-8-10-8.5-23t8.5-22q9-9 23-8t22 12q45 53 69.5 118.5T880-480q0 74-24.5 139.5T786-222q-8 11-22 11.5t-23-8.5q-9-9-8.5-21.5T741-263q37-45 58-99.5T820-480Z\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M421-80q-14 0-25-9t-13-23l-15-94q-19-7-40-19t-37-25l-86 40q-14 6-28 1.5T155-226L97-330q-8-13-4.5-27t15.5-23l80-59q-2-9-2.5-20.5T185-480q0-9 .5-20.5T188-521l-80-59q-12-9-15.5-23t4.5-27l58-104q8-13 22-17.5t28 1.5l86 40q16-13 37-25t40-18l15-95q2-14 13-23t25-9h118q14 0 25 9t13 23l15 94q19 7 40.5 18.5T669-710l86-40q14-6 27.5-1.5T804-734l59 104q8 13 4.5 27.5T852-580l-80 57q2 10 2.5 21.5t.5 21.5q0 10-.5 21t-2.5 21l80 58q12 8 15.5 22.5T863-330l-58 104q-8 13-22 17.5t-28-1.5l-86-40q-16 13-36.5 25.5T592-206l-15 94q-2 14-13 23t-25 9H421Zm15-60h88l14-112q33-8 62.5-25t53.5-41l106 46 40-72-94-69q4-17 6.5-33.5T715-480q0-17-2-33.5t-7-33.5l94-69-40-72-106 46q-23-26-52-43.5T538-708l-14-112h-88l-14 112q-34 7-63.5 24T306-642l-106-46-40 72 94 69q-4 17-6.5 33.5T245-480q0 17 2.5 33.5T254-413l-94 69 40 72 106-46q24 24 53.5 41t62.5 25l14 112Zm44-210q54 0 92-38t38-92q0-54-38-92t-92-38q-54 0-92 38t-38 92q0 54 38 92t92 38Zm0-130Z\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M190-120q-13 0-21.5-8.5T160-150v-50h-10q-13 0-21.5-8.5T120-230v-120q0-13 8.5-21.5T150-380h50v-310q0-64 47-107t113-43q63 0 106.5 43.5T510-690v420q0 38 26 64t64 26q41 0 70.5-25.5T700-270v-310h-50q-13 0-21.5-8.5T620-610v-120q0-13 8.5-21.5T650-760h10v-50q0-13 8.5-21.5T690-840h80q13 0 21.5 8.5T800-810v50h10q13 0 21.5 8.5T840-730v120q0 13-8.5 21.5T810-580h-50v310q0 64-47 107t-113 43q-63 0-106.5-43.5T450-270v-420q0-38-26-64t-64-26q-41 0-70.5 25.5T260-690v310h50q13 0 21.5 8.5T340-350v120q0 13-8.5 21.5T310-200h-10v50q0 13-8.5 21.5T270-120h-80Z\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M220-80q-24.75 0-42.37-17.63Q160-115.25 160-140v-434q0-24.75 17.63-42.38Q195.25-634 220-634h70v-96q0-78.85 55.61-134.42Q401.21-920 480.11-920q78.89 0 134.39 55.58Q670-808.85 670-730v96h70q24.75 0 42.38 17.62Q800-598.75 800-574v434q0 24.75-17.62 42.37Q764.75-80 740-80H220Zm0-60h520v-434H220v434Zm314.5-162.03Q557-324.06 557-355q0-30-22.67-54.5t-54.5-24.5q-31.83 0-54.33 24.5t-22.5 55q0 30.5 22.67 52.5t54.5 22q31.83 0 54.33-22.03ZM350-634h260v-96q0-54.17-37.88-92.08-37.88-37.92-92-37.92T388-822.08q-38 37.91-38 92.08v96ZM220-140v-434 434Z\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M222-80q-43.75 0-74.37-30.63Q117-141.25 117-185v-95q0-12.75 8.63-21.38Q134.25-310 147-310h97v-552q0-5.25 4.5-7.13Q253-871 257-867l36 36q4.64 5 10.82 5 6.18 0 11.18-5l38-38q4.64-5 10.82-5 6.18 0 11.18 5l37 38q4.64 5 10.82 5 6.18 0 11.18-5l38-38q4.64-5 10.82-5 6.18 0 11.18 5l38 38q4.64 5 10.82 5 6.18 0 11.18-5l38-38q4.64-5 10.82-5 6.18 0 11.18 5l38 38q4.64 5 10.82 5 6.18 0 11.18-5l38-38q4.64-5 10.82-5 6.18 0 11.18 5l38 38q4.64 5 10.82 5 6.18 0 11.18-5l36-36q4-4 8.5-2.13 4.5 1.88 4.5 7.13v677q0 43.75-30.62 74.37Q781.75-80 738-80H222Zm516-60q20 0 32.5-12.5T783-185v-595H304v470h359q12.75 0 21.38 8.62Q693-292.75 693-280v94.85q0 20.15 12.5 32.65T738-140ZM387-682h180q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H387q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5Zm0 134h180q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H387q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5Zm303-74q-12 0-21-9t-9-21q0-12 9-21t21-9q12 0 21 9t9 21q0 12-9 21t-21 9Zm0 129q-12 0-21-9t-9-21q0-12 9-21t21-9q12 0 21 9t9 21q0 12-9 21t-21 9ZM221-140h412v-110H177v65q0 20 12.65 32.5T221-140Zm-44 0v-110 110Z\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M147-376q-45 0-76-31.21T40-483q0-44.58 31.21-75.79Q102.42-590 147-590v-123q0-24 18-42t42-18h166q0-45 31-76t76-31q45 0 76 31.21T587-773h166q24 0 42 18t18 42v123q45 0 76 31.21T920-483q0 44.58-31.21 75.79Q857.58-376 813-376v196q0 24-18 42t-42 18H207q-24 0-42-18t-18-42v-196Zm224.5-111.74q11.5-11.73 11.5-28.5 0-16.76-11.74-28.26-11.73-11.5-28.5-11.5-16.76 0-28.26 11.74-11.5 11.73-11.5 28.5 0 16.76 11.74 28.26 11.73 11.5 28.5 11.5 16.76 0 28.26-11.74Zm274 0q11.5-11.73 11.5-28.5 0-16.76-11.74-28.26-11.73-11.5-28.5-11.5-16.76 0-28.26 11.74-11.5 11.73-11.5 28.5 0 16.76 11.74 28.26 11.73 11.5 28.5 11.5 16.76 0 28.26-11.74ZM342-285h276q12.75 0 21.38-8.68 8.62-8.67 8.62-21.5 0-12.82-8.62-21.32-8.63-8.5-21.38-8.5H342q-12.75 0-21.37 8.68-8.63 8.67-8.63 21.5 0 12.82 8.63 21.32 8.62 8.5 21.37 8.5ZM207-180h546v-533H207v533Zm273-267Z\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M220-180h150v-220q0-12.75 8.63-21.38Q387.25-430 400-430h160q12.75 0 21.38 8.62Q590-412.75 590-400v220h150v-390L480-765 220-570v390Zm-60 0v-390q0-14.25 6.38-27 6.37-12.75 17.62-21l260-195q15.68-12 35.84-12Q500-825 516-813l260 195q11.25 8.25 17.63 21 6.37 12.75 6.37 27v390q0 24.75-17.62 42.37Q764.75-120 740-120H560q-12.75 0-21.37-8.63Q530-137.25 530-150v-220H430v220q0 12.75-8.62 21.37Q412.75-120 400-120H220q-24.75 0-42.37-17.63Q160-155.25 160-180Zm320-293Z\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M140-160q-23 0-41.5-18.5T80-220v-520q0-23 18.5-41.5T140-800h256q12.44 0 23.72 5t19.37 13.09L481-740h369q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H455l-60-60H140v520l90-355q5-20 21.83-32.5Q268.65-620 289-620h574q29 0 47.5 23t10.5 52l-88 339q-6 24-22 35t-41 11H140Zm63-60h572l84-340H287l-84 340Zm-63-353v-167 167Zm63 353 84-340-84 340Z\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M286.88-717q-20.88 0-35.38 14.62-14.5 14.62-14.5 35.5 0 20.88 14.62 35.38 14.62 14.5 35.5 14.5 20.88 0 35.38-14.62 14.5-14.62 14.5-35.5 0-20.88-14.62-35.38-14.62-14.5-35.5-14.5Zm0 414q-20.88 0-35.38 14.62-14.5 14.62-14.5 35.5 0 20.88 14.62 35.38 14.62 14.5 35.5 14.5 20.88 0 35.38-14.62 14.5-14.62 14.5-35.5 0-20.88-14.62-35.38-14.62-14.5-35.5-14.5ZM154-839h651q16 0 25.5 9.5t9.5 25.81V-535q0 17.42-9.5 29.21T805-494H154q-15 0-24.5-11.79T120-535v-268.69q0-16.31 9.5-25.81T154-839Zm26 60v225h600v-225H180Zm-26 353h647q15 0 27 12.5t12 28.53V-121q0 20-12 30.5T801-80H159q-16 0-27.5-10.5T120-121v-263.97q0-16.03 9.5-28.53T154-426Zm26 60v226h600v-226H180Zm0-413v225-225Zm0 413v226-226Z\"/></svg>","save":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M180-120q-24 0-42-18t-18-42v-600q0-24 18-42t42-18h478q12.44 0 23.72 5T701-822l121 121q8 8 13 19.28 5 11.28 5 23.72v478q0 24-18 42t-42 18H180Zm600-536L656-780H180v600h600v-476ZM553.5-275.26q30.5-30.27 30.5-73.5 0-43.24-30.26-73.74-30.27-30.5-73.5-30.5-43.24 0-73.74 30.26-30.5 30.27-30.5 73.5 0 43.24 30.26 73.74 30.27 30.5 73.5 30.5 43.24 0 73.74-30.26ZM263-584h298q12.75 0 21.38-8.63Q591-601.25 591-614v-83q0-12.75-8.62-21.38Q573.75-727 561-727H263q-12.75 0-21.37 8.62Q233-709.75 233-697v83q0 12.75 8.63 21.37Q250.25-584 263-584Zm-83-72v476-600 124Z\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M220-160q-24 0-42-18t-18-42v-113q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v113h520v-113q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v113q0 24-18 42t-42 18H220Zm230-524-99 99q-8.8 9-20.9 8.5-12.1-.5-21.49-9.5-8.61-9-8.61-21.5t9-21.5l150-150q5-5 10.13-7 5.14-2 11-2 5.87 0 10.87 2 5 2 10 7l151 151q9 9 9 21t-8.61 21q-9.39 9-21.89 9t-21.5-9l-99-98v341q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63-8.5-8.62-8.5-21.37v-341Z\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M469-327q-5-2-10-7L308-485q-9-9.27-8.5-21.64.5-12.36 9.11-21.36 9.39-9 21.89-9t21.5 9l98 99v-341q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v341l99-99q8.8-9 20.9-8.5 12.1.5 21.49 9.5 8.61 9 8.61 21.5t-9 21.5L501-334q-5 5-10.13 7-5.14 2-11 2-5.87 0-10.87-2ZM220-160q-24 0-42-18t-18-42v-113q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v113h520v-113q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v113q0 24-18 42t-42 18H220Z\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M320-258v-450q0-14 9-22t21-8q4 0 8 1t8 3l354 226q7 5 10.5 11t3.5 14q0 8-3.5 14T720-458L366-232q-4 2-8 3t-8 1q-12 0-21-8t-9-22Zm60-225Zm0 171 269-171-269-171v342Z\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M240-300v-360q0-24.75 17.63-42.38Q275.25-720 300-720h360q24.75 0 42.38 17.62Q720-684.75 720-660v360q0 24.75-17.62 42.37Q684.75-240 660-240H300q-24.75 0-42.37-17.63Q240-275.25 240-300Zm60 0h360v-360H300v360Zm180-180Z\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M585-200q-24.75 0-42.37-17.63Q525-235.25 525-260v-440q0-24.75 17.63-42.38Q560.25-760 585-760h115q24.75 0 42.38 17.62Q760-724.75 760-700v440q0 24.75-17.62 42.37Q724.75-200 700-200H585Zm-325 0q-24.75 0-42.37-17.63Q200-235.25 200-260v-440q0-24.75 17.63-42.38Q235.25-760 260-760h115q24.75 0 42.38 17.62Q435-724.75 435-700v440q0 24.75-17.62 42.37Q399.75-200 375-200H260Zm325-60h115v-440H585v440Zm-325 0h115v-440H260v440Zm0-440v440-440Zm325 0v440-440Z\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M261-120q-24.75 0-42.37-17.63Q201-155.25 201-180v-570h-11q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h158q0-13 8.63-21.5 8.62-8.5 21.37-8.5h204q12.75 0 21.38 8.62Q612-822.75 612-810h158q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5h-11v570q0 24.75-17.62 42.37Q723.75-120 699-120H261Zm438-630H261v570h438v-570ZM418.5-274.63q8.5-8.62 8.5-21.37v-339q0-12.75-8.68-21.38-8.67-8.62-21.5-8.62-12.82 0-21.32 8.62-8.5 8.63-8.5 21.38v339q0 12.75 8.68 21.37 8.67 8.63 21.5 8.63 12.82 0 21.32-8.63Zm166 0q8.5-8.62 8.5-21.37v-339q0-12.75-8.68-21.38-8.67-8.62-21.5-8.62-12.82 0-21.32 8.62-8.5 8.63-8.5 21.38v339q0 12.75 8.68 21.37 8.67 8.63 21.5 8.63 12.82 0 21.32-8.63ZM261-750v570-570Z\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M378-329q-108.16 0-183.08-75Q120-479 120-585t75-181q75-75 181.5-75t181 75Q632-691 632-584.85 632-542 618-502q-14 40-42 75l242 240q9 8.56 9 21.78T818-143q-9 9-22.22 9-13.22 0-21.78-9L533-384q-30 26-69.96 40.5Q423.08-329 378-329Zm-1-60q81.25 0 138.13-57.5Q572-504 572-585t-56.87-138.5Q458.25-781 377-781q-82.08 0-139.54 57.5Q180-666 180-585t57.46 138.5Q294.92-389 377-389Z\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M180-80q-24.75 0-42.37-17.63Q120-115.25 120-140v-483q-17-6-28.5-21.39T80-680v-140q0-24.75 17.63-42.38Q115.25-880 140-880h680q24.75 0 42.38 17.62Q880-844.75 880-820v140q0 20.22-11.5 35.61T840-623v483q0 24.75-17.62 42.37Q804.75-80 780-80H180Zm0-540v480h600v-480H180Zm-40-60h680v-140H140v140Zm250 260h180q12.75 0 21.38-8.68 8.62-8.67 8.62-21.5 0-12.82-8.62-21.32-8.63-8.5-21.38-8.5H390q-12.75 0-21.37 8.68-8.63 8.67-8.63 21.5 0 12.82 8.63 21.32 8.62 8.5 21.37 8.5Zm90 40Z\"/></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M480-120q-143 0-245.5-95.5T121-451q-1-12 7.5-21t21.38-9q12.12 0 20.62 8.5Q179-464 181-451q11 115 96 193t203 78q125.36 0 212.68-87.32Q780-354.64 780-480q0-125.36-87.32-212.68Q605.36-780 480-780q-69 0-129 30.5T246-667h74q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H172q-12.75 0-21.37-8.63Q142-624.25 142-637v-148q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v76q53-62 125.22-96.5Q399.43-840 480-840q75 0 140.5 28.5t114 77q48.5 48.5 77 114T840-480q0 75-28.5 140.5t-77 114q-48.5 48.5-114 77T480-120Zm-.04-285Q449-405 427-427.04q-22-22.05-22-53Q405-511 427.04-533q22.05-22 53-22Q511-555 533-532.96q22 22.05 22 53Q555-449 532.96-427q-22.05 22-53 22Z\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M480-160q-133 0-226.5-93.5T160-480q0-133 93.5-226.5T480-800q85 0 149 34.5T740-671v-99q0-13 8.5-21.5T770-800q13 0 21.5 8.5T800-770v194q0 13-8.5 21.5T770-546H576q-13 0-21.5-8.5T546-576q0-13 8.5-21.5T576-606h138q-38-60-97-97t-137-37q-109 0-184.5 75.5T220-480q0 109 75.5 184.5T480-220q75 0 140-39.5T717-366q5-11 16.5-16.5t22.5-.5q12 5 16 16.5t-1 23.5q-39 84-117.5 133.5T480-160Z\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M280-280q-83 0-141.5-58.5T80-480q0-83 58.5-141.5T280-680h140q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H280q-58.33 0-99.17 40.76-40.83 40.77-40.83 99Q140-422 180.83-381q40.84 41 99.17 41h140q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H280Zm75-170q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h250q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H355Zm185 170q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h140q58.33 0 99.17-40.76 40.83-40.77 40.83-99Q820-538 779.17-579q-40.84-41-99.17-41H540q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h140q83 0 141.5 58.5T880-480q0 83-58.5 141.5T680-280H540Z\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"m378-332 363-363q9-9 21.5-9t21.5 9q9 9 9 21.5t-9 21.5L399-267q-9 9-21 9t-21-9L175-449q-9-9-8.5-21.5T176-492q9-9 21.5-9t21.5 9l159 160Z\"/></svg>","close":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M480-438 270-228q-9 9-21 9t-21-9q-9-9-9-21t9-21l210-210-210-210q-9-9-9-21t9-21q9-9 21-9t21 9l210 210 210-210q9-9 21-9t21 9q9 9 9 21t-9 21L522-480l210 210q9 9 9 21t-9 21q-9 9-21 9t-21-9L480-438Z\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M92-120q-9 0-15.5-4T66-135q-4-7-4.5-14.5T66-165l388-670q5-8 11.5-11.5T480-850q8 0 14.5 3.5T506-835l388 670q5 8 4.5 15.5T894-135q-4 7-10.5 11t-15.5 4H92Zm52-60h672L480-760 144-180Zm361.5-65.5Q514-254 514-267t-8.5-21.5Q497-297 484-297t-21.5 8.5Q454-280 454-267t8.5 21.5Q471-237 484-237t21.5-8.5Zm0-111Q514-365 514-378v-164q0-13-8.5-21.5T484-572q-13 0-21.5 8.5T454-542v164q0 13 8.5 21.5T484-348q13 0 21.5-8.5ZM480-470Z\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M450-450H230q-12.75 0-21.37-8.68-8.63-8.67-8.63-21.5 0-12.82 8.63-21.32 8.62-8.5 21.37-8.5h220v-220q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v220h220q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32-8.63 8.5-21.38 8.5H510v220q0 12.75-8.68 21.37-8.67 8.63-21.5 8.63-12.82 0-21.32-8.63-8.5-8.62-8.5-21.37v-220Z\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"m194-281 98 98q9 9 9 21t-9 21q-9 9-21 9t-21-9L101-290q-5-5-7-10t-2-11q0-6 2-11t7-10l150-150q9-9 21-9t21 9q9 9 9 21t-9 21l-99 99h616q13 0 21.5 8.5T840-311q0 13-8.5 21.5T810-281H194Zm572-337H150q-13 0-21.5-8.5T120-648q0-13 8.5-21.5T150-678h616l-99-99q-9-9-9-21t9-21q9-9 21-9t21 9l150 150q5 5 7 10t2 11q0 6-2 11t-7 10L710-478q-9 9-21 9t-21-9q-9-9-9-21t9-21l98-98Z\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"M300-200q-24 0-42-18t-18-42v-560q0-24 18-42t42-18h440q24 0 42 18t18 42v560q0 24-18 42t-42 18H300Zm0-60h440v-560H300v560ZM180-80q-24 0-42-18t-18-42v-590q0-12.75 8.68-21.38 8.67-8.62 21.5-8.62 12.82 0 21.32 8.62 8.5 8.63 8.5 21.38v590h470q12.75 0 21.38 8.68 8.62 8.67 8.62 21.5 0 12.82-8.62 21.32Q662.75-80 650-80H180Zm120-180v-560 560Z\"/></svg>","back":"<svg class=\"fn-svg-icon fn-svg-material\" aria-hidden=\"true\" viewBox=\"0 -960 960 960\" fill=\"currentColor\"><path d=\"m274-450 227 227q9 9 9 21t-9 21q-9 9-21 9t-21-9L181-459q-5-5-7-10t-2-11q0-6 2-11t7-10l278-278q9-9 21-9t21 9q9 9 9 21t-9 21L274-510h496q13 0 21.5 8.5T800-480q0 13-8.5 21.5T770-450H274Z\"/></svg>"},"lucide-clean":{"script":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z\" /> <path d=\"M14 2v5a1 1 0 0 0 1 1h5\" /> <path d=\"M10 12.5 8 15l2 2.5\" /> <path d=\"m14 12.5 2 2.5-2 2.5\" /></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M16.247 7.761a6 6 0 0 1 0 8.478\" /> <path d=\"M19.075 4.933a10 10 0 0 1 0 14.134\" /> <path d=\"M4.925 19.067a10 10 0 0 1 0-14.134\" /> <path d=\"M7.753 16.239a6 6 0 0 1 0-8.478\" /> <circle cx=\"12\" cy=\"12\" r=\"2\" /></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915\" /> <circle cx=\"12\" cy=\"12\" r=\"3\" /></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M12 22v-5\" /> <path d=\"M15 8V2\" /> <path d=\"M17 8a1 1 0 0 1 1 1v4a4 4 0 0 1-4 4h-4a4 4 0 0 1-4-4V9a1 1 0 0 1 1-1z\" /> <path d=\"M9 8V2\" /></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect width=\"18\" height=\"11\" x=\"3\" y=\"11\" rx=\"2\" ry=\"2\" /> <path d=\"M7 11V7a5 5 0 0 1 10 0v4\" /></svg>","log":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M15 12h-5\" /> <path d=\"M15 8h-5\" /> <path d=\"M19 17V5a2 2 0 0 0-2-2H4\" /> <path d=\"M8 21h12a2 2 0 0 0 2-2v-1a1 1 0 0 0-1-1H11a1 1 0 0 0-1 1v1a2 2 0 1 1-4 0V5a2 2 0 1 0-4 0v2a1 1 0 0 0 1 1h3\" /></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M12 8V4H8\" /> <rect width=\"16\" height=\"12\" x=\"4\" y=\"8\" rx=\"2\" /> <path d=\"M2 14h2\" /> <path d=\"M20 14h2\" /> <path d=\"M15 13v2\" /> <path d=\"M9 13v2\" /></svg>","home":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8\" /> <path d=\"M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z\" /></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"m6 14 1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2\" /></svg>","server":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect width=\"20\" height=\"8\" x=\"2\" y=\"2\" rx=\"2\" ry=\"2\" /> <rect width=\"20\" height=\"8\" x=\"2\" y=\"14\" rx=\"2\" ry=\"2\" /> <line x1=\"6\" x2=\"6.01\" y1=\"6\" y2=\"6\" /> <line x1=\"6\" x2=\"6.01\" y1=\"18\" y2=\"18\" /></svg>","save":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z\" /> <path d=\"M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7\" /> <path d=\"M7 3v4a1 1 0 0 0 1 1h7\" /></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M12 3v12\" /> <path d=\"m17 8-5-5-5 5\" /> <path d=\"M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4\" /></svg>","download":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M12 15V3\" /> <path d=\"M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4\" /> <path d=\"m7 10 5 5 5-5\" /></svg>","play":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z\" /></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect width=\"18\" height=\"18\" x=\"3\" y=\"3\" rx=\"2\" /></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect x=\"14\" y=\"3\" width=\"5\" height=\"18\" rx=\"1\" /> <rect x=\"5\" y=\"3\" width=\"5\" height=\"18\" rx=\"1\" /></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M10 11v6\" /> <path d=\"M14 11v6\" /> <path d=\"M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6\" /> <path d=\"M3 6h18\" /> <path d=\"M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2\" /></svg>","search":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"m21 21-4.34-4.34\" /> <circle cx=\"11\" cy=\"11\" r=\"8\" /></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect width=\"20\" height=\"5\" x=\"2\" y=\"3\" rx=\"1\" /> <path d=\"M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8\" /> <path d=\"M10 12h4\" /></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8\" /> <path d=\"M3 3v5h5\" /></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8\" /> <path d=\"M21 3v5h-5\" /> <path d=\"M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16\" /> <path d=\"M8 16H3v5\" /></svg>","link":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71\" /> <path d=\"M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71\" /></svg>","check":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M20 6 9 17l-5-5\" /></svg>","close":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M18 6 6 18\" /> <path d=\"m6 6 12 12\" /></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3\" /> <path d=\"M12 9v4\" /> <path d=\"M12 17h.01\" /></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M5 12h14\" /> <path d=\"M12 5v14\" /></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"M8 3 4 7l4 4\" /> <path d=\"M4 7h16\" /> <path d=\"m16 21 4-4-4-4\" /> <path d=\"M20 17H4\" /></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect width=\"14\" height=\"14\" x=\"8\" y=\"8\" rx=\"2\" ry=\"2\" /> <path d=\"M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2\" /></svg>","back":"<svg class=\"fn-svg-icon fn-svg-lucide\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke- stroke-linecap=\"round\" stroke-linejoin=\"round\"><path d=\"m12 19-7-7 7-7\" /> <path d=\"M19 12H5\" /></svg>"},"hero-solid":{"script":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M5.625 1.5c-1.036 0-1.875.84-1.875 1.875v17.25c0 1.035.84 1.875 1.875 1.875h12.75c1.035 0 1.875-.84 1.875-1.875V12.75A3.75 3.75 0 0 0 16.5 9h-1.875a1.875 1.875 0 0 1-1.875-1.875V5.25A3.75 3.75 0 0 0 9 1.5H5.625ZM7.5 15a.75.75 0 0 1 .75-.75h7.5a.75.75 0 0 1 0 1.5h-7.5A.75.75 0 0 1 7.5 15Zm.75 2.25a.75.75 0 0 0 0 1.5H12a.75.75 0 0 0 0-1.5H8.25Z\" clip-rule=\"evenodd\"/> <path d=\"M12.971 1.816A5.23 5.23 0 0 1 14.25 5.25v1.875c0 .207.168.375.375.375H16.5a5.23 5.23 0 0 1 3.434 1.279 9.768 9.768 0 0 0-6.963-6.963Z\"/></svg>","signal":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M5.636 4.575a.75.75 0 0 1 0 1.061 9 9 0 0 0 0 12.728.75.75 0 1 1-1.06 1.06c-4.101-4.1-4.101-10.748 0-14.849a.75.75 0 0 1 1.06 0Zm12.728 0a.75.75 0 0 1 1.06 0c4.101 4.1 4.101 10.75 0 14.85a.75.75 0 1 1-1.06-1.061 9 9 0 0 0 0-12.728.75.75 0 0 1 0-1.06ZM7.757 6.697a.75.75 0 0 1 0 1.06 6 6 0 0 0 0 8.486.75.75 0 0 1-1.06 1.06 7.5 7.5 0 0 1 0-10.606.75.75 0 0 1 1.06 0Zm8.486 0a.75.75 0 0 1 1.06 0 7.5 7.5 0 0 1 0 10.606.75.75 0 0 1-1.06-1.06 6 6 0 0 0 0-8.486.75.75 0 0 1 0-1.06ZM9.879 8.818a.75.75 0 0 1 0 1.06 3 3 0 0 0 0 4.243.75.75 0 1 1-1.061 1.061 4.5 4.5 0 0 1 0-6.364.75.75 0 0 1 1.06 0Zm4.242 0a.75.75 0 0 1 1.061 0 4.5 4.5 0 0 1 0 6.364.75.75 0 0 1-1.06-1.06 3 3 0 0 0 0-4.243.75.75 0 0 1 0-1.061ZM10.875 12a1.125 1.125 0 1 1 2.25 0 1.125 1.125 0 0 1-2.25 0Z\" clip-rule=\"evenodd\"/></svg>","settings":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M11.078 2.25c-.917 0-1.699.663-1.85 1.567L9.05 4.889c-.02.12-.115.26-.297.348a7.493 7.493 0 0 0-.986.57c-.166.115-.334.126-.45.083L6.3 5.508a1.875 1.875 0 0 0-2.282.819l-.922 1.597a1.875 1.875 0 0 0 .432 2.385l.84.692c.095.078.17.229.154.43a7.598 7.598 0 0 0 0 1.139c.015.2-.059.352-.153.43l-.841.692a1.875 1.875 0 0 0-.432 2.385l.922 1.597a1.875 1.875 0 0 0 2.282.818l1.019-.382c.115-.043.283-.031.45.082.312.214.641.405.985.57.182.088.277.228.297.35l.178 1.071c.151.904.933 1.567 1.85 1.567h1.844c.916 0 1.699-.663 1.85-1.567l.178-1.072c.02-.12.114-.26.297-.349.344-.165.673-.356.985-.57.167-.114.335-.125.45-.082l1.02.382a1.875 1.875 0 0 0 2.28-.819l.923-1.597a1.875 1.875 0 0 0-.432-2.385l-.84-.692c-.095-.078-.17-.229-.154-.43a7.614 7.614 0 0 0 0-1.139c-.016-.2.059-.352.153-.43l.84-.692c.708-.582.891-1.59.433-2.385l-.922-1.597a1.875 1.875 0 0 0-2.282-.818l-1.02.382c-.114.043-.282.031-.449-.083a7.49 7.49 0 0 0-.985-.57c-.183-.087-.277-.227-.297-.348l-.179-1.072a1.875 1.875 0 0 0-1.85-1.567h-1.843ZM12 15.75a3.75 3.75 0 1 0 0-7.5 3.75 3.75 0 0 0 0 7.5Z\" clip-rule=\"evenodd\"/></svg>","plug":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M14.615 1.595a.75.75 0 0 1 .359.852L12.982 9.75h7.268a.75.75 0 0 1 .548 1.262l-10.5 11.25a.75.75 0 0 1-1.272-.71l1.992-7.302H3.75a.75.75 0 0 1-.548-1.262l10.5-11.25a.75.75 0 0 1 .913-.143Z\" clip-rule=\"evenodd\"/></svg>","lock":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M12 1.5a5.25 5.25 0 0 0-5.25 5.25v3a3 3 0 0 0-3 3v6.75a3 3 0 0 0 3 3h10.5a3 3 0 0 0 3-3v-6.75a3 3 0 0 0-3-3v-3c0-2.9-2.35-5.25-5.25-5.25Zm3.75 8.25v-3a3.75 3.75 0 1 0-7.5 0v3h7.5Z\" clip-rule=\"evenodd\"/></svg>","log":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M5.625 3.75a2.625 2.625 0 1 0 0 5.25h12.75a2.625 2.625 0 0 0 0-5.25H5.625ZM3.75 11.25a.75.75 0 0 0 0 1.5h16.5a.75.75 0 0 0 0-1.5H3.75ZM3 15.75a.75.75 0 0 1 .75-.75h16.5a.75.75 0 0 1 0 1.5H3.75a.75.75 0 0 1-.75-.75ZM3.75 18.75a.75.75 0 0 0 0 1.5h16.5a.75.75 0 0 0 0-1.5H3.75Z\"/></svg>","robot":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M16.5 7.5h-9v9h9v-9Z\"/> <path fill-rule=\"evenodd\" d=\"M8.25 2.25A.75.75 0 0 1 9 3v.75h2.25V3a.75.75 0 0 1 1.5 0v.75H15V3a.75.75 0 0 1 1.5 0v.75h.75a3 3 0 0 1 3 3v.75H21A.75.75 0 0 1 21 9h-.75v2.25H21a.75.75 0 0 1 0 1.5h-.75V15H21a.75.75 0 0 1 0 1.5h-.75v.75a3 3 0 0 1-3 3h-.75V21a.75.75 0 0 1-1.5 0v-.75h-2.25V21a.75.75 0 0 1-1.5 0v-.75H9V21a.75.75 0 0 1-1.5 0v-.75h-.75a3 3 0 0 1-3-3v-.75H3A.75.75 0 0 1 3 15h.75v-2.25H3a.75.75 0 0 1 0-1.5h.75V9H3a.75.75 0 0 1 0-1.5h.75v-.75a3 3 0 0 1 3-3h.75V3a.75.75 0 0 1 .75-.75ZM6 6.75A.75.75 0 0 1 6.75 6h10.5a.75.75 0 0 1 .75.75v10.5a.75.75 0 0 1-.75.75H6.75a.75.75 0 0 1-.75-.75V6.75Z\" clip-rule=\"evenodd\"/></svg>","home":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M11.47 3.841a.75.75 0 0 1 1.06 0l8.69 8.69a.75.75 0 1 0 1.06-1.061l-8.689-8.69a2.25 2.25 0 0 0-3.182 0l-8.69 8.69a.75.75 0 1 0 1.061 1.06l8.69-8.689Z\"/> <path d=\"m12 5.432 8.159 8.159c.03.03.06.058.091.086v6.198c0 1.035-.84 1.875-1.875 1.875H15a.75.75 0 0 1-.75-.75v-4.5a.75.75 0 0 0-.75-.75h-3a.75.75 0 0 0-.75.75V21a.75.75 0 0 1-.75.75H5.625a1.875 1.875 0 0 1-1.875-1.875v-6.198a2.29 2.29 0 0 0 .091-.086L12 5.432Z\"/></svg>","folder":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M19.906 9c.382 0 .749.057 1.094.162V9a3 3 0 0 0-3-3h-3.879a.75.75 0 0 1-.53-.22L11.47 3.66A2.25 2.25 0 0 0 9.879 3H6a3 3 0 0 0-3 3v3.162A3.756 3.756 0 0 1 4.094 9h15.812ZM4.094 10.5a2.25 2.25 0 0 0-2.227 2.568l.857 6A2.25 2.25 0 0 0 4.951 21H19.05a2.25 2.25 0 0 0 2.227-1.932l.857-6a2.25 2.25 0 0 0-2.227-2.568H4.094Z\"/></svg>","server":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M5.507 4.048A3 3 0 0 1 7.785 3h8.43a3 3 0 0 1 2.278 1.048l1.722 2.008A4.533 4.533 0 0 0 19.5 6h-15c-.243 0-.482.02-.715.056l1.722-2.008Z\"/> <path fill-rule=\"evenodd\" d=\"M1.5 10.5a3 3 0 0 1 3-3h15a3 3 0 1 1 0 6h-15a3 3 0 0 1-3-3Zm15 0a.75.75 0 1 1-1.5 0 .75.75 0 0 1 1.5 0Zm2.25.75a.75.75 0 1 0 0-1.5.75.75 0 0 0 0 1.5ZM4.5 15a3 3 0 1 0 0 6h15a3 3 0 1 0 0-6h-15Zm11.25 3.75a.75.75 0 1 0 0-1.5.75.75 0 0 0 0 1.5ZM19.5 18a.75.75 0 1 1-1.5 0 .75.75 0 0 1 1.5 0Z\" clip-rule=\"evenodd\"/></svg>","save":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M12 1.5a.75.75 0 0 1 .75.75V7.5h-1.5V2.25A.75.75 0 0 1 12 1.5ZM11.25 7.5v5.69l-1.72-1.72a.75.75 0 0 0-1.06 1.06l3 3a.75.75 0 0 0 1.06 0l3-3a.75.75 0 1 0-1.06-1.06l-1.72 1.72V7.5h3.75a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3v-9a3 3 0 0 1 3-3h3.75Z\"/></svg>","upload":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M11.47 2.47a.75.75 0 0 1 1.06 0l4.5 4.5a.75.75 0 0 1-1.06 1.06l-3.22-3.22V16.5a.75.75 0 0 1-1.5 0V4.81L8.03 8.03a.75.75 0 0 1-1.06-1.06l4.5-4.5ZM3 15.75a.75.75 0 0 1 .75.75v2.25a1.5 1.5 0 0 0 1.5 1.5h13.5a1.5 1.5 0 0 0 1.5-1.5V16.5a.75.75 0 0 1 1.5 0v2.25a3 3 0 0 1-3 3H5.25a3 3 0 0 1-3-3V16.5a.75.75 0 0 1 .75-.75Z\" clip-rule=\"evenodd\"/></svg>","download":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M12 2.25a.75.75 0 0 1 .75.75v11.69l3.22-3.22a.75.75 0 1 1 1.06 1.06l-4.5 4.5a.75.75 0 0 1-1.06 0l-4.5-4.5a.75.75 0 1 1 1.06-1.06l3.22 3.22V3a.75.75 0 0 1 .75-.75Zm-9 13.5a.75.75 0 0 1 .75.75v2.25a1.5 1.5 0 0 0 1.5 1.5h13.5a1.5 1.5 0 0 0 1.5-1.5V16.5a.75.75 0 0 1 1.5 0v2.25a3 3 0 0 1-3 3H5.25a3 3 0 0 1-3-3V16.5a.75.75 0 0 1 .75-.75Z\" clip-rule=\"evenodd\"/></svg>","play":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M4.5 5.653c0-1.427 1.529-2.33 2.779-1.643l11.54 6.347c1.295.712 1.295 2.573 0 3.286L7.28 19.99c-1.25.687-2.779-.217-2.779-1.643V5.653Z\" clip-rule=\"evenodd\"/></svg>","stop":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M4.5 7.5a3 3 0 0 1 3-3h9a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3v-9Z\" clip-rule=\"evenodd\"/></svg>","pause":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M6.75 5.25a.75.75 0 0 1 .75-.75H9a.75.75 0 0 1 .75.75v13.5a.75.75 0 0 1-.75.75H7.5a.75.75 0 0 1-.75-.75V5.25Zm7.5 0A.75.75 0 0 1 15 4.5h1.5a.75.75 0 0 1 .75.75v13.5a.75.75 0 0 1-.75.75H15a.75.75 0 0 1-.75-.75V5.25Z\" clip-rule=\"evenodd\"/></svg>","trash":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M16.5 4.478v.227a48.816 48.816 0 0 1 3.878.512.75.75 0 1 1-.256 1.478l-.209-.035-1.005 13.07a3 3 0 0 1-2.991 2.77H8.084a3 3 0 0 1-2.991-2.77L4.087 6.66l-.209.035a.75.75 0 0 1-.256-1.478A48.567 48.567 0 0 1 7.5 4.705v-.227c0-1.564 1.213-2.9 2.816-2.951a52.662 52.662 0 0 1 3.369 0c1.603.051 2.815 1.387 2.815 2.951Zm-6.136-1.452a51.196 51.196 0 0 1 3.273 0C14.39 3.05 15 3.684 15 4.478v.113a49.488 49.488 0 0 0-6 0v-.113c0-.794.609-1.428 1.364-1.452Zm-.355 5.945a.75.75 0 1 0-1.5.058l.347 9a.75.75 0 1 0 1.499-.058l-.346-9Zm5.48.058a.75.75 0 1 0-1.498-.058l-.347 9a.75.75 0 0 0 1.5.058l.345-9Z\" clip-rule=\"evenodd\"/></svg>","search":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M10.5 3.75a6.75 6.75 0 1 0 0 13.5 6.75 6.75 0 0 0 0-13.5ZM2.25 10.5a8.25 8.25 0 1 1 14.59 5.28l4.69 4.69a.75.75 0 1 1-1.06 1.06l-4.69-4.69A8.25 8.25 0 0 1 2.25 10.5Z\" clip-rule=\"evenodd\"/></svg>","archive":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path d=\"M3.375 3C2.339 3 1.5 3.84 1.5 4.875v.75c0 1.036.84 1.875 1.875 1.875h17.25c1.035 0 1.875-.84 1.875-1.875v-.75C22.5 3.839 21.66 3 20.625 3H3.375Z\"/> <path fill-rule=\"evenodd\" d=\"m3.087 9 .54 9.176A3 3 0 0 0 6.62 21h10.757a3 3 0 0 0 2.995-2.824L20.913 9H3.087Zm6.163 3.75A.75.75 0 0 1 10 12h4a.75.75 0 0 1 0 1.5h-4a.75.75 0 0 1-.75-.75Z\" clip-rule=\"evenodd\"/></svg>","restore":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M9.53 2.47a.75.75 0 0 1 0 1.06L4.81 8.25H15a6.75 6.75 0 0 1 0 13.5h-3a.75.75 0 0 1 0-1.5h3a5.25 5.25 0 1 0 0-10.5H4.81l4.72 4.72a.75.75 0 1 1-1.06 1.06l-6-6a.75.75 0 0 1 0-1.06l6-6a.75.75 0 0 1 1.06 0Z\" clip-rule=\"evenodd\"/></svg>","refresh":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M4.755 10.059a7.5 7.5 0 0 1 12.548-3.364l1.903 1.903h-3.183a.75.75 0 1 0 0 1.5h4.992a.75.75 0 0 0 .75-.75V4.356a.75.75 0 0 0-1.5 0v3.18l-1.9-1.9A9 9 0 0 0 3.306 9.67a.75.75 0 1 0 1.45.388Zm15.408 3.352a.75.75 0 0 0-.919.53 7.5 7.5 0 0 1-12.548 3.364l-1.902-1.903h3.183a.75.75 0 0 0 0-1.5H2.984a.75.75 0 0 0-.75.75v4.992a.75.75 0 0 0 1.5 0v-3.18l1.9 1.9a9 9 0 0 0 15.059-4.035.75.75 0 0 0-.53-.918Z\" clip-rule=\"evenodd\"/></svg>","link":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M19.902 4.098a3.75 3.75 0 0 0-5.304 0l-4.5 4.5a3.75 3.75 0 0 0 1.035 6.037.75.75 0 0 1-.646 1.353 5.25 5.25 0 0 1-1.449-8.45l4.5-4.5a5.25 5.25 0 1 1 7.424 7.424l-1.757 1.757a.75.75 0 1 1-1.06-1.06l1.757-1.757a3.75 3.75 0 0 0 0-5.304Zm-7.389 4.267a.75.75 0 0 1 1-.353 5.25 5.25 0 0 1 1.449 8.45l-4.5 4.5a5.25 5.25 0 1 1-7.424-7.424l1.757-1.757a.75.75 0 1 1 1.06 1.06l-1.757 1.757a3.75 3.75 0 1 0 5.304 5.304l4.5-4.5a3.75 3.75 0 0 0-1.035-6.037.75.75 0 0 1-.354-1Z\" clip-rule=\"evenodd\"/></svg>","check":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M19.916 4.626a.75.75 0 0 1 .208 1.04l-9 13.5a.75.75 0 0 1-1.154.114l-6-6a.75.75 0 0 1 1.06-1.06l5.353 5.353 8.493-12.74a.75.75 0 0 1 1.04-.207Z\" clip-rule=\"evenodd\"/></svg>","close":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M5.47 5.47a.75.75 0 0 1 1.06 0L12 10.94l5.47-5.47a.75.75 0 1 1 1.06 1.06L13.06 12l5.47 5.47a.75.75 0 1 1-1.06 1.06L12 13.06l-5.47 5.47a.75.75 0 0 1-1.06-1.06L10.94 12 5.47 6.53a.75.75 0 0 1 0-1.06Z\" clip-rule=\"evenodd\"/></svg>","warn":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M9.401 3.003c1.155-2 4.043-2 5.197 0l7.355 12.748c1.154 2-.29 4.5-2.599 4.5H4.645c-2.309 0-3.752-2.5-2.598-4.5L9.4 3.003ZM12 8.25a.75.75 0 0 1 .75.75v3.75a.75.75 0 0 1-1.5 0V9a.75.75 0 0 1 .75-.75Zm0 8.25a.75.75 0 1 0 0-1.5.75.75 0 0 0 0 1.5Z\" clip-rule=\"evenodd\"/></svg>","plus":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M12 3.75a.75.75 0 0 1 .75.75v6.75h6.75a.75.75 0 0 1 0 1.5h-6.75v6.75a.75.75 0 0 1-1.5 0v-6.75H4.5a.75.75 0 0 1 0-1.5h6.75V4.5a.75.75 0 0 1 .75-.75Z\" clip-rule=\"evenodd\"/></svg>","sync":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M15.97 2.47a.75.75 0 0 1 1.06 0l4.5 4.5a.75.75 0 0 1 0 1.06l-4.5 4.5a.75.75 0 1 1-1.06-1.06l3.22-3.22H7.5a.75.75 0 0 1 0-1.5h11.69l-3.22-3.22a.75.75 0 0 1 0-1.06Zm-7.94 9a.75.75 0 0 1 0 1.06l-3.22 3.22H16.5a.75.75 0 0 1 0 1.5H4.81l3.22 3.22a.75.75 0 1 1-1.06 1.06l-4.5-4.5a.75.75 0 0 1 0-1.06l4.5-4.5a.75.75 0 0 1 1.06 0Z\" clip-rule=\"evenodd\"/></svg>","copy":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M17.663 3.118c.225.015.45.032.673.05C19.876 3.298 21 4.604 21 6.109v9.642a3 3 0 0 1-3 3V16.5c0-5.922-4.576-10.775-10.384-11.217.324-1.132 1.3-2.01 2.548-2.114.224-.019.448-.036.673-.051A3 3 0 0 1 13.5 1.5H15a3 3 0 0 1 2.663 1.618ZM12 4.5A1.5 1.5 0 0 1 13.5 3H15a1.5 1.5 0 0 1 1.5 1.5H12Z\" clip-rule=\"evenodd\"/> <path d=\"M3 8.625c0-1.036.84-1.875 1.875-1.875h.375A3.75 3.75 0 0 1 9 10.5v1.875c0 1.036.84 1.875 1.875 1.875h1.875A3.75 3.75 0 0 1 16.5 18v2.625c0 1.035-.84 1.875-1.875 1.875h-9.75A1.875 1.875 0 0 1 3 20.625v-12Z\"/> <path d=\"M10.5 10.5a5.23 5.23 0 0 0-1.279-3.434 9.768 9.768 0 0 1 6.963 6.963 5.23 5.23 0 0 0-3.434-1.279h-1.875a.375.375 0 0 1-.375-.375V10.5Z\"/></svg>","back":"<svg class=\"fn-svg-icon fn-svg-hero\" aria-hidden=\"true\" viewBox=\"0 0 24 24\" fill=\"currentColor\"><path fill-rule=\"evenodd\" d=\"M11.03 3.97a.75.75 0 0 1 0 1.06l-6.22 6.22H21a.75.75 0 0 1 0 1.5H4.81l6.22 6.22a.75.75 0 1 1-1.06 1.06l-7.5-7.5a.75.75 0 0 1 0-1.06l7.5-7.5a.75.75 0 0 1 1.06 0Z\" clip-rule=\"evenodd\"/></svg>"}};

  const ICON_PACKS = {
    "papirus": { label: "Papirus Icons (Default)", mode: "real-svg" },
    "emoji": { label: "Forge Emoji", mode: "emoji" },
    "windows": { label: "Windows theme (Fluent UI)", mode: "real-svg" },
    "ios": { label: "IOS theme (Ionicons)", mode: "real-svg" },
    "aws": { label: "AWS theme (Cloudscape)", mode: "real-svg" },
    "android": { label: "Android theme (Material Rounded)", mode: "real-svg" },
    "lucide-clean": { label: "Lucide Outline (ISC)", mode: "real-svg" },
    "hero-solid": { label: "Heroicons Solid (MIT)", mode: "real-svg" },
    "terminal-ascii": { label: "Terminal / ASCII", mode: "ascii" }
  };

  const UI_STYLE_ALIASES = {
    "fluent-windows": "windows",
    "cupertino-apple": "ios",
    "cloudscape-aws": "aws"
  };

  const ICON_PACK_ALIASES = {
    "fluent-line": "windows",
    "cupertino-soft": "ios",
    "cloudscape-sharp": "aws"
  };

  function resolveUiStyleId(styleId) {
    const mapped = UI_STYLE_ALIASES[styleId] || styleId;
    return UI_STYLES[mapped] ? mapped : "frosted-bento";
  }

  function resolveIconPackId(packId) {
    const mapped = ICON_PACK_ALIASES[packId] || packId;
    return ICON_PACKS[mapped] ? mapped : "papirus";
  }

  const EMOJI_KEYS = Object.keys(EMOJI_TO_KEY).sort((a, b) => b.length - a.length);
  const EMOJI_REGEX = new RegExp(
    "(" + EMOJI_KEYS.map((e) => e.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|") + ")",
    "g"
  );

  let currentColorTheme = "frosted-light";
  let currentUiStyle = "frosted-bento";
  let currentIconPack = "papirus";
  let iconObserver = null;
  let isApplyingIcons = false;

  function ensureSharedStyleSheet() {
    let styleEl = document.getElementById("forge-theme-overrides");
    if (!styleEl) {
      styleEl = document.createElement("style");
      styleEl.id = "forge-theme-overrides";
      (document.head || document.documentElement).appendChild(styleEl);
    }
    styleEl.textContent = `
      .fn-icon-slot {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        vertical-align: middle;
        line-height: 1;
        flex-shrink: 0;
      }
      .fn-svg-icon {
        width: 1.15em;
        height: 1.15em;
        display: inline-block;
        vertical-align: -0.15em;
        flex-shrink: 0;
      }
      .fn-svg-cloudscape {
        fill: none;
      }
      .fn-svg-cloudscape * {
        stroke: currentColor;
        stroke-width: 1.65;
      }
      .fn-svg-cloudscape .filled {
        fill: currentColor;
      }
      .fn-svg-cloudscape .no-stroke {
        stroke: none;
      }
      .fn-svg-cloudscape .stroke-linejoin-round {
        stroke-linejoin: round;
      }
      .fn-svg-cloudscape .stroke-linecap-square {
        stroke-linecap: square;
      }
      .fn-svg-cloudscape .stroke-linecap-round {
        stroke-linecap: round;
      }
      .fn-ascii-icon {
        font-family: var(--font-mono);
        font-size: 0.85em;
        font-weight: 700;
        letter-spacing: -0.02em;
        opacity: 0.9;
      }

      /* Apply UI style tokens consistently across all Forge Node pages */
      .card, .modal {
        border-radius: var(--fn-radius-lg, 10px) !important;
        border-width: var(--fn-border-width, 1px) !important;
        box-shadow: var(--fn-shadow-card, none) !important;
      }
      .subcard, .node-card, .code-panel, .diag-item, .file-item, .user-row,
      #localMqttDetailsBox, #remoteMqttMonitorNotice, #aauLogsOutput {
        border-radius: var(--fn-radius-md, 8px) !important;
        border-width: var(--fn-border-width, 1px) !important;
        box-shadow: var(--fn-shadow-card, none) !important;
      }
      .btn, .input, .select, .status-banner, .toast, .node-item, .program-block,
      .sub-table-wrap, .chip, .code-tab, .section-tab {
        border-radius: var(--fn-radius-sm, 6px) !important;
        border-width: var(--fn-border-width, 1px) !important;
      }
      .btn {
        box-shadow: var(--fn-shadow-btn, none) !important;
      }
      .btn-secondary:hover:not(:disabled) {
        background-color: var(--bg-hover) !important;
      }
      .file-status, .validation-pill, .aau-status-pill, .stream-toggle-pill,
      .badge, .subcard-badge, .diag-count {
        border-radius: var(--fn-radius-pill, 999px) !important;
      }
      .brand-logo-img, .hub-logo-img {
        border-radius: var(--fn-radius-md, 8px) !important;
      }
      .hub-title {
        background: linear-gradient(90deg, var(--text-main) 0%, var(--primary) 55%, var(--purple) 100%) !important;
        -webkit-background-clip: text !important;
        -webkit-text-fill-color: transparent !important;
        text-shadow: none !important;
      }


      .fn-svg-papirus {
        width: 1.25em;
        height: 1.25em;
        vertical-align: -0.22em;
      }
      .btn-primary .fn-svg-papirus {
        background: rgba(255, 255, 255, 0.92);
        border-radius: 5px;
        padding: 1.5px;
        width: 1.4em;
        height: 1.4em;
      }
      .btn-icon .fn-svg-icon {
        width: 1.05em;
        height: 1.05em;
      }


      .btn-icon-action {
        padding: 6px 9px !important;
        min-width: 34px;
        min-height: 34px;
        justify-content: center;
      }
      .btn-xs.btn-icon-action {
        padding: 4px 7px !important;
        min-width: 28px;
        min-height: 28px;
      }
      .btn-sm.btn-icon-action {
        padding: 5px 8px !important;
        min-width: 30px;
        min-height: 30px;
      }
      [data-tooltip] {
        position: relative;
      }
      #fnFloatingTooltip {
        position: fixed;
        top: 0;
        left: 0;
        padding: 5px 10px;
        border-radius: var(--fn-radius-xs, 7px);
        background: var(--bg-card-solid, var(--bg-panel));
        color: var(--text-main);
        border: 1px solid var(--border-strong, var(--border));
        box-shadow: var(--fn-shadow-card, 0 8px 24px rgba(0, 0, 0, 0.34));
        font-family: var(--font-sans);
        font-size: 11.5px;
        font-weight: 600;
        line-height: 1.3;
        white-space: nowrap;
        max-width: calc(100vw - 16px);
        overflow: hidden;
        text-overflow: ellipsis;
        pointer-events: none;
        z-index: 99999;
        opacity: 0;
        visibility: hidden;
        transition: opacity 0.1s ease;
      }
      #fnFloatingTooltip.visible {
        opacity: 1;
        visibility: visible;
      }
      .btn-default-active {
        border-color: var(--warning) !important;
        background: rgba(210, 153, 34, 0.15) !important;
      }

      /* Frosted Bento & Compact Radius polish (matches Testing Interface) */
      html[data-ui-style="frosted-bento"] body,
      html[data-ui-style="compact-radius"] body {
        background-color: var(--bg-app);
        background-image:
          radial-gradient(circle at 12% 14%, rgba(47, 129, 247, 0.12) 0%, transparent 42%),
          radial-gradient(circle at 86% 10%, rgba(219, 109, 40, 0.11) 0%, transparent 38%),
          radial-gradient(circle at 60% 88%, rgba(163, 113, 247, 0.11) 0%, transparent 45%),
          linear-gradient(135deg, var(--bg-canvas-1, var(--bg-app)) 0%, var(--bg-canvas-2, var(--bg-panel)) 52%, var(--bg-canvas-3, var(--bg-card)) 100%);
        background-attachment: fixed;
        -webkit-font-smoothing: antialiased;
      }
      html[data-ui-style="frosted-bento"] .topbar,
      html[data-ui-style="frosted-bento"] .map-topbar,
      html[data-ui-style="frosted-bento"] .card,
      html[data-ui-style="frosted-bento"] .subcard,
      html[data-ui-style="frosted-bento"] .modal,
      html[data-ui-style="frosted-bento"] .side-panel,
      html[data-ui-style="frosted-bento"] .code-panel,
      html[data-ui-style="frosted-bento"] .node-dashboard-btn,
      html[data-ui-style="compact-radius"] .topbar,
      html[data-ui-style="compact-radius"] .map-topbar,
      html[data-ui-style="compact-radius"] .card,
      html[data-ui-style="compact-radius"] .subcard,
      html[data-ui-style="compact-radius"] .modal,
      html[data-ui-style="compact-radius"] .side-panel,
      html[data-ui-style="compact-radius"] .code-panel,
      html[data-ui-style="compact-radius"] .node-dashboard-btn {
        backdrop-filter: blur(18px);
        -webkit-backdrop-filter: blur(18px);
      }
      html[data-ui-style="frosted-bento"] .card,
      html[data-ui-style="compact-radius"] .card {
        background: var(--bg-panel) !important;
        border-color: var(--border-strong, var(--border)) !important;
      }
      html[data-ui-style="frosted-bento"] .subcard,
      html[data-ui-style="frosted-bento"] .node-dashboard-btn,
      html[data-ui-style="compact-radius"] .subcard,
      html[data-ui-style="compact-radius"] .node-dashboard-btn {
        background: var(--bg-card) !important;
        box-shadow: var(--fn-shadow-subcard, var(--fn-shadow-card, none)) !important;
      }
      html[data-ui-style="frosted-bento"] .card-header,
      html[data-ui-style="frosted-bento"] .modal-header,
      html[data-ui-style="compact-radius"] .card-header,
      html[data-ui-style="compact-radius"] .modal-header {
        background: rgba(255, 255, 255, 0.04);
      }
      html[data-color-scheme="light"][data-ui-style="frosted-bento"] .modal-backdrop,
      html[data-color-scheme="light"][data-ui-style="compact-radius"] .modal-backdrop {
        background: rgba(15, 23, 42, 0.36);
        backdrop-filter: blur(4px);
      }
      html[data-ui-style="frosted-bento"] .btn:hover:not(:disabled),
      html[data-ui-style="compact-radius"] .btn:hover:not(:disabled) {
        transform: translateY(-1px);
      }
      html[data-ui-style="frosted-bento"] .btn-secondary,
      html[data-ui-style="compact-radius"] .btn-secondary {
        background-color: var(--bg-card-solid, var(--bg-card));
        border-color: var(--border-strong, var(--border));
      }

      /* Windows theme polish */
      html[data-ui-style="windows"] .btn-primary {
        border-bottom: 2px solid rgba(0, 0, 0, 0.28) !important;
      }
      html[data-ui-style="windows"] .subcard,
      html[data-ui-style="windows"] .card {
        backdrop-filter: saturate(140%) blur(8px);
      }

      /* IOS theme polish */
      html[data-ui-style="ios"] .btn {
        border-radius: 999px !important;
        font-weight: 600;
        padding-left: 14px;
        padding-right: 14px;
      }
      html[data-ui-style="ios"] .btn-sm {
        padding-left: 11px;
        padding-right: 11px;
      }
      html[data-ui-style="ios"] .card,
      html[data-ui-style="ios"] .subcard,
      html[data-ui-style="ios"] .modal {
        backdrop-filter: blur(14px) saturate(160%);
      }

      /* AWS theme polish */
      html[data-ui-style="aws"] .subcard-top,
      html[data-ui-style="aws"] .card-header {
        border-bottom: 1px solid var(--border);
        padding-bottom: 8px;
      }
      html[data-ui-style="aws"] .btn {
        border-radius: 16px !important;
        font-weight: 700;
        letter-spacing: 0.01em;
      }
      html[data-ui-style="aws"] .input,
      html[data-ui-style="aws"] .select {
        border-radius: 4px !important;
      }

      /* Android theme polish (Material 3 rounded tonal surfaces) */
      html[data-ui-style="android"] .btn {
        border-radius: 999px !important;
        font-weight: 500;
        letter-spacing: 0.015em;
        padding-left: 15px;
        padding-right: 15px;
      }
      html[data-ui-style="android"] .btn-sm {
        padding-left: 12px;
        padding-right: 12px;
      }
      html[data-ui-style="android"] .subcard {
        padding: 16px !important;
      }

      /* IDE Compact polish */
      html[data-ui-style="ide-compact"] .subcard {
        padding: 11px 12px !important;
        gap: 8px !important;
      }
      html[data-ui-style="ide-compact"] .btn-sm {
        padding: 3px 8px !important;
      }

      /* Sharp Terminal polish */
      html[data-ui-style="sharp-terminal"] .card-title,
      html[data-ui-style="sharp-terminal"] .brand-title,
      html[data-ui-style="sharp-terminal"] .hub-title {
        letter-spacing: 0.02em;
      }

      /* Neubrutalist polish */
      html[data-ui-style="neubrutalist"] .btn:active:not(:disabled) {
        transform: translate(1px, 1px);
        box-shadow: 1px 1px 0 var(--border) !important;
      }
    `;
  }

  function renderIconHtml(key, packId) {
    const pack = ICON_PACKS[packId] || ICON_PACKS["emoji"];
    if (pack.mode === "ascii") {
      const txt = KEY_TO_ASCII[key] || "[*]";
      return `<span class="fn-ascii-icon">${txt}</span>`;
    }
    const SVG_KEY_FALLBACK = {
      new_file: "script",
      template: "refresh",
      open_computer: "folder",
      open_storage: "server",
      star: "check",
      add_node: "plus",
      variable: "plus",
      array_var: "plus",
      sensor: "signal",
      sensor_preset: "signal",
      switch_el: "sync",
      list_el: "log",
      condition: "settings",
      serial_prog: "sync",
      counter_prog: "plus",
      timer_prog: "settings",
      assistant: "robot",
      bolt: "settings",
      logout: "close",
      disconnect: "stop",
      send: "upload",
      notes: "log",
      code_editor: "script"
    };
    if (pack.mode === "real-svg") {
      const packMap = REAL_SVG_PACKS[packId];
      if (packMap && packMap[key]) {
        return packMap[key];
      }
      const fb = SVG_KEY_FALLBACK[key];
      if (packMap && fb && packMap[fb]) {
        return packMap[fb];
      }
    }
    return KEY_TO_EMOJI[key] || "";
  }

  function updateIconSlot(slot, packId) {
    const key = slot.getAttribute("data-fn-icon");
    if (!key) return;
    const html = renderIconHtml(key, packId);
    if (slot.getAttribute("data-rendered-pack") === packId && slot.innerHTML === html) {
      return;
    }
    slot.setAttribute("data-rendered-pack", packId);
    slot.innerHTML = html;
  }

  const SKIP_TAGS = new Set(["SCRIPT", "STYLE", "TEXTAREA", "INPUT", "SELECT", "OPTION", "CODE", "PRE", "SVG"]);

  function shouldSkipNode(node) {
    let el = node.nodeType === 1 ? node : node.parentElement;
    while (el) {
      if (SKIP_TAGS.has(el.tagName) || el.id === "fnFloatingTooltip" || (el.classList && el.classList.contains("fn-icon-slot"))) {
        return true;
      }
      el = el.parentElement;
    }
    return false;
  }

  function wrapEmojisInRoot(rootNode) {
    if (!rootNode) return;
    if (rootNode.nodeType === 1 && rootNode.hasAttribute && rootNode.hasAttribute("data-fn-icon")) {
      rootNode.classList.add("fn-icon-slot");
      updateIconSlot(rootNode, currentIconPack);
      return;
    }
    const walker = document.createTreeWalker(rootNode, NodeFilter.SHOW_TEXT, null);
    const textNodes = [];
    let n;
    while ((n = walker.nextNode())) {
      if (!shouldSkipNode(n) && n.nodeValue && EMOJI_REGEX.test(n.nodeValue)) {
        textNodes.push(n);
      }
      EMOJI_REGEX.lastIndex = 0;
    }

    for (const tn of textNodes) {
      const text = tn.nodeValue;
      EMOJI_REGEX.lastIndex = 0;
      const frag = document.createDocumentFragment();
      let lastIdx = 0;
      let match;
      while ((match = EMOJI_REGEX.exec(text)) !== null) {
        if (match.index > lastIdx) {
          frag.appendChild(document.createTextNode(text.slice(lastIdx, match.index)));
        }
        const emoji = match[0];
        const key = EMOJI_TO_KEY[emoji];
        const span = document.createElement("span");
        span.className = "fn-icon-slot";
        span.setAttribute("data-fn-icon", key);
        updateIconSlot(span, currentIconPack);
        frag.appendChild(span);
        lastIdx = match.index + emoji.length;
      }
      if (lastIdx < text.length) {
        frag.appendChild(document.createTextNode(text.slice(lastIdx)));
      }
      if (tn.parentNode) {
        tn.parentNode.replaceChild(frag, tn);
      }
    }

    if (rootNode.querySelectorAll) {
      rootNode.querySelectorAll("[data-fn-icon]").forEach((slot) => {
        slot.classList.add("fn-icon-slot");
        updateIconSlot(slot, currentIconPack);
      });
    }
  }

  function applyIconPack(packId) {
    const resolved = resolveIconPackId(packId);
    currentIconPack = resolved;
    const root = document.documentElement;
    root.setAttribute("data-icon-pack", resolved);
    try {
      localStorage.setItem(ICON_STORAGE_KEY, resolved);
    } catch (_) {}

    const sel = document.getElementById("selIconPack");
    if (sel && sel.value !== resolved) {
      sel.value = resolved;
    }

    if (document.body) {
      isApplyingIcons = true;
      try {
        wrapEmojisInRoot(document.body);
      } finally {
        isApplyingIcons = false;
      }
    }
  }

  let floatingTipEl = null;
  let tooltipActiveTarget = null;
  let floatingTooltipsStarted = false;

  function ensureFloatingTooltipEl() {
    if (floatingTipEl && floatingTipEl.isConnected) return floatingTipEl;
    floatingTipEl = document.getElementById("fnFloatingTooltip");
    if (!floatingTipEl && document.body) {
      floatingTipEl = document.createElement("div");
      floatingTipEl.id = "fnFloatingTooltip";
      floatingTipEl.setAttribute("role", "tooltip");
      floatingTipEl.setAttribute("aria-hidden", "true");
      document.body.appendChild(floatingTipEl);
    }
    return floatingTipEl;
  }

  function findTooltipHost(node) {
    let cur = node && node.nodeType === 1 ? node : (node && node.parentElement ? node.parentElement : null);
    while (cur && cur.getAttribute) {
      if (cur.hasAttribute("data-tooltip") && cur.getAttribute("data-tooltip")) return cur;
      cur = cur.parentElement;
    }
    return null;
  }

  function hideFloatingTooltip() {
    tooltipActiveTarget = null;
    if (floatingTipEl) {
      floatingTipEl.classList.remove("visible");
      floatingTipEl.setAttribute("aria-hidden", "true");
    }
  }

  function showFloatingTooltip(target) {
    const tip = ensureFloatingTooltipEl();
    if (!tip || !target || !target.isConnected) {
      hideFloatingTooltip();
      return;
    }
    const text = target.getAttribute("data-tooltip");
    if (!text) {
      hideFloatingTooltip();
      return;
    }
    tooltipActiveTarget = target;
    tip.textContent = text;
    tip.style.visibility = "hidden";
    tip.classList.add("visible");
    tip.setAttribute("aria-hidden", "false");

    const r = target.getBoundingClientRect();
    if (r.width === 0 && r.height === 0) {
      hideFloatingTooltip();
      return;
    }
    const tw = tip.offsetWidth;
    const th = tip.offsetHeight;
    const gap = 8;

    const forceBelow = Boolean(
      target.closest(".topbar, .map-topbar, .sidebar-header, .code-actions, .modal-header")
    );
    let placeBelow = forceBelow || r.top < th + gap + 6;
    if (!placeBelow) {
      let p = target.parentElement;
      while (p && p !== document.body && p !== document.documentElement) {
        const cs = getComputedStyle(p);
        if (/(hidden|auto|scroll|clip)/.test(cs.overflowY)) {
          const pr = p.getBoundingClientRect();
          if (r.top - pr.top < th + gap + 4 && pr.bottom - r.bottom >= th + gap + 4) {
            placeBelow = true;
          }
          break;
        }
        p = p.parentElement;
      }
    }
    if (placeBelow && r.bottom + th + gap + 4 > window.innerHeight && r.top >= th + gap + 6) {
      placeBelow = false;
    }

    let top = placeBelow ? (r.bottom + gap) : (r.top - th - gap);
    top = Math.max(8, Math.min(top, window.innerHeight - th - 8));

    let left = r.left + (r.width - tw) / 2;
    left = Math.max(8, Math.min(left, window.innerWidth - tw - 8));

    tip.style.top = `${Math.round(top)}px`;
    tip.style.left = `${Math.round(left)}px`;
    tip.style.visibility = "";
  }

  function startFloatingTooltips() {
    if (floatingTooltipsStarted || !document.body) return;
    floatingTooltipsStarted = true;
    ensureFloatingTooltipEl();

    document.addEventListener("mouseover", (e) => {
      const host = findTooltipHost(e.target);
      if (host) {
        showFloatingTooltip(host);
      } else if (tooltipActiveTarget) {
        hideFloatingTooltip();
      }
    });

    document.addEventListener("mouseout", (e) => {
      if (!tooltipActiveTarget) return;
      if (e.relatedTarget && tooltipActiveTarget.contains(e.relatedTarget)) return;
      const next = findTooltipHost(e.relatedTarget);
      if (next) {
        showFloatingTooltip(next);
      } else {
        hideFloatingTooltip();
      }
    });

    document.addEventListener("focusin", (e) => {
      const host = findTooltipHost(e.target);
      if (!host) return;
      let fv = true;
      try {
        fv = host.matches(":focus-visible");
      } catch (_) {}
      if (fv) showFloatingTooltip(host);
    });

    document.addEventListener("focusout", () => {
      hideFloatingTooltip();
    });

    document.addEventListener("scroll", hideFloatingTooltip, { capture: true, passive: true });
    window.addEventListener("resize", hideFloatingTooltip, { passive: true });
  }

  function startIconObserver() {
    if (iconObserver || !document.body || typeof MutationObserver === "undefined") return;
    iconObserver = new MutationObserver((mutations) => {
      if (tooltipActiveTarget) {
        if (!tooltipActiveTarget.isConnected) {
          hideFloatingTooltip();
        } else {
          for (const m of mutations) {
            if (m.type === "attributes" && m.target === tooltipActiveTarget && m.attributeName === "data-tooltip") {
              showFloatingTooltip(tooltipActiveTarget);
              break;
            }
          }
        }
      }
      if (isApplyingIcons) return;
      isApplyingIcons = true;
      try {
        for (const m of mutations) {
          if (m.type === "characterData" && m.target) {
            wrapEmojisInRoot(m.target.parentNode || m.target);
          } else if (m.type === "childList") {
            m.addedNodes.forEach((added) => wrapEmojisInRoot(added));
          }
        }
      } finally {
        isApplyingIcons = false;
      }
    });
    iconObserver.observe(document.body, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: ["data-tooltip"]
    });
  }

  function applyThemeVariables(themeId) {
    const resolved = THEMES[themeId] ? themeId : "frosted-light";
    currentColorTheme = resolved;
    const theme = THEMES[resolved];
    const root = document.documentElement;
    ["--bg-canvas-1", "--bg-canvas-2", "--bg-canvas-3", "--bg-card-solid", "--border-strong", "--fn-shadow-card", "--fn-shadow-subcard", "--fn-shadow-btn"].forEach((opt) => {
      if (!(opt in theme.vars)) root.style.removeProperty(opt);
    });
    for (const [k, v] of Object.entries(theme.vars)) {
      root.style.setProperty(k, v);
    }
    root.style.colorScheme = theme.scheme || "dark";
    root.setAttribute("data-theme", resolved);
    root.setAttribute("data-color-scheme", theme.scheme || "dark");
    try {
      localStorage.setItem(COLOR_STORAGE_KEY, resolved);
    } catch (_) {}
    const sel = document.getElementById("selColorTheme");
    if (sel && sel.value !== resolved) {
      sel.value = resolved;
    }
  }

  function applyUiStyle(styleId) {
    const resolved = resolveUiStyleId(styleId);
    currentUiStyle = resolved;
    const style = UI_STYLES[resolved];
    const root = document.documentElement;
    for (const [k, v] of Object.entries(style.vars)) {
      root.style.setProperty(k, v);
    }
    root.setAttribute("data-ui-style", resolved);
    try {
      localStorage.setItem(STYLE_STORAGE_KEY, resolved);
    } catch (_) {}
    const sel = document.getElementById("selUiStyle");
    if (sel && sel.value !== resolved) {
      sel.value = resolved;
    }
  }

  function applyAllAppearance({ colorTheme, uiStyle, iconPack } = {}) {
    ensureSharedStyleSheet();
    if (colorTheme) applyThemeVariables(colorTheme);
    if (uiStyle) applyUiStyle(uiStyle);
    if (iconPack) applyIconPack(iconPack);
  }

  async function saveAppearanceToServer() {
    try {
      await fetch("/api/theme", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          theme: currentColorTheme,
          colorTheme: currentColorTheme,
          uiStyle: currentUiStyle,
          iconPack: currentIconPack
        })
      });
    } catch (_) {}
  }

  async function setAndPersistTheme(themeId) {
    applyThemeVariables(themeId);
    await saveAppearanceToServer();
  }

  async function setAndPersistUiStyle(styleId) {
    applyUiStyle(styleId);
    await saveAppearanceToServer();
  }

  async function setAndPersistIconPack(packId) {
    applyIconPack(packId);
    await saveAppearanceToServer();
  }

  // Apply cached appearance immediately to avoid unstyled flash
  ensureSharedStyleSheet();
  try {
    const cachedColor = localStorage.getItem(COLOR_STORAGE_KEY);
    applyThemeVariables(cachedColor && THEMES[cachedColor] ? cachedColor : currentColorTheme);
    const cachedStyle = localStorage.getItem(STYLE_STORAGE_KEY);
    applyUiStyle(cachedStyle || currentUiStyle);
    const cachedIcon = localStorage.getItem(ICON_STORAGE_KEY);
    if (cachedIcon) currentIconPack = resolveIconPackId(cachedIcon);
  } catch (_) {
    applyThemeVariables(currentColorTheme);
    applyUiStyle(currentUiStyle);
  }

  // Fetch authoritative theme config from AAU/script/themes/theme-config.conf
  async function syncThemeFromServer() {
    try {
      const res = await fetch("/api/theme", { cache: "no-store" });
      if (res.ok) {
        const data = await res.json();
        const color = data.colorTheme || data.theme;
        if (color && THEMES[color]) applyThemeVariables(color);
        if (data.uiStyle) applyUiStyle(data.uiStyle);
        if (data.iconPack) applyIconPack(data.iconPack);
      }
    } catch (_) {}
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      ensureSharedStyleSheet();
      applyIconPack(currentIconPack);
      startFloatingTooltips();
      startIconObserver();
    });
  } else {
    ensureSharedStyleSheet();
    applyIconPack(currentIconPack);
    startFloatingTooltips();
    startIconObserver();
  }

  window.ForgeNodeTheme = {
    THEMES,
    UI_STYLES,
    ICON_PACKS,
    applyThemeVariables,
    applyUiStyle,
    applyIconPack,
    applyAllAppearance,
    setAndPersistTheme,
    setAndPersistUiStyle,
    setAndPersistIconPack,
    syncThemeFromServer,
    getState: () => ({
      colorTheme: currentColorTheme,
      uiStyle: currentUiStyle,
      iconPack: currentIconPack
    })
  };

  syncThemeFromServer();

  // Load Spark AI Assistant drawer on all authenticated web pages (skipped on login or inside AdminAndroid WebViews)
  try {
    const p = String(window.location.pathname || "").toLowerCase();
    if (p !== "/login" && !p.endsWith("/login.html") && !window.__fnDisableWebAi && !window.__fnAndroidFetchPatched) {
      const s = document.createElement("script");
      s.src = "/ai-assistant.js?v=2";
      s.defer = true;
      document.head.appendChild(s);
    }
  } catch (_) {}
})();
