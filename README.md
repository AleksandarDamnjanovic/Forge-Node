![](./docs/banner.jpg)

# Forge Node

## News
- **December 20:** Added the **`phase`** program (`$ff = phase(...)`) to `.fn` scripts, AAU, parser, and `.fn` Script Studio, enabling line-by-line sequential execution, non-blocking **`wait(<seconds>)`** delays via AAU's scheduler, and automatic `1 → 0` completion reset.
- **December 20:** Upgraded Dashboard **Visualization** with a live **Node Map** shortcut and a full **2D Visualization Studio** (Full/Half centered cards, multi-set floor/zone images, Sensors, Signals, Switches, Triggers, named/slider Lists, Node Markers, synchronized **Sync Groups**, and **Element Arrays** with nested groups).
- **December 20:** Added **2D Visuals** support to **`DelegateAndroid`** (`FN Delegate`) using SHA-256 credentials and strict force-variable-only writes, featuring proportional pin scaling, interactive Sync Group & Array dialogs, a full-screen aspect-preserving canvas with swipe switching across sets, and a tap-to-reveal floating menu.

## Useful links
- [YouTube tutorials](https://www.youtube.com/playlist?list=PLGrycSvrOKWc)
- [Project page](https://aleksandardamnjanovic.github.io/Forge-Node/)
- [Docker Image](https://hub.docker.com/r/kindspirittechnology/forge-node)

## Intro

Forge-Node is built for people who want their smart home — or factory, greenhouse, lab, or any other automated system — to be truly theirs.

Instead of constantly dealing with both the electrical and software sides of the system, you set up the hardware once. From that point on, you express and evolve the entire logic in a simple `.fn` script. You work with high-level primitives such as switches, sensors, transmitters, and programs, rather than with pins, voltages, or low-level electronics.

Once the nodes are installed and running, you can tweak, reconfigure, or completely rewrite the behavior in real time — without soldering, using a multimeter, or reflashing any microcontroller. The system stays under your full control.

## How to install it

Navigate into project root directory and use docker to create image with command `docker build -t forge-node:latest .` Then first check docker-compose.yml for custom settings. After that is done `docker compose up -d` in order to start docker container. Interface is exposed on port 10011 and default credentials are admin1 password.

Optional companion containers:
- **`fn-streamer`** (`./fn-streamer/`, port `10443:443`) — Media streaming service for `[STREAM]` nodes and `DelegateAndroid`.
- **`fn-api-bridge`** (`./fn-api-bridge/`, port `10444:443`) — Optional HTTPS (`SSE + POST /publish` and `POST /sync`) to MQTTS bridge for base hardware/wrapper nodes.

## Documentation
- [What this solution contains](./docs/what_this_solution_contains.md)
- [How it works](./docs/how_it_works.md)
- [How communication works](./docs/how_communication_works.md)
- [Communication over administrative channel](./docs/communication_over_administrative_channel.md)
- [FN Script](./docs/fn_script.md)
- [AI `.fn` Script Guide (`fn_ai_guide.md`)](./docs/fn_ai_guide.md) — Compact specification you can feed to Gemini, Grok, ChatGPT, or any other AI so it can write valid `.fn` scripts for your setup.
- [AU](./docs/au.md)
- [Split system and wrappers](./docs/split_system_and_wrappers.md)
- [REST API](./docs/rest_api.md)
- [Base nodes topology](./docs/base_node_topology_diagrams.md)
- [Base node internals diagrams](./docs/node_internals_diagrams.md)
- [Nodes Developer Instruction](./docs/nodes_developer_instruction.md) — Detailed guide for developing microcontroller firmware (`ESP8266`/`ESP32`), integrating Python and Java node wrappers (`MQTT`, `fn-api-bridge`, `fn-streamer`), customizing hardware I/O, and testing nodes end to end.

## Supported configurations

![](./docs/Monolithic_Architecture.jpg)

![](./docs/Modular_Architecture.jpg)

## DISCLAIMER
The motto “no restraints, no limitations” reflects the design philosophy of Forge Node — specifically, that the system is built not to harvest user data and not to impose artificial restrictions on feature access. It is not a guarantee of unrestricted functionality, reliability, or fitness for any particular purpose. Use of this software is at your own risk.

## Third-Party Assets
- **Papirus Icon Theme** ([PapirusDevelopmentTeam/papirus-icon-theme](https://github.com/PapirusDevelopmentTeam/papirus-icon-theme)) — Bundled offline SVG icons in `UI/forge-node/src/main/resources/static/icons/papirus/` are licensed under the **GNU General Public License v3.0** (see [`UI/forge-node/src/main/resources/static/icons/papirus/LICENSE`](./UI/forge-node/src/main/resources/static/icons/papirus/LICENSE) and [`LICENSES.txt`](./UI/forge-node/src/main/resources/static/icons/LICENSES.txt)).
