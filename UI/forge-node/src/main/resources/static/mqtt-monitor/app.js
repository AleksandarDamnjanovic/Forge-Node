/**
 * Forge Node — Real-Time MQTT Monitor & Topic Inspector
 * - Parses AAU/script/working.fn node headers & topics
 * - Loads/saves broker credentials from/to UI/mqtt-monitor/mqtt.conf
 * - Auto-connects immediately on startup when mqtt.conf is configured
 * - Disconnects & terminates MQTT session on Cancel or browser tab close
 * - Only real MQTT communication (no dummy/simulated data)
 */

const API_BASE =
  window.location.protocol === "file:"
    ? "http://127.0.0.1:8765"
    : "";

const WORKING_FN_SCRIPT = `1("North entrance", "northEntrance", [MASTER]){
    
    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $current =      0
        global int     $mode =         0
        global int     $state =        0
        global int     $button =       0
        global int     $l1 =           0
        global int     $t1 =           0
        global int     $c1 =           0

        array          $lv =           [0, 1, 2]
        array          $ln =           ["off", "cooling", "heating"]
        string         $f1 =           ""
        string         $f2 =           ""
        string         $lf1 =          ""
        fun            $lightsON =     0
        string         $start =        "16:00"
        string         $end =          "6:00"
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
        sensor("current", 2, NULL, $current)
        sensor("AC mode", 3, NULL, $mode)
        sensor("AC mode", 4, NULL, $state)
        sensor("AC button", 5, NULL, $button)
    </sensors>

    <elements>
        list("AC modes", 0, $lv, $ln, $l1, $lf1)
        trigger("AC switch", 1, $t1, $f1)
        switch("light", 0, $c1, $f2)
    </elements>

    <programs>
        $lightsON = valCondition(
            "light on",
            $lightsON == 1,
            $c1 = 1
        );
        valCondition(
            "light off",
            $lightsON == 0,
            $c1 = 0
        );
        timeLim($lightsON, $start, $end);
    </programs>

}

2("1. floor first panel", "1ffirstPanel", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global int     $c1 =           1


	array   $listOfSwitches = [$c1, $3$c1, $4$c1]
	array   $listOfSwitchesCopy = [$c1, $3$c1, $4$c1, $6$c1, $7$c1, $7$c2, $7$c3, $7$c4]
        array   $listOfSwitches02 = [$3$c1 ,$c1, $4$c1, $6$c1, $7$c1, $7$c2, $7$c3, $7$c4]

	int $switchEp = 300
	int $switchEp02 = 450
	string $start = "00:05"
	string $end = "23:55"
	int $time = 0
	int $lastIndex = 0
	int $time02 = 0
	int $lastIndex02 = 0
	fun $fun01 = 0

        string $f1 = ""
    </variables>

    <sensors>
        sensor("dummy", 0, $e1, $res01)
    </sensors>

    <elements>
        switch("IR pannel", 0, $c1, $f1)
    </elements>

    <programs>
	serial("entire row", $listOfSwitchesCopy, $switchEp, $time, $lastIndex);
    </programs>

}

3("1. floor second panel", "1fsecondPanel", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $c1 =           0
        string         $f1 =           ""
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("IR pannel", 0, $c1, $f1)
    </elements>

    <programs>
    </programs>

}

4("1. floor sleeping room", "1fsleepingRoom", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $c1 =           0
        string         $f1 =           ""
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("IR pannel", 0, $c1, $f1)
    </elements>

    <programs>
    </programs>

}

5("Terrace light", "terraceLight", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $c1 =           0

        string         $f1 =           ""
        fun            $lightsON =     0
        string         $start =        "16:00"
        string         $end =          "6:00"
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("Lights", 0, $c1, $f1)
    </elements>

    <programs>
        $lightsON = valCondition(
            "light on",
            $lightsON == 1,
            $c1 = 1
        );
        valCondition(
            "light off",
            $lightsON == 0,
            $c1 = 0
        );
        timeLim($lightsON, $start, $end);
    </programs>

}

6("2. floor, first room", "2ffirstRoom", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $c1 =           0
        global int     $c2 =           0
        array $listOfSwitches = [$c1, $c2]
        int $switchEp = 300
        int $time = 0
        int $lastIndex = 0
        string $start = "20:00"
        string $end = "08:00"			
        string      $f1 =           ""
        fun $f = 0
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("IR 1", 0, $c1, $f1)
    </elements>

    <programs>
    </programs>

}

7("2. floor, main hall", "2fmainHall", [MASTER]){

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global float   $res02 =        0.0
        global int     $c1 =           0
        global int     $c2 =           0
        global int     $c3 =           0
        global int     $c4 =           0

        string         $f1 =           ""
        string         $f2 =           ""
        string         $f3 =           ""
        string         $f4 =           ""
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("IR pannel 1", 0, $c1, $f1)
        switch("IR pannel 2", 1, $c2, $f2)
        switch("IR pannel 3", 2, $c3, $f3)
        switch("IR pannel 4", 3, $c4, $f4)
    </elements>

    <programs>
    </programs>

}

8("2. floor, 1. led control unit", "2f1ledControl", [MASTER]){

    <variables>
        global int     $e1 =           10
        global int     $red =          0
        global int     $green =        0
        global int     $blue =         0
        global int     $r =            70
        global int     $g =            70
        global int     $b =            70
        global int     $mode =         0
        global int     $special =      0

        string         $rf =            ""
        string         $gf =            ""
        string         $bf =            ""
        string         $modef =         ""
        string         $specialf =      ""
        array          $lll =           [0-255]
        array          $prog =          [0, 1]
        array          $progname =      ["Direct", "Predefined programs"]
        array          $proglist =      [0, 1, 2]
    </variables>

    <sensors>
        sensor("red", 0, $e1, $red)
        sensor("green", 1, NULL, $green)
        sensor("green", 2, NULL, $blue)
        sensor("mode", 3, NULL, $mode)
        sensor("special", 4, NULL, $special)
    </sensors>

    <elements>
        list("Color Red", 0, $lll, $lll, $r, $rf)
        list("Color Green", 1, $lll, $lll, $g, $gf)
        list("Color Blue", 2, $lll, $lll, $b, $bf)
        list("Color ribbon mode", 3, $prog, $progname, $mode, $modef)
        list("Color program", 4, $proglist, $proglist, $special, $specialf)
    </elements>

    <programs>
    </programs>

}

9("2. floor, 2. led control unit", "2f2ledControl", [MASTER]){

    <variables>
        global int     $e1 =           10
        global int     $red =          0
        global int     $green =        0
        global int     $blue =         0
        global int     $r =            70
        global int     $g =            70
        global int     $b =            70
        global int     $mode =         0
        global int     $special =      0

        string         $rf =            ""
        string         $gf =            ""
        string         $bf =            ""
        string         $modef =         ""
        string         $specialf =      ""
        array          $lll =           [0-255]
        array          $prog =          [0, 1]
        array          $progname =      ["Direct", "Predefined programs"]
        array          $proglist =      [0, 1, 2]
    </variables>

    <sensors>
        sensor("red", 0, $e1, $red)
        sensor("green", 1, NULL, $green)
        sensor("green", 2, NULL, $blue)
        sensor("mode", 3, NULL, $mode)
        sensor("special", 4, NULL, $special)
    </sensors>

    <elements>
        list("Color Red", 0, $lll, $lll, $r, $rf)
        list("Color Green", 1, $lll, $lll, $g, $gf)
        list("Color Blue", 2, $lll, $lll, $b, $bf)
        list("Color ribbon mode", 3, $prog, $progname, $mode, $modef)
        list("Color program", 4, $proglist, $proglist, $special, $specialf)
    </elements>

    <programs>
    </programs>

}

10("2. floor, 3. led control unit", "2f3ledControl", [MASTER]){

    <variables>
        global int     $e1 =           10
        global int     $red =          0
        global int     $green =        0
        global int     $blue =         0
        global int     $r =            70
        global int     $g =            70
        global int     $b =            70
        global int     $mode =         0
        global int     $special =      0

        string         $rf =            ""
        string         $gf =            ""
        string         $bf =            ""
        string         $modef =         ""
        string         $specialf =      ""
        array          $lll =           [0-255]
        array          $prog =          [0, 1]
        array          $progname =      ["Direct", "Predefined programs"]
        array          $proglist =      [0, 1, 2]
    </variables>

    <sensors>
        sensor("red", 0, $e1, $red)
        sensor("green", 1, NULL, $green)
        sensor("green", 2, NULL, $blue)
        sensor("mode", 3, NULL, $mode)
        sensor("special", 4, NULL, $special)
    </sensors>

    <elements>
        list("Color Red", 0, $lll, $lll, $r, $rf)
        list("Color Green", 1, $lll, $lll, $g, $gf)
        list("Color Blue", 2, $lll, $lll, $b, $bf)
        list("Color ribbon mode", 3, $prog, $progname, $mode, $modef)
        list("Color program", 4, $proglist, $proglist, $special, $specialf)
    </elements>

    <programs>
    </programs>

}

11("test", "AC2f", [MASTER]){

    <variables>
        global int     $switch1 =           0
        global int     $switch2 =           0
        string	       $f1      =	    ""
        string	       $f2      =	    ""
        int            $e1      =	    10
	array          $lll     =           [0-255]
        global int     $r       =           70
	global int     $red     =           0
	string         $rf      =           ""	
        array          $listOfSwitches =    [$switch1, $switch2]    
	int            $time    =           0
	int            $lastIndex      =    0
	int            $switchEp       =    5

    </variables>

    <sensors>
	sensor("red", 0, $e1, $red)
    </sensors>

    <elements>
        switch("led 1", 0, $switch1, $f1)
	switch("led 2", 1, $switch2, $f2)
	list("Color Red", 0, $lll, $lll, $r, $rf)
    </elements>

    <programs>
    </programs>

}`;

let state = {
  scriptSource: "AAU/script/working.fn",
  defaultScript: "",
  nodes: [],
  selectedView: "all",
  nodeFilter: "",
  streamTopicFilter: "ALL",
  streamPaused: false,
  messages: [],
  topicStats: {},
  conn: {
    configured: false,
    ip: "192.168.0.24",
    port: 8883,
    username: "admin",
    password: "00004444",
    caCertPath: "/home/irishpub/Programming/Forge Node/SHARED/ca.crt",
    caCertFileName: "",
    caCertFileContent: "",
    brokerCertPath: "/home/irishpub/Programming/Forge Node/SHARED/broker.crt",
    brokerCertFileName: "",
    brokerCertFileContent: "",
    subscribeAdmin: true,
    status: "disconnected",
    activeTransport: "",
  },
  bridgeAvailable: false,
  bridgeRunning: false,
  bridgeStarting: false,
  bridgePort: 8765,
  sseSource: null,
};

function extractTag(block, tag) {
  const b = block.indexOf(`<${tag}>`);
  const e = block.indexOf(`</${tag}>`);
  if (b === -1 || e === -1 || e < b) return "";
  return block.slice(b + tag.length + 2, e);
}

