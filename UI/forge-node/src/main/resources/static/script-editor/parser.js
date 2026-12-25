/**
 * Forge Node (.fn) Parser, Serializer, and Validator
 * Matches AAU/accessories/script_parser.py specification
 */

const SAMPLE_FN_SCRIPT = `1("Emiter", "1f", [SHUNT]){

    <meta>
        slaves = [2, 3, 4, 5]
    </meta>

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

2("Receiver", "2f", [BRIDGE]){

    <meta>
        master = 1
        slaves = [3, 4, 5]
    </meta>

    <variables>
        global int     $e1 =           10
        global float   $res01 =        0.0
        global int     $c1 =           1

        array   $listOfSwitchesCopy = [$c1, $3$c1, $4$c1, $6$c1, $7$c1, $7$c2, $7$c3, $7$c4]

        int $switchEp = 300
        int $time = 0
        int $lastIndex = 0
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

3("First slave", "3f", [SLAVE]){

    <meta>
        master = 2
    </meta>

    <variables>
        global      int         $e1 =               10
        global      float       $res01 =            0.0
        global      float       $res02 =            0.0
        global      int         $c1 =               0
        global      int         $c2 =               0
                    string      $f1 =               ""
                    string      $f2 =               ""
                    string      $t1 =               "3"
                    string      $ft1 =              ""
                    string      $start =            "19:20"
                    string      $end =              "6:00"
                    fun         $lightsON =         0
                    int         $opop =             0
                    array       $ha =               [$c1, $c2]
                    int         $haha =             4
                    int         $bo =               0
                    array       $listOfSwitches =   [$c1, $c2]
                    int         $switchEp =         3
                    int         $time =             0
                    int         $lastIndex =        0
                    array       $lv =               [0, 1, 2]
                    array       $ln =               ["off", "cooling", "heating"]
                    int         $l1 =               1
                    string      $lf1 =              ""
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $res01)
        sensor("moist", 1, NULL, $res02)
    </sensors>

    <elements>
        switch("light0", 0, $c1, $f1)
        switch("light1", 1, $c2, $f2)
        trigger("TempValue", 0, $t1, $ft1)
        list("lista", 1, $lv, $ln, $l1, $lf1)
    </elements>

    <programs>
        valCondition(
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
        serial("entire row", $listOfSwitches, $switchEp, $time, $lastIndex);
    </programs>

}

4("Free", "4f", [MASTER]){

    <meta>
        slaves = [2, 3, 4, 5]
    </meta>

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

}`;

function extractTagContent(block, tagName) {
  const openTag = `<${tagName}>`;
  const closeTag = `</${tagName}>`;
  const b = block.indexOf(openTag);
  const e = block.indexOf(closeTag);
  if (b === -1 || e === -1 || e < b) return null;
  return block.slice(b + openTag.length, e);
}

function cleanLines(text) {
  if (!text) return [];
  return text
    .split(/\r?\n/)
    .map((l) => l.trim().replace(/\s+/g, " "))
    .filter((l) => l.length > 0);
}

function parseVariableLine(line) {
  const eqIdx = line.indexOf("=");
  if (eqIdx === -1) return null;
  const left = line.slice(0, eqIdx).trim().split(/\s+/);
  let rawRight = line.slice(eqIdx + 1).trim();

  let isGlobal = false;
  let type = "int";
  let name = "$var";

  if (left[0] === "global") {
    isGlobal = true;
    type = left[1] || "int";
    name = left[2] || "$var";
  } else {
    type = left[0] || "int";
    name = left[1] || "$var";
  }

  let value = rawRight;
  if (type === "string") {
    if (value.startsWith('"') && value.endsWith('"') && value.length >= 2) {
      value = value.slice(1, -1);
    }
  } else if (type === "array") {
    const bIdx = rawRight.indexOf("[");
    const eIdx = rawRight.lastIndexOf("]");
    if (bIdx !== -1 && eIdx !== -1 && eIdx > bIdx) {
      value = rawRight.slice(bIdx, eIdx + 1);
    }
  }

  return { isGlobal, type, name, value };
}

