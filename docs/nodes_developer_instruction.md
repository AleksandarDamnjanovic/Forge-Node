# Nodes Developer Instruction

Complete guide for developers integrating Forge Node hardware, Python/Java wrapper nodes, and custom microcontroller firmware into a Forge Node system.

---

## 1. Architecture & Node Roles

Forge Node separates **hardware/application I/O** (nodes) from **automation logic** (`.fn` scripts executed by AAU). Every node exposes typed primitives (`switches`, `sensors`, `transmitters`, `signals`, or media `stream` controls) and exchanges short messages with AAU over one of three supported transport layers:

| Transport Layer | Port | Target Endpoint | Best For |
|---|---|---|---|
| **Direct MQTTS** | `8883` | Embedded Mosquitto TLS broker (`topic = node username`) | Standard ESP32/ESP8266 MCUs, Python/Java daemons on LAN/VPN |
| **`fn-api-bridge`** (`UI/fn-api-bridge`) | `10444:443` | HTTPS `GET /api/node/stream/{topic}` (SSE) + `POST /api/node/publish/{topic}`, or single-socket `POST /api/node/sync/{topic}` | Networks blocking MQTT `8883`, HTTPS-only environments, constrained MCUs (`ESP8266` single-socket `sync` mode) |
| **`fn-streamer`** (`UI/fn-streamer`) | `10443:443` | HTTPS `/stream/...` (`once`) and WSS `/ws/ingest/...` (`continuous`) | `[STREAM]` nodes sending images, video (`.mp4`), audio, text, or binary payloads |

### Node Types
- **`MASTER` (`NODE_MASTER = 0`)**: Top-level node directly connected to the broker / `fn-api-bridge`. Coordinates switches, sensors, transmitters, signals, and optional subordinate slaves.
- **`SLAVE` (`NODE_SLAVE = 1`)**: Subordinate node bridged through a `BRIDGE` (`NODES/Wrappers/python/SLAVE.py`, `SLAVE.java`, or `NODES/Split System`).
- **`SHUNT` (`NODE_SHUNT = 2`)** & **`BRIDGE` (`NODE_BRIDGE = 3`)**: Relays instructions and confirmations over encrypted TCP sockets (`CRYPTO.py` / `CRYPTO.java` / AES) between AAU and isolated LAN/Wi-Fi sub-networks.
- **`DELEGATE` (`NODE_DELEGATE = 4`)**: Client/UI control node (`DELEGATE.py`, `DELEGATE.java`, or `DelegateAndroid`) polling variables (`TL_`) and sending immediate writes (`RI_`).
- **`STREAM`**: Media/file channel node (`STREAM.py`, `stream_example.py`, `gui_streamer_example.py`) polling `fn-streamer` for channel triggers and uploading payloads in `once` (HTTP `POST`) or `continuous` (WebSocket) mode.

---

## 2. Node Message Protocol Reference

### Outbound Confirmations (Node -> AAU)
Nodes report state periodically (default `10000 ms` on MCUs, `publish_interval` in wrappers) and immediately after applying incoming instructions:
- **Switch state (`C`):** `Cr_<nodeIndex>_C_<elementIndex>_<0|1>`
- **Sensor reading (`R`):** `Cr_<nodeIndex>_R_<elementIndex>_<floatValue>`
- **Signal event (`SI`):** `Ci_<nodeIndex>_SI_<elementIndex>_<text>` (max 10 chars, no spaces; stripped/sanitized by `NODE::setSignalValue` and `NODE.setSignalValue`)

Example outbound payload:
```text
Cr_1_C_0_1 Cr_1_R_0_24.5 Ci_1_SI_0_motion
```

> **Note on Echo Filtering:** Nodes share a topic (`topic = user`) with AAU. Both `NODE_TRANSPORT::isEchoMessage` (MCU) and `TRANSPORT.isEchoMessage` (Python/Java) ignore incoming messages starting with `Cr` or `Ci` so a node never re-processes its own published confirmations.

### Inbound Instructions (AAU -> Node)
Space-separated instruction tokens targeting a node index:
- **Set switch:** `I_<nodeIndex>_C_<elementIndex>_<0|1>`
- **Request sensor poll:** `I_<nodeIndex>_S_<elementIndex>` (triggers immediate `processSensors()` + confirmation reply)
- **Set transmitter string:** `I_<nodeIndex>_T_<elementIndex>_<value>` (note: underscores inside transmitter values are preserved by wrappers via `"_".join(e[4:])`; no automatic confirmation exists for transmitters unless copied to a virtual/dummy sensor)