function parseWorkingFn(scriptText) {
  const units = scriptText.split("}");
  const nodes = [];

  for (const unit of units) {
    if (
      !unit.includes("MASTER") &&
      !unit.includes("SLAVE") &&
      !unit.includes("SHUNT") &&
      !unit.includes("BRIDGE") &&
      !unit.includes("DELEGATE")
    ) {
      continue;
    }

    const closeParen = unit.indexOf(")");
    if (closeParen === -1) continue;
    const headerRaw = unit.slice(0, closeParen).trim();

    const idxMatch = headerRaw.match(/[0-9]+/);
    const nodeIndex = idxMatch ? parseInt(idxMatch[0], 10) : nodes.length + 1;

    const quoted = headerRaw.match(/"[^"]*"/g) || [];
    const nodeName = quoted[0] ? quoted[0].slice(1, -1) : `Node ${nodeIndex}`;
    const mqttTopic = quoted[1] ? quoted[1].slice(1, -1) : `topic_${nodeIndex}`;

    const roleMatch = headerRaw.match(/(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE)/);
    const nodeRole = roleMatch ? roleMatch[1] : "MASTER";

    let delegateEpoh = 3;
    const metaBlock = extractTag(unit, "meta");
    if (metaBlock) {
      for (const rawLine of metaBlock.split(/\r?\n/)) {
        const line = rawLine.trim();
        if (line.startsWith("epoh")) {
          const nums = line.match(/[0-9]+/g);
          if (nums && nums.length > 0) {
            delegateEpoh = parseInt(nums[0], 10) || 3;
          }
        }
      }
    }

    const readingBlock = extractTag(unit, "reading");
    const writingBlock = extractTag(unit, "writing");
    const readingVars = [];
    const writingVars = [];
    const delegateVars = [];
    const delegateVarByRef = {};

    if (nodeRole === "DELEGATE") {
      if (readingBlock) {
        const refs = readingBlock
          .split(/\r?\n/)
          .flatMap((l) => l.trim().split(/\s+/))
          .map((s) => s.trim())
          .filter(Boolean);
        for (const ref of refs) {
          const m = ref.match(/^\$([0-9]+)\$([a-zA-Z0-9_]+)$/);
          if (m && !delegateVarByRef[ref]) {
            const targetIdx = parseInt(m[1], 10);
            const rawVar = m[2];
            const item = {
              ref,
              targetNodeIndex: targetIdx,
              targetNodeName: `Node #${targetIdx}`,
              varName: `$${rawVar}`,
              rawVarName: rawVar,
              type: "var",
              declaredType: "",
              writable: false,
              inReading: true,
              isGlobal: false,
              initialValue: "—",
              liveValue: "—",
              updatedAt: null,
            };
            readingVars.push(item);
            delegateVars.push(item);
            delegateVarByRef[ref] = item;
          }
        }
      }
      if (writingBlock) {
        for (const rawLine of writingBlock.split(/\r?\n/)) {
          const line = rawLine.trim().replace(/\s+/g, " ");
          if (!line) continue;
          const parts = line.split(" ");
          let wType = "string";
          let ref = "";
          if (parts.length >= 2) {
            wType = parts[0].trim();
            ref = parts[1].trim();
          } else if (parts.length === 1 && parts[0].startsWith("$")) {
            ref = parts[0].trim();
          }
          const m = ref.match(/^\$([0-9]+)\$([a-zA-Z0-9_]+)$/);
          if (m) {
            const targetIdx = parseInt(m[1], 10);
            const rawVar = m[2];
            if (delegateVarByRef[ref]) {
              const existing = delegateVarByRef[ref];
              existing.writable = true;
              existing.declaredType = wType;
              existing.type = wType;
              if (!writingVars.includes(existing)) {
                writingVars.push(existing);
              }
            } else {
              const item = {
                ref,
                targetNodeIndex: targetIdx,
                targetNodeName: `Node #${targetIdx}`,
                varName: `$${rawVar}`,
                rawVarName: rawVar,
                type: wType,
                declaredType: wType,
                writable: true,
                inReading: false,
                isGlobal: false,
                initialValue: "—",
                liveValue: "—",
                updatedAt: null,
              };
              writingVars.push(item);
              delegateVars.push(item);
              delegateVarByRef[ref] = item;
            }
          }
        }
      }
    }

    const varsBlock = extractTag(unit, "variables");
    const variables = [];
    const varMap = {};
    for (const rawLine of varsBlock.split(/\r?\n/)) {
      const line = rawLine.trim().replace(/\s+/g, " ");
      if (!line || !line.includes("=")) continue;
      const eq = line.indexOf("=");
      const left = line.slice(0, eq).trim().split(" ");
      const right = line.slice(eq + 1).trim();
      const isGlobal = left[0] === "global";
      const vType = isGlobal ? left[1] : left[0];
      const vName = isGlobal ? left[2] : left[1];
      let val = right;
      if (vType === "string" && val.startsWith('"') && val.endsWith('"')) {
        val = val.slice(1, -1);
      }
      const vObj = { isGlobal, type: vType, name: vName, initialValue: val, liveValue: val, updatedAt: null };
      variables.push(vObj);
      varMap[vName] = vObj;
    }

    const sensorsBlock = extractTag(unit, "sensors");
    const sensors = [];
    const signals = [];
    for (const rawLine of sensorsBlock.split(/\r?\n/)) {
      const line = rawLine.trim().replace(/;$/, "");
      if (line.startsWith("signal")) {
        const sm = line.match(/^signal\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
        if (sm) {
          const sigIndex = parseInt(sm[2].trim(), 10) || 0;
          const readingsVar = sm[3].trim();
          signals.push({
            name: sm[1].trim(),
            index: sigIndex,
            readingsVar,
            liveValue: varMap[readingsVar] ? varMap[readingsVar].liveValue : "",
            updatedAt: null,
          });
        }
        continue;
      }
      const m = line.match(/^sensor\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
      if (m) {
        const sIndex = parseInt(m[2].trim(), 10) || 0;
        const epochVar = m[3].trim();
        const readingsVar = m[4].trim();
        sensors.push({
          name: m[1].trim(),
          index: sIndex,
          epochVar,
          readingsVar,
          liveValue: varMap[readingsVar] ? varMap[readingsVar].liveValue : "0.0",
          updatedAt: null,
        });
      }
    }

    const elementsBlock = extractTag(unit, "elements");
    const elements = [];
    for (const rawLine of elementsBlock.split(/\r?\n/)) {
      const line = rawLine.trim().replace(/;$/, "");
      if (line.startsWith("switch") || line.startsWith("trigger")) {
        const elType = line.startsWith("switch") ? "switch" : "trigger";
        const m = line.match(/^(?:switch|trigger)\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
        if (m) {
          const valVar = m[3].trim();
          const forceVar = m[4].trim();
          elements.push({
            elType,
            name: m[1].trim(),
            index: parseInt(m[2].trim(), 10) || 0,
            valueVar: valVar,
            forceVar,
            liveValue: varMap[valVar] ? varMap[valVar].liveValue : "0",
            updatedAt: null,
          });
        }
      } else if (line.startsWith("list")) {
        const m = line.match(/^list\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
        if (m) {
          const stateVar = m[5].trim();
          elements.push({
            elType: "list",
            name: m[1].trim(),
            index: parseInt(m[2].trim(), 10) || 0,
            listValuesVar: m[3].trim(),
            listNamesVar: m[4].trim(),
            valueVar: stateVar,
            forceVar: m[6].trim(),
            liveValue: varMap[stateVar] ? varMap[stateVar].liveValue : "0",
            updatedAt: null,
          });
        }
      }
    }

    nodes.push({
      index: nodeIndex,
      name: nodeName,
      topic: mqttTopic,
      type: nodeRole,
      epoh: delegateEpoh,
      readingVars,
      writingVars,
      delegateVars,
      lastDelegateRequestOrder: null,
      headerText: `${nodeIndex}("${nodeName}", "${mqttTopic}", [${nodeRole}])`,
      variables,
      varMap,
      sensors,
      signals,
      elements,
    });
  }

  // Hydrate DELEGATE node variable metadata from referenced nodes
  const nodeByIdx = {};
  for (const n of nodes) {
    nodeByIdx[n.index] = n;
  }
  for (const n of nodes) {
    if (n.type !== "DELEGATE" || !Array.isArray(n.delegateVars)) continue;
    for (const dv of n.delegateVars) {
      const target = nodeByIdx[dv.targetNodeIndex];
      if (target) {
        dv.targetNodeName = target.name;
        const srcVar = target.varMap ? target.varMap[dv.varName] : null;
        if (srcVar) {
          dv.type = dv.declaredType || srcVar.type;
          dv.isGlobal = Boolean(srcVar.isGlobal);
          dv.initialValue = srcVar.initialValue;
          dv.liveValue = srcVar.liveValue;
        }
      }
    }
  }

  return nodes;
}

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function showToast(msg, isError = false) {
  const container = document.getElementById("toastContainer");
  const toast = document.createElement("div");
  toast.className = isError ? "toast toast-error" : "toast";
  toast.textContent = msg;
  container.appendChild(toast);
  setTimeout(() => toast.remove(), isError ? 5500 : 2800);
}

async function ensureCertificatesPresentForMonitor(hasInlineCerts = false) {
  if (!isSpringBootHosted() || hasInlineCerts) return true;
  try {
    const res = await fetch("/api/certs/status", { cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      if (!data.present && !data.clientCertsPresent) {
        showToast(
          data.missingMessage ||
            "Certificates are not present in SHARED/ (ca.crt, broker.crt). Create, restore, or upload certificates in the Dashboard before starting.",
          true
        );
        return false;
      }
    }
  } catch (_) {}
  return true;
}

function formatTime(date = new Date()) {
  return date.toTimeString().split(" ")[0];
}

function isSpringBootHosted() {
  return API_BASE === "";
}

function clampBridgePortValue(raw) {
  const val = parseInt(String(raw ?? "").trim(), 10);
  if (isNaN(val)) return 8765;
  if (val < 1000) return 1000;
  if (val > 65535) return 65535;
  return val;
}

function syncBridgePortInputs(portVal, exceptId = null) {
  ["inpPageBridgePort", "inpModalBridgePort"].forEach((id) => {
    if (id === exceptId) return;
    const el = document.getElementById(id);
    if (el && document.activeElement !== el) {
      el.value = String(portVal);
    }
  });
}

function updateBridgeUI() {
  const springHosted = isSpringBootHosted();
  const running = Boolean(state.bridgeRunning);
  const starting = Boolean(state.bridgeStarting);
  const showWarning = !running;

  const pageBanner = document.getElementById("pageBridgeBanner");
  const modalAlert = document.getElementById("modalBridgeAlert");
  if (pageBanner) {
    pageBanner.classList.toggle("hidden", !showWarning);
  }
  if (modalAlert) {
    modalAlert.classList.toggle("hidden", !showWarning);
  }

  ["inpPageBridgePort", "inpModalBridgePort"].forEach((id) => {
    const inp = document.getElementById(id);
    if (!inp) return;
    inp.classList.toggle("hidden", !springHosted);
    inp.disabled = running || starting || !springHosted;
  });

  ["btnPageStartBridge", "btnModalStartBridge"].forEach((id) => {
    const btn = document.getElementById(id);
    if (!btn) return;
    btn.classList.toggle("hidden", !springHosted);
    btn.disabled = running || starting || !springHosted;
    btn.style.opacity = btn.disabled ? "0.5" : "1";
    btn.style.cursor = btn.disabled ? "not-allowed" : "pointer";
    const bridgeBtnLabel = starting ? "Starting MQTT Bridge…" : "Start MQTT Bridge";
    btn.innerHTML = `<span data-fn-icon="${starting ? "refresh" : "play"}">${starting ? "🔄" : "▶"}</span>`;
    btn.setAttribute("data-tooltip", bridgeBtnLabel);
    btn.setAttribute("aria-label", bridgeBtnLabel);
  });

  document.querySelectorAll(".bridge-port-label").forEach((lbl) => {
    lbl.classList.toggle("hidden", !springHosted);
  });

  const btnConnect = document.getElementById("btnConnectBroker");
  if (btnConnect) {
    const disableConnect = springHosted && !running;
    btnConnect.disabled = disableConnect;
    btnConnect.style.opacity = disableConnect ? "0.5" : "1";
    btnConnect.style.cursor = disableConnect ? "not-allowed" : "pointer";
    btnConnect.title = disableConnect
      ? "Start the MQTT Bridge before connecting"
      : "Save credentials to mqtt.conf and connect to MQTT broker";
  }

  if (running) {
    syncBridgePortInputs(state.bridgePort);
  }
}

async function refreshBridgeStatus(initPort = false) {
  if (!isSpringBootHosted()) {
    state.bridgeRunning = Boolean(state.bridgeAvailable);
    updateBridgeUI();
    return;
  }

  const prevRunning = state.bridgeRunning;
  try {
    const res = await fetch("/api/bridge/status", { cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      state.bridgeRunning = Boolean(data.running);
      state.bridgeAvailable = state.bridgeRunning;
      if (data.port) {
        state.bridgePort = Number(data.port) || 8765;
        if (initPort || state.bridgeRunning) {
          syncBridgePortInputs(state.bridgePort);
        }
      }
    }
  } catch (_) {}

  if (prevRunning && !state.bridgeRunning) {
    if (state.sseSource) {
      state.sseSource.close();
      state.sseSource = null;
    }
    if (state.conn.status !== "disconnected") {
      state.conn.status = "disconnected";
      state.conn.activeTransport = "";
    }
  }

  updateBridgeUI();
  updateTopbarStatusUI();
  if (prevRunning !== state.bridgeRunning) {
    updateConnectionModalUI();
    renderWorkspace();
  }
}

async function startBridgeFromMonitor(portInputId) {
  if (!isSpringBootHosted() || state.bridgeRunning || state.bridgeStarting) return;
  if (!(await ensureCertificatesPresentForMonitor())) return;
  const inp = document.getElementById(portInputId);
  const rawPort = inp ? inp.value : state.bridgePort;
  const port = parseInt(String(rawPort ?? "").trim(), 10);
  if (!port || port < 1000 || port > 65535) {
    showToast("Bridge port must be a number between 1000 and 65535");
    return;
  }

  state.bridgePort = port;
  syncBridgePortInputs(port);
  state.bridgeStarting = true;
  updateBridgeUI();

  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 5000);
  try {
    const res = await fetch("/api/bridge/start", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ port }),
      signal: controller.signal,
    });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      throw new Error(data.error || "Failed to start MQTT bridge");
    }
    state.bridgeRunning = Boolean(data.running);
    state.bridgeAvailable = state.bridgeRunning;
    state.bridgePort = Number(data.port) || port;
    syncBridgePortInputs(state.bridgePort);
    showToast(`MQTT Bridge activated on port ${state.bridgePort}`);
  } catch (err) {
    if (err.name === "AbortError") {
      showToast("Bridge start timed out");
    } else {
      showToast(err.message || "Failed to start MQTT bridge");
    }
  } finally {
    clearTimeout(timeoutId);
    state.bridgeStarting = false;
    updateBridgeUI();
    updateTopbarStatusUI();
    updateConnectionModalUI();
    renderWorkspace();
  }
}

async function initApp() {
  let scriptToParse = WORKING_FN_SCRIPT;
  try {
    const res = await fetch(`${API_BASE}/api/working-fn`, { cache: "no-store" });
    if (res.ok) {
      const data = await res.json();
      if (!isSpringBootHosted()) {
        state.bridgeAvailable = true;
        state.bridgeRunning = true;
      }
      if (data.defaultScript !== undefined) {
        state.defaultScript = data.defaultScript || "";
      }
      if (data.content && data.content.trim().length > 0) {
        scriptToParse = data.content;
        state.scriptSource = data.path || "AAU/script/working.fn";
      }
    }
  } catch (_) {
    state.bridgeAvailable = false;
    state.bridgeRunning = false;
  }

  loadScriptIntoState(scriptToParse, state.scriptSource);

  try {
    const cfgRes = await fetch(`${API_BASE}/api/config`, { cache: "no-store" });
    if (cfgRes.ok) {
      const cfgData = await cfgRes.json();
      if (!isSpringBootHosted()) {
        state.bridgeAvailable = true;
        state.bridgeRunning = true;
      }
      if (cfgData.config) {
        const c = cfgData.config;
        state.conn.configured = Boolean(c.configured);
        state.conn.ip = c.ip || state.conn.ip;
        state.conn.port = Number(c.port) || 8883;
        state.conn.username = c.username ?? state.conn.username;
        state.conn.password = c.password ?? state.conn.password;
        state.conn.caCertPath = c.ca_cert_path || state.conn.caCertPath;
        state.conn.brokerCertPath = c.broker_cert_path || state.conn.brokerCertPath;
        state.conn.subscribeAdmin = c.subscribe_admin !== false;
      }
    }
  } catch (_) {}

  await refreshBridgeStatus(true);
  await refreshMonitorStreamerStatus();
  if (isSpringBootHosted()) {
    setInterval(() => { if (!document.hidden) refreshBridgeStatus(false); }, 3000);
    setInterval(() => { if (!document.hidden) refreshMonitorStreamerStatus(); }, 4000);
  }
  window.addEventListener("pageshow", refreshMonitorStreamerStatus);

  bindEvents();
  updateBridgeUI();
  updateConnectionModalUI();
  renderAll();

  if (state.conn.configured && state.bridgeRunning) {
    document.getElementById("connModal").classList.add("hidden");
    showToast(`Loaded credentials from mqtt.conf — connecting to ${state.conn.ip}:${state.conn.port}...`);
    await connectToBroker(true);
  } else if (!state.conn.configured) {
    openConnectionModal();
  } else if (!state.bridgeRunning) {
    showToast("MQTT Bridge is not started. Start the bridge to connect to the MQTT server.");
  }
}

function getScriptShortName() {
  const src = String(state.scriptSource || "working.fn");
  const parts = src.split(/[\\/]/);
  return parts[parts.length - 1] || src;
}

function loadScriptIntoState(scriptText, sourceLabel) {
  state.scriptSource = sourceLabel;
  state.selectedView = "all";
  state.lastAdminQueryNode = null;
  state.topicStats = {};
  state.nodes = parseWorkingFn(scriptText);
  for (const n of state.nodes) {
    if (!state.topicStats[n.topic]) {
      state.topicStats[n.topic] = { count: 0, lastPayload: "—", lastTimestamp: "—" };
    }
  }
  if (!state.topicStats["admin"]) {
    state.topicStats["admin"] = { count: 0, lastPayload: "—", lastTimestamp: "—" };
  }
  const activeShortName = getScriptShortName();
  const activeBtnLbl = document.getElementById("activeScriptBtnLabel");
  if (activeBtnLbl) activeBtnLbl.textContent = activeShortName;
  const btnReload = document.getElementById("btnReloadWorkingFn");
  if (btnReload) {
    const reloadTip = `Reload active script (${activeShortName}) from AAU/script/`;
    btnReload.setAttribute("data-tooltip", reloadTip);
    btnReload.setAttribute("aria-label", reloadTip);
  }
  updateDefaultScriptButton();
}

function updateDefaultScriptButton() {
  const btn = document.getElementById("btnSetDefaultScript");
  const lbl = document.getElementById("setDefaultScriptBtnLabel");
  if (!btn || !lbl) return;
  const activeName = getScriptShortName();
  const isContainerScript = String(state.scriptSource || "").startsWith("AAU/script/");
  const isDefault = isContainerScript && state.defaultScript && state.defaultScript === activeName;
  lbl.textContent = isDefault ? "Default Script" : "Set Default";
  btn.classList.toggle("btn-default-active", isDefault);
  const tip = isDefault
    ? `Default Script: ${state.defaultScript} (AAU/script/default-script.conf)`
    : (state.defaultScript
      ? `Set "${activeName}" as Default Script (current default: ${state.defaultScript})`
      : "Set active container .fn script as default (AAU/script/default-script.conf)");
  btn.setAttribute("data-tooltip", tip);
  btn.setAttribute("aria-label", tip);
  btn.removeAttribute("title");
}

async function applyLoadedScript(scriptText, sourceLabel) {
  loadScriptIntoState(scriptText, sourceLabel);
  updateConnectionModalUI();
  renderAll();
  if (state.nodes.length === 0) {
    showToast(`No nodes found in ${getScriptShortName()}`);
    return;
  }
  if (state.conn.status === "connected" && state.bridgeAvailable) {
    const topics = state.nodes.map((n) => n.topic);
    const subRes = await fetch(`${API_BASE}/api/subscribe`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        topics,
        subscribeAdmin: state.conn.subscribeAdmin,
      }),
    });
    if (!subRes.ok) {
      await connectToBroker(true);
    }
  } else if (state.conn.configured && state.bridgeAvailable) {
    await connectToBroker(true);
  }
  showToast(`Loaded ${state.nodes.length} node topics from ${getScriptShortName()}`);
}