function parseSensorLine(line) {
  const clean = line.replace(/;$/, "").trim();
  if (clean.startsWith("signal")) {
    const sm = clean.match(/^signal\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
    if (!sm) return null;
    return {
      senType: "signal",
      name: sm[1].trim(),
      index: parseInt(sm[2].trim(), 10) || 0,
      epoch: "NULL",
      readings: sm[3].trim(),
    };
  }
  const match = clean.match(/^sensor\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
  if (!match) return null;
  return {
    senType: "sensor",
    name: match[1].trim(),
    index: parseInt(match[2].trim(), 10) || 0,
    epoch: match[3].trim(),
    readings: match[4].trim(),
  };
}

function parseElementLine(line) {
  const clean = line.replace(/;$/, "").trim();
  if (clean.startsWith("switch")) {
    const m = clean.match(/^switch\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
    if (!m) return null;
    return {
      elType: "switch",
      name: m[1].trim(),
      index: parseInt(m[2].trim(), 10) || 0,
      value: m[3].trim(),
      force: m[4].trim(),
    };
  } else if (clean.startsWith("trigger")) {
    const m = clean.match(/^trigger\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/);
    if (!m) return null;
    return {
      elType: "trigger",
      name: m[1].trim(),
      index: parseInt(m[2].trim(), 10) || 0,
      value: m[3].trim(),
      force: m[4].trim(),
    };
  } else if (clean.startsWith("list")) {
    const m = clean.match(
      /^list\s*\(\s*"([^"]*)"\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)/
    );
    if (!m) return null;
    return {
      elType: "list",
      name: m[1].trim(),
      index: parseInt(m[2].trim(), 10) || 0,
      listValues: m[3].trim(),
      listNames: m[4].trim(),
      state: m[5].trim(),
      force: m[6].trim(),
    };
  }
  return null;
}

function parseStatementsBlock(blockText) {
  const lines = blockText
    .split(/\r?\n/)
    .map((s) => s.trim())
    .filter(Boolean);
  const statements = [];
  for (const l of lines) {
    const m = l.match(/^(\$[a-zA-Z0-9_$]+)\s*([<>=]+)\s*(.+)$/);
    if (m) {
      statements.push({
        left: m[1].trim(),
        op: m[2].trim(),
        right: m[3].trim(),
      });
    }
  }
  return statements;
}

function parsePhaseStatementsBlock(blockText) {
  const lines = blockText
    .split(/\r?\n/)
    .map((s) => s.trim())
    .filter(Boolean);
  const statements = [];
  for (const l of lines) {
    const wm = l.match(/^wait\s*\(\s*([^)]+)\s*\)$/i);
    if (wm) {
      statements.push({
        left: "wait",
        op: "wait",
        right: wm[1].trim(),
      });
      continue;
    }
    const m = l.match(/^(\$[a-zA-Z0-9_$]+)\s*=\s*(.+)$/);
    if (m) {
      statements.push({
        left: m[1].trim(),
        op: "=",
        right: m[2].trim(),
      });
    } else {
      statements.push({
        left: l,
        op: "invalid",
        right: "",
      });
    }
  }
  return statements;
}

function parseProgramsSection(rawProg) {
  if (!rawProg) return [];
  const programs = [];
  const chunks = rawProg
    .split(";")
    .map((c) => c.trim())
    .filter(Boolean);

  for (const chunk of chunks) {
    if (chunk.includes("valCondition")) {
      let funName = "";
      const fnMatch = chunk.match(/^(\$[a-zA-Z0-9_]+)\s*=\s*valCondition/);
      if (fnMatch) {
        funName = fnMatch[1];
      }
      const vcIdx = chunk.indexOf("valCondition(");
      if (vcIdx === -1) continue;
      let inner = chunk.slice(vcIdx + "valCondition(".length).trim();
      if (inner.endsWith(")")) {
        inner = inner.slice(0, -1).trim();
      }
      const q1 = inner.indexOf('"');
      const q2 = inner.indexOf('"', q1 + 1);
      if (q1 === -1 || q2 === -1) continue;
      const name = inner.slice(q1 + 1, q2);
      const afterName = inner.slice(q2 + 1);
      const c1 = afterName.indexOf(",");
      const c2 = afterName.indexOf(",", c1 + 1);
      if (c1 === -1 || c2 === -1) continue;

      const condText = afterName.slice(c1 + 1, c2);
      const resText = afterName.slice(c2 + 1);

      const conditions = parseStatementsBlock(condText);
      const results = parseStatementsBlock(resText);

      programs.push({
        progType: "valCondition",
        funName,
        name,
        conditions: conditions.length ? conditions : [{ left: "$c1", op: "==", right: "1" }],
        results: results.length ? results : [{ left: "$c1", op: "=", right: "1" }],
      });
    } else if (/(?:^|[=\s])phase\s*\(/.test(chunk)) {
      const fnMatch = chunk.match(/^(\$[a-zA-Z0-9_]+)\s*=\s*phase\s*\(/);
      const funName = fnMatch ? fnMatch[1] : "";
      const pIdx = chunk.indexOf("phase(");
      if (pIdx === -1) continue;
      let inner = chunk.slice(pIdx + "phase(".length).trim();
      if (inner.endsWith(")")) {
        inner = inner.slice(0, -1).trim();
      }
      const statements = parsePhaseStatementsBlock(inner);
      programs.push({
        progType: "phase",
        funName,
        statements,
      });
    } else if (chunk.includes("serial")) {
      let funName = "";
      const fnMatch = chunk.match(/^(\$[a-zA-Z0-9_]+)\s*=\s*serial/);
      if (fnMatch) {
        funName = fnMatch[1];
      }
      const sIdx = chunk.indexOf("serial(");
      if (sIdx === -1) continue;
      let inner = chunk.slice(sIdx + "serial(".length).trim();
      if (inner.endsWith(")")) {
        inner = inner.slice(0, -1).trim();
      }
      const parts = inner.split(",").map((p) => p.trim());
      if (parts.length >= 5) {
        const rawName = parts[0].replace(/^"|"$/g, "");
        programs.push({
          progType: "serial",
          funName,
          name: rawName,
          switches: parts[1],
          epoch: parts[2],
          time: parts[3],
          lastIndex: parts[4],
        });
      }
    } else if (chunk.includes("counter")) {
      let funName = "";
      const fnMatch = chunk.match(/^(\$[a-zA-Z0-9_]+)\s*=\s*counter/);
      if (fnMatch) {
        funName = fnMatch[1];
      }
      const cIdx = chunk.indexOf("counter(");
      if (cIdx === -1) continue;
      let inner = chunk.slice(cIdx + "counter(".length).trim();
      if (inner.endsWith(")")) {
        inner = inner.slice(0, -1).trim();
      }
      const parts = inner.split(",").map((p) => p.trim());
      if (parts.length >= 5) {
        const rawName = parts[0].replace(/^"|"$/g, "");
        const dirNum = parseInt(parts[1], 10);
        programs.push({
          progType: "counter",
          funName,
          name: rawName,
          direction: dirNum === 0 ? 0 : 1,
          epoch: parts[2],
          targetVar: parts[3],
          tick: parts[4],
        });
      }
    } else if (chunk.includes("timeLim")) {
      const tIdx = chunk.indexOf("timeLim(");
      if (tIdx === -1) continue;
      let inner = chunk.slice(tIdx + "timeLim(".length).trim();
      if (inner.endsWith(")")) {
        inner = inner.slice(0, -1).trim();
      }
      const parts = inner.split(",").map((p) => p.trim());
      if (parts.length >= 3) {
        programs.push({
          progType: "timeLim",
          functionVar: parts[0],
          startVar: parts[1],
          endVar: parts[2],
          onProgName: "",
          offProgName: "",
          targets: [],
        });
      }
    }
  }

  hydrateTimeLimTargetsFromPrograms(programs);
  return programs;
}

function findLinkedValCondition(programs, funVar, targetStateStr) {
  if (!funVar) return null;
  return (
    programs.find(
      (p) =>
        p.progType === "valCondition" &&
        Array.isArray(p.conditions) &&
        p.conditions.length === 1 &&
        p.conditions[0].left === funVar &&
        p.conditions[0].op === "==" &&
        String(p.conditions[0].right).trim() === String(targetStateStr)
    ) || null
  );
}

function hydrateTimeLimTargetsFromPrograms(programs) {
  for (const tl of programs) {
    if (tl.progType !== "timeLim" || !tl.functionVar) continue;
    const onVc = findLinkedValCondition(programs, tl.functionVar, "1");
    const offVc = findLinkedValCondition(programs, tl.functionVar, "0");

    const cleanFun = tl.functionVar.replace(/^\$/, "") || "timeLim";
    tl.onProgName = onVc ? onVc.name : `${cleanFun} on`;
    tl.offProgName = offVc ? offVc.name : `${cleanFun} off`;

    const targetMap = new Map();
    if (onVc && Array.isArray(onVc.results)) {
      for (const r of onVc.results) {
        targetMap.set(r.left, {
          variable: r.left,
          onValue: r.right ?? "1",
          offValue: "0",
        });
      }
    }
    if (offVc && Array.isArray(offVc.results)) {
      for (const r of offVc.results) {
        if (targetMap.has(r.left)) {
          targetMap.get(r.left).offValue = r.right ?? "0";
        } else {
          targetMap.set(r.left, {
            variable: r.left,
            onValue: "1",
            offValue: r.right ?? "0",
          });
        }
      }
    }
    tl.targets = Array.from(targetMap.values());
  }
}

function syncTimeLimValConditions(node, tlProg, oldFunVar = null) {
  if (!node || !tlProg || tlProg.progType !== "timeLim") return;
  const searchFunVar = oldFunVar || tlProg.functionVar;
  const currentFunVar = tlProg.functionVar || "$lightsON";
  const cleanFun = currentFunVar.replace(/^\$/, "") || "timeLim";

  if (!tlProg.onProgName) tlProg.onProgName = `${cleanFun} on`;
  if (!tlProg.offProgName) tlProg.offProgName = `${cleanFun} off`;

  let onVc =
    findLinkedValCondition(node.programs, searchFunVar, "1") ||
    findLinkedValCondition(node.programs, currentFunVar, "1");
  let offVc =
    findLinkedValCondition(node.programs, searchFunVar, "0") ||
    findLinkedValCondition(node.programs, currentFunVar, "0");

  const validTargets = (tlProg.targets || []).filter((t) => t.variable && t.variable.trim() !== "");

  if (validTargets.length === 0) {
    if (onVc) {
      const idx = node.programs.indexOf(onVc);
      if (idx !== -1) node.programs.splice(idx, 1);
    }
    if (offVc) {
      const idx = node.programs.indexOf(offVc);
      if (idx !== -1) node.programs.splice(idx, 1);
    }
    return;
  }

  const onResults = validTargets.map((t) => ({
    left: t.variable.trim(),
    op: "=",
    right: String(t.onValue ?? "1").trim() || "1",
  }));

  const offResults = validTargets.map((t) => ({
    left: t.variable.trim(),
    op: "=",
    right: String(t.offValue ?? "0").trim() || "0",
  }));

  if (onVc) {
    onVc.name = tlProg.onProgName;
    onVc.conditions = [{ left: currentFunVar, op: "==", right: "1" }];
    onVc.results = onResults;
  } else {
    onVc = {
      progType: "valCondition",
      funName: "",
      name: tlProg.onProgName,
      conditions: [{ left: currentFunVar, op: "==", right: "1" }],
      results: onResults,
    };
    const tlIdx = node.programs.indexOf(tlProg);
    if (tlIdx !== -1) {
      node.programs.splice(tlIdx, 0, onVc);
    } else {
      node.programs.push(onVc);
    }
  }

  if (offVc) {
    offVc.name = tlProg.offProgName;
    offVc.conditions = [{ left: currentFunVar, op: "==", right: "0" }];
    offVc.results = offResults;
  } else {
    offVc = {
      progType: "valCondition",
      funName: "",
      name: tlProg.offProgName,
      conditions: [{ left: currentFunVar, op: "==", right: "0" }],
      results: offResults,
    };
    const tlIdx = node.programs.indexOf(tlProg);
    if (tlIdx !== -1) {
      node.programs.splice(tlIdx, 0, offVc);
    } else {
      node.programs.push(offVc);
    }
  }
}

function parseFnScript(text) {
  const units = text.split("}");
  const nodes = [];

  for (const unit of units) {
    if (
      !unit.includes("MASTER") &&
      !unit.includes("SLAVE") &&
      !unit.includes("SHUNT") &&
      !unit.includes("BRIDGE") &&
      !unit.includes("DELEGATE") &&
      !unit.includes("STREAM")
    ) {
      continue;
    }

    const openBrace = unit.indexOf("{");
    const closeParen = unit.indexOf(")");
    if (openBrace === -1 && closeParen === -1) continue;
    const headerPart = (openBrace !== -1 ? unit.slice(0, openBrace) : unit.slice(0, closeParen + 1)).trim();
    const headerMatch = headerPart.match(
      /^([0-9]+)\s*\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*,\s*\[\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\s*\]\s*\)$/
    );

    let unitIndex;
    let unitName;
    let unitTopic;
    let unitType;

    if (headerMatch) {
      unitIndex = parseInt(headerMatch[1], 10);
      unitName = headerMatch[2];
      unitTopic = headerMatch[3];
      unitType = headerMatch[4];
    } else {
      const idxMatch = headerPart.match(/[0-9]+/);
      unitIndex = idxMatch ? parseInt(idxMatch[0], 10) : nodes.length + 1;
      const quoted = headerPart.match(/"[^"]*"/g) || [];
      unitName = quoted[0] ? quoted[0].slice(1, -1) : `Node ${unitIndex}`;
      unitTopic = quoted[1] ? quoted[1].slice(1, -1) : `${unitIndex}f`;
      const typeMatch = headerPart.match(/(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)/);
      unitType = typeMatch ? typeMatch[1] : "MASTER";
    }

    const metaRaw = extractTagContent(unit, "meta");
    let master = null;
    let slaves = [];
    let mainEpoch = null;
    let epoh = 3;
    let username = "";
    let password = "";
    let delegateUsers = [];
    let streamUser = "";
    let streamControls = [];
    let syncGroups = [];
    const hasMetaBlock = metaRaw !== null;

    if (metaRaw !== null) {
      const metaLines = metaRaw
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter(Boolean);
      for (const mLine of metaLines) {
        if (mLine.startsWith("master")) {
          if (/\bnull\b/i.test(mLine)) {
            master = null;
          } else {
            const nums = mLine.match(/[0-9]+/g);
            if (nums && nums.length > 0) master = parseInt(nums[0], 10);
          }
        } else if (mLine.startsWith("slaves")) {
          const nums = mLine.match(/[0-9]+/g);
          if (nums) slaves = nums.map((n) => parseInt(n, 10));
        } else if (mLine.startsWith("epoh")) {
          const nums = mLine.match(/[0-9]+/g);
          if (nums && nums.length > 0) epoh = parseInt(nums[0], 10);
        } else if (mLine.startsWith("main_epoch") && mLine.includes("=")) {
          const raw = mLine.slice(mLine.indexOf("=") + 1).trim();
          if (!raw || /\bnull\b/i.test(raw)) {
            mainEpoch = null;
          } else {
            const num = parseFloat(raw);
            mainEpoch = !isNaN(num) ? num : raw;
          }
        } else if (mLine.startsWith("username") && mLine.includes("=")) {
          let val = mLine.slice(mLine.indexOf("=") + 1).trim();
          if (val.length >= 2 && val.startsWith('"') && val.endsWith('"')) {
            val = val.slice(1, -1);
          }
          username = val;
        } else if (mLine.startsWith("password") && mLine.includes("=")) {
          let val = mLine.slice(mLine.indexOf("=") + 1).trim();
          if (val.length >= 2 && val.startsWith('"') && val.endsWith('"')) {
            val = val.slice(1, -1);
          }
          password = val;
        } else if (mLine.startsWith("user") && mLine.includes("=")) {
          let val = mLine.slice(mLine.indexOf("=") + 1).trim();
          if (val.length >= 2 && val.startsWith('"') && val.endsWith('"')) {
            val = val.slice(1, -1);
          }
          streamUser = val;
        } else if (unitType === "DELEGATE" && mLine.startsWith("user") && !mLine.includes("=")) {
          const usrM = mLine.match(/^user\s+"([^"]+)"\s+"([^"]*)"\s*$/);
          if (usrM) {
            delegateUsers.push({ username: usrM[1].trim(), password: usrM[2].trim() });
          }
        } else if (unitType === "DELEGATE" && /^array\s+\$[a-zA-Z0-9_]+\s*=/.test(mLine)) {
          const sgMatch = mLine.match(/^array\s+(\$[a-zA-Z0-9_]+)\s*=\s*\[([^\]]*)\](?:\s+"([^"]*)")?\s*$/);
          if (sgMatch) {
            const refs = sgMatch[2]
              .split(",")
              .map((s) => s.trim())
              .filter(Boolean);
            const label = sgMatch[3] ? sgMatch[3].trim() : "";
            syncGroups.push({ name: sgMatch[1].trim(), refs, label });
          }
        } else if (unitType === "STREAM" && mLine.startsWith("$")) {
          const parts = mLine.split(/\s+/);
          if (parts.length >= 2) {
            const cVar = parts[0].trim();
            const rawMode = parts[1].trim().toLowerCase();
            const cMode = rawMode.startsWith("continu") ? "continuous" : "once";
            const cExt = parts[2] ? parts[2].trim() : ".bin";
            streamControls.push({ varName: cVar, mode: cMode, extension: cExt });
          }
        }
      }
      if (unitType === "DELEGATE" && username) {
        if (!delegateUsers.some((u) => u.username === username)) {
          delegateUsers.unshift({ username, password });
        }
        username = "";
        password = "";
      }
    }

    const extractQuotedUnitLabel = (rawLine) => {
      const quoted = [];
      const re = /"([^"]*)"/g;
      let m;
      while ((m = re.exec(rawLine)) !== null) {
        quoted.push(m[1]);
      }
      const stripped = rawLine.replace(/"[^"]*"/g, "").trim();
      let u = "";
      let lbl = "";
      if (quoted.length >= 2) {
        u = quoted[0];
        lbl = quoted[1];
      } else if (quoted.length === 1) {
        lbl = quoted[0];
      }
      return { stripped, unit: u, label: lbl };
    };

    const readingRaw = extractTagContent(unit, "reading") || "";
    const delegateReading = [];
    const delegateReadingMeta = {};
    for (const rawLine of readingRaw.split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line) continue;
      const { stripped, unit: u, label: lbl } = extractQuotedUnitLabel(line);
      const cleanRead = stripped.replace(/\s+/g, " ");
      const arrReadMatch = cleanRead.match(/^array\s*\[([^\]]*)\]\s*$/);
      if (arrReadMatch) {
        const refs = arrReadMatch[1]
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean);
        if (refs.length > 0) {
          delegateReading.push({ type: "array", ref: `[${refs.join(", ")}]`, refs, unit: u, label: lbl });
        }
        continue;
      }
      const toks = stripped.split(/\s+/).map((s) => s.trim()).filter(Boolean);
      if (toks.length === 1) {
        const ref = toks[0];
        delegateReading.push(ref);
        if (u || lbl) {
          delegateReadingMeta[ref] = { unit: u, label: lbl };
        }
      } else {
        for (const tok of toks) {
          delegateReading.push(tok);
        }
      }
    }

    const writingRaw = extractTagContent(unit, "writing") || "";
    const delegateWriting = [];
    for (const rawLine of writingRaw.split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line) continue;
      const { stripped, unit: u, label: lbl } = extractQuotedUnitLabel(line);
      const clean = stripped.replace(/\s+/g, " ");
      const arrMatch = clean.match(/^array\s*\[([^\]]*)\]\s*$/);
      if (arrMatch) {
        const refs = arrMatch[1]
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean);
        if (refs.length > 0) {
          delegateWriting.push({ type: "array", ref: `[${refs.join(", ")}]`, refs, unit: u, label: lbl });
        }
        continue;
      }
      const parts = clean ? clean.split(" ") : [];
      if (parts.length >= 2) {
        delegateWriting.push({ type: parts[0].trim(), ref: parts[1].trim(), unit: u, label: lbl });
      } else if (parts.length === 1 && parts[0].startsWith("$")) {
        delegateWriting.push({ type: "string", ref: parts[0].trim(), unit: u, label: lbl });
      }
    }

    const varsRaw = extractTagContent(unit, "variables") || "";
    const variables = cleanLines(varsRaw)
      .map(parseVariableLine)
      .filter(Boolean);

    const sensorsRaw = extractTagContent(unit, "sensors") || "";
    const sensors = cleanLines(sensorsRaw)
      .map(parseSensorLine)
      .filter(Boolean);

    const elementsRaw = extractTagContent(unit, "elements") || "";
    const elements = cleanLines(elementsRaw)
      .map(parseElementLine)
      .filter(Boolean);

    const programsRaw = extractTagContent(unit, "programs") || "";
    const programs = parseProgramsSection(programsRaw);

    nodes.push({
      index: unitIndex,
      name: unitName,
      topic: unitTopic,
      type: unitType,
      hasMetaBlock: hasMetaBlock || unitType !== "MASTER",
      meta: {
        master,
        slaves,
        mainEpoch,
        epoh,
        username,
        password,
        users: delegateUsers,
        streamUser,
        streamControls,
        syncGroups,
      },
      delegateReading,
      delegateReadingMeta,
      delegateWriting,
      variables,
      sensors,
      elements,
      programs,
    });
  }

  return { nodes };
}