Example inbound payload:
```text
I_1_C_0_1 I_1_S_0 I_1_T_0_MODE_FAST
```

---

## 3. Microcontroller Development (`NODES/Node`)

The microcontroller reference project under [`NODES/Node`](./../NODES/Node) is a PlatformIO project targeting `esp12e` (ESP8266) and compatible with `ESP32` via `#if defined(ESP32)` guards.

### 3.1 Project Files & Responsibilities
- [`NODES/Node/platformio.ini`](./../NODES/Node/platformio.ini) — Board target (`espressif8266`, `esp12e`, `arduino`) and dependency (`adafruit/Adafruit MQTT Library@^2.6.4`).
- [`NODES/Node/src/node.hpp`](./../NODES/Node/src/node.hpp) — Node role/transport constants (`NODE_MASTER`, `NODE_TRANSPORT_MODE_*`), `extern` declaration for `NODE_AES_SECRET_KEY`, and the `NODE` class declaration.
- [`NODES/Node/src/node.cpp`](./../NODES/Node/src/node.cpp) — Core protocol message parsing (`processMessage`, `processInstruction`), payload compilation (`getResponse`), and callback delegation from `validate` / `processSensors`.
- [`NODES/Node/src/transport.hpp`](./../NODES/Node/src/transport.hpp) — Common `NODE_TRANSPORT` interface (`begin()`, `loop()`, `publishPayload()`, `setPublishInterval()`), refreshing `processSensors()` and `validate()` before every outbound message.
- [`NODES/Node/src/mqtt_transport.hpp`](./../NODES/Node/src/mqtt_transport.hpp) / [`mqtt_transport.cpp`](./../NODES/Node/src/mqtt_transport.cpp) — Direct TLS MQTT transport (`8883`) using `WiFiClientSecure` + `Adafruit_MQTT_Client`.
- [`NODES/Node/src/api_bridge_transport.hpp`](./../NODES/Node/src/api_bridge_transport.hpp) / [`api_bridge_transport.cpp`](./../NODES/Node/src/api_bridge_transport.cpp) — HTTPS-only transport targeting `fn-api-bridge` (`10444`), supporting both single-socket `POST /sync` (`NODE_API_BRIDGE_SSE_MODE = false`, recommended for ESP8266 RAM limits) and dual-socket SSE streaming (`NODE_API_BRIDGE_SSE_MODE = true`). No fingerprint is needed on the node in this mode.
- [`NODES/Node/src/main.cpp`](./../NODES/Node/src/main.cpp) — **Single file for node developers:** defines Wi-Fi, server, MQTT/Bridge credentials, AES key, fingerprint, hardware arrays, and the `handleTransmitters(NODE *)` / `sensorsAndSignals(NODE *)` user hook functions.

### 3.2 Configuration Defines (`NODES/Node/src/main.cpp`)
Before flashing a device, configure credentials and transport selection directly at the top of `main.cpp` (or override `NODE_TRANSPORT_MODE` via PlatformIO `build_flags`):

```cpp
// 1. Wi-Fi credentials
#define NODE_WLAN_SSID           "YourWifiSsid"
#define NODE_WLAN_PASSWORD       "YourWifiPassword"

// 2. Choose transport: NODE_TRANSPORT_MODE_MQTT (0) or NODE_TRANSPORT_MODE_API_BRIDGE (1)
#define NODE_TRANSPORT_MODE      NODE_TRANSPORT_MODE_MQTT

// 3. Server host & node credentials (must match working.fn node topic/credentials)
#define NODE_SERVER_ADDRESS      "192.168.0.24"
#define NODE_SERVER_PORT         8883
#define NODE_MQTT_USERNAME       "1f"
#define NODE_MQTT_PASSWORD       "00004444"

// 4. Direct MQTTS TLS verification (mandatory — unpinned/insecure MQTT connections are rejected)
// Provide broker certificate SHA-1 fingerprint on both ESP8266 and ESP32 (ESP32 also accepts SHA-256).
// CA chain validation is skipped so self-signed broker certificates work directly via fingerprint pinning.
#define NODE_FINGERPRINT         ""

// 5. FN-API-BRIDGE settings (used when NODE_TRANSPORT_MODE == NODE_TRANSPORT_MODE_API_BRIDGE)
// Always uses encrypted HTTPS against fn-api-bridge's self-signed TLS cert (no fingerprint needed on the node).
// fn-api-bridge then establishes verified MQTTS to the broker using ca.crt/broker.crt pushed from Forge Node.
#define NODE_API_BRIDGE_HOST            NODE_SERVER_ADDRESS
#define NODE_API_BRIDGE_PORT            10444
// Delivery mode over HTTPS (SSE = Server-Sent Events, NOT SSL):
// false = single-socket POST /sync polling (ESP8266 friendly), true = persistent GET /stream SSE + POST /publish
#define NODE_API_BRIDGE_SSE_MODE        false

// 6. Optional AES key (when using BRIDGE/SHUNT/DELEGATE encryption)
const char *NODE_AES_SECRET_KEY = "";
```