function processIncomingMqttMessage(topic, payload, direction = "in") {
  const nowStr = formatTime(new Date());
  if (!state.topicStats[topic]) {
    state.topicStats[topic] = { count: 0, lastPayload: "—", lastTimestamp: "—" };
  }
  state.topicStats[topic].count += 1;
  state.topicStats[topic].lastPayload = payload;
  state.topicStats[topic].lastTimestamp = nowStr;

  const targetNode = state.nodes.find((n) => n.topic === topic);
  const decodedSummaries = [];

  const cleanPayload = String(payload).trim();

  if (topic === "admin") {
    if (cleanPayload.startsWith("--response--")) {
      const inner = cleanPayload
        .replace(/^--response--/, "")
        .replace(/--end response--\s*$/, "")
        .trim();
      const activeNode =
        state.selectedView !== "all" ? state.nodes[state.selectedView] : state.lastAdminQueryNode;
      if (activeNode && inner.includes("$") && inner.includes("=")) {
        let updatedCount = 0;
        for (const rLine of inner.split(/\r?\n/)) {
          const l = rLine.trim().replace(/\s+/g, " ");
          const eq = l.indexOf("=");
          if (eq === -1) continue;
          const varMatch = l.slice(0, eq).match(/\$[a-zA-Z0-9_]+/);
          if (!varMatch) continue;
          const vName = varMatch[0];
          let vVal = l.slice(eq + 1).trim().replace(/^"|"$/g, "");
          if (vVal.toLowerCase() === "null") vVal = "";
          if (activeNode.varMap[vName]) {
            activeNode.varMap[vName].liveValue = vVal;
            activeNode.varMap[vName].updatedAt = nowStr;
            updatedCount++;
          }
          for (const s of activeNode.sensors) {
            if (s.readingsVar === vName) {
              s.liveValue = vVal;
              s.updatedAt = nowStr;
            }
          }
          for (const el of activeNode.elements) {
            if (el.forceVar === vName || el.valueVar === vName) {
              const fVal = activeNode.varMap[el.forceVar] ? String(activeNode.varMap[el.forceVar].liveValue) : "";
              const cVal = activeNode.varMap[el.valueVar] ? String(activeNode.varMap[el.valueVar].liveValue) : "0";
              el.liveValue = fVal !== "" ? fVal : cVal;
              el.updatedAt = nowStr;
            }
          }
        }
        if (updatedCount > 0) {
          decodedSummaries.push(`AAU Admin Response: synced ${updatedCount} variables for Node #${activeNode.index}`);
        } else {
          decodedSummaries.push(`AAU Admin Response: ${inner}`);
        }
      } else {
        decodedSummaries.push(`AAU Admin Response: ${inner}`);
      }
    } else if (cleanPayload.includes("readVariables(")) {
      const m = cleanPayload.match(/readVariables\s*\(\s*([0-9]+)\s*\)/);
      if (m) {
        const nIdx = parseInt(m[1], 10);
        state.lastAdminQueryNode = state.nodes.find((n) => n.index === nIdx) || null;
        decodedSummaries.push(`Admin Query → readVariables(${nIdx})`);
      }
    } else if (cleanPayload.includes("writeVar(")) {
      const m = cleanPayload.match(/writeVar\s*\(\s*([0-9]+)\s*,\s*(\$[a-zA-Z0-9_]+)\s*,\s*([^)]+)\)/);
      if (m) {
        const nIdx = parseInt(m[1], 10);
        const vName = m[2].trim();
        let vVal = m[3].trim().replace(/^"|"$/g, "");
        if (vVal.toLowerCase() === "null") vVal = "";
        const nodeObj = state.nodes.find((n) => n.index === nIdx);
        if (nodeObj && nodeObj.varMap[vName]) {
          nodeObj.varMap[vName].liveValue = vVal;
          nodeObj.varMap[vName].updatedAt = nowStr;
          for (const el of nodeObj.elements) {
            if (el.forceVar === vName || el.valueVar === vName) {
              const fVal = nodeObj.varMap[el.forceVar] ? String(nodeObj.varMap[el.forceVar].liveValue) : "";
              const cVal = nodeObj.varMap[el.valueVar] ? String(nodeObj.varMap[el.valueVar].liveValue) : "0";
              el.liveValue = fVal !== "" ? fVal : cVal;
              el.updatedAt = nowStr;
            }
          }
        }
        decodedSummaries.push(`Admin Command → Node #${nIdx}: set ${vName} = ${vVal}`);
      }
    }
  }

  const tokens = cleanPayload.split(/\s+/).filter(Boolean);
  let rdPos = 0;
  const tlOrder = [];

  for (const tok of tokens) {
    if (tok.startsWith("TL_")) {
      const firstU = tok.indexOf("_");
      const secondU = tok.indexOf("_", firstU + 1);
      if (secondU !== -1) {
        const reqNodeIdx = parseInt(tok.slice(firstU + 1, secondU), 10);
        const reqVarRaw = tok.slice(secondU + 1).replace(/^\$/, "");
        if (!isNaN(reqNodeIdx) && reqVarRaw) {
          tlOrder.push({ targetNodeIndex: reqNodeIdx, rawVarName: reqVarRaw });
          decodedSummaries.push(`Delegate Read Request → Node #${reqNodeIdx} $${reqVarRaw}`);
        }
      }
      continue;
    }

    if (tok.startsWith("RI_")) {
      const firstU = tok.indexOf("_");
      const secondU = tok.indexOf("_", firstU + 1);
      if (secondU !== -1) {
        const reqNodeIdx = parseInt(tok.slice(firstU + 1, secondU), 10);
        const rest = tok.slice(secondU + 1);
        let matchedDv = null;
        let writeVal = "";
        if (targetNode && targetNode.type === "DELEGATE" && Array.isArray(targetNode.writingVars)) {
          for (const wv of targetNode.writingVars) {
            if (wv.targetNodeIndex === reqNodeIdx && rest.startsWith(wv.rawVarName + "_")) {
              matchedDv = wv;
              writeVal = rest.slice(wv.rawVarName.length + 1);
              break;
            }
          }
        }
        if (!matchedDv) {
          const thirdU = rest.indexOf("_");
          if (thirdU !== -1) {
            const rawVar = rest.slice(0, thirdU).replace(/^\$/, "");
            writeVal = rest.slice(thirdU + 1);
            if (targetNode && targetNode.type === "DELEGATE" && Array.isArray(targetNode.delegateVars)) {
              matchedDv = targetNode.delegateVars.find(
                (dv) => dv.targetNodeIndex === reqNodeIdx && dv.rawVarName === rawVar
              );
            }
            const srcNode = state.nodes.find((n) => n.index === reqNodeIdx);
            if (srcNode && srcNode.varMap && srcNode.varMap[`$${rawVar}`]) {
              srcNode.varMap[`$${rawVar}`].liveValue = writeVal;
              srcNode.varMap[`$${rawVar}`].updatedAt = nowStr;
            }
            decodedSummaries.push(`Delegate Write (RI) → Node #${reqNodeIdx} $${rawVar} = ${writeVal}`);
          }
        } else {
          matchedDv.liveValue = writeVal;
          matchedDv.updatedAt = nowStr;
          const srcNode = state.nodes.find((n) => n.index === reqNodeIdx);
          if (srcNode && srcNode.varMap && srcNode.varMap[matchedDv.varName]) {
            srcNode.varMap[matchedDv.varName].liveValue = writeVal;
            srcNode.varMap[matchedDv.varName].updatedAt = nowStr;
          }
          decodedSummaries.push(`Delegate Write (RI) → Node #${reqNodeIdx} ${matchedDv.varName} = ${writeVal}`);
        }
      }
      continue;
    }

    if (tok.startsWith("RD_")) {
      const firstU = tok.indexOf("_");
      const secondU = tok.indexOf("_", firstU + 1);
      if (secondU !== -1) {
        const respNodeIdx = parseInt(tok.slice(firstU + 1, secondU), 10);
        const respVal = tok.slice(secondU + 1);
        let matchedDv = null;
        if (targetNode && targetNode.type === "DELEGATE" && Array.isArray(targetNode.delegateVars)) {
          const reqOrder = targetNode.lastDelegateRequestOrder;
          if (
            Array.isArray(reqOrder) &&
            rdPos < reqOrder.length &&
            reqOrder[rdPos].targetNodeIndex === respNodeIdx
          ) {
            const expectedVar = reqOrder[rdPos].rawVarName;
            matchedDv = targetNode.delegateVars.find(
              (dv) => dv.targetNodeIndex === respNodeIdx && dv.rawVarName === expectedVar
            );
          }
          if (!matchedDv) {
            if (
              rdPos < targetNode.delegateVars.length &&
              targetNode.delegateVars[rdPos].targetNodeIndex === respNodeIdx
            ) {
              matchedDv = targetNode.delegateVars[rdPos];
            } else {
              for (let i = rdPos; i < targetNode.delegateVars.length; i++) {
                if (targetNode.delegateVars[i].targetNodeIndex === respNodeIdx) {
                  matchedDv = targetNode.delegateVars[i];
                  rdPos = i;
                  break;
                }
              }
            }
          }
          rdPos++;
          if (matchedDv) {
            matchedDv.liveValue = respVal;
            matchedDv.updatedAt = nowStr;
            const srcNode = state.nodes.find((n) => n.index === respNodeIdx);
            if (srcNode && srcNode.varMap && srcNode.varMap[matchedDv.varName]) {
              srcNode.varMap[matchedDv.varName].liveValue = respVal;
              srcNode.varMap[matchedDv.varName].updatedAt = nowStr;
            }
          }
        }
        decodedSummaries.push(
          `Delegate Reading ← Node #${respNodeIdx}${matchedDv ? " " + matchedDv.varName : ""} = ${respVal}`
        );
      }
      continue;
    }

    const parts = tok.split("_").filter(Boolean);
    if (parts.length >= 3 && ["I", "Ci", "Cr", "Cq"].includes(parts[0])) {
      const cmd = parts[0];
      const nIdx = parseInt(parts[1], 10);
      const nodeObj = state.nodes.find((n) => n.index === nIdx) || targetNode;

      if (nodeObj && nodeObj.topic && nodeObj.topic !== topic) {
        if (!state.topicStats[nodeObj.topic]) {
          state.topicStats[nodeObj.topic] = { count: 0, lastPayload: "—", lastTimestamp: "—" };
        }
        state.topicStats[nodeObj.topic].count += 1;
        state.topicStats[nodeObj.topic].lastPayload = tok;
        state.topicStats[nodeObj.topic].lastTimestamp = nowStr;
      }

      if (cmd === "Cq") {
        decodedSummaries.push(`Node #${nIdx} Update Request (Cq)`);
        continue;
      }

      const kind = parts[2];
      const itemIdx = parseInt(parts[3], 10);
      const val = parts.slice(4).join("_");

      if (nodeObj) {
        if (kind === "SI") {
          const cleanSigVal = String(val ?? "").replace(/\s+/g, "").slice(0, 10);
          const sig = (nodeObj.signals || []).find((s) => s.index === itemIdx);
          if (sig) {
            sig.liveValue = cleanSigVal;
            sig.updatedAt = nowStr;
            if (nodeObj.varMap[sig.readingsVar]) {
              nodeObj.varMap[sig.readingsVar].liveValue = cleanSigVal;
              nodeObj.varMap[sig.readingsVar].updatedAt = nowStr;
            }
            decodedSummaries.push(`Signal "${sig.name}" (#${itemIdx}) = "${cleanSigVal}"`);
          } else {
            decodedSummaries.push(`Signal #${itemIdx} = "${cleanSigVal}"`);
          }
        } else if (kind === "S" || kind === "R") {
          const sen = nodeObj.sensors.find((s) => s.index === itemIdx);
          if (sen && val !== "") {
            sen.liveValue = val;
            sen.updatedAt = nowStr;
            if (nodeObj.varMap[sen.readingsVar]) {
              nodeObj.varMap[sen.readingsVar].liveValue = val;
              nodeObj.varMap[sen.readingsVar].updatedAt = nowStr;
            }
            decodedSummaries.push(`Sensor "${sen.name}" (#${itemIdx}) = ${val}`);
          } else if (sen) {
            decodedSummaries.push(`Poll Sensor "${sen.name}" (#${itemIdx})`);
          }
        } else if (kind === "C") {
          const sw = nodeObj.elements.find((e) => e.elType === "switch" && e.index === itemIdx);
          if (sw && val !== "") {
            sw.liveValue = val;
            sw.updatedAt = nowStr;
            const forceObj = sw.forceVar ? nodeObj.varMap[sw.forceVar] : null;
            const forceActive =
              forceObj &&
              String(forceObj.liveValue ?? "").trim() !== "" &&
              String(forceObj.liveValue ?? "").trim().toLowerCase() !== "null";
            if (!forceActive && nodeObj.varMap[sw.valueVar]) {
              nodeObj.varMap[sw.valueVar].liveValue = val;
              nodeObj.varMap[sw.valueVar].updatedAt = nowStr;
            }
            decodedSummaries.push(`Switch "${sw.name}" (#${itemIdx}) → ${val === "1" ? "ON (1)" : "OFF (0)"}`);
          }
        } else if (kind === "T") {
          const el = nodeObj.elements.find(
            (e) => (e.elType === "trigger" || e.elType === "list") && e.index === itemIdx
          );
          if (el && val !== "") {
            el.liveValue = val;
            el.updatedAt = nowStr;
            const forceObj = el.forceVar ? nodeObj.varMap[el.forceVar] : null;
            const forceActive =
              forceObj &&
              String(forceObj.liveValue ?? "").trim() !== "" &&
              String(forceObj.liveValue ?? "").trim().toLowerCase() !== "null";
            if (!forceActive && nodeObj.varMap[el.valueVar]) {
              nodeObj.varMap[el.valueVar].liveValue = val;
              nodeObj.varMap[el.valueVar].updatedAt = nowStr;
            }
            decodedSummaries.push(`${el.elType} "${el.name}" (#${itemIdx}) → ${val}`);
          }
        }
      }
    }
  }

  if (tlOrder.length > 0 && targetNode && targetNode.type === "DELEGATE") {
    targetNode.lastDelegateRequestOrder = tlOrder;
  }

  const msgRecord = {
    id: Date.now() + Math.random(),
    timestamp: nowStr,
    topic,
    nodeIndex: targetNode ? targetNode.index : null,
    nodeName: targetNode ? targetNode.name : topic === "admin" ? "AAU Admin" : "External",
    payload: cleanPayload,
    direction,
    decoded:
      decodedSummaries.join(" · ") ||
      (targetNode ? `Topic "${topic}" (Node #${targetNode.index})` : `Topic "${topic}"`),
  };

  state.messages.unshift(msgRecord);
  if (state.messages.length > 250) {
    state.messages.pop();
  }

  renderWorkspace(topic);
  renderStreamFilterOptions();
  renderStreamList();
  renderHeaderMapTab(topic);
}