function serializeFnScript(model) {
  const blocks = [];

  for (const node of model.nodes) {
    let out = `${node.index}("${node.name}", "${node.topic}", [${node.type}]){\n\n`;

    if (node.type === "STREAM") {
      out += `    <meta>\n`;
      const sUser = String(node.meta?.streamUser ?? "").trim();
      const sPass = String(node.meta?.password ?? "").trim();
      if (sUser) {
        out += `        user="${sUser}"\n`;
      }
      if (sPass) {
        out += `        password="${sPass}"\n`;
      }
      for (const sc of node.meta?.streamControls || []) {
        if (!sc || !sc.varName) continue;
        const vName = String(sc.varName).trim().startsWith("$") ? String(sc.varName).trim() : `$${String(sc.varName).trim()}`;
        const mode = sc.mode === "continuous" ? "continuous" : "once";
        const ext = String(sc.extension || ".bin").trim() || ".bin";
        out += `        ${vName} ${mode} ${ext}\n`;
      }
      out += `    </meta>\n\n`;
      out += `}`;
      blocks.push(out);
      continue;
    }

    if (node.type === "DELEGATE") {
      const epVal =
        node.meta && node.meta.epoh !== undefined && node.meta.epoh !== null && !isNaN(node.meta.epoh) && Number(node.meta.epoh) > 0
          ? Number(node.meta.epoh)
          : 3;
      out += `    <meta>\n`;
      out += `        epoh=${epVal}\n`;
      const usersToWrite = [];
      for (const du of node.meta?.users || []) {
        const u = String(du?.username ?? "").trim();
        const p = String(du?.password ?? "").trim();
        if (u && !usersToWrite.some((x) => x.username === u)) {
          usersToWrite.push({ username: u, password: p });
        }
      }
      const dUser = String(node.meta?.username ?? "").trim();
      const dPass = String(node.meta?.password ?? "").trim();
      if (dUser && !usersToWrite.some((x) => x.username === dUser)) {
        usersToWrite.unshift({ username: dUser, password: dPass });
      }
      for (const du of usersToWrite) {
        out += `        user "${du.username}" "${du.password}"\n`;
      }
      for (const sg of node.meta?.syncGroups || []) {
        if (!sg || !sg.name) continue;
        const sgName = String(sg.name).trim().startsWith("$") ? String(sg.name).trim() : `$${String(sg.name).trim()}`;
        const refs = Array.isArray(sg.refs)
          ? sg.refs.map((r) => String(r).trim()).filter(Boolean)
          : [];
        const sgLabel = String(sg.label ?? "").trim();
        const labelSuffix = sgLabel ? ` "${sgLabel}"` : "";
        out += `        array ${sgName} = [${refs.join(", ")}]${labelSuffix}\n`;
      }
      out += `    </meta>\n\n`;
      out += `    <reading>\n`;
      const rMeta = node.delegateReadingMeta || {};
      for (const item of node.delegateReading || []) {
        if (item && typeof item === "object" && item.type === "array") {
          const wRef = String(item.ref || "").trim();
          const u = String(item.unit ?? "").trim();
          const lbl = String(item.label ?? "").trim();
          if (wRef !== "") {
            if (u || lbl) {
              out += `        array ${wRef} "${u}" "${lbl}"\n`;
            } else {
              out += `        array ${wRef}\n`;
            }
          }
          continue;
        }
        const trimmed = String(item ?? "").trim();
        if (trimmed !== "") {
          const meta = rMeta[trimmed] || {};
          const u = String(meta.unit ?? "").trim();
          const lbl = String(meta.label ?? "").trim();
          if (u || lbl) {
            out += `        ${trimmed} "${u}" "${lbl}"\n`;
          } else {
            out += `        ${trimmed}\n`;
          }
        }
      }
      out += `    </reading>\n\n`;
      out += `    <writing>\n`;
      for (const item of node.delegateWriting || []) {
        if (!item) continue;
        const wType = String(item.type || "string").trim();
        const wRef = String(item.ref || "").trim();
        const u = String(item.unit ?? "").trim();
        const lbl = String(item.label ?? "").trim();
        if (wRef !== "") {
          if (u || lbl) {
            out += `        ${wType} ${wRef} "${u}" "${lbl}"\n`;
          } else {
            out += `        ${wType} ${wRef}\n`;
          }
        }
      }
      out += `    </writing>\n\n`;
      out += `}`;
      blocks.push(out);
      continue;
    }

    const hasMainEpoch =
      node.meta?.mainEpoch !== null &&
      node.meta?.mainEpoch !== undefined &&
      String(node.meta.mainEpoch).trim() !== "";
    const needsMeta =
      node.type === "SHUNT" ||
      node.type === "BRIDGE" ||
      node.type === "SLAVE" ||
      hasMainEpoch ||
      node.meta.master !== null ||
      (node.meta.slaves && node.meta.slaves.length > 0);

    if (needsMeta) {
      out += `    <meta>\n`;
      if (node.meta.master !== null && node.meta.master !== "" && !isNaN(node.meta.master)) {
        out += `        master = ${node.meta.master}\n`;
      } else if (node.type === "BRIDGE") {
        out += `        master = null\n`;
      }
      if (node.meta.slaves && node.meta.slaves.length > 0) {
        out += `        slaves = [${node.meta.slaves.join(", ")}]\n`;
      }
      if (hasMainEpoch) {
        out += `        main_epoch = ${String(node.meta.mainEpoch).trim()}\n`;
      }
      out += `    </meta>\n\n`;
    }

    out += `    <variables>\n`;
    for (const v of node.variables) {
      const scopeStr = v.isGlobal ? "global " : "       ";
      const typeStr = v.type.padEnd(8, " ");
      const nameStr = (v.name.startsWith("$") ? v.name : `$${v.name}`).padEnd(18, " ");
      let formattedVal = String(v.value ?? "").trim();

      if (v.type === "string") {
        const stripped = formattedVal.replace(/^"|"$/g, "");
        formattedVal = `"${stripped}"`;
      } else if (v.type === "array") {
        if (!formattedVal.startsWith("[")) formattedVal = `[${formattedVal}`;
        if (!formattedVal.endsWith("]")) formattedVal = `${formattedVal}]`;
      } else if (v.type === "float") {
        if (formattedVal !== "" && !formattedVal.includes(".")) {
          formattedVal = `${formattedVal}.0`;
        }
      }

      out += `        ${scopeStr}${typeStr}${nameStr}= ${formattedVal}\n`;
    }
    out += `    </variables>\n\n`;

    out += `    <sensors>\n`;
    for (const s of node.sensors) {
      if (s.senType === "signal") {
        out += `        signal("${s.name}", ${s.index}, ${s.readings})\n`;
      } else {
        const ep = !s.epoch || s.epoch.trim() === "" ? "NULL" : s.epoch.trim();
        out += `        sensor("${s.name}", ${s.index}, ${ep}, ${s.readings})\n`;
      }
    }
    out += `    </sensors>\n\n`;

    out += `    <elements>\n`;
    for (const el of node.elements) {
      if (el.elType === "switch") {
        out += `        switch("${el.name}", ${el.index}, ${el.value}, ${el.force})\n`;
      } else if (el.elType === "trigger") {
        out += `        trigger("${el.name}", ${el.index}, ${el.value}, ${el.force})\n`;
      } else if (el.elType === "list") {
        out += `        list("${el.name}", ${el.index}, ${el.listValues}, ${el.listNames}, ${el.state}, ${el.force})\n`;
      }
    }
    out += `    </elements>\n\n`;

    out += `    <programs>\n`;
    for (const p of node.programs) {
      if (p.progType === "valCondition") {
        const prefix = p.funName && p.funName.trim() !== "" ? `${p.funName.trim()} = ` : "";
        out += `        ${prefix}valCondition(\n`;
        out += `            "${p.name}",\n`;
        const condLines = (p.conditions || []).map(
          (c) => `            ${c.left} ${c.op} ${c.right}`
        );
        out += condLines.join("\n") + ",\n";
        const resLines = (p.results || []).map(
          (r) => `            ${r.left} ${r.op} ${r.right}`
        );
        out += resLines.join("\n") + "\n";
        out += `        );\n`;
      } else if (p.progType === "phase") {
        const prefix = p.funName && p.funName.trim() !== "" ? `${p.funName.trim()} = ` : "";
        const stLines = (p.statements || []).map((st) =>
          st.op === "wait"
            ? `            wait(${st.right})`
            : `            ${st.left} ${st.op || "="} ${st.right}`
        );
        out += `        ${prefix}phase(\n`;
        if (stLines.length > 0) {
          out += stLines.join("\n") + "\n";
        }
        out += `        );\n`;
      } else if (p.progType === "serial") {
        const prefix = p.funName && p.funName.trim() !== "" ? `${p.funName.trim()} = ` : "";
        out += `        ${prefix}serial("${p.name}", ${p.switches}, ${p.epoch}, ${p.time}, ${p.lastIndex});\n`;
      } else if (p.progType === "counter") {
        const prefix = p.funName && p.funName.trim() !== "" ? `${p.funName.trim()} = ` : "";
        const dirVal = Number(p.direction) === 0 ? 0 : 1;
        out += `        ${prefix}counter("${p.name}", ${dirVal}, ${p.epoch}, ${p.targetVar}, ${p.tick});\n`;
      } else if (p.progType === "timeLim") {
        out += `        timeLim(${p.functionVar}, ${p.startVar}, ${p.endVar});\n`;
      }
    }
    out += `    </programs>\n\n`;
    out += `}`;
    blocks.push(out);
  }

  return blocks.join("\n\n");
}

function validateFnTextSyntax(text) {
  const diagnostics = [];
  const raw = String(text ?? "");
  if (!raw.trim()) {
    diagnostics.push({
      severity: "error",
      nodeIndex: "-",
      section: "Syntax",
      message: "Script cannot be empty. At least one valid node block is required.",
    });
    return diagnostics;
  }

  let depth = 0;
  let inString = false;
  for (let i = 0; i < raw.length; i++) {
    const ch = raw[i];
    if (ch === '"' && raw[i - 1] !== "\\") {
      inString = !inString;
      continue;
    }
    if (inString) continue;
    if (ch === "{") {
      depth++;
      if (depth > 1) {
        diagnostics.push({
          severity: "error",
          nodeIndex: "-",
          section: "Syntax",
          message: "Unexpected nested '{' inside a node block.",
        });
        return diagnostics;
      }
    } else if (ch === "}") {
      depth--;
      if (depth < 0) {
        diagnostics.push({
          severity: "error",
          nodeIndex: "-",
          section: "Syntax",
          message: "Unexpected '}' without a matching '{'.",
        });
        return diagnostics;
      }
    }
  }
  if (inString) {
    diagnostics.push({
      severity: "error",
      nodeIndex: "-",
      section: "Syntax",
      message: "Unterminated string literal (\").",
    });
    return diagnostics;
  }
  if (depth !== 0) {
    diagnostics.push({
      severity: "error",
      nodeIndex: "-",
      section: "Syntax",
      message: "Unclosed node block: missing closing '}'.",
    });
    return diagnostics;
  }

  const units = raw.split("}");
  let validUnitCount = 0;
  for (const unit of units) {
    if (!unit.trim()) continue;
    const openBrace = unit.indexOf("{");
    if (openBrace === -1) {
      diagnostics.push({
        severity: "error",
        nodeIndex: "-",
        section: "Syntax",
        message: "Unexpected content outside node block (missing '{').",
      });
      continue;
    }
    const header = unit.slice(0, openBrace).trim();
    const headerMatch = header.match(
      /^([0-9]+)\s*\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*,\s*\[\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\s*\]\s*\)$/
    );
    if (!headerMatch) {
      diagnostics.push({
        severity: "error",
        nodeIndex: "-",
        section: "Header",
        message: `Malformed node header "${header}". Expected: id("Name", "Topic", [MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM])`,
      });
      continue;
    }
    validUnitCount++;
    const nIdx = parseInt(headerMatch[1], 10);
    const role = headerMatch[4];
    if (role === "STREAM") {
      if (extractTagContent(unit, "meta") === null) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Meta",
          message: `STREAM node #${nIdx} is missing required <meta>...</meta> block.`,
        });
      }
      continue;
    }
    if (role === "DELEGATE") {
      if (extractTagContent(unit, "meta") === null) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Meta",
          message: `DELEGATE node #${nIdx} is missing required <meta>...</meta> block.`,
        });
      }
      if (extractTagContent(unit, "reading") === null) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Reading",
          message: `DELEGATE node #${nIdx} is missing required <reading>...</reading> block.`,
        });
      }
      if (extractTagContent(unit, "writing") === null) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Writing",
          message: `DELEGATE node #${nIdx} is missing required <writing>...</writing> block.`,
        });
      }
      continue;
    }
    if ((role === "SHUNT" || role === "BRIDGE" || role === "SLAVE") && extractTagContent(unit, "meta") === null) {
      diagnostics.push({
        severity: "error",
        nodeIndex: nIdx,
        section: "Meta",
        message: `${role} node #${nIdx} is missing required <meta>...</meta> block.`,
      });
    }
    for (const tag of ["variables", "sensors", "elements", "programs"]) {
      if (extractTagContent(unit, tag) === null) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Syntax",
          message: `Node #${nIdx} is missing required <${tag}>...</${tag}> block.`,
        });
      }
    }
  }

  if (validUnitCount === 0 && diagnostics.length === 0) {
    diagnostics.push({
      severity: "error",
      nodeIndex: "-",
      section: "Syntax",
      message: "No valid node blocks found in script.",
    });
  }
  return diagnostics;
}

