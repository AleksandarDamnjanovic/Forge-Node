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
  A modern web interface (located in `UI/forge-node`) that gives you a convenient graphical way to monitor and control the system. When running via Docker it is exposed by default on port 10011. Includes a Dashboard **Visualization** section with an interactive animated **Node Map** shortcut and a **2D Visualization Studio** (`visualization-2d.html`) where users upload floor plans, 3D renders, or maps (grouped into multi-set floor/zone pages), place live Sensors, Signals, Switches, Triggers, Lists (with sliders for ranges `> 10`), Variables, Node Markers (`Show index and type`), synchronized **Sync Groups**, and **Element Arrays**, pin widgets in Full or Half centered cards, and configure optional SHA-256 mobile credentials.

- **Android Applications**  
  - **`AdminAndroid`**: Native Android administration app for managing scripts, monitoring MQTT, and configuring Forge Node from your phone.
  - **`DelegateAndroid` (`FN Delegate`)**: User-facing Android app supporting both `[DELEGATE]` script nodes and **2D Visual Widgets** across one or more Forge Node servers in a single interface. Users add delegate cards with Server Address, Delegate Name / Set Name, Username, and Password (hashed with SHA-256 for 2D visuals, with automatic silent re-login). For `[DELEGATE]` nodes, it renders switches, sensors, list pills/sliders, 40-char triggers, and grouped `array [...]` cards; for **2D Visuals**, it presents a full-screen aspect-preserving canvas with proportional pins, swipe left/right navigation across multi-set images, a tap-to-reveal floating menu, real-time MQTT telemetry, force-variable-only writes (releasing forced-ON switches on re-press), Sync Group synchronization, and interactive Element Array sheets.

- **AI Skill**  
  A ready-to-use skill (tested with Hermes and OpenCode) that enables AI agents to understand and operate the system through the AU’s TCP interface. Works well even with smaller models such as Gemma 4B.

- **Docker Setup & Optional Companion Services**  
  A complete Docker + Docker Compose configuration is included for the core system (`forge-node`, port `10011`), plus optional companion containers:
  - **`fn-streamer`** (`fn-streamer/` & `UI/fn-streamer`, port `10443:443`) for encrypted `[STREAM]` media delivery (images, video, audio, files) to `DelegateAndroid`.
  - **`fn-api-bridge`** (`fn-api-bridge/` & `UI/fn-api-bridge`, port `10444:443`) for bridging node HTTPS (`SSE + POST /publish` and `POST /sync`) communication directly to MQTTS using each node's broker credentials.