async function connectToBroker(fromAutoConfig = false) {
  if (!fromAutoConfig) {
    readConnectionModalInputs();
  }
  const hasInlineCerts = Boolean(
    state.conn.caCertFileContent && state.conn.caCertFileContent.trim() &&
    state.conn.brokerCertFileContent && state.conn.brokerCertFileContent.trim()
  );
  if (!(await ensureCertificatesPresentForMonitor(hasInlineCerts))) {
    state.conn.status = "disconnected";
    updateTopbarStatusUI();
    return;
  }
  if (isSpringBootHosted() && !state.bridgeRunning) {
    state.conn.status = "disconnected";
    updateBridgeUI();
    updateTopbarStatusUI();
    showToast("MQTT Bridge is not started. Please start the bridge first.");
    return;
  }

  const topics = state.nodes.map((n) => n.topic);
  if (state.conn.subscribeAdmin && !topics.includes("admin")) {
    topics.push("admin");
  }

  state.conn.status = "connecting";
  updateTopbarStatusUI();

  try {
    const resp = await fetch(`${API_BASE}/api/connect`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        ip: state.conn.ip,
        port: Number(state.conn.port),
        username: state.conn.username,
        password: state.conn.password,
        caCertPath: state.conn.caCertPath,
        caCertContent: state.conn.caCertFileContent,
        caCertFileName: state.conn.caCertFileName,
        brokerCertPath: state.conn.brokerCertPath,
        brokerCertContent: state.conn.brokerCertFileContent,
        brokerCertFileName: state.conn.brokerCertFileName,
        subscribeAdmin: state.conn.subscribeAdmin,
        topics,
      }),
    });
    const resData = await resp.json();
    if (!resp.ok || !resData.ok) {
      throw new Error(resData.error || "Failed to connect to MQTT broker");
    }

    state.bridgeAvailable = true;
    state.conn.configured = true;
    if (resData.caCertPath) state.conn.caCertPath = resData.caCertPath;
    if (resData.brokerCertPath) state.conn.brokerCertPath = resData.brokerCertPath;

    state.conn.status = "connected";
    state.conn.activeTransport = "TLS TCP (paho-mqtt)";
    startSseStream();
    document.getElementById("connModal").classList.add("hidden");
    showToast(`Connected to ${state.conn.ip}:${state.conn.port} (saved to mqtt.conf)`);
    renderAll();
  } catch (err) {
    state.conn.status = "disconnected";
    updateTopbarStatusUI();
    showToast(`MQTT Connection Failed: ${err.message}`);
    openConnectionModal();
  }
}

function startSseStream() {
  if (state.sseSource) {
    state.sseSource.close();
  }
  const es = new EventSource(`${API_BASE}/api/stream`);
  es.onmessage = (ev) => {
    try {
      const data = JSON.parse(ev.data);
      if (data.type === "mqtt_message") {
        processIncomingMqttMessage(data.topic, data.payload, data.direction || "in");
      } else if (data.type === "status") {
        state.conn.status = data.connected ? "connected" : "disconnected";
        updateTopbarStatusUI();
        renderWorkspace();
      }
    } catch (_) {}
  };
  state.sseSource = es;
}

async function disconnectBroker() {
  if (state.sseSource) {
    state.sseSource.close();
    state.sseSource = null;
  }
  try {
    await fetch(`${API_BASE}/api/disconnect`, { method: "POST" });
  } catch (_) {}
  state.conn.status = "disconnected";
  state.conn.activeTransport = "";
  updateTopbarStatusUI();
  updateConnectionModalUI();
  renderAll();
  showToast("MQTT connection closed");
}

async function publishMessage(topic, payload) {
  if (!topic || !payload) return;
  if (state.conn.status !== "connected") {
    showToast("Not connected to MQTT broker. Connect first to send messages.");
    return;
  }
  try {
    const res = await fetch(`${API_BASE}/api/publish`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ topic, payload }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      showToast(`Publish failed: ${data.error || "Unknown error"}`);
      return;
    }
    showToast(`Published to "${topic}"`);
  } catch (e) {
    showToast(`Publish error: ${e.message}`);
  }
}

async function sendNodeSignal(nodeIndex, sigIndex) {
  const node = state.nodes.find((n) => n.index === Number(nodeIndex));
  if (!node) return;
  const inp = document.getElementById(`sigInput_${nodeIndex}_${sigIndex}`);
  const rawVal = inp ? String(inp.value ?? "").trim() : "";
  if (!rawVal) {
    showToast("Signal message cannot be empty");
    return;
  }
  if (/\s/.test(rawVal) || rawVal.length > 10) {
    showToast("Signal message must contain no spaces and be at most 10 characters");
    return;
  }
  const payload = `Ci_${node.index}_SI_${sigIndex}_${rawVal}`;
  await publishMessage(node.topic, payload);
}

function renderAll() {
  const activeEl = document.activeElement;
  const activeId = activeEl && activeEl.id && activeEl.id.startsWith("delegateWriteInput_") ? activeEl.id : null;
  const selStart = activeId ? activeEl.selectionStart : null;
  const selEnd = activeId ? activeEl.selectionEnd : null;

  updateTopbarStatusUI();
  updateStreamPanelVisibility();
  renderWorkspace();
  renderStreamFilterOptions();
  renderStreamList();
  renderHeaderMapTab();

  if (activeId) {
    const restored = document.getElementById(activeId);
    if (restored) {
      restored.focus();
      if (selStart !== null && selEnd !== null && typeof restored.setSelectionRange === "function") {
        try {
          restored.setSelectionRange(selStart, selEnd);
        } catch (_) {}
      }
    }
  }
}

function updateStreamPanelVisibility() {
  const layout = document.getElementById("studioLayout");
  const panel = document.getElementById("streamPanel");
  const chk = document.getElementById("chkToggleStream");
  if (!layout || !panel || !chk) return;
  const show = Boolean(chk.checked);
  layout.classList.toggle("show-stream", show);
  panel.classList.toggle("hidden", !show);
}

function updateTopbarStatusUI() {
  const dot = document.getElementById("connStatusDot");
  const label = document.getElementById("connBrokerLabel");
  const badge = document.getElementById("connStateBadge");
  const btnDisc = document.getElementById("btnDisconnectBroker");

  const hostStr = `${state.conn.ip}:${state.conn.port}`;

  if (state.conn.status === "connected") {
    dot.className = "status-dot connected";
    label.textContent = `${state.conn.username ? state.conn.username + "@" : ""}${hostStr}`;
    badge.className = "validation-pill valid";
    badge.textContent = "✓ Connected (TLS)";
    btnDisc.classList.remove("hidden");
  } else if (state.conn.status === "connecting") {
    dot.className = "status-dot connecting";
    label.textContent = `Connecting to ${hostStr}...`;
    badge.className = "validation-pill warn";
    badge.textContent = "Connecting…";
    btnDisc.classList.remove("hidden");
  } else {
    dot.className = "status-dot disconnected";
    label.textContent = `${hostStr} (${state.conn.username || "no-user"})`;
    badge.className = "validation-pill error";
    badge.textContent = isSpringBootHosted() && !state.bridgeRunning ? "Bridge Not Started" : "Disconnected";
    btnDisc.classList.add("hidden");
  }
}

function renderWorkspace(pulseTopic = null) {
  const ws = document.getElementById("monitorWorkspace");

  if (state.selectedView === "all") {
    renderAllTopicsOverview(ws, pulseTopic);
  } else {
    const node = state.nodes[state.selectedView];
    if (!node) {
      state.selectedView = "all";
      renderAllTopicsOverview(ws, pulseTopic);
      return;
    }
    renderSingleNodeMonitor(ws, node, pulseTopic);
  }
}

function buildNodeLiveChipsHtml(n) {
  if (n.type === "DELEGATE") {
    return (n.delegateVars || [])
      .slice(0, 4)
      .map(
        (dv) =>
          `<span class="node-live-chip">${escapeHtml(dv.ref)}${dv.writable ? " ✎" : ""}: <strong>${escapeHtml(dv.liveValue)}</strong></span>`
      )
      .join("");
  }
  const sensorChips = n.sensors
    .slice(0, 3)
    .map(
      (s) =>
        `<span class="node-live-chip">${escapeHtml(s.name)}: <strong>${escapeHtml(s.liveValue)}</strong></span>`
    )
    .join("");
  const elementChips = n.elements
    .slice(0, 2)
    .map((el) => {
      const isSwitch = el.elType === "switch";
      const disp = isSwitch ? (el.liveValue === "1" ? "ON" : "OFF") : el.liveValue;
      return `<span class="node-live-chip">${escapeHtml(el.name)}: <strong>${escapeHtml(disp)}</strong></span>`;
    })
    .join("");
  return sensorChips + elementChips;
}

function triggerPillPulse(pillEl) {
  if (!pillEl) return;
  pillEl.classList.remove("pulse-update");
  void pillEl.offsetWidth;
  pillEl.classList.add("pulse-update");
}