function findTargetNodeVariable(targetNode, targetVarName, requireGlobal = false) {
  if (!targetNode) return null;
  const raw = String(targetVarName ?? "").trim();
  const cleanName = raw.startsWith("$") ? raw : `$${raw}`;
  const inVars = (targetNode.variables || []).find(
    (tv) => tv.name === cleanName && (!requireGlobal || tv.isGlobal)
  );
  if (inVars) return inVars;
  if (targetNode.type === "STREAM") {
    const sc = (targetNode.meta?.streamControls || []).find((item) => {
      const n = String(item?.varName ?? "").trim();
      if (!n) return false;
      return (n.startsWith("$") ? n : `$${n}`) === cleanName;
    });
    if (sc) {
      return { name: cleanName, type: "int", value: "0", isGlobal: true };
    }
  }
  return null;
}

function parseArrayValuesListForSpan(rawVal) {
  const s = String(rawVal ?? "").trim();
  if (!s.startsWith("[") || !s.endsWith("]")) return [];
  const inner = s.slice(1, -1).trim();
  if (!inner) return [];
  const rangeMatch = inner.match(/^(-?[0-9]+)\s*-\s*(-?[0-9]+)$/);
  if (rangeMatch) {
    const start = parseInt(rangeMatch[1], 10);
    const end = parseInt(rangeMatch[2], 10);
    const out = [];
    const step = start <= end ? 1 : -1;
    if (Math.abs(end - start) <= 4096) {
      for (let v = start; step > 0 ? v <= end : v >= end; v += step) {
        out.push(String(v));
      }
      return out;
    }
    return [`range:${start}..${end}`];
  }
  return inner.split(",").map((p) => p.trim().replace(/^"|"$/g, "")).filter((p) => p.length > 0);
}

function inspectDelegateSyncMember(nodeMap, rawRef) {
  const ref = String(rawRef ?? "").trim();
  const mm = ref.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
  if (!mm) {
    return { error: `Invalid member reference "${ref}". Expected $<nodeIndex>$<varName>.` };
  }
  const targetNodeId = parseInt(mm[1], 10);
  const targetVarName = mm[2];
  const targetNode = nodeMap.get(targetNodeId);
  if (!targetNode || targetNode.type === "DELEGATE") {
    return { error: `References "${ref}", but Node #${targetNodeId} does not exist (or is a DELEGATE node).` };
  }
  const found = findTargetNodeVariable(targetNode, targetVarName, false);
  if (!found) {
    return { error: `References "${ref}", but variable "${targetVarName}" does not exist on Node #${targetNodeId}.` };
  }
  if (!found.isGlobal) {
    return { error: `Variable "${ref}" must be declared "global" to be controlled by a sync group.` };
  }
  if (targetNode.type === "STREAM") {
    return { role: "stream", dataType: "int", spanKey: "stream", spanDesc: "STREAM trigger" };
  }
  const varsByName = new Map((targetNode.variables || []).map((v) => [v.name, v]));
  for (const el of targetNode.elements || []) {
    if (el.elType === "switch" || el.elType === "trigger") {
      if (el.value === targetVarName && el.force !== targetVarName) {
        return { error: `"${ref}" is an element programmable variable on Node #${targetNodeId}; sync groups must use the element's force variable ("${el.force}").` };
      }
      if (el.force === targetVarName) {
        return {
          role: `${el.elType}_force`,
          dataType: found.type,
          spanKey: `${el.elType}_force`,
          spanDesc: `${el.elType} force`,
        };
      }
    } else if (el.elType === "list") {
      if (el.state === targetVarName && el.force !== targetVarName) {
        return { error: `"${ref}" is a list programmable variable on Node #${targetNodeId}; sync groups must use the list's force variable ("${el.force}").` };
      }
      if (el.force === targetVarName) {
        const listVar = varsByName.get(el.listValues);
        const vals = parseArrayValuesListForSpan(listVar ? listVar.value : "");
        const spanSummary = vals.length > 0 ? `[${vals[0]}..${vals[vals.length - 1]}] (${vals.length})` : (listVar ? listVar.value : "empty");
        return {
          role: "list_force",
          dataType: found.type,
          spanKey: `list_force:${vals.join(",")}`,
          spanDesc: `list ${spanSummary}`,
        };
      }
    }
  }
  return {
    role: found.type,
    dataType: found.type,
    spanKey: `var:${found.type}`,
    spanDesc: found.type,
  };
}

