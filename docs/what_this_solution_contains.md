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
  A modern web interface (located in `UI/forge-node`) that gives you a convenient graphical way to monitor and control the system. When running via Docker it is exposed by default on port 10011.

- **Android Applications**  
  - **`AdminAndroid`**: Native Android administration app for managing scripts, monitoring MQTT, and configuring Forge Node from your phone.
  - **`DelegateAndroid` (`FN Delegate`)**: User-facing Android app supporting multiple `DELEGATE` nodes across one or more Forge Node servers in a single interface. Users add delegate cards with Server Address, full Delegate Name / MQTT Topic, Username, and Password (with duplicate prevention, credential editing/deletion, and automatic silent re-login if a session expires). Once opened, it authenticates via `/api/delegate/*` and dynamically renders only the switches, sensors, list selectors (pills for `<= 10` options or sliders for large ranges such as `[0-255]`), 40-character non-space transmitter triggers, and grouped `array [...]` cards (including live RGB color preview swatches) permitted by that delegate's script.

- **AI Skill**  
  A ready-to-use skill (tested with Hermes and OpenCode) that enables AI agents to understand and operate the system through the AU’s TCP interface. Works well even with smaller models such as Gemma 4B.

- **Docker Setup & Optional Companion Services**  
  A complete Docker + Docker Compose configuration is included for the core system (`forge-node`, port `10011`), plus optional companion containers:
  - **`fn-streamer`** (`fn-streamer/` & `UI/fn-streamer`, port `10443:443`) for encrypted `[STREAM]` media delivery (images, video, audio, files) to `DelegateAndroid`.
  - **`fn-api-bridge`** (`fn-api-bridge/` & `UI/fn-api-bridge`, port `10444:443`) for bridging node HTTPS (`SSE + POST /publish` and `POST /sync`) communication directly to MQTTS using each node's broker credentials.