function renderAllTopicsOverview(ws, pulseTopic = null) {
  const existingGrid = ws.querySelector(".nodes-dashboard-grid");
  if (
    pulseTopic !== null &&
    existingGrid &&
    existingGrid.querySelectorAll(".node-dashboard-btn").length === state.nodes.length
  ) {
    const pktValEl = ws.querySelector("#overviewReceivedPacketsVal");
    if (pktValEl) pktValEl.textContent = String(state.messages.length);

    state.nodes.forEach((n, idx) => {
      const btn = existingGrid.querySelector(`.node-dashboard-btn[data-node-idx="${idx}"]`);
      if (!btn) return;
      const st = state.topicStats[n.topic] || { count: 0, lastTimestamp: "—" };
      const msgPill = btn.querySelector(".msg-count-pill");
      if (msgPill) {
        msgPill.textContent = `${st.count} msg${st.count === 1 ? "" : "s"}`;
        msgPill.classList.toggle("has-msgs", st.count > 0);
        if (pulseTopic === n.topic) {
          triggerPillPulse(msgPill);
        }
      }
      const livePillsWrap = btn.querySelector(".node-btn-live-pills");
      if (livePillsWrap) {
        const nextChipsHtml = buildNodeLiveChipsHtml(n);
        if (livePillsWrap.innerHTML !== nextChipsHtml) {
          livePillsWrap.innerHTML = nextChipsHtml;
        }
      }
      const updatedEl = btn.querySelector(".node-btn-updated-time");
      if (updatedEl) {
        updatedEl.textContent = `⏱ Updated: ${st.lastTimestamp}`;
      }
    });
    return;
  }

  const caCertShort = state.conn.caCertFileName
    ? `${state.conn.caCertFileName} (uploaded)`
    : state.conn.caCertPath.split("/").pop() || "ca.crt";
  const brokerCertShort = state.conn.brokerCertFileName
    ? `${state.conn.brokerCertFileName} (uploaded)`
    : state.conn.brokerCertPath.split("/").pop() || "broker.crt";

  ws.innerHTML = `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">MQTT Broker</span>
          <span class="card-title">${escapeHtml(state.conn.ip)}:${escapeHtml(state.conn.port)}</span>
          <span class="card-subtitle">User: <code>${escapeHtml(state.conn.username || "none")}</code> · CA: <code>${escapeHtml(caCertShort)}</code> · Broker Cert: <code>${escapeHtml(brokerCertShort)}</code></span>
        </div>
        <div style="display:flex;gap:8px;">
          <button type="button" class="btn btn-sm btn-secondary btn-icon-action" onclick="openConnectionModal()" data-tooltip="Edit Broker Credentials (mqtt.conf)" aria-label="Edit Broker Credentials (mqtt.conf)"><span data-fn-icon="settings">⚙</span></button>
          ${
            state.conn.status === "connected" || state.conn.status === "connecting"
              ? `<button type="button" class="btn btn-sm btn-danger btn-icon-action" onclick="disconnectBroker()" data-tooltip="Cancel / Disconnect Broker" aria-label="Cancel / Disconnect Broker"><span data-fn-icon="disconnect">⏹</span></button>`
              : `<button type="button" class="btn btn-sm btn-primary btn-icon-action" onclick="connectToBroker(false)" data-tooltip="${
                  isSpringBootHosted() && !state.bridgeRunning
                    ? "Start the MQTT Bridge first"
                    : "Connect to MQTT Broker Now"
                }" aria-label="Connect to MQTT Broker Now" ${
                  isSpringBootHosted() && !state.bridgeRunning
                    ? 'disabled style="opacity:0.5;cursor:not-allowed;"'
                    : ""
                }><span data-fn-icon="plug">🔌</span></button>`
          }
        </div>
      </div>
      <div class="card-body">
        <div class="telemetry-grid">
          <div class="telemetry-box">
            <div class="telemetry-box-top">
              <span class="telemetry-name">Parsed Nodes</span>
              <span class="subcard-badge badge-sensor">${escapeHtml(getScriptShortName())}</span>
            </div>
            <div class="telemetry-value">${state.nodes.length}</div>
            <div class="telemetry-meta">
              <span>From <code>${escapeHtml(state.scriptSource)}</code></span>
            </div>
          </div>
          <div class="telemetry-box">
            <div class="telemetry-box-top">
              <span class="telemetry-name">MQTT Topics</span>
              <span class="subcard-badge badge-switch">Subscribed</span>
            </div>
            <div class="telemetry-value">${state.nodes.length + (state.conn.subscribeAdmin ? 1 : 0)}</div>
            <div class="telemetry-meta">
              <span>${state.nodes.length} node topics ${state.conn.subscribeAdmin ? "+ admin" : ""}</span>
            </div>
          </div>
          <div class="telemetry-box">
            <div class="telemetry-box-top">
              <span class="telemetry-name">Received Packets</span>
              <span class="subcard-badge badge-list">Real-Time</span>
            </div>
            <div class="telemetry-value" id="overviewReceivedPacketsVal">${state.messages.length}</div>
            <div class="telemetry-meta">
              <span>${escapeHtml(
                state.conn.activeTransport ||
                  (isSpringBootHosted() && !state.bridgeRunning ? "Bridge Not Started" : "Disconnected")
              )}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">Dashboard</span>
          <span class="card-title">Forge Nodes Telemetry Dashboard (${state.nodes.length})</span>
          <span class="card-subtitle">Click any node button to open its live controls, sensors, switches, and variables</span>
        </div>
      </div>
      <div class="card-body">
        <div class="nodes-dashboard-grid">
          ${state.nodes
            .map((n, idx) => {
              const st = state.topicStats[n.topic] || { count: 0, lastTimestamp: "—" };
              const isPulse = pulseTopic && pulseTopic === n.topic;
              const chipsHtml = buildNodeLiveChipsHtml(n);

              return `
                <button type="button" class="node-dashboard-btn" data-node-idx="${idx}" onclick="selectNodeIndex(${idx})">
                  <div class="node-btn-header">
                    <div class="node-btn-title-wrap">
                      <div class="node-btn-id-row">
                        <span class="node-btn-idx">Node #${escapeHtml(n.index)}</span>
                        <span class="role-badge role-${escapeHtml(n.type)}">${escapeHtml(n.type)}</span>
                      </div>
                      <div class="node-btn-name">${escapeHtml(n.name)}</div>
                    </div>
                    <span class="msg-count-pill ${st.count > 0 ? "has-msgs" : ""} ${isPulse ? "pulse-update" : ""}">${st.count} msg${st.count === 1 ? "" : "s"}</span>
                  </div>

                  <div class="node-btn-topic-row">
                    <span class="topic-pill">📡 ${escapeHtml(n.topic)}</span>
                  </div>

                  ${
                    n.type === "DELEGATE"
                      ? `
                  <div class="node-btn-metrics">
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:#e3b341;">${escapeHtml(n.epoh || 3)}s</span>
                      <span class="node-btn-metric-lbl">Epoh</span>
                    </div>
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:var(--cyan);">${(n.readingVars || []).length}</span>
                      <span class="node-btn-metric-lbl">Reading</span>
                    </div>
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:var(--purple);">${(n.writingVars || []).length}</span>
                      <span class="node-btn-metric-lbl">Writing</span>
                    </div>
                  </div>
                  `
                      : `
                  <div class="node-btn-metrics">
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:var(--cyan);">${n.sensors.length}</span>
                      <span class="node-btn-metric-lbl">Sensors</span>
                    </div>
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:var(--success);">${n.elements.length}</span>
                      <span class="node-btn-metric-lbl">Elements</span>
                    </div>
                    <div class="node-btn-metric">
                      <span class="node-btn-metric-val" style="color:var(--purple);">${n.variables.length}</span>
                      <span class="node-btn-metric-lbl">Variables</span>
                    </div>
                  </div>
                  `
                  }

                  ${
                    chipsHtml
                      ? `<div class="node-btn-live-pills">${chipsHtml}</div>`
                      : ""
                  }

                  <div class="node-btn-footer">
                    <span class="node-btn-updated-time">⏱ Updated: ${escapeHtml(st.lastTimestamp)}</span>
                    <span style="color:var(--primary);font-weight:600;">Open Node →</span>
                  </div>
                </button>
              `;
            })
            .join("")}
        </div>
      </div>
    </div>
  `;
}