function validateFnModel(model) {
  const diagnostics = [];
  if (!model || !Array.isArray(model.nodes) || model.nodes.length === 0) {
    diagnostics.push({
      severity: "error",
      nodeIndex: "-",
      section: "Script",
      message: "Script must contain at least one valid node (MASTER, SLAVE, SHUNT, or BRIDGE).",
    });
    return diagnostics;
  }

  const seenNodeIds = new Set();
  const nodeMap = new Map();

  for (const n of model.nodes) {
    nodeMap.set(Number(n.index), n);
  }

  for (const node of model.nodes) {
    const nIdx = Number(node.index);
    if (!Number.isInteger(nIdx) || nIdx < 0) {
      diagnostics.push({
        severity: "error",
        nodeIndex: node.index ?? "-",
        section: "Header",
        message: `Node index "${node.index}" must be a non-negative integer.`,
      });
    }
    if (seenNodeIds.has(nIdx)) {
      diagnostics.push({
        severity: "error",
        nodeIndex: nIdx,
        section: "Header",
        message: `Duplicate node index ${nIdx}. Each node must have a unique integer index.`,
      });
    }
    seenNodeIds.add(nIdx);

    const rawName = String(node.name ?? "");
    if (!rawName.trim() || /["{}\r\n]/.test(rawName)) {
      diagnostics.push({
        severity: "error",
        nodeIndex: nIdx,
        section: "Header",
        message: `Node name "${node.name}" must be non-empty and cannot contain quotes ('"'), braces ('{' or '}'), or line breaks. Cyrillic and other international letters are supported.`,
      });
    }

    if (!node.topic || !/^[A-Za-z0-9_-]+$/.test(node.topic)) {
      diagnostics.push({
        severity: "error",
        nodeIndex: nIdx,
        section: "Header",
        message: `Node machine topic "${node.topic}" must be non-empty and use only Latin letters (A-Z, a-z), digits (0-9), '-' or '_'.`,
      });
    }

    if (node.type === "DELEGATE") {
      const epVal = Number(node.meta?.epoh);
      if (!Number.isInteger(epVal) || epVal <= 0) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Meta",
          message: `DELEGATE node #${nIdx} requires a positive integer "epoh" inside <meta>.`,
        });
      }
      const rList = Array.isArray(node.delegateReading) ? node.delegateReading : [];
      const wList = Array.isArray(node.delegateWriting) ? node.delegateWriting : [];
      const sgList = Array.isArray(node.meta?.syncGroups) ? node.meta.syncGroups : [];
      const syncGroupMap = new Map();

      for (const sg of sgList) {
        const sgName = String(sg?.name ?? "").trim();
        if (!/^\$[a-zA-Z0-9_]+$/.test(sgName)) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Meta",
            message: `Invalid sync group name "${sgName}" in DELEGATE <meta>. Expected format: array $group_name = [$1$var, ...].`,
          });
          continue;
        }
        if (syncGroupMap.has(sgName)) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Meta",
            message: `Duplicate sync group "${sgName}" in DELEGATE #${nIdx} <meta>.`,
          });
          continue;
        }
        const sgRefs = Array.isArray(sg.refs) ? sg.refs.map((r) => String(r).trim()).filter(Boolean) : [];
        if (sgRefs.length === 0) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Meta",
            message: `Sync group "${sgName}" in DELEGATE #${nIdx} <meta> must list at least one $<node>$<var> reference.`,
          });
          continue;
        }
        let baselineSpec = null;
        let allValid = true;
        for (const memberRef of sgRefs) {
          const spec = inspectDelegateSyncMember(nodeMap, memberRef);
          if (spec.error) {
            allValid = false;
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Meta",
              message: `Sync group "${sgName}": ${spec.error}`,
            });
            continue;
          }
          if (!baselineSpec) {
            baselineSpec = { ref: memberRef, ...spec };
          } else if (spec.spanKey !== baselineSpec.spanKey) {
            allValid = false;
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Meta",
              message: `Sync group "${sgName}" mixes incompatible types/spans: "${baselineSpec.ref}" (${baselineSpec.spanDesc}) vs "${memberRef}" (${spec.spanDesc}).`,
            });
          }
        }
        if (allValid || baselineSpec) {
          syncGroupMap.set(sgName, { name: sgName, refs: sgRefs, spec: baselineSpec });
        }
      }
      if (rList.length === 0 && wList.length === 0) {
        diagnostics.push({
          severity: "warn",
          nodeIndex: nIdx,
          section: "Reading/Writing",
          message: `DELEGATE node #${nIdx} has no variables in <reading> or <writing>.`,
        });
      }
      for (const rEntry of rList) {
        if (rEntry && typeof rEntry === "object" && rEntry.type === "array") {
          const rRefStr = String(rEntry.ref ?? "").trim();
          const memberRefs = Array.isArray(rEntry.refs) && rEntry.refs.length > 0
            ? rEntry.refs
            : rRefStr.slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
          if (memberRefs.length === 0) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Reading",
              message: `Delegate <reading> group "${rRefStr}" must contain at least one $<node>$<var> reference.`,
            });
            continue;
          }
          for (const memberRef of memberRefs) {
            const mm = String(memberRef ?? "").trim().match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
            if (!mm) {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Reading",
                message: `Invalid sensor group member "${memberRef}" in <reading> "${rRefStr}". Expected $<nodeIndex>$<varName>.`,
              });
              continue;
            }
            const targetNodeId = parseInt(mm[1], 10);
            const targetVarName = mm[2];
            const targetNode = nodeMap.get(targetNodeId);
            if (!targetNode || targetNode.type === "DELEGATE") {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Reading",
                message: `Delegate <reading> group "${rRefStr}" references "${memberRef}", but Node #${targetNodeId} does not exist (or is a DELEGATE node).`,
              });
            } else {
              const found = findTargetNodeVariable(targetNode, targetVarName);
              if (!found) {
                diagnostics.push({
                  severity: "error",
                  nodeIndex: nIdx,
                  section: "Reading",
                  message: `Delegate <reading> group "${rRefStr}" references "${memberRef}", but variable "${targetVarName}" does not exist on Node #${targetNodeId}.`,
                });
              }
            }
          }
          continue;
        }
        const ref = rEntry;
        const m = String(ref ?? "").trim().match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
        if (!m) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Reading",
            message: `Invalid <reading> variable reference "${ref}". Expected format: $<nodeIndex>$<varName> (e.g. $2$eff1).`,
          });
          continue;
        }
        const targetNodeId = parseInt(m[1], 10);
        const targetVarName = m[2];
        const targetNode = nodeMap.get(targetNodeId);
        if (!targetNode || targetNode.type === "DELEGATE") {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Reading",
            message: `Delegate <reading> references "${ref}", but Node #${targetNodeId} does not exist (or is a DELEGATE node).`,
          });
        } else {
          const found = findTargetNodeVariable(targetNode, targetVarName);
          if (!found) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Reading",
              message: `Delegate <reading> references "${ref}", but variable "${targetVarName}" does not exist on Node #${targetNodeId}.`,
            });
          }
        }
      }
      for (const wItem of wList) {
        const wType = String(wItem?.type ?? "").trim();
        const ref = String(wItem?.ref ?? "").trim();
        if (!["int", "float", "string", "array", "fun"].includes(wType)) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Writing",
            message: `Delegate <writing> entry "${wType} ${ref}" has invalid data type "${wType}" (must be int, float, string, array, or fun).`,
          });
        }
        if (wType === "array" && ref.startsWith("[") && ref.endsWith("]")) {
          const memberRefs = Array.isArray(wItem.refs) && wItem.refs.length > 0
            ? wItem.refs
            : ref.slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
          if (memberRefs.length === 0) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Writing",
              message: `Delegate <writing> group "${ref}" must contain at least one $<node>$<var> reference.`,
            });
            continue;
          }
          for (const memberRef of memberRefs) {
            if (/^\$[a-zA-Z0-9_]+$/.test(memberRef)) {
              if (!syncGroupMap.has(memberRef)) {
                diagnostics.push({
                  severity: "error",
                  nodeIndex: nIdx,
                  section: "Writing",
                  message: `Delegate <writing> group "${ref}" references sync group "${memberRef}", which is not defined in <meta>.`,
                });
              }
              continue;
            }
            const mm = memberRef.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
            if (!mm) {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Writing",
                message: `Invalid group member "${memberRef}" in <writing> "${ref}". Expected $<nodeIndex>$<varName> or $<syncGroup>.`,
              });
              continue;
            }
            const targetNodeId = parseInt(mm[1], 10);
            const targetVarName = mm[2];
            const targetNode = nodeMap.get(targetNodeId);
            if (!targetNode || targetNode.type === "DELEGATE") {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Writing",
                message: `Delegate <writing> group "${ref}" references "${memberRef}", but Node #${targetNodeId} does not exist (or is a DELEGATE node).`,
              });
            } else {
              const found = findTargetNodeVariable(targetNode, targetVarName);
              if (!found) {
                diagnostics.push({
                  severity: "error",
                  nodeIndex: nIdx,
                  section: "Writing",
                  message: `Delegate <writing> group "${ref}" references "${memberRef}", but variable "${targetVarName}" does not exist on Node #${targetNodeId}.`,
                });
              }
            }
          }
          continue;
        }
        if (/^\$[a-zA-Z0-9_]+$/.test(ref)) {
          if (!syncGroupMap.has(ref)) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Writing",
              message: `Delegate <writing> references "${ref}", which is neither $<node>$<var> nor a sync group defined in <meta>.`,
            });
          }
          continue;
        }
        const m = ref.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
        if (!m) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Writing",
            message: `Invalid <writing> variable reference "${ref}". Expected format: <type> $<nodeIndex>$<varName> (e.g. string $3$arf).`,
          });
          continue;
        }
        const targetNodeId = parseInt(m[1], 10);
        const targetVarName = m[2];
        const targetNode = nodeMap.get(targetNodeId);
        if (!targetNode || targetNode.type === "DELEGATE") {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Writing",
            message: `Delegate <writing> references "${ref}", but Node #${targetNodeId} does not exist (or is a DELEGATE node).`,
          });
        } else {
          const found = findTargetNodeVariable(targetNode, targetVarName);
          if (!found) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Writing",
              message: `Delegate <writing> references "${ref}", but variable "${targetVarName}" does not exist on Node #${targetNodeId}.`,
            });
          } else if (found.type !== wType) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Writing",
              message: `Delegate <writing> declares "${wType} ${ref}", but "${targetVarName}" on Node #${targetNodeId} is of type "${found.type}".`,
            });
          }
        }
      }
      continue;
    }

    if (node.type === "SLAVE" && !node.meta.master) {
      diagnostics.push({
        severity: "warn",
        nodeIndex: nIdx,
        section: "Meta",
        message: `SLAVE node usually specifies a "master = <id>" inside <meta>.`,
      });
    }
    if ((node.type === "SHUNT" || node.type === "BRIDGE") && (!node.meta.slaves || node.meta.slaves.length === 0)) {
      diagnostics.push({
        severity: "warn",
        nodeIndex: nIdx,
        section: "Meta",
        message: `${node.type} node usually specifies "slaves = [...]" inside <meta>.`,
      });
    }
    const rawMainEp = node.meta?.mainEpoch;
    if (rawMainEp !== null && rawMainEp !== undefined && String(rawMainEp).trim() !== "") {
      const mainEpNum = Number(rawMainEp);
      if (!Number.isFinite(mainEpNum) || mainEpNum <= 0) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Meta",
          message: `Node #${nIdx} main_epoch ("${rawMainEp}") must be a positive number in seconds (e.g. 0.02).`,
        });
      }
    }

    const localVars = new Map();
    for (const v of node.variables) {
      if (!v.name.startsWith("$") || /\s/.test(v.name)) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Variables",
          message: `Variable "${v.name}" must start with "$" and contain no spaces.`,
        });
      }
      if (v.type === "string" && /\s/.test(String(v.value))) {
        diagnostics.push({
          severity: "warn",
          nodeIndex: nIdx,
          section: "Variables",
          message: `String variable "${v.name}" contains spaces ("${v.value}"). Note: AAU parseVariables splits lines by space.`,
        });
      }
      if (localVars.has(v.name)) {
        diagnostics.push({
          severity: "warn",
          nodeIndex: nIdx,
          section: "Variables",
          message: `Duplicate variable "${v.name}" in Node ${nIdx}.`,
        });
      }
      localVars.set(v.name, v);
    }

    const checkVarExists = (varRef, section, contextDesc, allowNull = false) => {
      if (!varRef) return;
      if (allowNull && varRef === "NULL") return;
      if (!varRef.startsWith("$")) return;

      const crossMatch = varRef.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
      if (crossMatch) {
        const targetNodeId = parseInt(crossMatch[1], 10);
        const targetVarName = crossMatch[2];
        const targetNode = nodeMap.get(targetNodeId);
        if (!targetNode) {
          diagnostics.push({
            severity: "warn",
            nodeIndex: nIdx,
            section,
            message: `${contextDesc} references "${varRef}", but Node ${targetNodeId} is not defined in this file.`,
          });
        } else {
          const found = findTargetNodeVariable(targetNode, targetVarName, true);
          if (!found) {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section,
              message: `${contextDesc} references "${varRef}", but Node ${targetNodeId} has no global variable "${targetVarName}".`,
            });
          }
        }
        return;
      }

      if (!localVars.has(varRef)) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section,
          message: `${contextDesc} references undefined variable "${varRef}".`,
        });
      }
    };

    const checkTimestampVarZero = (varRef, contextDesc) => {
      const refStr = String(varRef ?? "").trim();
      if (!refStr || !refStr.startsWith("$")) {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Programs",
          message: `${contextDesc} must reference an int variable initialized to 0 (found "${refStr}").`,
        });
        return;
      }
      let targetVar = null;
      const crossMatch = refStr.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
      if (crossMatch) {
        const targetNode = nodeMap.get(parseInt(crossMatch[1], 10));
        if (targetNode) {
          targetVar = findTargetNodeVariable(targetNode, crossMatch[2], true);
        }
      } else {
        targetVar = localVars.get(refStr) || null;
      }
      if (!targetVar) return;
      if (targetVar.type !== "int" || String(targetVar.value ?? "").trim() !== "0") {
        diagnostics.push({
          severity: "error",
          nodeIndex: nIdx,
          section: "Programs",
          message: `${contextDesc} variable "${refStr}" must be of type "int" initialized to 0 (found ${targetVar.type} = "${targetVar.value}").`,
        });
      }
    };

    for (const v of node.variables) {
      if (v.type === "array") {
        const refs = String(v.value).match(/\$[0-9a-zA-Z_$]+/g) || [];
        for (const r of refs) {
          checkVarExists(r, "Variables", `Array "${v.name}"`);
        }
      }
    }

    for (const s of node.sensors) {
      if (s.senType === "signal") {
        checkVarExists(s.readings, "Sensors", `Signal "${s.name}" variable`, false);
        if (s.readings && localVars.has(s.readings)) {
          const sv = localVars.get(s.readings);
          if (sv.type !== "string") {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Sensors",
              message: `Signal "${s.name}" variable "${s.readings}" must be of type "string" (found "${sv.type}").`,
            });
          } else {
            const cleanVal = String(sv.value ?? "").replace(/^"|"$/g, "");
            if (/\s/.test(cleanVal) || cleanVal.length > 10) {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Sensors",
                message: `Signal "${s.name}" variable "${s.readings}" value ("${cleanVal}") must contain no spaces and at most 10 characters.`,
              });
            }
          }
        }
      } else {
        checkVarExists(s.epoch, "Sensors", `Sensor "${s.name}" epoch`, true);
        checkVarExists(s.readings, "Sensors", `Sensor "${s.name}" readings`, false);
      }
    }

    const usedForceVars = new Map();
    for (const el of node.elements) {
      if (el.elType === "switch" || el.elType === "trigger") {
        checkVarExists(el.value, "Elements", `${el.elType} "${el.name}" value`);
        checkVarExists(el.force, "Elements", `${el.elType} "${el.name}" force`);
      } else if (el.elType === "list") {
        checkVarExists(el.listValues, "Elements", `list "${el.name}" values`);
        checkVarExists(el.listNames, "Elements", `list "${el.name}" names`);
        checkVarExists(el.state, "Elements", `list "${el.name}" state`);
        checkVarExists(el.force, "Elements", `list "${el.name}" force`);
      }
      if (el.force) {
        if (usedForceVars.has(el.force)) {
          diagnostics.push({
            severity: "warn",
            nodeIndex: nIdx,
            section: "Elements",
            message: `Force variable "${el.force}" on ${el.elType} "${el.name}" is also used by "${usedForceVars.get(el.force)}". Forcing one will force all elements sharing "${el.force}".`,
          });
        } else {
          usedForceVars.set(el.force, el.name);
        }
      }
      if (el.force && localVars.has(el.force)) {
        const fv = localVars.get(el.force);
        if (fv.type !== "string") {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Elements",
            message: `Force variable "${el.force}" on ${el.elType} "${el.name}" must be of type "string" (found "${fv.type}").`,
          });
        }
      }
    }

    for (const p of node.programs) {
      if (p.progType === "valCondition") {
        if (p.funName) checkVarExists(p.funName, "Programs", `valCondition "${p.name}" function var`);
        for (const c of p.conditions || []) {
          checkVarExists(c.left, "Programs", `valCondition "${p.name}" condition`);
          if (String(c.right).startsWith("$")) {
            checkVarExists(c.right, "Programs", `valCondition "${p.name}" condition`);
          }
        }
        for (const r of p.results || []) {
          checkVarExists(r.left, "Programs", `valCondition "${p.name}" result`);
          if (String(r.right).startsWith("$")) {
            checkVarExists(r.right, "Programs", `valCondition "${p.name}" result`);
          }
        }
      } else if (p.progType === "phase") {
        if (!p.funName || !String(p.funName).trim()) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Programs",
            message: `phase program must declare a functional variable (e.g. $ff = phase(...)).`,
          });
        } else {
          checkVarExists(p.funName, "Programs", `phase functional variable`);
          const fv = localVars.get(p.funName);
          if (fv) {
            if (fv.type !== "fun" && fv.type !== "int") {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Programs",
                message: `phase functional variable "${p.funName}" must be of type "fun" or "int" (found "${fv.type}").`,
              });
            } else if (String(fv.value ?? "").trim() !== "0") {
              diagnostics.push({
                severity: "warn",
                nodeIndex: nIdx,
                section: "Programs",
                message: `phase functional variable "${p.funName}" defaults to 0 so it starts when turned to 1 and resets to 0 when done (found "${fv.value}").`,
              });
            }
          }
        }
        const stmts = Array.isArray(p.statements) ? p.statements : [];
        if (stmts.length === 0) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Programs",
            message: `phase "${p.funName || "unnamed"}" must contain at least one statement line.`,
          });
        }
        for (const st of stmts) {
          if (st.op === "wait") {
            const rawDur = String(st.right ?? "").trim();
            if (rawDur.startsWith("$")) {
              checkVarExists(rawDur, "Programs", `phase "${p.funName || "phase"}" wait duration`);
            } else if (!/^[0-9]+(?:\.[0-9]+)?$/.test(rawDur)) {
              diagnostics.push({
                severity: "error",
                nodeIndex: nIdx,
                section: "Programs",
                message: `phase "${p.funName || "phase"}" wait(${rawDur}) requires a non-negative number of seconds or variable.`,
              });
            }
            continue;
          }
          if (st.op !== "=") {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Programs",
              message: `phase "${p.funName || "unnamed"}" malformed statement "${st.left}": use "$var = value" or "wait(seconds)".`,
            });
            continue;
          }
          checkVarExists(st.left, "Programs", `phase "${p.funName || "phase"}" statement`);
          if (String(st.right).startsWith("$")) {
            checkVarExists(st.right, "Programs", `phase "${p.funName || "phase"}" statement`);
          }
        }
      } else if (p.progType === "serial") {
        if (p.funName) checkVarExists(p.funName, "Programs", `serial "${p.name}" function var`);
        checkVarExists(p.switches, "Programs", `serial "${p.name}" switches`);
        if (String(p.epoch).startsWith("$")) checkVarExists(p.epoch, "Programs", `serial "${p.name}" epoch`);
        if (String(p.time).startsWith("$")) checkVarExists(p.time, "Programs", `serial "${p.name}" time`);
        checkTimestampVarZero(p.time, `serial "${p.name}" timestamp`);
        if (String(p.lastIndex).startsWith("$")) checkVarExists(p.lastIndex, "Programs", `serial "${p.name}" lastIndex`);
      } else if (p.progType === "counter") {
        if (!p.name || !String(p.name).trim()) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Programs",
            message: `counter program is missing a program name.`,
          });
        }
        if (p.funName) checkVarExists(p.funName, "Programs", `counter "${p.name}" function var`);
        const dirNum = Number(p.direction);
        if (dirNum !== 0 && dirNum !== 1) {
          diagnostics.push({
            severity: "error",
            nodeIndex: nIdx,
            section: "Programs",
            message: `counter "${p.name}" direction must be 1 (1 → 0) or 0 (0 → 1).`,
          });
        }
        if (String(p.epoch).startsWith("$")) {
          checkVarExists(p.epoch, "Programs", `counter "${p.name}" epoch`);
        }
        checkVarExists(p.targetVar, "Programs", `counter "${p.name}" target variable`);
        checkVarExists(p.tick, "Programs", `counter "${p.name}" tick variable`);
        checkTimestampVarZero(p.tick, `counter "${p.name}" tick`);

        if (p.targetVar && localVars.has(p.targetVar)) {
          const tv = localVars.get(p.targetVar);
          const isSwitchVar = (node.elements || []).some(
            (el) => el.elType === "switch" && (el.value === p.targetVar || el.force === p.targetVar)
          );
          if (!isSwitchVar && tv.type !== "fun") {
            diagnostics.push({
              severity: "error",
              nodeIndex: nIdx,
              section: "Programs",
              message: `counter "${p.name}" target variable "${p.targetVar}" must be a switch variable (control or force) or a "fun" variable.`,
            });
          }
        }
      } else if (p.progType === "timeLim") {
        checkVarExists(p.functionVar, "Programs", `timeLim function`);
        checkVarExists(p.startVar, "Programs", `timeLim start`);
        checkVarExists(p.endVar, "Programs", `timeLim end`);
      }
    }
  }

  // Warn if no sensor or timed program shortens AAU's 24-hour (86400s) default epoch
  const hasActiveShortEpoch = model.nodes.some((node) => {
    if (node.type === "DELEGATE" || node.type === "STREAM") return false;
    const varByName = new Map((node.variables || []).map((v) => [v.name, v]));
    const hasSensorEpoch = (node.sensors || []).some((s) => {
      if (s.senType === "signal") return false;
      const ep = String(s.epoch ?? "").trim();
      if (!ep || ep.toUpperCase() === "NULL") return false;
      if (ep.startsWith("$")) {
        const v = varByName.get(ep);
        if (!v) return true;
        const num = Number(v.value);
        return !isNaN(num) && num > 0 && num < 86400;
      }
      const num = Number(ep);
      return !isNaN(num) && num > 0 && num < 86400;
    });
    const mainEpRaw = node.meta?.mainEpoch;
    const mainEpNum = Number(mainEpRaw);
    const hasMainEpoch =
      mainEpRaw !== null &&
      mainEpRaw !== undefined &&
      String(mainEpRaw).trim() !== "" &&
      !isNaN(mainEpNum) &&
      mainEpNum > 0 &&
      mainEpNum < 86400;
    const hasTimedProgram = (node.programs || []).some(
      (p) => p.progType === "serial" || p.progType === "counter" || p.progType === "timeLim"
    );
    return hasMainEpoch || hasSensorEpoch || hasTimedProgram;
  });

  if (!hasActiveShortEpoch) {
    diagnostics.push({
      severity: "warn",
      nodeIndex: "-",
      section: "AAU Epoch",
      message:
        "AAU's default epoch is 24 hours (86400s). No sensor or timed program defines a shorter epoch, so AAU will pause 24h between reruns—add a dummy sensor with a short epoch (e.g. 1–10s) to minimize the pause.",
    });
  }

  return diagnostics;
}