> **ESP8266 vs ESP32 TLS & Bridge note:** Direct MQTT (`mqtt_transport.cpp`) enforces TLS fingerprint pinning on both platforms and never allows unpinned fallback: configure the broker's SHA-1 fingerprint in `NODE_FINGERPRINT` (ESP8266 uses `BearSSL::WiFiClientSecure::setFingerprint(...)`; ESP32 skips CA validation for self-signed certs and hashes the server's peer certificate immediately on TLS connect via mbedTLS before any MQTT packet is sent). When using `FN_API_BRIDGE_TRANSPORT` (`api_bridge_transport.cpp`), the node always connects over HTTPS without needing any fingerprint/CA cert on the microcontroller, while `fn-api-bridge` refuses MQTT delegation until Forge Node connects over HTTPS and pushes `ca.crt`/`broker.crt` via `/api/admin/certs`.

### 3.3 Editing Firmware for Custom Hardware (`main.cpp`)
Everything a developer needs to customize lives directly in [`NODES/Node/src/main.cpp`](./../NODES/Node/src/main.cpp) — you do not need to edit `node.cpp` or `node.hpp`:

1. **Declare hardware elements in [`main.cpp`](./../NODES/Node/src/main.cpp):**
   ```cpp
   int switches[2]       = {D8, D7};      // Digital output GPIO pins
   boolean states[2]     = {false, false};
   float sensors[2]      = {0.0f, 0.0f};  // Physical or virtual float readings
   String transmitters[1]= {""};          // String targets (displays, modes, PWM values)
   String signals[1]     = {""};          // Node-originated event strings (max 10 chars, no spaces)

   node = new NODE(NODE_MASTER,
                   NODE_NO_SLAVE,
                   switches,
                   1,          // nodeIndex matching your .fn script (e.g. 1("Lamp", ...))
                   states,
                   transmitters,
                   sensors,
                   2,          // numOfSwitches
                   2,          // numOfSensors
                   1,          // numOfTransmitters
                   signals,
                   1);         // numOfSignals
   node->setHandlers(sensorsAndSignals, handleTransmitters);
   ```
   Initialize any additional input pins, I2C/SPI sensors (e.g., DHT22, BME280, DS18B20, ADS1115), servos, or UART peripherals inside `setup()`.

2. **Implement sensor reads and signals in `sensorsAndSignals(NODE *node)` (`main.cpp`):**
   `NODE::processSensors()` delegates directly to `sensorsAndSignals(node)` whenever AAU sends an instruction **and** before every periodic outbound message (`NODE_TRANSPORT::nextOutboundMessage()`):
   ```cpp
   void sensorsAndSignals(NODE *node) {
       node->setSensorValue(0, readTemperatureC()); // e.g. DHT/BME sensor read
       node->setSensorValue(1, analogRead(A0) * (3.3f / 1024.0f));
       node->setSignalValue(0, digitalRead(D5) == LOW ? "BTN1" : "");
   }
   ```

3. **Implement actuators & transmitters in `handleTransmitters(NODE *node)` (`main.cpp`):**
   `NODE::validate()` writes all `switches[]` GPIO pins and then calls `handleTransmitters(node)` on every incoming instruction batch and every outbound cycle:
   ```cpp
   void handleTransmitters(NODE *node) {
       if (node->getNumOfTransmitters() > 0 && node->getTransmitterByIndex(0).length() > 0) {
           int pwm = node->getTransmitterByIndex(0).toInt();
           analogWrite(D6, constrain(pwm, 0, 255));
       }
   }
   ```