function renderSingleNodeMonitor(ws, node, pulseTopic = null) {
  const st = state.topicStats[node.topic] || { count: 0, lastTimestamp: "—" };
  const isPulse = pulseTopic && pulseTopic === node.topic;

  if (node.type === "DELEGATE") {
    const dVars = node.delegateVars || [];
    const rVars = node.readingVars || [];
    const wVars = node.writingVars || [];
    const reqPayload = dVars.map((dv) => `TL_${dv.targetNodeIndex}_${dv.rawVarName}`).join(" ");
    ws.innerHTML = `
      <div class="card">
        <div class="card-header">
          <div class="card-title-group">
            <button type="button" class="btn btn-xs btn-secondary btn-icon-action" onclick="selectAllTopicsView()" data-tooltip="Back to All Nodes Dashboard" aria-label="Back to All Nodes Dashboard"><span data-fn-icon="back">←</span><span data-fn-icon="home">🏠</span></button>
            <span class="card-tag">Node #${escapeHtml(node.index)}</span>
            <span class="card-title">${escapeHtml(node.name)}</span>
            <span class="topic-pill">📡 Topic: ${escapeHtml(node.topic)}</span>
            <span class="role-badge role-DELEGATE">DELEGATE</span>
            <span class="node-idx-badge">⏱ epoh = ${escapeHtml(node.epoh || 3)}s</span>
          </div>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
            <span class="msg-count-pill ${st.count > 0 ? "has-msgs" : ""} ${isPulse ? "pulse-update" : ""}">${st.count} MQTT packets</span>
            <span style="font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">Updated: ${escapeHtml(st.lastTimestamp)}</span>
            <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="pollDelegateNode(${node.index})" data-tooltip="Poll Delegate Readings Now (TL_)" aria-label="Poll Delegate Readings Now (TL_)" ${dVars.length === 0 ? "disabled" : ""}>
              <span data-fn-icon="signal">📡</span>
            </button>
          </div>
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <div class="card-title-group">
            <span class="card-tag">&lt;reading&gt;</span>
            <span class="card-title">Delegate Reading Variables (${rVars.length})</span>
            <span class="card-subtitle">Polled every ${escapeHtml(node.epoh || 3)}s via <code>TL_&lt;node&gt;_&lt;var&gt;</code> · AAU replies with <code>RD_&lt;node&gt;_&lt;value&gt;</code></span>
          </div>
        </div>
        <div class="card-body">
          ${
            rVars.length === 0
              ? `<div class="empty-state">No variables defined in <code>&lt;reading&gt;</code> for DELEGATE Node #${node.index}</div>`
              : `<div class="telemetry-grid">
                  ${rVars
                    .map(
                      (rv) => `
                    <div class="telemetry-box">
                      <div class="telemetry-box-top">
                        <span class="telemetry-name">${escapeHtml(rv.ref)}</span>
                        <span class="subcard-badge badge-sensor">Node #${escapeHtml(rv.targetNodeIndex)} · ${escapeHtml(rv.type)}</span>
                      </div>
                      <div class="telemetry-value" style="color:var(--success);">${escapeHtml(rv.liveValue)}</div>
                      <div class="telemetry-meta">
                        <span>${escapeHtml(rv.targetNodeName)} (<code>${escapeHtml(rv.varName)}</code>)</span>
                        <span>${rv.updatedAt ? "⏱ " + escapeHtml(rv.updatedAt) : "initial"}</span>
                      </div>
                    </div>
                  `
                    )
                    .join("")}
                </div>`
          }
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <div class="card-title-group">
            <span class="card-tag">&lt;writing&gt;</span>
            <span class="card-title">Delegate Writing Controls (${wVars.length})</span>
            <span class="card-subtitle">Polled every ${escapeHtml(node.epoh || 3)}s via <code>TL_</code> and updated immediately via <code>RI_&lt;node&gt;_&lt;var&gt;_&lt;value&gt;</code> with data type enforcement</span>
          </div>
        </div>
        <div class="card-body">
          ${
            wVars.length === 0
              ? `<div class="empty-state">No writable variables defined in <code>&lt;writing&gt;</code> for DELEGATE Node #${node.index}</div>`
              : `<div class="telemetry-grid">
                  ${wVars
                    .map(
                      (wv, wIdx) => `
                    <div class="telemetry-box">
                      <div class="telemetry-box-top">
                        <span class="telemetry-name">${escapeHtml(wv.declaredType || wv.type)} <code>${escapeHtml(wv.ref)}</code></span>
                        <span class="subcard-badge badge-switch">Node #${escapeHtml(wv.targetNodeIndex)} · writable</span>
                      </div>
                      <div class="telemetry-value" style="color:var(--purple);">${escapeHtml(wv.liveValue)}</div>
                      <div class="telemetry-meta" style="flex-direction:column;align-items:stretch;gap:6px;">
                        <div style="display:flex;justify-content:space-between;font-size:11px;">
                          <span>${escapeHtml(wv.targetNodeName)} (<code>${escapeHtml(wv.varName)}</code>)</span>
                        </div>
                        <div style="display:flex;gap:6px;align-items:center;">
                          <input type="text" class="input input-sm input-mono" id="delegateWriteInput_${node.index}_${wIdx}" value="${escapeHtml((window._delegateWriteDrafts || {})[`${node.index}_${wIdx}`] ?? "")}" oninput="window._delegateWriteDrafts = window._delegateWriteDrafts || {}; window._delegateWriteDrafts['${node.index}_${wIdx}'] = this.value;" placeholder="New ${escapeHtml(wv.declaredType || wv.type)} value" style="padding:3px 6px;font-size:11px;" />
                          <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="sendDelegateWrite(${node.index}, ${wIdx})" data-tooltip="Write Delegate Variable (RI_)" aria-label="Write Delegate Variable (RI_)">
                            <span data-fn-icon="send">⬆</span>
                          </button>
                        </div>
                      </div>
                    </div>
                  `
                    )
                    .join("")}
                </div>`
          }
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <div class="card-title-group">
            <span class="card-tag">DELEGATE STATE</span>
            <span class="card-title">All Polled Delegate Variables (${dVars.length})</span>
          </div>
        </div>
        <div class="card-body" style="padding: 8px 14px;">
          <table class="items-table">
            <thead>
              <tr>
                <th>Reference</th>
                <th>Permission</th>
                <th>Source Node</th>
                <th>Variable</th>
                <th>Type</th>
                <th>Protocol Tokens</th>
                <th>Held Value (<code>RD_</code>)</th>
                <th>Last Updated</th>
              </tr>
            </thead>
            <tbody>
              ${dVars
                .map(
                  (dv) => `
                <tr>
                  <td style="font-family:var(--font-mono);font-weight:700;color:var(--primary);">${escapeHtml(dv.ref)}</td>
                  <td><span class="node-idx-badge">${dv.inReading && dv.writable ? "read + write" : dv.writable ? "write (+read)" : "read-only"}</span></td>
                  <td><span class="node-idx-badge">#${escapeHtml(dv.targetNodeIndex)}</span> ${escapeHtml(dv.targetNodeName)}</td>
                  <td style="font-family:var(--font-mono);">${escapeHtml(dv.varName)}</td>
                  <td style="font-family:var(--font-mono);">${escapeHtml(dv.declaredType || dv.type)}</td>
                  <td style="font-family:var(--font-mono);color:var(--text-muted);">
                    <code>TL_${escapeHtml(dv.targetNodeIndex)}_${escapeHtml(dv.rawVarName)}</code>${dv.writable ? ` · <code>RI_${escapeHtml(dv.targetNodeIndex)}_${escapeHtml(dv.rawVarName)}_&lt;val&gt;</code>` : ""}
                  </td>
                  <td style="font-family:var(--font-mono);font-weight:700;color:var(--success);">${escapeHtml(dv.liveValue)}</td>
                  <td style="font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">${escapeHtml(dv.updatedAt || "—")}</td>
                </tr>
              `
                )
                .join("")}
            </tbody>
          </table>
        </div>
      </div>
    `;
    return;
  }

  ws.innerHTML = `
    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <button type="button" class="btn btn-xs btn-secondary btn-icon-action" onclick="selectAllTopicsView()" data-tooltip="Back to All Nodes Dashboard" aria-label="Back to All Nodes Dashboard"><span data-fn-icon="back">←</span><span data-fn-icon="home">🏠</span></button>
          <span class="card-tag">Node #${escapeHtml(node.index)}</span>
          <span class="card-title">${escapeHtml(node.name)}</span>
          <span class="topic-pill">📡 Topic: ${escapeHtml(node.topic)}</span>
          <span class="role-badge role-${escapeHtml(node.type)}">${escapeHtml(node.type)}</span>
        </div>
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="msg-count-pill ${st.count > 0 ? "has-msgs" : ""} ${isPulse ? "pulse-update" : ""}">${st.count} MQTT packets</span>
          <span style="font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">Updated: ${escapeHtml(st.lastTimestamp)}</span>
          <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="requestNodeSensors(${node.index})" data-tooltip="Read Node Variables via Admin" aria-label="Read Node Variables via Admin">
            <span data-fn-icon="refresh">🔄</span>
          </button>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;sensors&gt;</span>
          <span class="card-title">Real-Time Sensor Readings (${node.sensors.length})</span>
          <span class="card-subtitle">Updated live from topic <code>${escapeHtml(node.topic)}</code></span>
        </div>
      </div>
      <div class="card-body">
        ${
          node.sensors.length === 0
            ? `<div class="empty-state">No sensors defined for Node #${node.index}</div>`
            : `<div class="telemetry-grid">
                ${node.sensors
                  .map(
                    (s) => `
                  <div class="telemetry-box">
                    <div class="telemetry-box-top">
                      <span class="telemetry-name">${escapeHtml(s.name)}</span>
                      <span class="subcard-badge badge-sensor">sensor #${s.index}</span>
                    </div>
                    <div class="telemetry-value">${escapeHtml(s.liveValue)}</div>
                    <div class="telemetry-meta">
                      <span>var: <code>${escapeHtml(s.readingsVar)}</code></span>
                      <span>${s.updatedAt ? "⏱ " + escapeHtml(s.updatedAt) : "initial"}</span>
                    </div>
                  </div>
                `
                  )
                  .join("")}
              </div>`
        }
        ${
          Array.isArray(node.signals) && node.signals.length > 0
            ? `
          <div style="margin-top:14px;padding-top:12px;border-top:1px dashed var(--border);">
            <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:8px;">
              Node Signals (${node.signals.length}) — Transmitted Node → AAU via <code>Ci_${escapeHtml(node.index)}_SI_&lt;idx&gt;_&lt;message&gt;</code> (≤10 chars, no spaces)
            </div>
            <div class="telemetry-grid">
              ${node.signals
                .map(
                  (sig) => `
                <div class="telemetry-box">
                  <div class="telemetry-box-top">
                    <span class="telemetry-name">${escapeHtml(sig.name)}</span>
                    <span class="subcard-badge badge-list">signal #${sig.index}</span>
                  </div>
                  <div class="telemetry-value" style="color:var(--warning);">${escapeHtml(sig.liveValue === "" ? '""' : sig.liveValue)}</div>
                  <div class="telemetry-meta" style="flex-direction:column;align-items:stretch;gap:6px;">
                    <div style="display:flex;justify-content:space-between;font-size:11px;">
                      <span>var: <code>${escapeHtml(sig.readingsVar)}</code></span>
                      <span>${sig.updatedAt ? "⏱ " + escapeHtml(sig.updatedAt) : "initial"}</span>
                    </div>
                    <div style="display:flex;gap:6px;align-items:center;">
                      <input type="text" maxlength="10" class="input input-sm input-mono" id="sigInput_${node.index}_${sig.index}" value="${escapeHtml(sig.liveValue)}" placeholder="≤10 chars, no spaces" style="padding:3px 6px;font-size:11px;" />
                      <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="sendNodeSignal(${node.index}, ${sig.index})" data-tooltip="Send Signal (Ci_)" aria-label="Send Signal (Ci_)">
                        <span data-fn-icon="signal">📡</span>
                      </button>
                    </div>
                  </div>
                </div>
              `
                )
                .join("")}
            </div>
          </div>
        `
            : ""
        }
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;elements&gt;</span>
          <span class="card-title">Interactive Elements &amp; Force Override Controls (${node.elements.length})</span>
          <span class="card-subtitle">Commands are published to <code>admin</code> topic using each element's force variable</span>
        </div>
      </div>
      <div class="card-body">
        ${
          node.elements.length === 0
            ? `<div class="empty-state">No elements defined for Node #${node.index}</div>`
            : `<div class="telemetry-grid">
                ${node.elements
                  .map((el) => {
                    const isSwitch = el.elType === "switch";
                    const ctrlVal = node.varMap[el.valueVar] ? String(node.varMap[el.valueVar].liveValue) : "0";
                    const forceVal = node.varMap[el.forceVar] ? String(node.varMap[el.forceVar].liveValue) : "";
                    const effectiveVal = forceVal !== "" ? forceVal : ctrlVal;
                    const nextSwitchVal = effectiveVal === "1" ? "0" : "1";
                    const adminCmd = `writeVar(${node.index}, ${el.forceVar}, ${isSwitch ? nextSwitchVal : effectiveVal})`;
                    return `
                    <div class="telemetry-box">
                      <div class="telemetry-box-top">
                        <span class="telemetry-name">${escapeHtml(el.name)}</span>
                        <span class="subcard-badge badge-${escapeHtml(el.elType)}">${escapeHtml(el.elType)} #${el.index}</span>
                      </div>
                      <div class="telemetry-value" style="color:${isSwitch ? (effectiveVal === "1" ? "var(--success)" : "var(--text-muted)") : "var(--purple)"}">
                        ${isSwitch ? (effectiveVal === "1" ? "ON (1)" : "OFF (0)") : escapeHtml(effectiveVal)}
                      </div>
                      <div class="telemetry-meta" style="flex-direction:column;align-items:stretch;gap:6px;">
                        <div style="display:flex;justify-content:space-between;font-size:11px;">
                          <span>control: <code>${escapeHtml(el.valueVar)}</code> = <strong>${escapeHtml(ctrlVal)}</strong></span>
                          <span>force: <code>${escapeHtml(el.forceVar)}</code> = <strong style="color:var(--warning)">${escapeHtml(forceVal === "" ? '""' : forceVal)}</strong></span>
                        </div>
                        ${
                          isSwitch
                            ? `<div style="display:flex;gap:6px;justify-content:space-between;align-items:center;flex-wrap:wrap;">
                                <span style="font-size:10px;color:var(--text-dim);">→ admin: <code>${escapeHtml(adminCmd)}</code></span>
                                <div style="display:flex;gap:4px;">
                                  <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="toggleSwitchForce(${node.index}, '${escapeHtml(el.forceVar)}', '${escapeHtml(nextSwitchVal)}')" data-tooltip="Force ${nextSwitchVal === "1" ? "ON (1)" : "OFF (0)"} via admin" aria-label="Force ${nextSwitchVal === "1" ? "ON (1)" : "OFF (0)"}">
                                    <span data-fn-icon="bolt">⚡</span>
                                  </button>
                                  <button type="button" class="btn btn-xs btn-secondary btn-icon-action" data-tooltip="Auto / Release force override: writeVar(${node.index}, ${escapeHtml(el.forceVar)}, null)" aria-label="Release force override" onclick="toggleSwitchForce(${node.index}, '${escapeHtml(el.forceVar)}', 'null')">
                                    <span data-fn-icon="restore">♻️</span>
                                  </button>
                                </div>
                              </div>`
                            : `<div style="display:flex;gap:6px;align-items:center;">
                                <input type="text" class="input input-sm input-mono" id="forceInput_${node.index}_${el.elType}_${el.index}" value="${escapeHtml(effectiveVal)}" placeholder="Force value" style="padding:3px 6px;font-size:11px;" />
                                <button type="button" class="btn btn-xs btn-primary btn-icon-action" onclick="sendElementForce(${node.index}, '${escapeHtml(el.forceVar)}', 'forceInput_${node.index}_${el.elType}_${el.index}')" data-tooltip="Apply Force Value via admin" aria-label="Apply Force Value">
                                  <span data-fn-icon="bolt">⚡</span>
                                </button>
                                <button type="button" class="btn btn-xs btn-secondary btn-icon-action" data-tooltip="Auto / Release force override: writeVar(${node.index}, ${escapeHtml(el.forceVar)}, null)" aria-label="Release force override" onclick="toggleSwitchForce(${node.index}, '${escapeHtml(el.forceVar)}', 'null')">
                                  <span data-fn-icon="restore">♻️</span>
                                </button>
                              </div>`
                        }
                      </div>
                    </div>
                  `;
                  })
                  .join("")}
              </div>`
        }
      </div>
    </div>

    <div class="card">
      <div class="card-header">
        <div class="card-title-group">
          <span class="card-tag">&lt;variables&gt;</span>
          <span class="card-title">Node Variables (${node.variables.length})</span>
        </div>
      </div>
      <div class="card-body" style="padding: 8px 14px;">
        <table class="items-table">
          <thead>
            <tr>
              <th>Variable</th>
              <th>Scope</th>
              <th>Type</th>
              <th>Initial Value (${escapeHtml(getScriptShortName())})</th>
              <th>Live MQTT Value</th>
              <th>Last Updated</th>
            </tr>
          </thead>
          <tbody>
            ${node.variables
              .map(
                (v) => `
              <tr>
                <td style="font-family:var(--font-mono);font-weight:600;color:var(--primary);">${escapeHtml(v.name)}</td>
                <td><span class="node-idx-badge">${v.isGlobal ? "global" : "local"}</span></td>
                <td style="font-family:var(--font-mono);">${escapeHtml(v.type)}</td>
                <td style="font-family:var(--font-mono);color:var(--text-muted);">${escapeHtml(v.initialValue)}</td>
                <td style="font-family:var(--font-mono);font-weight:700;color:var(--success);">${escapeHtml(v.liveValue)}</td>
                <td style="font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">${escapeHtml(v.updatedAt || "—")}</td>
              </tr>
            `
              )
              .join("")}
          </tbody>
        </table>
      </div>
    </div>
  `;
}

function renderStreamFilterOptions() {
  const sel = document.getElementById("streamTopicFilter");
  const pubSel = document.getElementById("pubTopicSelect");
  const currentFilter = state.streamTopicFilter;
  const currentPub = pubSel.value;

  sel.innerHTML = `<option value="ALL">All Subscribed Topics (*) — ${state.messages.length} msgs</option>`;
  pubSel.innerHTML = "";

  const pubAdmin = document.createElement("option");
  pubAdmin.value = "admin";
  pubAdmin.textContent = "admin (AAU Commands)";
  pubSel.appendChild(pubAdmin);

  const adminStats = state.topicStats["admin"] || { count: 0 };
  const adminOpt = document.createElement("option");
  adminOpt.value = "admin";
  adminOpt.textContent = `admin (AAU Control) — ${adminStats.count} msg${adminStats.count === 1 ? "" : "s"}`;
  sel.appendChild(adminOpt);

  for (const n of state.nodes) {
    const st = state.topicStats[n.topic] || { count: 0 };
    const opt = document.createElement("option");
    opt.value = n.topic;
    opt.textContent = `#${n.index} ${n.topic} (${n.name}) — ${st.count} msg${st.count === 1 ? "" : "s"}`;
    sel.appendChild(opt);

    const pubOpt = document.createElement("option");
    pubOpt.value = n.topic;
    pubOpt.textContent = `${n.topic} (#${n.index})`;
    pubSel.appendChild(pubOpt);
  }

  sel.value = currentFilter || "ALL";
  pubSel.value = currentPub || "admin";
}

function renderStreamList() {
  document.getElementById("msgCountBadge").textContent = state.messages.length;
  const topbarBadge = document.getElementById("topbarMsgCountBadge");
  if (topbarBadge) topbarBadge.textContent = state.messages.length;
  if (state.streamPaused) return;

  const list = document.getElementById("mqttStreamList");
  const filter = state.streamTopicFilter;
  const filtered =
    filter === "ALL" ? state.messages : state.messages.filter((m) => m.topic === filter);

  if (filtered.length === 0) {
    list.innerHTML = `
      <div class="empty-state" style="margin-top:20px;">
        <p style="margin-bottom:8px;">Waiting for real-time MQTT messages...</p>
        <p style="font-size:11px;color:var(--text-dim);">Connected topics from <code>${escapeHtml(state.scriptSource)}</code> will stream here automatically as packets arrive.</p>
      </div>
    `;
    return;
  }

  list.innerHTML = filtered
    .slice(0, 80)
    .map(
      (m) => `
      <div class="stream-msg ${m.direction === "out" ? "outgoing" : "confirm"}">
        <div class="stream-msg-top">
          <span>
            <strong style="color:var(--primary)">${m.nodeIndex ? "#" + m.nodeIndex : "SYS"}</strong>
            <span class="topic-pill" style="margin-left:4px;">${escapeHtml(m.topic)}</span>
          </span>
          <span style="color:var(--text-dim)">${escapeHtml(m.timestamp)}</span>
        </div>
        <div class="stream-payload">${escapeHtml(m.payload)}</div>
        <div class="stream-decoded">${escapeHtml(m.decoded)}</div>
      </div>
    `
    )
    .join("");
}

function renderHeaderMapTab(pulseTopic = null) {
  const topicBadge = document.getElementById("topicCountBadge");
  if (topicBadge) topicBadge.textContent = state.nodes.length;

  const container = document.getElementById("headerMapList");
  const adminSt = state.topicStats["admin"] || { count: 0, lastTimestamp: "—" };

  const existingNodeItems = container.querySelectorAll(".diag-item[data-header-node-idx]");
  if (pulseTopic !== null && existingNodeItems.length === state.nodes.length) {
    const adminItem = container.querySelector('.diag-item[data-header-topic="admin"]');
    if (adminItem) {
      const adminPill = adminItem.querySelector(".msg-count-pill");
      if (adminPill) {
        adminPill.textContent = `${adminSt.count} msg${adminSt.count === 1 ? "" : "s"}`;
        adminPill.classList.toggle("has-msgs", adminSt.count > 0);
        if (pulseTopic === "admin") {
          triggerPillPulse(adminPill);
        }
      }
      const adminTime = adminItem.querySelector(".diag-updated-time");
      if (adminTime) adminTime.textContent = `⏱ ${adminSt.lastTimestamp}`;
    }

    state.nodes.forEach((n, idx) => {
      const item = container.querySelector(`.diag-item[data-header-node-idx="${idx}"]`);
      if (!item) return;
      const st = state.topicStats[n.topic] || { count: 0, lastTimestamp: "—" };
      const pill = item.querySelector(".msg-count-pill");
      if (pill) {
        pill.textContent = `${st.count} msg${st.count === 1 ? "" : "s"}`;
        pill.classList.toggle("has-msgs", st.count > 0);
        if (pulseTopic === n.topic) {
          triggerPillPulse(pill);
        }
      }
      const timeEl = item.querySelector(".diag-updated-time");
      if (timeEl) timeEl.textContent = `⏱ ${st.lastTimestamp}`;
    });
    return;
  }

  const adminCard = state.conn.subscribeAdmin
    ? `
      <div class="diag-item" data-header-topic="admin" style="border-left: 3px solid var(--purple);">
        <div style="display:flex;align-items:center;justify-content:space-between;">
          <strong>AAU Control Topic — <code>admin</code></strong>
          <span class="msg-count-pill ${adminSt.count > 0 ? "has-msgs" : ""} ${pulseTopic === "admin" ? "pulse-update" : ""}">${adminSt.count} msg${adminSt.count === 1 ? "" : "s"}</span>
        </div>
        <div style="display:flex;align-items:center;justify-content:space-between;font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">
          <span>📡 Topic: <code>admin</code></span>
          <span class="diag-updated-time">⏱ ${escapeHtml(adminSt.lastTimestamp)}</span>
        </div>
      </div>
    `
    : "";

  container.innerHTML =
    adminCard +
    state.nodes
      .map((n, idx) => {
        const st = state.topicStats[n.topic] || { count: 0, lastTimestamp: "—" };
        const isPulse = pulseTopic && pulseTopic === n.topic;
        return `
        <div class="diag-item" data-header-node-idx="${idx}" style="border-left: 3px solid var(--primary); cursor: pointer;" onclick="selectNodeIndex(${idx})">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;">
            <strong>Node #${escapeHtml(n.index)} — ${escapeHtml(n.name)}</strong>
            <div style="display:flex;align-items:center;gap:6px;">
              <span class="msg-count-pill ${st.count > 0 ? "has-msgs" : ""} ${isPulse ? "pulse-update" : ""}">${st.count} msg${st.count === 1 ? "" : "s"}</span>
              <span class="role-badge role-${escapeHtml(n.type)}">${escapeHtml(n.type)}</span>
            </div>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;font-family:var(--font-mono);font-size:11px;color:var(--text-muted);">
            <span class="topic-pill">📡 ${escapeHtml(n.topic)}</span>
            <span class="diag-updated-time">⏱ ${escapeHtml(st.lastTimestamp)}</span>
          </div>
        </div>
      `;
      })
      .join("");
}

