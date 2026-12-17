![](./docs/banner.jpg)

# Forge Node

## News
- Since December 13: Added **`fn-api-bridge`** ([`UI/fn-api-bridge`](./UI/fn-api-bridge) + [`fn-api-bridge/`](./fn-api-bridge)) — an optional companion HTTPS/SSE-to-MQTTS container (`10444:443`) that lets hardware and wrapper nodes communicate over HTTPS (`GET /api/node/stream/{topic}` SSE, `POST /api/node/publish/{topic}`, and single-socket `POST /api/node/sync/{topic}` for ESP8266) using their MQTT credentials while Forge Node pushes broker settings and CA certificates.
- Since December 13: Added **Synchronized Command Groups** (`array $group_r = [$1$rf, $2$rf, ...]` in `[DELEGATE]` `<meta>`) with slider controls and multi-node sync in `DelegateAndroid`, plus per-type **Save / Share** media & file support (images, animated GIFs, video, audio, text, and PDF/binary metadata + Save).
- Since December 12: Added **`STREAM`** node auto-attach/detach with `fn-streamer`, live connection badges across Forge Node Dashboard / `.fn` Script Studio / Node Map / MQTT Monitor, and the [`STREAM.py`](./NODES/Wrappers/python/STREAM.py) + [`gui_streamer_example.py`](./NODES/Wrappers/python/gui_streamer_example.py) Python Tkinter streamer GUI.
- Since December 11: Forge Node supports sub-second epochs (less than 1 second) and per-node scheduling — you can set `main_epoch` (e.g., `main_epoch = 0.02` for 20 ms) in a node's `<meta>` section (including `MASTER` nodes) or use fractional sensor epochs, while `DELEGATE` value-change commands execute instantly.
- Since December 8: you can download `fn_ai_guide.md` and feed it to your favorite AI assistant (Gemini, Grok, ChatGPT, or any other) to teach it how to write `.fn` scripts for you.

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