function autoCorrectFnModel(model) {
  const changes = [];
  if (!model || !Array.isArray(model.nodes) || model.nodes.length === 0) {
    return { model, changes };
  }

  const nodeMap = new Map();
  for (const n of model.nodes) {
    if (n && n.index !== undefined && n.index !== null) {
      nodeMap.set(Number(n.index), n);
    }
  }

  const resolveRef = (targetNodeId, varName) => {
    const tNode = nodeMap.get(Number(targetNodeId));
    if (!tNode || tNode.type === "DELEGATE" || tNode.type === "STREAM") return null;
    const clean = varName.startsWith("$") ? varName : `$${varName}`;
    const vObj = (tNode.variables || []).find((v) => v.name === clean);
    return vObj ? { node: tNode, v: vObj } : null;
  };

  const ensureGlobalVar = (targetNodeId, varName, reason) => {
    const found = resolveRef(targetNodeId, varName);
    if (found && !found.v.isGlobal) {
      found.v.isGlobal = true;
      changes.push(`Node #${found.node.index}: Declared ${found.v.name} global (${reason})`);
      return true;
    }
    return false;
  };

  const sanitizeForceToString = (node, fv) => {
    if (!fv) return;
    let changed = false;
    if (fv.type !== "string") {
      const oldType = fv.type;
      fv.type = "string";
      const rawVal = String(fv.value ?? "").trim();
      if (rawVal === "0" || rawVal === "0.0" || rawVal.toLowerCase() === "null" || rawVal === "") {
        fv.value = "";
      }
      changes.push(`Node #${node.index}: Changed force variable ${fv.name} type ${oldType} → string`);
      changed = true;
    }
    return changed;
  };

  // Pass 1: Element force variables across all nodes (declare if missing, ensure type = string)
  for (const node of model.nodes) {
    if (!node || node.type === "DELEGATE" || node.type === "STREAM") continue;
    if (!Array.isArray(node.variables)) node.variables = [];
    const localVars = new Map(node.variables.map((v) => [v.name, v]));

    for (const el of node.elements || []) {
      const forceName = String(el?.force ?? "").trim();
      if (!/^\$[a-zA-Z0-9_]+$/.test(forceName)) continue;
      if (!localVars.has(forceName)) {
        const created = { isGlobal: false, type: "string", name: forceName, value: "" };
        node.variables.push(created);
        localVars.set(forceName, created);
        changes.push(`Node #${node.index}: Declared missing force variable ${forceName} as string = ""`);
      } else {
        sanitizeForceToString(node, localVars.get(forceName));
      }
    }
  }

  // Pass 2: Signal strings, counter/serial timestamps, and phase functional variables
  for (const node of model.nodes) {
    if (!node || node.type === "DELEGATE" || node.type === "STREAM") continue;
    const localVars = new Map((node.variables || []).map((v) => [v.name, v]));

    for (const s of node.sensors || []) {
      if (s.senType !== "signal") continue;
      const sv = localVars.get(s.readings);
      if (!sv) continue;
      if (sv.type !== "string") {
        const oldType = sv.type;
        sv.type = "string";
        const rawVal = String(sv.value ?? "").trim();
        if (rawVal === "0" || rawVal === "0.0" || rawVal.toLowerCase() === "null") {
          sv.value = "";
        } else {
          sv.value = rawVal.replace(/^"|"$/g, "").replace(/\s+/g, "_").slice(0, 10);
        }
        changes.push(`Node #${node.index}: Changed signal variable ${sv.name} type ${oldType} → string`);
      } else {
        const cleanVal = String(sv.value ?? "").replace(/^"|"$/g, "");
        if (/\s/.test(cleanVal) || cleanVal.length > 10) {
          sv.value = cleanVal.replace(/\s+/g, "_").slice(0, 10);
          changes.push(`Node #${node.index}: Normalized signal variable ${sv.name} value to "${sv.value}"`);
        }
      }
    }

    for (const p of node.programs || []) {
      if (p.progType === "serial" || p.progType === "counter") {
        const tsRef = String(p.progType === "serial" ? p.time : p.tick || "").trim();
        if (!tsRef.startsWith("$")) continue;
        const crossMatch = tsRef.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
        if (crossMatch) {
          const found = resolveRef(crossMatch[1], crossMatch[2]);
          if (found) {
            if (!found.v.isGlobal) {
              found.v.isGlobal = true;
              changes.push(`Node #${found.node.index}: Declared timestamp ${found.v.name} global (referenced by Node #${node.index})`);
            }
            if (found.v.type !== "int" || String(found.v.value ?? "").trim() !== "0") {
              found.v.type = "int";
              found.v.value = "0";
              changes.push(`Node #${found.node.index}: Fixed timestamp variable ${found.v.name} → int = 0`);
            }
          }
        } else {
          const tv = localVars.get(tsRef);
          if (tv && (tv.type !== "int" || String(tv.value ?? "").trim() !== "0")) {
            tv.type = "int";
            tv.value = "0";
            changes.push(`Node #${node.index}: Fixed timestamp variable ${tv.name} → int = 0`);
          }
        }
      } else if (p.progType === "phase" && p.funName) {
        const fv = localVars.get(String(p.funName).trim());
        if (fv) {
          if (fv.type !== "fun" && fv.type !== "int") {
            const oldType = fv.type;
            fv.type = "fun";
            fv.value = "0";
            changes.push(`Node #${node.index}: Changed phase variable ${fv.name} type ${oldType} → fun = 0`);
          } else if (String(fv.value ?? "").trim() !== "0") {
            fv.value = "0";
            changes.push(`Node #${node.index}: Reset phase variable ${fv.name} initial value → 0`);
          }
        }
      }
    }
  }

  // Pass 3: Cross-node global flags, DELEGATE syncGroups/writing array fixes, type alignment
  const scanCrossRefsInText = (text, ownerNodeIdx, contextLabel) => {
    const str = String(text ?? "");
    const re = /\$([0-9]+)(\$[a-zA-Z0-9_]+)/g;
    let m;
    while ((m = re.exec(str)) !== null) {
      ensureGlobalVar(m[1], m[2], `referenced in Node #${ownerNodeIdx} ${contextLabel}`);
    }
  };

  for (const node of model.nodes) {
    if (!node) continue;
    if (node.type === "STREAM") continue;

    if (node.type === "DELEGATE") {
      if (!node.meta) node.meta = {};
      const epVal = Number(node.meta.epoh);
      if (!Number.isInteger(epVal) || epVal <= 0) {
        node.meta.epoh = 3;
        changes.push(`DELEGATE #${node.index}: Set valid <meta> epoh = 3`);
      }

      for (const sg of node.meta.syncGroups || []) {
        if (!sg || !Array.isArray(sg.refs)) continue;
        for (let i = 0; i < sg.refs.length; i++) {
          let memberRef = String(sg.refs[i] ?? "").trim();
          const mm = memberRef.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
          if (!mm) continue;
          const tId = parseInt(mm[1], 10);
          let tVar = mm[2];
          const tNode = nodeMap.get(tId);
          if (tNode && tNode.type !== "DELEGATE" && tNode.type !== "STREAM") {
            for (const el of tNode.elements || []) {
              const progVar = el.elType === "list" ? el.state : el.value;
              if (tVar === progVar && el.force && el.force !== tVar) {
                const nextRef = `$${tId}${el.force}`;
                sg.refs[i] = nextRef;
                changes.push(`DELEGATE #${node.index} sync group ${sg.name}: Switched programmable var ${memberRef} → force var ${nextRef}`);
                memberRef = nextRef;
                tVar = el.force;
                break;
              }
            }
          }
          ensureGlobalVar(tId, tVar, `used in DELEGATE #${node.index} sync group ${sg.name}`);
        }
      }

      for (const wItem of node.delegateWriting || []) {
        if (!wItem) continue;
        const wType = String(wItem.type ?? "").trim();
        const ref = String(wItem.ref ?? "").trim();
        if (wType === "array" && ref.startsWith("[") && ref.endsWith("]")) {
          const members = Array.isArray(wItem.refs) && wItem.refs.length > 0
            ? wItem.refs
            : ref.slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
          for (const mRef of members) {
            const mm = String(mRef).trim().match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
            if (mm) {
              ensureGlobalVar(mm[1], mm[2], `used in DELEGATE #${node.index} <writing> array`);
            }
          }
          continue;
        }
        const mm = ref.match(/^\$([0-9]+)(\$[a-zA-Z0-9_]+)$/);
        if (mm) {
          ensureGlobalVar(mm[1], mm[2], `used in DELEGATE #${node.index} <writing>`);
          const found = resolveRef(mm[1], mm[2]);
          if (found && found.v.type && wType !== found.v.type) {
            const oldWType = wType;
            wItem.type = found.v.type;
            changes.push(`DELEGATE #${node.index} <writing>: Updated ${ref} type ${oldWType || "?"} → ${found.v.type}`);
          }
        }
      }
      continue;
    }

    for (const v of node.variables || []) {
      if (v.type === "array") {
        scanCrossRefsInText(v.value, node.index, `array ${v.name}`);
      }
    }
    for (const s of node.sensors || []) {
      scanCrossRefsInText(s.epoch, node.index, `sensor "${s.name}"`);
      scanCrossRefsInText(s.readings, node.index, `sensor "${s.name}"`);
    }
    for (const el of node.elements || []) {
      scanCrossRefsInText(el.value, node.index, `element "${el.name}"`);
      scanCrossRefsInText(el.state, node.index, `element "${el.name}"`);
      scanCrossRefsInText(el.force, node.index, `element "${el.name}"`);
      scanCrossRefsInText(el.listValues, node.index, `element "${el.name}"`);
      scanCrossRefsInText(el.listNames, node.index, `element "${el.name}"`);
    }
    for (const p of node.programs || []) {
      scanCrossRefsInText(p.funName, node.index, p.progType || "program");
      if (p.progType === "valCondition") {
        for (const c of p.conditions || []) {
          scanCrossRefsInText(c.left, node.index, `valCondition "${p.name}"`);
          scanCrossRefsInText(c.right, node.index, `valCondition "${p.name}"`);
        }
        for (const r of p.results || []) {
          scanCrossRefsInText(r.left, node.index, `valCondition "${p.name}"`);
          scanCrossRefsInText(r.right, node.index, `valCondition "${p.name}"`);
        }
      } else if (p.progType === "phase") {
        for (const st of p.statements || []) {
          scanCrossRefsInText(st.left, node.index, `phase`);
          scanCrossRefsInText(st.right, node.index, `phase`);
        }
      } else if (p.progType === "serial") {
        scanCrossRefsInText(p.switches, node.index, `serial "${p.name}"`);
        scanCrossRefsInText(p.epoch, node.index, `serial "${p.name}"`);
        scanCrossRefsInText(p.time, node.index, `serial "${p.name}"`);
        scanCrossRefsInText(p.lastIndex, node.index, `serial "${p.name}"`);
      } else if (p.progType === "counter") {
        scanCrossRefsInText(p.epoch, node.index, `counter "${p.name}"`);
        scanCrossRefsInText(p.targetVar, node.index, `counter "${p.name}"`);
        scanCrossRefsInText(p.tick, node.index, `counter "${p.name}"`);
      } else if (p.progType === "timeLim") {
        scanCrossRefsInText(p.functionVar, node.index, `timeLim`);
        scanCrossRefsInText(p.startVar, node.index, `timeLim`);
        scanCrossRefsInText(p.endVar, node.index, `timeLim`);
      }
    }
  }

  return { model, changes };
}