function updateConnectionModalUI() {
  document.getElementById("mqttIp").value = state.conn.ip;
  document.getElementById("mqttPort").value = state.conn.port;
  document.getElementById("mqttUsername").value = state.conn.username;
  document.getElementById("mqttPassword").value = state.conn.password;
  document.getElementById("mqttCaCertPath").value = state.conn.caCertPath;
  document.getElementById("mqttBrokerCertPath").value = state.conn.brokerCertPath;
  document.getElementById("chkSubscribeAdmin").checked = state.conn.subscribeAdmin;

  const bridgeLabel = document.getElementById("bridgeDetectStatus");
  if (state.bridgeRunning) {
    bridgeLabel.textContent = state.conn.configured
      ? `✓ Bridge active (port ${state.bridgePort}) — saved in mqtt.conf`
      : `✓ Bridge ready (port ${state.bridgePort}) — enter credentials once to save to mqtt.conf`;
    bridgeLabel.style.color = "var(--success)";
  } else {
    bridgeLabel.textContent = isSpringBootHosted()
      ? "Bridge not started — start bridge above to connect"
      : "Bridge offline";
    bridgeLabel.style.color = "var(--danger)";
  }
  updateBridgeUI();

  const modalSourceEl = document.getElementById("modalTopicsSourceLabel");
  if (modalSourceEl) modalSourceEl.textContent = state.scriptSource;
  document.getElementById("modalTopicCount").textContent = state.nodes.length;
  const chipsContainer = document.getElementById("modalTopicsChips");
  chipsContainer.innerHTML = state.nodes
    .map(
      (n) => `
      <span class="modal-topic-chip" title="${escapeHtml(n.headerText)}">
        <span class="chip-idx">#${escapeHtml(n.index)}</span>
        <span>${escapeHtml(n.name)}:</span>
        <span class="chip-topic">${escapeHtml(n.topic)}</span>
      </span>
    `
    )
    .join("");
}

function readConnectionModalInputs() {
  state.conn.ip = document.getElementById("mqttIp").value.trim() || "192.168.0.24";
  state.conn.port = parseInt(document.getElementById("mqttPort").value, 10) || 8883;
  state.conn.username = document.getElementById("mqttUsername").value.trim();
  state.conn.password = document.getElementById("mqttPassword").value;
  state.conn.caCertPath = document.getElementById("mqttCaCertPath").value.trim();
  state.conn.brokerCertPath = document.getElementById("mqttBrokerCertPath").value.trim();
  state.conn.subscribeAdmin = document.getElementById("chkSubscribeAdmin").checked;
}

async function refreshMonitorConfigDefaultHint() {
  const hint = document.getElementById("defaultMonitorConfigHint");
  if (!hint) return;
  try {
    const res = await fetch(`${API_BASE}/api/monitor/configs/list`, { cache: "no-store" });
    if (!res.ok) return;
    const data = await res.json();
    const def = data.defaultConfig || "";
    hint.textContent = def ? `Default: ${def}` : "No default saved";
  } catch (_) {}
}

function openConnectionModal() {
  refreshBridgeStatus(false);
  updateConnectionModalUI();
  refreshMonitorConfigDefaultHint();
  document.getElementById("connModal").classList.remove("hidden");
}

window.openConnectionModal = openConnectionModal;
window.connectToBroker = connectToBroker;
window.disconnectBroker = disconnectBroker;
window.publishMessage = publishMessage;
window.selectNodeIndex = (idx) => {
  state.selectedView = idx;
  renderAll();
};
window.selectAllTopicsView = () => {
  state.selectedView = "all";
  renderAll();
};
function applyOptimisticForceVarUpdate(nodeIndex, forceVar, rawVal) {
  const nodeObj = state.nodes.find((n) => n.index === nodeIndex);
  if (!nodeObj || !forceVar || !nodeObj.varMap[forceVar]) return;
  const nowStr = formatTime(new Date());
  const cleanVal = String(rawVal ?? "").trim().toLowerCase() === "null" ? "" : String(rawVal ?? "").trim().replace(/^"|"$/g, "");
  nodeObj.varMap[forceVar].liveValue = cleanVal;
  nodeObj.varMap[forceVar].updatedAt = nowStr;
  for (const el of nodeObj.elements) {
    if (el.forceVar === forceVar) {
      const cVal = nodeObj.varMap[el.valueVar] ? String(nodeObj.varMap[el.valueVar].liveValue) : "0";
      el.liveValue = cleanVal !== "" ? cleanVal : cVal;
      el.updatedAt = nowStr;
    }
  }
  renderWorkspace();
}

window.toggleSwitchForce = (nodeIndex, forceVar, nextVal) => {
  if (state.conn.status === "connected") {
    applyOptimisticForceVarUpdate(nodeIndex, forceVar, nextVal);
  }
  publishMessage("admin", `writeVar(${nodeIndex}, ${forceVar}, ${nextVal})`);
};
window.sendElementForce = (nodeIndex, forceVar, inputId) => {
  const el = document.getElementById(inputId);
  if (!el) return;
  const val = el.value.trim();
  if (val === "") return;
  if (state.conn.status === "connected") {
    applyOptimisticForceVarUpdate(nodeIndex, forceVar, val);
  }
  publishMessage("admin", `writeVar(${nodeIndex}, ${forceVar}, ${val})`);
};
window.requestNodeSensors = (nodeIndex) => {
  publishMessage("admin", `readVariables(${nodeIndex})`);
};
window.pollDelegateNode = (nodeIndex) => {
  const node = state.nodes.find((n) => n.index === nodeIndex && n.type === "DELEGATE");
  if (!node || !Array.isArray(node.delegateVars) || node.delegateVars.length === 0) return;
  const reqPayload = node.delegateVars.map((dv) => `TL_${dv.targetNodeIndex}_${dv.rawVarName}`).join(" ");
  publishMessage(node.topic, reqPayload);
};
window.sendDelegateWrite = (nodeIndex, writingIdx) => {
  const node = state.nodes.find((n) => n.index === nodeIndex && n.type === "DELEGATE");
  if (!node || !Array.isArray(node.writingVars) || !node.writingVars[writingIdx]) return;
  const wv = node.writingVars[writingIdx];
  const inp = document.getElementById(`delegateWriteInput_${nodeIndex}_${writingIdx}`);
  if (!inp) return;
  const rawVal = inp.value.trim();
  const checkType = String(wv.declaredType || wv.type || "string").trim();
  if (checkType === "int" || checkType === "fun") {
    if (!/^[+-]?[0-9]+$/.test(rawVal)) {
      showToast(`Invalid value "${rawVal}" for ${checkType} variable ${wv.ref} (integer required)`);
      return;
    }
  } else if (checkType === "float") {
    if (!/^[+-]?([0-9]+(\.[0-9]+)?|\.[0-9]+)$/.test(rawVal)) {
      showToast(`Invalid value "${rawVal}" for float variable ${wv.ref} (number required)`);
      return;
    }
  }
  const riPayload = `RI_${wv.targetNodeIndex}_${wv.rawVarName}_${rawVal}`;
  publishMessage(node.topic, riPayload);
  if (window._delegateWriteDrafts) {
    delete window._delegateWriteDrafts[`${nodeIndex}_${writingIdx}`];
  }
  inp.value = "";
};

