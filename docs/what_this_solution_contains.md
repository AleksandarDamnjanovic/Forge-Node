## What this solution contains

Forge-Node is a complete, self-contained system. It includes the following main components:

- **AAU (Auxiliary Automation Unit)**  
  The core of the system, written in Python. It interprets the `.fn` script, coordinates all nodes over MQTT, applies logic, and handles real-time administrative commands. It has full access to every node topic plus a dedicated admin channel that allows live changes to the running script without restarting the system.

- **NODE**  
  Firmware for ESP32 and ESP8266 microcontrollers, built with the Arduino framework and PlatformIO. After the initial flash and configuration in `node.hpp`, the nodes operate under the control of the AAU and the `.fn` script.

- **Wrappers**
  Software that behaves like node. Written in multiple programming languages like java, c and python. You can create app of your own that can be integrated into entire ecosystem. 

- **Administrative Unit (AU)**  
  A separate Python application that communicates with the AAU over dedicated mqtt channel. Its purpose is to respond to requests of AI agents.

- **Web UI**  
  A modern web interface (located in `UI/forge-node`) exposed by default on port `10011`. Beyond `.fn` Script Studio (with **Auto-Correct** for common script variable mistakes), MQTT Real-Time Monitor, and dense-packed Dashboard Widgets, it includes:
  - **2D Visualization Studio** (`visualization-2d.html`): Multi-set floor plans/maps with live Sensors, Signals, Switches, Triggers, named/slider Lists, Node Markers, Sync Groups, Element Arrays, and SHA-256 credentials.
  - **User Dashboard Studio & Viewer (`/u/{slug}`)**: Drag-and-drop dashboard builder with custom themes, header clock, SHA-256 multi-user credentials, optional Numpad overrides, strictly scoped AI Assistant, and compact **Single Element** widgets (toggle switch icon, read-only sensors, underscore-to-space signals, space-to-underscore transmitters, and range-slider/dropdown lists).
  - **Telemetry, Analytics & Spark Resource Monitor** (`telemetry.html` & Main Dashboard): Configurable SQLite telemetry (`SHARED/monitor.sql`), interactive ggplot-style multi-plot Vega-Lite charts, Analytic Tables, and local Spark-only CPU, Heap/RSS RAM, Spark Disk, and **Internal (Docker) vs External** per-component network monitoring (with always-visible table persistence and service deactivation controls for AAU, API Bridge, Media Streamer, and AI/LLM).
  - **Numerical Numpads**: PIN-protected locks that trigger `[phase]` routines or gate Delegates, 2D Visuals, and User Dashboards (overriding underlying credentials).

- **Android Applications**  
  - **`AdminAndroid`**: Native Android administration app for managing scripts, monitoring MQTT, and configuring Forge Node from your phone.
  - **`DelegateAndroid` (`FN Delegate`)**: User-facing Android app supporting `[DELEGATE]` nodes, **2D Visuals**, **User Dashboards (`/u/{slug}`)**, and **Numpad** locks with SHA-256 / ETag payload and image caching. It mirrors User Dashboard layouts cleanly across compact portrait/landscape tiles and full-screen interactive Focus views (including Single Elements, multi-plot analytics, Analytic Tables, and Spark Network Resources Monitor tables).

- **AI Skill**  
  A ready-to-use skill (tested with Hermes and OpenCode) that enables AI agents to understand and operate the system through the AU’s TCP interface. Works well even with smaller models such as Gemma 4B.

- **Docker Setup & Optional Companion Services**  
  A complete Docker + Docker Compose configuration is included for the core system (`forge-node`, port `10011`), plus optional companion containers:
  - **`fn-streamer`** (`fn-streamer/` & `UI/fn-streamer`, port `10443:443`) for encrypted `[STREAM]` media delivery (images, video, audio, files) to `DelegateAndroid`.
  - **`fn-api-bridge`** (`fn-api-bridge/` & `UI/fn-api-bridge`, port `10444:443`) for bridging node HTTPS (`SSE + POST /publish` and `POST /sync`) communication directly to MQTTS using each node's broker credentials.