4. **Emit push signals from `loop()` in `main.cpp`:**
   Use `node->setSignalValue(0, "DOOROPEN")` when a local interrupt/button triggers, then call `transport->publishPayload(node->getResponse())` (or wait for the next interval) so AAU immediately sees `Ci_<nodeIndex>_SI_0_DOOROPEN`. Once delivered, clear the signal (`node->setSignalValue(0, "")`) if it is a one-shot event.

5. **Adjust publish cadence:**
   Call `transport->setPublishInterval(2000UL);` in `setup()` (minimum clamped to `100 ms` in `NODE_TRANSPORT`). Note that `transport->loop()` handles MQTT/bridge keepalive, reconnects, and periodic publishes — avoid long blocking `delay(...)` calls inside `loop()`.

### 3.4 Build & Flash (PlatformIO)
```bash
cd "NODES/Node"
pio run                         # Compile firmware
pio run -t upload               # Flash over USB serial
pio device monitor -b 9600      # Inspect Wi-Fi, TLS/SSL, and MQTT/Bridge debug output
```
To compile targeting ESP32 instead of `esp12e`, add an `[env:esp32dev]` block (`platform = espressif32`, `board = esp32dev`, `framework = arduino`) in `platformio.ini` and remove `ESP8266WiFi` assumptions if adding board-specific libraries.

*(If you are building peer-to-peer Wi-Fi AP topologies without a central broker, see [`NODES/Split System/`](./../NODES/Split%20System) and [`NODES/Split System/Wrappers/c and c++/`](./../NODES/Split%20System/Wrappers/c%20and%20c++).)*

---

## 4. Python Wrappers (`NODES/Wrappers/python`)

The Python wrapper library lets any desktop script, Raspberry Pi service, AI/CV pipeline, or camera daemon act as a full Forge Node entity.

### 4.1 Installation & Files to Include in Your App
Install dependencies from [`NODES/Wrappers/python/requirements.txt`](./../NODES/Wrappers/python/requirements.txt):
```bash
pip install -r NODES/Wrappers/python/requirements.txt
# If using websockets >= 15 instead of websocket-client for STREAM continuous mode:
pip install websockets
```
To embed the wrapper into your own Python application, copy the needed modules from `NODES/Wrappers/python/` (or add that directory to `PYTHONPATH`):
- **Core MQTT / Bridge node modules:** `NODE.py`, `TRANSPORT.py`, `MQTT_TRANSPORT.py`, `FN_API_BRIDGE_TRANSPORT.py` (plus `NODE_INSTRUCTION.py`, `CRYPTO.py` if using Split/Bridge/Shunt).
- **Topology roles:** `SHUNT.py`, `BRIDGE.py`, `SLAVE.py`, `DELEGATE.py`.
- **Media streaming (`[STREAM]` nodes):** `STREAM.py` (reference apps: `stream_example.py`, `gui_streamer_example.py`).

### 4.2 Embedding a Standard `NODE` (Direct MQTTS or `fn-api-bridge`)
```python
import time
from NODE import NODE
from MQTT_TRANSPORT import MQTT_TRANSPORT
from FN_API_BRIDGE_TRANSPORT import FN_API_BRIDGE_TRANSPORT

switches = [False, False]
sensors = [22.5, 45.0]
transmitters = ["", ""]

node = NODE(
    index=1,
    numOfSwitches=2,
    numOfSensors=2,
    numOfTransmitters=2,
    switches=switches,
    sensors=sensors,
    transmitters=transmitters,
    numOfSignals=1,
    signals=[""],
)

# Option A: Direct MQTTS (port 8883)
transport = MQTT_TRANSPORT(
    node=node,
    address="192.168.0.24",
    port=8883,
    user="1f",
    password="00004444",
    topic="1f",
    certificate="./ca.crt",
    verify_tls=False,
    publish_interval=1.0,
)

# Option B: Always-HTTPS via fn-api-bridge (port 10444), mode="sse" or mode="sync"
# transport = FN_API_BRIDGE_TRANSPORT(
#     node=node,
#     bridge_url="https://192.168.0.24:10444",
#     user="1f",
#     password="00004444",
#     topic="1f",
#     publish_interval=1.0,
#     mode="sse",
# )

# Optional hooks matching main.cpp (run on commands & before every outbound message):
node.setHandlers(
    sensors_and_signals_fn=lambda n: n.setSensorValue(0, 23.8),
    handle_transmitters_fn=lambda n: print("tx0 =", n.getTransmitterValue(0)),
)

transport.start()
try:
    while True:
        # Read incoming switch/transmitter updates pushed by AAU
        if node.getSwitchValue(0):
            print("Switch 0 ON; transmitter 0 =", node.getTransmitterValue(0))
        # Update sensor and optional signal (<= 10 chars, no spaces)
        node.setSensorValue(0, 23.8)
        time.sleep(1.0)
finally:
    transport.stop()
```
Refer to [`support.py`](./../NODES/Wrappers/python/support.py) and [`base.py`](./../NODES/Wrappers/python/base.py) for a config-driven launcher using `buildTransport()`.