function getFnAutoCorrections(model) {
  if (!model || !Array.isArray(model.nodes) || model.nodes.length === 0) {
    return [];
  }
  const cloned = JSON.parse(JSON.stringify(model));
  return autoCorrectFnModel(cloned).changes;
}

function normalizeArrayStringForDiff(rawVal) {
  const str = String(rawVal ?? "").trim();
  const inner = str.replace(/^\[|\]$/g, "").trim();
  if (!inner) return "[]";
  const tokens = inner
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  return `[${tokens.join(", ")}]`;
}

function normalizeVarValueForDiff(v) {
  const raw = String(v.value ?? "").trim();
  if (v.type === "string") {
    return raw.replace(/^"|"$/g, "");
  }
  if (v.type === "array") {
    return normalizeArrayStringForDiff(raw);
  }
  if (v.type === "float") {
    const num = parseFloat(raw);
    return Number.isFinite(num) ? String(num) : raw;
  }
  if (v.type === "int" || v.type === "fun") {
    const num = parseInt(raw, 10);
    return Number.isFinite(num) ? String(num) : raw;
  }
  return raw;
}

function formatVarValueForAdminCommand(v) {
  const raw = String(v.value ?? "").trim();
  if (v.type === "string") {
    const stripped = raw.replace(/^"|"$/g, "");
    return stripped === "" ? "null" : `"${stripped}"`;
  }
  if (v.type === "array") {
    return normalizeArrayStringForDiff(raw);
  }
  if (v.type === "float") {
    if (raw === "") return "0.0";
    return raw.includes(".") ? raw : `${raw}.0`;
  }
  return raw === "" ? "0" : raw;
}

function buildValConditionSignature(p) {
  const fun = (p.funName || "").trim();
  const conds = (p.conditions || []).map((c) => `${c.left.trim()} ${c.op.trim()} ${String(c.right).trim()}`).join(" && ");
  const res = (p.results || []).map((r) => `${r.left.trim()} ${r.op.trim()} ${String(r.right).trim()}`).join(" ; ");
  return `${fun}|${p.name}|${conds}|${res}`;
}

function buildValConditionAdminCommand(nodeIndex, p) {
  const conds = p.conditions || [];
  const res = p.results || [];
  const args = [
    nodeIndex,
    `"${p.name}"`,
    conds.length,
    res.length,
  ];
  for (const c of conds) {
    const left = String(c.left ?? "").trim();
    const right = String(c.right ?? "").trim();
    const op = String(c.op ?? "==").trim();
    args.push(left, "var", right, right.startsWith("$") ? "var" : "value", op);
  }
  for (const r of res) {
    const left = String(r.left ?? "").trim();
    const right = String(r.right ?? "").trim();
    const op = String(r.op ?? "=").trim();
    args.push(left, "var", right, right.startsWith("$") ? "var" : "value", op);
  }
  const funName = p.funName && p.funName.trim() !== "" ? p.funName.trim() : "None";
  args.push(funName);
  return `addValConditionProgram(${args.join(", ")})`;
}

function buildPhaseSignature(p) {
  const fun = (p.funName || "").trim();
  const stmts = (p.statements || []).map((s) =>
    s.op === "wait" ? `wait(${String(s.right).trim()})` : `${s.left.trim()} = ${String(s.right).trim()}`
  ).join(" ; ");
  return `${fun}|${stmts}`;
}

function buildPhaseAdminCommand(nodeIndex, p) {
  const stmts = p.statements || [];
  const funName = p.funName && p.funName.trim() !== "" ? p.funName.trim() : "None";
  const args = [nodeIndex, funName, stmts.length];
  for (const st of stmts) {
    if (st.op === "wait") {
      const right = String(st.right ?? "").trim();
      args.push("wait", "wait", right, right.startsWith("$") ? "var" : "value", "wait");
    } else {
      const left = String(st.left ?? "").trim();
      const right = String(st.right ?? "").trim();
      args.push(left, "var", right, right.startsWith("$") ? "var" : "value", "=");
    }
  }
  return `addPhaseProgram(${args.join(", ")})`;
}

/**
 * Computes targeted administrative commands to update only modified/added/deleted
 * variables, programs, sensors, elements, and telemetry settings in a running AAU instance.
 */