function bindEvents() {
  const chkStream = document.getElementById("chkToggleStream");
  if (chkStream) {
    chkStream.addEventListener("change", () => {
      updateStreamPanelVisibility();
    });
  }

  document.getElementById("btnOpenConnModal").addEventListener("click", openConnectionModal);
  document.getElementById("brokerStatusPill").addEventListener("click", openConnectionModal);

  document.getElementById("btnCloseConnModal").addEventListener("click", () => {
    document.getElementById("connModal").classList.add("hidden");
  });

  document.getElementById("btnCancelConnModal").addEventListener("click", async () => {
    document.getElementById("connModal").classList.add("hidden");
    if (state.conn.status === "connecting" || state.conn.status === "connected") {
      await disconnectBroker();
    }
  });

  document.getElementById("btnConnectBroker").addEventListener("click", () => connectToBroker(false));
  document.getElementById("btnDisconnectBroker").addEventListener("click", disconnectBroker);

  ["inpPageBridgePort", "inpModalBridgePort"].forEach((id) => {
    const inp = document.getElementById(id);
    if (!inp) return;
    inp.addEventListener("input", () => {
      let digits = inp.value.replace(/[^0-9]/g, "");
      if (digits.length > 0 && parseInt(digits, 10) > 65535) {
        digits = "65535";
      }
      inp.value = digits;
      if (digits.length > 0) {
        const parsed = parseInt(digits, 10);
        if (parsed >= 1000 && parsed <= 65535) {
          state.bridgePort = parsed;
        }
        syncBridgePortInputs(digits, id);
      }
    });
    inp.addEventListener("blur", () => {
      const clamped = clampBridgePortValue(inp.value);
      inp.value = String(clamped);
      state.bridgePort = clamped;
      syncBridgePortInputs(clamped, id);
    });
  });

  const btnPageStartBridge = document.getElementById("btnPageStartBridge");
  if (btnPageStartBridge) {
    btnPageStartBridge.addEventListener("click", () => startBridgeFromMonitor("inpPageBridgePort"));
  }
  const btnModalStartBridge = document.getElementById("btnModalStartBridge");
  if (btnModalStartBridge) {
    btnModalStartBridge.addEventListener("click", () => startBridgeFromMonitor("inpModalBridgePort"));
  }

  const saveMonitorModal = document.getElementById("saveMonitorConfigModal");
  const inpSaveMonitorName = document.getElementById("inpSaveMonitorConfigName");
  const chkSetMonitorDefault = document.getElementById("chkSetMonitorDefault");
  const chkSaveModalSetDefault = document.getElementById("chkSaveModalSetDefault");
  const saveMonitorExistingList = document.getElementById("saveMonitorExistingList");
  const loadMonitorModal = document.getElementById("loadMonitorConfigModal");
  const loadMonitorConfigList = document.getElementById("loadMonitorConfigList");

  const closeSaveMonitorModal = () => saveMonitorModal.classList.add("hidden");
  const closeLoadMonitorModal = () => loadMonitorModal.classList.add("hidden");

  document.getElementById("btnCloseSaveMonitorConfig").addEventListener("click", closeSaveMonitorModal);
  document.getElementById("btnCancelSaveMonitorConfig").addEventListener("click", closeSaveMonitorModal);
  document.getElementById("btnCloseLoadMonitorConfig").addEventListener("click", closeLoadMonitorModal);
  document.getElementById("btnCancelLoadMonitorConfig").addEventListener("click", closeLoadMonitorModal);

  async function fetchMonitorConfigsList() {
    const res = await fetch(`${API_BASE}/api/monitor/configs/list`, { cache: "no-store" });
    if (!res.ok) throw new Error("Failed to list monitor configurations");
    return await res.json();
  }

  document.getElementById("btnSaveMonitorConfig").addEventListener("click", async () => {
    readConnectionModalInputs();
    if (!state.conn.ip) {
      showToast("MQTT Broker IP / Host is required");
      return;
    }
    chkSaveModalSetDefault.checked = chkSetMonitorDefault.checked;
    if (!inpSaveMonitorName.value.trim()) {
      inpSaveMonitorName.value = "broker-config.conf";
    }
    saveMonitorModal.classList.remove("hidden");
    inpSaveMonitorName.focus();
    inpSaveMonitorName.select();

    saveMonitorExistingList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">Loading…</div>';
    try {
      const data = await fetchMonitorConfigsList();
      const files = Array.isArray(data.files) ? data.files : [];
      saveMonitorExistingList.innerHTML = "";
      if (!files.length) {
        saveMonitorExistingList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">No saved configurations yet.</div>';
        return;
      }
      for (const f of files) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "btn btn-secondary btn-sm";
        btn.textContent = f.isDefault ? `${f.name} (default)` : f.name;
        btn.style.cssText = "justify-content:flex-start;font-family:var(--font-mono);text-align:left;";
        btn.addEventListener("click", () => {
          inpSaveMonitorName.value = f.name;
        });
        saveMonitorExistingList.appendChild(btn);
      }
    } catch (err) {
      saveMonitorExistingList.innerHTML = `<div style="font-size:12px;color:var(--danger);">${escapeHtml(err.message)}</div>`;
    }
  });

  document.getElementById("btnConfirmSaveMonitorConfig").addEventListener("click", async () => {
    readConnectionModalInputs();
    let fileName = inpSaveMonitorName.value.trim();
    if (!fileName) {
      showToast("Configuration name cannot be empty");
      return;
    }
    if (!fileName.toLowerCase().endsWith(".conf")) {
      fileName += ".conf";
    }
    const setAsDefault = chkSaveModalSetDefault.checked;
    chkSetMonitorDefault.checked = setAsDefault;

    try {
      const res = await fetch(`${API_BASE}/api/monitor/configs/save`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          fileName,
          setAsDefault,
          ip: state.conn.ip,
          port: Number(state.conn.port),
          username: state.conn.username,
          password: state.conn.password,
          caCertPath: state.conn.caCertPath,
          caCertContent: state.conn.caCertFileContent,
          caCertFileName: state.conn.caCertFileName,
          brokerCertPath: state.conn.brokerCertPath,
          brokerCertContent: state.conn.brokerCertFileContent,
          brokerCertFileName: state.conn.brokerCertFileName,
          subscribeAdmin: state.conn.subscribeAdmin,
        }),
      });
      const data = await res.json();
      if (!res.ok || !data.ok) {
        throw new Error(data.error || "Failed to save configuration");
      }
      if (data.config) {
        if (data.config.ca_cert_path) state.conn.caCertPath = data.config.ca_cert_path;
        if (data.config.broker_cert_path) state.conn.brokerCertPath = data.config.broker_cert_path;
      }
      closeSaveMonitorModal();
      updateConnectionModalUI();
      await refreshMonitorConfigDefaultHint();
      showToast(
        setAsDefault
          ? `Saved ${data.fileName} and set as default`
          : `Saved configuration ${data.fileName}`
      );
    } catch (err) {
      showToast(err.message || "Failed to save configuration");
    }
  });

  document.getElementById("btnLoadMonitorConfig").addEventListener("click", async () => {
    loadMonitorModal.classList.remove("hidden");
    loadMonitorConfigList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">Loading…</div>';
    try {
      const data = await fetchMonitorConfigsList();
      const files = Array.isArray(data.files) ? data.files : [];
      loadMonitorConfigList.innerHTML = "";
      if (!files.length) {
        loadMonitorConfigList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">No saved configurations in AAU/script/mqtt-monitor-configurations/.</div>';
        return;
      }
      for (const f of files) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "btn btn-secondary btn-sm";
        btn.style.cssText = "display:flex;justify-content:space-between;align-items:center;font-family:var(--font-mono);text-align:left;";
        const nameSpan = document.createElement("span");
        nameSpan.textContent = f.name;
        btn.appendChild(nameSpan);
        if (f.isDefault) {
          const badge = document.createElement("span");
          badge.className = "subcard-badge badge-sensor";
          badge.textContent = "DEFAULT";
          btn.appendChild(badge);
        }
        btn.addEventListener("click", async () => {
          try {
            const res = await fetch(`${API_BASE}/api/monitor/configs/load`, {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                fileName: f.name,
                setAsDefault: chkSetMonitorDefault.checked,
              }),
            });
            const loadData = await res.json();
            if (!res.ok || !loadData.ok) {
              throw new Error(loadData.error || "Failed to load configuration");
            }
            const c = loadData.config || {};
            state.conn.configured = Boolean(c.configured);
            state.conn.ip = c.ip || state.conn.ip;
            state.conn.port = Number(c.port) || 8883;
            state.conn.username = c.username ?? state.conn.username;
            state.conn.password = c.password ?? state.conn.password;
            state.conn.caCertPath = c.ca_cert_path || state.conn.caCertPath;
            state.conn.brokerCertPath = c.broker_cert_path || state.conn.brokerCertPath;
            state.conn.subscribeAdmin = c.subscribe_admin !== false;
            state.conn.caCertFileName = "";
            state.conn.caCertFileContent = "";
            state.conn.brokerCertFileName = "";
            state.conn.brokerCertFileContent = "";
            chkSetMonitorDefault.checked = Boolean(loadData.isDefault);

            closeLoadMonitorModal();
            updateConnectionModalUI();
            await refreshMonitorConfigDefaultHint();
            showToast(`Loaded configuration ${loadData.fileName}`);
          } catch (err) {
            showToast(err.message || "Failed to load configuration");
          }
        });
        loadMonitorConfigList.appendChild(btn);
      }
    } catch (err) {
      loadMonitorConfigList.innerHTML = `<div style="font-size:12px;color:var(--danger);">${escapeHtml(err.message)}</div>`;
    }
  });

  const handleSessionClose = () => {
    try {
      navigator.sendBeacon(`${API_BASE}/api/session-close`, "{}");
    } catch (_) {}
  };
  window.addEventListener("pagehide", handleSessionClose);
  window.addEventListener("beforeunload", handleSessionClose);

  document.getElementById("btnTogglePwd").addEventListener("click", (e) => {
    const pwdInput = document.getElementById("mqttPassword");
    if (pwdInput.type === "password") {
      pwdInput.type = "text";
      e.target.textContent = "Hide";
    } else {
      pwdInput.type = "password";
      e.target.textContent = "Show";
    }
  });

  const caCertFileInput = document.getElementById("mqttCaCertFileInput");
  document.getElementById("btnBrowseCaCert").addEventListener("click", () => {
    caCertFileInput.click();
  });

  caCertFileInput.addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      state.conn.caCertFileName = file.name;
      state.conn.caCertFileContent = String(reader.result || "");
      document.getElementById("caCertFileLoadedName").textContent = `✓ Loaded CA cert: ${file.name} (${file.size} bytes)`;
      document.getElementById("caCertFileLoadedBox").classList.remove("hidden");
      showToast(`CA Certificate "${file.name}" loaded`);
    };
    reader.readAsText(file);
  });

  document.getElementById("btnClearCaCertFile").addEventListener("click", () => {
    state.conn.caCertFileName = "";
    state.conn.caCertFileContent = "";
    caCertFileInput.value = "";
    document.getElementById("caCertFileLoadedBox").classList.add("hidden");
  });

  const brokerCertFileInput = document.getElementById("mqttBrokerCertFileInput");
  document.getElementById("btnBrowseBrokerCert").addEventListener("click", () => {
    brokerCertFileInput.click();
  });

  brokerCertFileInput.addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      state.conn.brokerCertFileName = file.name;
      state.conn.brokerCertFileContent = String(reader.result || "");
      document.getElementById("brokerCertFileLoadedName").textContent = `✓ Loaded Broker cert: ${file.name} (${file.size} bytes)`;
      document.getElementById("brokerCertFileLoadedBox").classList.remove("hidden");
      showToast(`Broker Certificate "${file.name}" loaded`);
    };
    reader.readAsText(file);
  });

  document.getElementById("btnClearBrokerCertFile").addEventListener("click", () => {
    state.conn.brokerCertFileName = "";
    state.conn.brokerCertFileContent = "";
    brokerCertFileInput.value = "";
    document.getElementById("brokerCertFileLoadedBox").classList.add("hidden");
  });

  document.getElementById("btnReloadWorkingFn").addEventListener("click", async () => {
    let text = WORKING_FN_SCRIPT;
    let sourcePath = state.scriptSource || "AAU/script/working.fn";
    try {
      if (sourcePath.startsWith("AAU/script/")) {
        const fileName = getScriptShortName();
        const dl = await fetch(
          `${API_BASE}/api/files/scripts/download?name=${encodeURIComponent(fileName)}`,
          { cache: "no-store" }
        );
        if (dl.ok) {
          text = await dl.text();
          await applyLoadedScript(text, sourcePath);
          return;
        }
      }
      const r = await fetch(`${API_BASE}/api/working-fn`, { cache: "no-store" });
      if (r.ok) {
        const d = await r.json();
        if (d.content) text = d.content;
        if (d.path) sourcePath = d.path;
      }
    } catch (_) {}
    await applyLoadedScript(text, sourcePath);
  });

  const containerScriptModal = document.getElementById("containerScriptModal");
  const containerScriptList = document.getElementById("containerScriptList");
  const chkContainerScriptSetDefault = document.getElementById("chkContainerScriptSetDefault");
  const defaultScriptModalHint = document.getElementById("defaultScriptModalHint");
  const closeContainerScriptModal = () => containerScriptModal.classList.add("hidden");

  async function saveDefaultScript(fileName) {
    const res = await fetch(`${API_BASE}/api/working-fn/default`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ fileName }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      throw new Error(data.error || "Failed to set default script");
    }
    state.defaultScript = data.defaultScript || fileName;
    updateDefaultScriptButton();
    return state.defaultScript;
  }

  async function openContainerScriptModal(precheckSetDefault = false) {
    containerScriptModal.classList.remove("hidden");
    if (chkContainerScriptSetDefault) {
      chkContainerScriptSetDefault.checked = Boolean(precheckSetDefault);
    }
    if (defaultScriptModalHint) {
      defaultScriptModalHint.textContent = state.defaultScript
        ? `Default: ${state.defaultScript}`
        : "No default set";
    }
    containerScriptList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">Loading scripts from AAU/script/…</div>';
    try {
      const [listRes, defRes] = await Promise.all([
        fetch(`${API_BASE}/api/files/scripts/list`, { cache: "no-store" }),
        fetch(`${API_BASE}/api/working-fn/default`, { cache: "no-store" }).catch(() => null),
      ]);
      if (!listRes.ok) throw new Error("Failed to list scripts in AAU/script/");
      const data = await listRes.json();
      if (defRes && defRes.ok) {
        const defData = await defRes.json();
        state.defaultScript = defData.defaultScript || "";
        updateDefaultScriptButton();
        if (defaultScriptModalHint) {
          defaultScriptModalHint.textContent = state.defaultScript
            ? `Default: ${state.defaultScript}`
            : "No default set";
        }
      }
      const fnFiles = (Array.isArray(data.files) ? data.files : []).filter((n) =>
        n.toLowerCase().endsWith(".fn")
      );
      containerScriptList.innerHTML = "";
      if (fnFiles.length === 0) {
        containerScriptList.innerHTML = '<div style="font-size:12px;color:var(--text-muted);">No .fn scripts found in container AAU/script/.</div>';
        return;
      }
      for (const name of fnFiles) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "btn btn-secondary btn-sm";
        btn.textContent = name === state.defaultScript
          ? `AAU/script/${name} (default)`
          : `AAU/script/${name}`;
        btn.style.cssText = "justify-content:flex-start;font-family:var(--font-mono);text-align:left;";
        btn.addEventListener("click", async () => {
          try {
            const dlRes = await fetch(
              `${API_BASE}/api/files/scripts/download?name=${encodeURIComponent(name)}`,
              { cache: "no-store" }
            );
            if (!dlRes.ok) throw new Error(`Failed to read ${name}`);
            const text = await dlRes.text();
            const shouldSetDefault = chkContainerScriptSetDefault && chkContainerScriptSetDefault.checked;
            if (shouldSetDefault) {
              await saveDefaultScript(name);
            }
            closeContainerScriptModal();
            await applyLoadedScript(text, `AAU/script/${name}`);
            if (shouldSetDefault) {
              showToast(`Loaded ${name} and set as default (AAU/script/default-script.conf)`);
            }
          } catch (err) {
            showToast(err.message || "Failed to load script from container");
          }
        });
        containerScriptList.appendChild(btn);
      }
    } catch (err) {
      containerScriptList.innerHTML = `<div style="font-size:12px;color:var(--danger);">${escapeHtml(err.message || "Failed to list scripts")}</div>`;
    }
  }

  document.getElementById("btnCloseContainerScriptModal").addEventListener("click", closeContainerScriptModal);
  document.getElementById("btnCancelContainerScriptModal").addEventListener("click", closeContainerScriptModal);

  document.getElementById("btnLoadFromContainer").addEventListener("click", () => openContainerScriptModal(false));

  document.getElementById("btnSetDefaultScript").addEventListener("click", async () => {
    const isContainerScript = String(state.scriptSource || "").startsWith("AAU/script/");
    const activeName = getScriptShortName();
    if (isContainerScript && activeName.toLowerCase().endsWith(".fn")) {
      try {
        await saveDefaultScript(activeName);
        showToast(`Set "${activeName}" as default script (saved to AAU/script/default-script.conf)`);
        return;
      } catch (err) {
        showToast(err.message || "Failed to set default script");
      }
    }
    showToast("Select a .fn script from AAU/script/ to set as default");
    await openContainerScriptModal(true);
  });

  const fnInput = document.getElementById("fnFileInput");
  document.getElementById("btnOpenFnFile").addEventListener("click", () => fnInput.click());
  fnInput.addEventListener("change", (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = async () => {
      await applyLoadedScript(String(reader.result || ""), file.name);
      fnInput.value = "";
    };
    reader.readAsText(file);
  });

  document.querySelectorAll("[data-stream-tab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll("[data-stream-tab]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      const tab = btn.getAttribute("data-stream-tab");
      document.getElementById("tabMessagesContent").classList.toggle("active", tab === "messages");
      document.getElementById("tabRawScriptContent").classList.toggle("active", tab === "rawscript");
    });
  });

  document.getElementById("streamTopicFilter").addEventListener("change", (e) => {
    state.streamTopicFilter = e.target.value;
    renderStreamList();
  });

  document.getElementById("btnPauseStream").addEventListener("click", (e) => {
    state.streamPaused = !state.streamPaused;
    const pauseTip = state.streamPaused ? "Resume live message auto-scroll" : "Pause live message auto-scroll";
    e.currentTarget.innerHTML = state.streamPaused
      ? '<span data-fn-icon="play">▶</span>'
      : '<span data-fn-icon="pause">⏸</span>';
    e.currentTarget.setAttribute("data-tooltip", pauseTip);
    e.currentTarget.setAttribute("aria-label", pauseTip);
    if (!state.streamPaused) renderStreamList();
  });

  document.getElementById("btnClearStream").addEventListener("click", () => {
    state.messages = [];
    renderStreamList();
    renderStreamFilterOptions();
  });

  const sendPub = () => {
    const topic = document.getElementById("pubTopicSelect").value;
    const payload = document.getElementById("pubPayloadInput").value.trim();
    if (!payload) return;
    publishMessage(topic, payload);
    document.getElementById("pubPayloadInput").value = "";
  };
  document.getElementById("btnPublishMsg").addEventListener("click", sendPub);
  document.getElementById("pubPayloadInput").addEventListener("keydown", (e) => {
    if (e.key === "Enter") sendPub();
  });
}

async function refreshMonitorStreamerStatus() {
  if (!isSpringBootHosted()) return;
  const pill = document.getElementById("monitorStreamerPill");
  const dot = document.getElementById("monitorStreamerDot");
  const lbl = document.getElementById("monitorStreamerLabel");
  const badge = document.getElementById("monitorStreamerBadge");
  if (!pill || !dot || !lbl || !badge) return;
  try {
    const res = await fetch("/api/streamer/status", { cache: "no-store" });
    if (!res.ok) return;
    const data = await res.json();
    const isConn = Boolean(data.connected);
    const total = Number(data.totalStreamCount ?? (Array.isArray(data.streamNodes) ? data.streamNodes.length : 0));
    const attached = isConn ? Number(data.attachedCount ?? (Array.isArray(data.attachedIndices) ? data.attachedIndices.length : 0)) : 0;

    if (isConn) {
      dot.className = "status-dot connected";
      pill.style.borderColor = "rgba(63, 185, 80, 0.55)";
      pill.style.background = "rgba(63, 185, 80, 0.12)";
      lbl.style.color = "var(--success)";
      lbl.textContent = `🎥 Streamer: Connected (${attached}/${total} streams)`;
      badge.className = "validation-pill valid";
      badge.textContent = "LIVE";
    } else {
      dot.className = "status-dot disconnected";
      pill.style.borderColor = "rgba(248, 81, 73, 0.45)";
      pill.style.background = "rgba(248, 81, 73, 0.08)";
      lbl.style.color = "var(--danger)";
      lbl.textContent = total > 0 ? `🎥 Streamer: Disconnected (${total} offline)` : "🎥 Streamer: Disconnected";
      badge.className = "validation-pill error";
      badge.textContent = "OFFLINE";
    }
  } catch (_) {}
}

document.addEventListener("DOMContentLoaded", initApp);