### 4.3 Embedding a `[STREAM]` Node (`STREAM.py`)
`STREAM` polls `fn-streamer` (`GET /stream/status/<topic>`) for open channels declared in the `.fn` script's `[STREAM]` block:
- **`once` channel:** invokes your handler once and uploads via HTTPS `POST /stream/<topic>/<varName>`.
- **`continuous` channel:** opens `wss://<streamer>/ws/ingest/<topic>/<varName>` and streams binary/text chunks yielded by your generator until the channel closes.

```python
import time
from pathlib import Path
from STREAM import STREAM

stream = STREAM(
    streamer_url="https://192.168.0.24:10443",
    topic="2f",
    user="cam_user",
    password="cam_password",
    tls_insecure=True,
    poll_interval=0.25,
)

# One-shot image/file capture
stream.register_once_file("snapOnce", "./snapshot.jpg")

# Continuous frame generator
def produce_frames(stop_event):
    while not stop_event.is_set():
        yield Path("./latest_frame.jpg").read_bytes()
        stop_event.wait(0.5)  # ~2 FPS

stream.register_continuous("sc", produce_frames)
stream.start(blocking=True)
```
Runnable tools already included:
- CLI demo: `python3 NODES/Wrappers/python/stream_example.py --help`
- Desktop Tkinter GUI: `python3 NODES/Wrappers/python/gui_streamer_example.py`

### 4.4 Embedding `DELEGATE`, `SHUNT`, `BRIDGE`, and `SLAVE`
- **`DELEGATE.py`:** Instantiate `DELEGATE(index, epoh, readingRefs=["$1$s0"], writingDefs=[("int", "$1$c0")])` to format `TL_` / `RI_` commands and parse `RD_` telemetry responses over `MQTT_TRANSPORT` or `FN_API_BRIDGE_TRANSPORT`.
- **`SHUNT.py` / `BRIDGE.py` / `SLAVE.py`:** Use when isolating local LAN nodes behind a single broker connection (`SHUNT` listens on TCP and forwards encrypted frames using `CRYPTO` AES secret key to `BRIDGE`, which fans out to `SLAVE` nodes).

---

## 5. Java Wrappers (`NODES/Wrappers/Java`)

The Java wrapper module under [`NODES/Wrappers/Java`](./../NODES/Wrappers/Java) is a Maven project (`Java 21`) with `org.eclipse.paho.mqtt.utility` (`1.1.0`) for MQTT and Java's built-in `java.net.http.HttpClient` for `fn-api-bridge`.

### 5.1 Build & Include in Your Project
Compile/package from `NODES/Wrappers/Java`:
```bash
cd NODES/Wrappers/Java
mvn compile        # or mvn package / mvn install to local ~/.m2 repo
```
To include it in your Java application:
1. Either run `mvn install` and add the dependency in your app's `pom.xml`:
   ```xml
   <dependency>
       <groupId>com.forge_node.wrapper</groupId>
       <artifactId>wrapper</artifactId>
       <version>1.0-SNAPSHOT</version>
   </dependency>
   ```
2. Or copy the `com.forge_node.wrapper` classes (`NODE`, `Transport`, `AbstractNodeTransport`, `MqttTransport`, `FnApiBridgeTransport`, `Client`, and optionally `SHUNT`, `BRIDGE`, `SLAVE`, `DELEGATE`, `CRYPTO`, `NODE_INSTRUCTION`) directly into your source tree.

### 5.2 Quick Integration Example (`Client` + Pluggable `Transport`)
See [`Main.java`](./../NODES/Wrappers/Java/src/main/java/com/forge_node/wrapper/Main.java) for complete examples of standalone clients as well as `SHUNT` + `BRIDGE` + `SLAVE`:

```java
import com.forge_node.wrapper.Client;
import com.forge_node.wrapper.FnApiBridgeTransport;
import com.forge_node.wrapper.MqttTransport;
import com.forge_node.wrapper.NODE;
import com.forge_node.wrapper.Transport;

boolean[] switches = {false, false};
float[] sensors = {0f, 0f};
String[] transmitters = {"", ""};
String[] signals = {""};

NODE node = new NODE(1, 2, 2, 2, 1, switches, sensors, transmitters, signals);
node.setHandlers(
        n -> n.writeSensor(0, 2.5f),
        n -> System.out.println("tx0 = " + n.getTransmitterValue(0))
);

boolean useApiBridge = false;
Transport transport = useApiBridge
        ? new FnApiBridgeTransport(node, "https://192.168.0.24:10444", "1f", "00004444")
        : new MqttTransport(node, "1f", "00004444", "192.168.0.24", 8883, "./store.jks", "password");

Client client = new Client(transport);
client.setControl(true);
client.startListening();
client.startPublishing();

client.writeSignal(0, "READY");
boolean sw0 = client.getSwitchValue(0);
String tx0 = client.getTransmitterValue(0);
```
- **TLS for Java MQTTS:** Point `MqttTransport` to a Java KeyStore (`store.jks`, imported from your Mosquitto `ca.crt`) with its keystore password.
- **Switching to `POST /sync` on `FnApiBridgeTransport`:** Call `bridgeTransport.setSyncMode(true);` instead of SSE streaming.

---

## 6. Testing & Verification Workflow

1. **Register the node in `.fn` script (`working.fn`) & connect Mosquitto/bridges:**
   - Ensure the node index (`1`, `2`, ...) and topic/credentials match your `.fn` script (`MASTER`, `SLAVE`, `STREAM`, or `DELEGATE`), and AAU is running in Forge Node (`http(s)://<host>:10011`).
   - If using `fn-api-bridge` or `fn-streamer`, click **Connect** in Forge Node Dashboard so credentials and `ca.crt` are pushed to the companion container.

2. **Verify connection & message flow in Forge Node UI:**
   - Open **MQTT Monitor** (`/mqtt-monitor/`) to observe incoming `Cr_<id>_C_...` / `Cr_<id>_R_...` / `Ci_<id>_SI_...` payloads from your node and publish test instructions (`I_<id>_C_0_1`, `I_<id>_S_0`, `I_<id>_T_0_HELLO`) directly to the node's topic.
   - Open **Live Node Map** (`/script-editor/node-map.html`) to confirm live status and module connectivity (`Mosquitto`, `fn-api-bridge`, `fn-streamer`).

3. **Test Microcontroller Nodes:**
   - Monitor USB serial at `9600` baud (`pio device monitor -b 9600`). Confirm Wi-Fi IP assignment, `"MQTT connection is established..."` (or HTTP `200` sync/SSE responses in `api_bridge_transport.cpp`), and `"Message sent"` logs.
   - Confirm `NODE::processSensors()` and `NODE::validate()` update pins/readings when AAU executes its epoch cycle or when triggered via MQTT Monitor.

4. **Test Python & Java Wrapper Nodes:**
   - **Python basic node:** Run `python3 NODES/Wrappers/python/base.py` after configuring `support.py` (`transport_mode = "mqtt"` or `"fn-api-bridge"`). Confirm `[MQTT] Connected...` / `[BRIDGE] Connected...` and live round-trip instruction logs.
   - **Python `[STREAM]` node:** Run `python3 NODES/Wrappers/python/gui_streamer_example.py` (or `stream_example.py`), verify `Connected to https://<host>:10443`, then trigger `once` or `continuous` channels from `DelegateAndroid` or `POST /api/admin/channel/open`.
   - **Java wrapper:** Compile and run examples in `NODES/Wrappers/Java`:
     ```bash
     cd NODES/Wrappers/Java
     mvn compile exec:java -Dexec.mainClass="com.forge_node.wrapper.Main"
     ```
     *(Adjust `Main.java` credentials/IP/keystore before executing against your broker.)*

5. **Run Automated Service Tests (for `fn-streamer` / `fn-api-bridge` / `forge-node`):**
   - `UI/fn-streamer`: `cd UI/fn-streamer && ./mvnw test` (verifies `once` HTTP lifecycle + embedded Tomcat WebSocket `/ws/ingest` -> `/ws/feed` binary streaming).
   - `UI/forge-node`: `cd UI/forge-node && ./mvnw test` (verifies `.fn` script parsing, delegate sync groups, and UI APIs).
   - `UI/fn-api-bridge`: `cd UI/fn-api-bridge && ./mvnw test`.