function computeFnModelDiff(oldModel, newModel) {
  const changes = [];
  if (!oldModel || !Array.isArray(oldModel.nodes) || !newModel || !Array.isArray(newModel.nodes)) {
    return changes;
  }

  const oldNodeMap = new Map();
  for (const n of oldModel.nodes) {
    oldNodeMap.set(Number(n.index), n);
  }

  for (const newNode of newModel.nodes) {
    const nIdx = Number(newNode.index);
    const oldNode = oldNodeMap.get(nIdx);
    if (!oldNode) {
      continue;
    }

    const nodeLabel = `Node #${nIdx} (${newNode.name})`;

    if (newNode.type === "DELEGATE" && oldNode.type === "DELEGATE") {
      const oldEpoh = Number(oldNode.meta?.epoh ?? 3);
      const newEpoh = Number(newNode.meta?.epoh ?? 3);
      if (oldEpoh !== newEpoh) {
        changes.push({
          nodeIndex: nIdx,
          category: "Delegate",
          summary: `${nodeLabel}: Update delegate epoh ${oldEpoh}s → ${newEpoh}s`,
          command: `setDelegateEpoh(${nIdx}, ${newEpoh})`,
        });
      }
      const oldReading = Array.isArray(oldNode.delegateReading) ? oldNode.delegateReading : [];
      const newReading = Array.isArray(newNode.delegateReading) ? newNode.delegateReading : [];
      for (const ref of oldReading) {
        if (!newReading.includes(ref)) {
          changes.push({
            nodeIndex: nIdx,
            category: "Delegate <reading>",
            summary: `${nodeLabel}: Remove ${ref} from <reading>`,
            command: `removeDelegateReading(${nIdx}, ${ref})`,
          });
        }
      }
      for (const ref of newReading) {
        if (!oldReading.includes(ref)) {
          changes.push({
            nodeIndex: nIdx,
            category: "Delegate <reading>",
            summary: `${nodeLabel}: Add ${ref} to <reading>`,
            command: `addDelegateReading(${nIdx}, ${ref})`,
          });
        }
      }

      const expandWritingMap = (delNode) => {
        const sgMap = new Map();
        for (const sg of delNode?.meta?.syncGroups || []) {
          if (sg?.name && Array.isArray(sg.refs)) {
            sgMap.set(String(sg.name).trim(), sg.refs.map((r) => String(r).trim()).filter(Boolean));
          }
        }
        const expandRef = (rawRef) => {
          const r = String(rawRef || "").trim();
          return sgMap.has(r) ? sgMap.get(r) : [r];
        };
        const out = new Map();
        for (const w of delNode?.delegateWriting || []) {
          if (!w || !w.ref) continue;
          const wRef = String(w.ref).trim();
          const wType = String(w.type || "string").trim();
          if (wType === "array" && wRef.startsWith("[") && wRef.endsWith("]")) {
            const members = Array.isArray(w.refs) && w.refs.length > 0
              ? w.refs
              : wRef.slice(1, -1).split(",").map((s) => s.trim()).filter(Boolean);
            const expanded = [];
            for (const m of members) {
              for (const er of expandRef(m)) {
                if (!expanded.includes(er)) expanded.push(er);
              }
            }
            if (expanded.length > 0) {
              out.set(`[${expanded.join(", ")}]`, "array");
            }
          } else if (sgMap.has(wRef)) {
            const expanded = sgMap.get(wRef);
            if (expanded.length > 0) {
              out.set(`[${expanded.join(", ")}]`, "array");
            }
          } else {
            out.set(wRef, wType);
          }
        }
        return out;
      };

      const oldWritingMap = expandWritingMap(oldNode);
      const newWritingMap = expandWritingMap(newNode);
      for (const [ref] of oldWritingMap.entries()) {
        if (!newWritingMap.has(ref)) {
          changes.push({
            nodeIndex: nIdx,
            category: "Delegate <writing>",
            summary: `${nodeLabel}: Remove ${ref} from <writing>`,
            command: `removeDelegateWriting(${nIdx}, ${ref})`,
          });
        }
      }
      for (const [ref, wType] of newWritingMap.entries()) {
        if (!oldWritingMap.has(ref) || oldWritingMap.get(ref) !== wType) {
          changes.push({
            nodeIndex: nIdx,
            category: "Delegate <writing>",
            summary: `${nodeLabel}: Set "${wType} ${ref}" in <writing>`,
            command: `addDelegateWriting(${nIdx}, ${wType}, ${ref})`,
          });
        }
      }
      continue;
    }

    if (newNode.type === "DELEGATE" || oldNode.type === "DELEGATE") {
      continue;
    }

    const createAndWriteVarChanges = [];
    const removeProgElemSensorChanges = [];
    const addProgElemSensorChanges = [];
    const removeVarChanges = [];

    const normMainEp = (n) => {
      const v = n.meta?.mainEpoch;
      if (v === null || v === undefined || String(v).trim() === "") return null;
      const num = Number(v);
      return Number.isFinite(num) && num > 0 ? String(num) : null;
    };
    const oldMainEp = normMainEp(oldNode);
    const newMainEp = normMainEp(newNode);
    if (oldMainEp !== newMainEp && newNode.type !== "STREAM" && oldNode.type !== "STREAM") {
      createAndWriteVarChanges.push({
        nodeIndex: nIdx,
        category: "Node Meta",
        summary: `${nodeLabel}: ${newMainEp === null ? "Clear main_epoch" : `Set main_epoch = ${newMainEp}s`}`,
        command: `setMainEpoch(${nIdx}, ${newMainEp === null ? "null" : newMainEp})`,
      });
    }

    // 1. Variables diff
    const oldVarsMap = new Map((oldNode.variables || []).map((v) => [v.name, v]));
    const newVarsMap = new Map((newNode.variables || []).map((v) => [v.name, v]));

    for (const [vName, newV] of newVarsMap.entries()) {
      const oldV = oldVarsMap.get(vName);
      const formattedVal = formatVarValueForAdminCommand(newV);
      const isGlobStr = newV.isGlobal ? "True" : "False";

      if (!oldV) {
        createAndWriteVarChanges.push({
          nodeIndex: nIdx,
          category: "Variable Created",
          summary: `${nodeLabel}: Create ${newV.isGlobal ? "global " : ""}${newV.type} ${vName} = ${formattedVal}`,
          command: `createVariable(${nIdx}, ${vName}, ${isGlobStr}, ${newV.type}, ${formattedVal})`,
        });
      } else if (oldV.type !== newV.type || Boolean(oldV.isGlobal) !== Boolean(newV.isGlobal)) {
        createAndWriteVarChanges.push({
          nodeIndex: nIdx,
          category: "Variable Type/Scope Changed",
          summary: `${nodeLabel}: Remove old definition of ${vName} (${oldV.isGlobal ? "global " : ""}${oldV.type})`,
          command: `removeVariable(${nIdx}, ${vName})`,
        });
        createAndWriteVarChanges.push({
          nodeIndex: nIdx,
          category: "Variable Type/Scope Changed",
          summary: `${nodeLabel}: Recreate ${vName} as ${newV.isGlobal ? "global " : ""}${newV.type} = ${formattedVal}`,
          command: `createVariable(${nIdx}, ${vName}, ${isGlobStr}, ${newV.type}, ${formattedVal})`,
        });
      } else if (normalizeVarValueForDiff(oldV) !== normalizeVarValueForDiff(newV)) {
        const oldDisp = String(oldV.value ?? "") === "" ? '""' : oldV.value;
        const newDisp = String(newV.value ?? "") === "" ? '""' : newV.value;
        createAndWriteVarChanges.push({
          nodeIndex: nIdx,
          category: "Variable Updated",
          summary: `${nodeLabel}: Set ${vName}: ${oldDisp} → ${newDisp}`,
          command: `writeVar(${nIdx}, ${vName}, ${formattedVal})`,
        });
      }
    }

    for (const [vName] of oldVarsMap.entries()) {
      if (!newVarsMap.has(vName)) {
        removeVarChanges.push({
          nodeIndex: nIdx,
          category: "Variable Deleted",
          summary: `${nodeLabel}: Delete variable ${vName}`,
          command: `removeVariable(${nIdx}, ${vName})`,
        });
      }
    }

    // 2. Sensors & Signals diff
    const oldSensorsMap = new Map(
      (oldNode.sensors || []).map((s) => [`${s.senType === "signal" ? "signal" : "sensor"}:${s.name}`, s])
    );
    const newSensorsMap = new Map(
      (newNode.sensors || []).map((s) => [`${s.senType === "signal" ? "signal" : "sensor"}:${s.name}`, s])
    );

    for (const [sKey, oldS] of oldSensorsMap.entries()) {
      const isSig = oldS.senType === "signal";
      const sName = oldS.name;
      const newS = newSensorsMap.get(sKey);
      if (!newS) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: isSig ? "Signal Deleted" : "Sensor Deleted",
          summary: `${nodeLabel}: Delete ${isSig ? "signal" : "sensor"} "${sName}"`,
          command: isSig ? `removeSignal(${nIdx}, "${sName}")` : `removeSensor(${nIdx}, "${sName}")`,
        });
      } else if (
        Number(oldS.index) !== Number(newS.index) ||
        (!isSig && String(oldS.epoch || "NULL").trim() !== String(newS.epoch || "NULL").trim()) ||
        String(oldS.readings).trim() !== String(newS.readings).trim()
      ) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: isSig ? "Signal Updated" : "Sensor Updated",
          summary: `${nodeLabel}: Remove previous ${isSig ? "signal" : "sensor"} "${sName}" before update`,
          command: isSig ? `removeSignal(${nIdx}, "${sName}")` : `removeSensor(${nIdx}, "${sName}")`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: isSig ? "Signal Updated" : "Sensor Updated",
          summary: isSig
            ? `${nodeLabel}: Update signal "${newS.name}" (#${newS.index}, ${newS.readings})`
            : `${nodeLabel}: Update sensor "${newS.name}" (#${newS.index}, ${newS.epoch || "NULL"}, ${newS.readings})`,
          command: isSig
            ? `addSignal(${nIdx}, "${newS.name}", ${newS.index}, ${newS.readings})`
            : `addSensor(${nIdx}, "${newS.name}", ${newS.index}, ${newS.epoch || "NULL"}, ${newS.readings})`,
        });
      }
    }

    for (const [sKey, newS] of newSensorsMap.entries()) {
      if (!oldSensorsMap.has(sKey)) {
        const isSig = newS.senType === "signal";
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: isSig ? "Signal Created" : "Sensor Created",
          summary: isSig
            ? `${nodeLabel}: Add signal "${newS.name}" (#${newS.index}, ${newS.readings})`
            : `${nodeLabel}: Add sensor "${newS.name}" (#${newS.index}, ${newS.epoch || "NULL"}, ${newS.readings})`,
          command: isSig
            ? `addSignal(${nIdx}, "${newS.name}", ${newS.index}, ${newS.readings})`
            : `addSensor(${nIdx}, "${newS.name}", ${newS.index}, ${newS.epoch || "NULL"}, ${newS.readings})`,
        });
      }
    }

    // 3. Elements diff
    const buildElSig = (el) =>
      el.elType === "list"
        ? `${el.elType}|${el.name}|${el.index}|${el.listValues}|${el.listNames}|${el.state}|${el.force}`
        : `${el.elType}|${el.name}|${el.index}|${el.value}|${el.force}`;

    const buildRemoveElCmd = (el) => {
      if (el.elType === "switch") return `removeSwitch(${nIdx}, "${el.name}")`;
      if (el.elType === "trigger") return `removeTrigger(${nIdx}, "${el.name}")`;
      return `removeList(${nIdx}, "${el.name}")`;
    };

    const buildAddElCmd = (el) => {
      if (el.elType === "switch") return `addSwitch(${nIdx}, "${el.name}", ${el.index}, ${el.value}, ${el.force})`;
      if (el.elType === "trigger") return `addTrigger(${nIdx}, "${el.name}", ${el.index}, ${el.value}, ${el.force})`;
      return `addList(${nIdx}, "${el.name}", ${el.index}, ${el.listValues}, ${el.listNames}, ${el.state}, ${el.force})`;
    };

    const oldElsMap = new Map((oldNode.elements || []).map((el) => [`${el.elType}:${el.name}`, el]));
    const newElsMap = new Map((newNode.elements || []).map((el) => [`${el.elType}:${el.name}`, el]));

    for (const [key, oldEl] of oldElsMap.entries()) {
      const newEl = newElsMap.get(key);
      if (!newEl) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Element Deleted",
          summary: `${nodeLabel}: Delete ${oldEl.elType} "${oldEl.name}"`,
          command: buildRemoveElCmd(oldEl),
        });
      } else if (buildElSig(oldEl) !== buildElSig(newEl)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Element Updated",
          summary: `${nodeLabel}: Remove old ${oldEl.elType} "${oldEl.name}" before update`,
          command: buildRemoveElCmd(oldEl),
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Element Updated",
          summary: `${nodeLabel}: Update ${newEl.elType} "${newEl.name}"`,
          command: buildAddElCmd(newEl),
        });
      }
    }

    for (const [key, newEl] of newElsMap.entries()) {
      if (!oldElsMap.has(key)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Element Created",
          summary: `${nodeLabel}: Add ${newEl.elType} "${newEl.name}" (#${newEl.index})`,
          command: buildAddElCmd(newEl),
        });
      }
    }

    // 4. Programs diff (valCondition, serial, timeLim)
    const oldVcMap = new Map(
      (oldNode.programs || []).filter((p) => p.progType === "valCondition").map((p) => [p.name, p])
    );
    const newVcMap = new Map(
      (newNode.programs || []).filter((p) => p.progType === "valCondition").map((p) => [p.name, p])
    );

    for (const [pName, oldP] of oldVcMap.entries()) {
      const newP = newVcMap.get(pName);
      if (!newP) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Deleted",
          summary: `${nodeLabel}: Delete valCondition "${pName}"`,
          command: `removeValConditionProgram(${nIdx}, "${pName}")`,
        });
      } else if (buildValConditionSignature(oldP) !== buildValConditionSignature(newP)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Remove previous valCondition "${pName}" before update`,
          command: `removeValConditionProgram(${nIdx}, "${pName}")`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Update valCondition "${pName}"`,
          command: buildValConditionAdminCommand(nIdx, newP),
        });
      }
    }

    for (const [pName, newP] of newVcMap.entries()) {
      if (!oldVcMap.has(pName)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Created",
          summary: `${nodeLabel}: Add valCondition "${pName}"`,
          command: buildValConditionAdminCommand(nIdx, newP),
        });
      }
    }

    const oldPhMap = new Map(
      (oldNode.programs || []).filter((p) => p.progType === "phase" && p.funName).map((p) => [p.funName, p])
    );
    const newPhMap = new Map(
      (newNode.programs || []).filter((p) => p.progType === "phase" && p.funName).map((p) => [p.funName, p])
    );

    for (const [funName, oldP] of oldPhMap.entries()) {
      const newP = newPhMap.get(funName);
      if (!newP) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Deleted",
          summary: `${nodeLabel}: Delete phase ${funName}`,
          command: `removePhaseProgram(${nIdx}, ${funName})`,
        });
      } else if (buildPhaseSignature(oldP) !== buildPhaseSignature(newP)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Remove previous phase ${funName} before update`,
          command: `removePhaseProgram(${nIdx}, ${funName})`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Update phase ${funName}`,
          command: buildPhaseAdminCommand(nIdx, newP),
        });
      }
    }

    for (const [funName, newP] of newPhMap.entries()) {
      if (!oldPhMap.has(funName)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Created",
          summary: `${nodeLabel}: Add phase ${funName}`,
          command: buildPhaseAdminCommand(nIdx, newP),
        });
      }
    }

    const buildSerialSig = (p) => `${(p.funName || "").trim()}|${p.name}|${p.switches}|${p.epoch}|${p.time}|${p.lastIndex}`;
    const buildAddSerialCmd = (p) => {
      const fun = p.funName && p.funName.trim() !== "" ? p.funName.trim() : "None";
      return `addSerialProgram(${nIdx}, "${p.name}", ${p.switches}, ${p.epoch}, ${p.time}, ${p.lastIndex}, ${fun})`;
    };

    const oldSerMap = new Map(
      (oldNode.programs || []).filter((p) => p.progType === "serial").map((p) => [p.name, p])
    );
    const newSerMap = new Map(
      (newNode.programs || []).filter((p) => p.progType === "serial").map((p) => [p.name, p])
    );

    for (const [pName, oldP] of oldSerMap.entries()) {
      const newP = newSerMap.get(pName);
      if (!newP) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Deleted",
          summary: `${nodeLabel}: Delete serial program "${pName}"`,
          command: `removeSerialProgram(${nIdx}, "${pName}")`,
        });
      } else if (buildSerialSig(oldP) !== buildSerialSig(newP)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Remove previous serial program "${pName}" before update`,
          command: `removeSerialProgram(${nIdx}, "${pName}")`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Update serial program "${pName}"`,
          command: buildAddSerialCmd(newP),
        });
      }
    }

    for (const [pName, newP] of newSerMap.entries()) {
      if (!oldSerMap.has(pName)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Created",
          summary: `${nodeLabel}: Add serial program "${pName}"`,
          command: buildAddSerialCmd(newP),
        });
      }
    }

    const buildCounterSig = (p) =>
      `${(p.funName || "").trim()}|${p.name}|${Number(p.direction) === 0 ? 0 : 1}|${p.epoch}|${p.targetVar}|${p.tick}`;
    const buildAddCounterCmd = (p) => {
      const fun = p.funName && p.funName.trim() !== "" ? p.funName.trim() : "None";
      const dirVal = Number(p.direction) === 0 ? 0 : 1;
      return `addCounterProgram(${nIdx}, "${p.name}", ${dirVal}, ${p.epoch}, ${p.targetVar}, ${p.tick}, ${fun})`;
    };

    const oldCntMap = new Map(
      (oldNode.programs || []).filter((p) => p.progType === "counter").map((p) => [p.name, p])
    );
    const newCntMap = new Map(
      (newNode.programs || []).filter((p) => p.progType === "counter").map((p) => [p.name, p])
    );

    for (const [pName, oldP] of oldCntMap.entries()) {
      const newP = newCntMap.get(pName);
      if (!newP) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Deleted",
          summary: `${nodeLabel}: Delete counter program "${pName}"`,
          command: `removeCounterProgram(${nIdx}, "${pName}")`,
        });
      } else if (buildCounterSig(oldP) !== buildCounterSig(newP)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Remove previous counter program "${pName}" before update`,
          command: `removeCounterProgram(${nIdx}, "${pName}")`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Update counter program "${pName}"`,
          command: buildAddCounterCmd(newP),
        });
      }
    }

    for (const [pName, newP] of newCntMap.entries()) {
      if (!oldCntMap.has(pName)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Created",
          summary: `${nodeLabel}: Add counter program "${pName}"`,
          command: buildAddCounterCmd(newP),
        });
      }
    }

    const buildTlSig = (p) => `${p.functionVar}|${p.startVar}|${p.endVar}`;
    const oldTlMap = new Map(
      (oldNode.programs || []).filter((p) => p.progType === "timeLim").map((p) => [p.functionVar, p])
    );
    const newTlMap = new Map(
      (newNode.programs || []).filter((p) => p.progType === "timeLim").map((p) => [p.functionVar, p])
    );

    for (const [fVar, oldP] of oldTlMap.entries()) {
      const newP = newTlMap.get(fVar);
      if (!newP) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Deleted",
          summary: `${nodeLabel}: Delete timeLim(${fVar})`,
          command: `removeTimeLimProgram(${nIdx}, ${fVar})`,
        });
      } else if (buildTlSig(oldP) !== buildTlSig(newP)) {
        removeProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Remove previous timeLim(${fVar}) before update`,
          command: `removeTimeLimProgram(${nIdx}, ${fVar})`,
        });
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Updated",
          summary: `${nodeLabel}: Update timeLim(${newP.functionVar}, ${newP.startVar}, ${newP.endVar})`,
          command: `addTimeLimProgram(${nIdx}, ${newP.functionVar}, ${newP.startVar}, ${newP.endVar})`,
        });
      }
    }

    for (const [fVar, newP] of newTlMap.entries()) {
      if (!oldTlMap.has(fVar)) {
        addProgElemSensorChanges.push({
          nodeIndex: nIdx,
          category: "Program Created",
          summary: `${nodeLabel}: Add timeLim(${newP.functionVar}, ${newP.startVar}, ${newP.endVar})`,
          command: `addTimeLimProgram(${nIdx}, ${newP.functionVar}, ${newP.startVar}, ${newP.endVar})`,
        });
      }
    }

    changes.push(
      ...createAndWriteVarChanges,
      ...removeProgElemSensorChanges,
      ...addProgElemSensorChanges,
      ...removeVarChanges
    );
  }

  return changes;
}
