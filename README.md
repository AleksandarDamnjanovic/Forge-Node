![](./docs/banner.jpg)

# Forge Node

## News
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

## Supported configurations

![](./docs/Monolithic_Architecture.jpg)

![](./docs/Modular_Architecture.jpg)

## DISCLAIMER
The motto “no restraints, no limitations” reflects the design philosophy of Forge Node — specifically, that the system is built not to harvest user data and not to impose artificial restrictions on feature access. It is not a guarantee of unrestricted functionality, reliability, or fitness for any particular purpose. Use of this software is at your own risk.