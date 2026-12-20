# Forge Node & `.fn` Script — Complete AI Generation Guide

Use this specification to design and generate valid `.fn` scripts for **Forge Node**. Follow every syntax, type, and architectural rule below strictly.

---

## 1. System Architecture
- **Mosquitto MQTT Broker (TLS, port 8883):** Central message bus. Each hardware/wrapper node communicates on a topic equal to its `<machine_topic>` (no spaces) using its own MQTT credentials.
- **AAU (Autonomous Automation Unit):** Executes the `.fn` script in an infinite loop. Every cycle (`refresh()`):
  1. **Phase 1 (Programs):** Evaluates all nodes' `<programs>` (`timeLim` → `counter` → `valCondition` → `phase` → `serial` → `counter`), updating local and `global` variables across all nodes.
  2. **Phase 2 (Outputs):** Generates MQTT instructions (`I_<node>_C_<idx>_<val>` for switches, `I_<node>_T_<idx>_<val>` for triggers/lists, `I_<node>_S_<idx>` for sensors) and sends them to nodes.
  - Hardware nodes reply with confirmations (`Cr_<node>_C_<idx>_<val>`, `Cr_<node>_R_<idx>_<val>`, `Ci_<node>_SI_<idx>_<msg>`).
- **Execution Interval (`epoh`) & 24-Hour Default:** AAU's default `epoh` is **24 hours (`86400` seconds)**. Every cycle (`rerun()`), AAU sleeps for the smallest active sensor/program interval across all nodes (`>= 1` second). **If no sensor or timed program (`serial`, `counter`, `timeLim`) defines a shorter epoch, AAU will pause 24 hours between two reruns!** To minimize the pause between reruns in scripts that have no timed sensors (or only `NULL`-epoch sensors), always add a **dummy sensor** with a short epoch (e.g. `sensor("dummy", 0, $e1, $res01)` with `int $e1 = 5` or `10`). **Never** set a sensor or program `epoh` variable to `0` (causes `0.1s` busy-looping).
- **AU & UI:** Administrative/REST layer (`UI/forge-node`, `DelegateAndroid`, MQTT Monitor).

---

## 2. Node Types & Topology
Every `.fn` file is a sequence of node blocks. Each node requires a **unique non-negative integer index** and a **unique machine topic** (no spaces/special chars).

```text
<index>("<Human Name>", "<machine_topic>", [<TYPE>]){ ... }
```
- `<Human Name>`: any non-empty UTF-8 text (supports Latin, Cyrillic, and other international alphabets; cannot contain `"`, `{`, `}`, or line breaks).
- `<machine_topic>`: `[a-zA-Z0-9_-]+` (Latin letters, digits, `-`, and `_` only; no spaces; MQTT topic & local MQTT username).

| Type | Role | `<meta>` Requirements |
|---|---|---|
| `MASTER` | Direct MQTT connection to AAU | Optional (`<meta>` omitted if unused) |
| `SHUNT` | Server-side gateway grouping downstream `BRIDGE`s | `slaves = [<id>, ...]` |
| `BRIDGE` | Remote gateway forwarding to `SLAVE`s | `master = <shuntId>` (or `master = null` for **Bridge Superior** direct MQTT) and `slaves = [<id>, ...]` |
| `SLAVE` | Sub-node behind a `BRIDGE` (no direct MQTT) | `master = <bridgeId>` |
| `DELEGATE` | Mobile/UI/external client reading & writing permitted vars (`TL_`/`RD_`/`RI_`) | `epoh=<sec>=1+`, optional `username="..."`, `password="<sha256-hex>"` |
| `STREAM` | Media channel controller for `fn-streamer` | `user="..."`, `password="<sha256-hex>"`, `$var <once\|continuous> <ext>` |

---

## 3. Standard Node Syntax (`MASTER`, `SHUNT`, `BRIDGE`, `SLAVE`)
All four body tags (`<variables>`, `<sensors>`, `<elements>`, `<programs>`) **must exist** in this order even if empty.

```fn
1("Living Room", "livingRoom", [MASTER]){
    <meta>
        master = null
        slaves = [2, 3]
    </meta>
    <variables>
        ...
    </variables>
    <sensors>
        ...
    </sensors>
    <elements>
        ...
    </elements>
    <programs>
        ...
    </programs>
}
```
*(Omit `<meta>...</meta>` on `MASTER` nodes.)*

### 3.1 `<variables>`
One declaration per line: `[global] <type> $<name> = <value>`
- Variable names **must** start with `$` and contain **no spaces**.
- **Scope:** Local by default. Prefix with `global` to allow other nodes to reference it as `$<nodeIndex>$<varName>` (e.g., `$1$temp`).
- **Types:**
  - `int`: Whole number (`int $c1 = 0`, `global int $e1 = 10`).
  - `float`: Decimal (`global float $t = 0.0`).
  - `string`: Text in quotes (`string $f1 = ""`). Avoid spaces inside string values (parser splits lines by spaces). Use `""` for empty string.
  - `array`: `[0, 1, 2]`, `["off", "cool", "heat"]`, `[0-255]`, or variable refs `[$c1, $2$c1]`.
  - `fun`: Integer (`0` or `1`) used to enable/disable programs or act as scene/condition/phase triggers. **Can be `global`** (e.g. `global fun $scene = 0`) so `DELEGATE` nodes or other nodes can toggle it.

### 3.2 `<sensors>`
- `sensor("<name>", <hwIdx>, <$epochVar | NULL>, $<resultVar>)`
  - Read-only. `$epochVar` must be an `int >= 1` (e.g., `10`), or `NULL` if passive/pushed with another sensor. **Never** overwrite a sensor's `$epochVar` with `0`.
  - **Tip (Dummy Sensor for Fast Reruns):** Remember AAU's default `epoh` is **24 hours (`86400` seconds)**. If your script has no real sensor with a short `$epochVar` (or uses `NULL` on all sensors), include a dummy sensor (e.g. `sensor("dummy", 0, $e1, $res01)` with `$e1 = 5` or `10`) so AAU runs periodic checks every few seconds instead of waiting 24 hours between reruns.
- `signal("<name>", <hwIdx>, $<stringVar>)`
  - Node-to-AAU event only (`Ci_<node>_SI_<hwIdx>_<msg>`). `$stringVar` must be `string`, max **10 chars**, **no spaces**.

### 3.3 `<elements>`
Every element has a **programmable variable** (controlled ONLY by `<programs>`) and a **force variable** (`string`, initialized to `""`, used by `DELEGATE`/admin to override `<programs>`; `""` = released/auto).
- `switch("<name>", <hwIdx>, $<progIntVar>, $<forceStrVar>)`
  - `prog`: `int` (`0`=OFF, `1`=ON). `force`: `string` (`""`=auto, `"0"`=forced OFF, `"1"`=forced ON).
- `trigger("<name>", <hwIdx>, $<progVar>, $<forceStrVar>)`
  - Continuous/numeric/text transmitter (up to **40 characters, no spaces**; `prog` + `string` `force` `""` = auto).
- `list("<name>", <hwIdx>, $<idxArray>, $<nameArray>, $<progIntVar>, $<forceStrVar>)`
  - `$idxArray`: `array` of ints (`[0, 1, 2]` or range `[0-255]`); `$nameArray`: matching labels (`["off", "cool", "heat"]` or numeric `[0-255]`); `prog`: `int` index; `force`: `string` index or `""`. In `FN Delegate`, `<= 10` options render as option buttons and `> 10` options render as a slider.
- **Important:** Do **not** share one `$forceStrVar` across multiple elements unless you intentionally want forcing one to force all of them together.

### 3.4 `<programs>`
All program statements end with `;` (except `valCondition` body lines before `);`). Prefix with `$funVar = ` to attach an enable/control `fun` variable.

1. **`valCondition`** (newline-separated conditions ALL ANDed; newline-separated assignments):
   ```fn
   $heatOn = valCondition(
       "Heater on",
       $temp < $targetTemp
       $mode == 1,
       $c1 = 1
       $led = 1
   );
   ```
   - Condition operators: `==`, `=`, `!=`, `>`, `<`, `>=`, `<=`.
   - Assignment operator: `=`. Can write to local or `$<node>$<globalVar>`.
2. **`serial`** (cycles through an `array` of switch variables one at a time every `$epochVar` seconds):
   ```fn
   $seq = serial("Row", $listOfSwitches, $switchEp, $time, $lastIndex);
   ```
   - `$time` (`int = 0`) and `$lastIndex` (`int = 0`) are state variables.
   - `$listOfSwitches` can mix local (`$c1`) and global (`$6$c1`) switch variables. **Never** put a sensor `$e1` epoch variable inside `$listOfSwitches`!
3. **`counter`** (auto-resets/toggles a switch variable or `fun` variable after `$pauseSec` seconds):
   ```fn
   $autoOff = counter("Auto off", 1, $pauseSec, $c1, $tick);
   ```
   - Direction `1`: waits `$pauseSec` when target is `1`, then sets it to `0` (or `""` if target is a switch `force` `string` variable).
   - Direction `0`: waits `$pauseSec` when target is `0`, then sets it to `1`.
   - `$tick` must be `int = 0`. Target must be a `switch` variable (prog or force) or a `fun` variable.
4. **`timeLim`** (restricts a named program's `$funVar` to `1` inside `[start, end]` `"HH:MM"` and `0` outside; supports overnight windows like `"19:20"` to `"6:00"`):
   ```fn
   timeLim($lightsON, $start, $end);
   ```
5. **`phase`** (sequential routine bound to a `fun`/`int` variable defaulting to `0`; executes lines in exact top-to-bottom order when set to `1`, supports non-blocking `wait(<seconds | $var>)`, and resets its functional variable back to `0` when done):
   ```fn
   $ff = phase(
       $a = 1
       wait(2.5)
       $b = 10
   );
   ```
   - Every line inside `phase(...)` is either an assignment (`$target = <expr>`) or `wait(<floatSeconds | $var>)`.
   - When AAU encounters `wait(2.5)`, it publishes updates from prior statements immediately, schedules wakeup after `2.5s`, resumes from the next statement after the delay, and sets `$ff = 0` after the last statement completes (setting `$ff = 0` mid-wait aborts cleanly).

---

## 4. `[DELEGATE]` Node Syntax & Rules
A `DELEGATE` node uses `<meta>`, `<reading>`, `<writing>` (never `<variables>/<sensors>/<elements>/<programs>`).

```fn
10("Mobile App", "mobileApp", [DELEGATE]){
    <meta>
        epoh=3
        username="alex"
        password="<64-char-sha256-hex>"
    </meta>
    <reading>
        $1$res01 "°C" "Living Room Temp"
    </reading>
    <writing>
        string $1$f1 "" "Living Room Light"
        string $1$lf1 "" "AC Mode"
        string $1$ft1 "" "Display Message"
        array [$1$rf, $1$gf, $1$bf] "" "RGB Light Color"
        fun $1$scene "" "All Lights Scene"
    </writing>
}
```
*(In `<writing>`, use valid type keywords only: `int`, `float`, `string`, `array`, `fun` — e.g., `fun $1$scene "" "All Lights Scene"` or grouped `array [$1$rf, $1$gf, $1$bf] "" "Label"`.)*

### Critical `DELEGATE` Rules
1. **Force-Only Delegation for `<elements>`:** For `switch`, `trigger`, and `list` — whether written individually or inside an `array [...]` group — `<writing>` **MUST ONLY** reference **force** variables (`string $<node>$<forceVar>`), **NEVER** element programmable variables (`$c1`, `$t1`, `$l1`), which are controlled exclusively by `<programs>`. AAU and Forge Node reject delegate writes to element programmable variables.
2. **Grouped Controls (`array [$ref1, $ref2, ...]` & `<meta>` Sync Groups `array $group = [...]`):**
   - **Sensor Grouping in `<reading>`:** Use `array [$<n1>$<s1>, $<n2>$<s2>, ...] "<unit>" "<label>"` in `<reading>` to group multiple read-only sensors/variables into one single card in `FN Delegate` (for example `array [$1$temp, $2$temp] "°C" "Room Temperatures"`).
   - **UI Card Grouping in `<writing>`:** Use `array [$<n>$<v1>, $<n>$<v2>, ...] "<unit>" "<label>"` in `<writing>` to combine related controls into a single card in `FN Delegate` (for example, 3 RGB `list` channels `[$3$rf, $3$gf, $3$bf]` or a group of switches).
   - **Synchronized Command Groups:** Define `array $group_r = [$1$rf, $2$rf, $3$rf] "Friendly Name"` (optional trailing friendly name in quotes) inside `[DELEGATE]` `<meta>` to group multiple cross-node force/target variables of the **exact same role and value span** into one synchronized control (e.g. `array [$group_r, $group_g, $group_b] "" "Color light"` in `<writing>`). Setting `$group_r` in `FN Delegate` writes that same value to all members simultaneously; list sync groups always render with a slider in `FN Delegate` and show the `<meta>` friendly name.
   - Each member reference stays a separate variable in AAU (`TL_`/`RD_`/`RI_` still read and write each member individually); AAU enforces force-only validation on every member.
   - `FN Delegate` renders grouped controls inside one card with a break-all-links release icon button; if a group has exactly 3 `list` channels spanning `0–255` (`256` options), `FN Delegate` also shows a live RGB color preview swatch.
3. **`list` & `trigger` Controls in `FN Delegate`:**
   - `list` (`list_force`): renders option pills + `Release` when `<= 10` options, or a `SeekBar` slider + `Release` when `> 10` options (e.g. `[0-255]`). Range arrays (`[start-end]`) automatically expand to individual options.
   - `trigger` (`trigger_force`): renders a text transmitter card for any string up to **40 characters without spaces** (plus `Release`); sending `""` releases the force override back to automatic program control.
4. **Controlling Programs/Scenes via `DELEGATE`:** Declare a `global fun $myScene = 0` on a node, use it in `valCondition` or `$myScene = serial(...)`, and add `fun $<node>$myScene "" "Label"` to `<writing>`.
5. **Auto-Read of `<writing>`:** Every variable in `<writing>` (including every member of an `array [...]` group) is automatically polled every `epoh` seconds—do not duplicate it in `<reading>`. For element force variables (`switch_force`, `list_force`, `trigger_force`), Forge Node also automatically fetches the companion programmable value (`Auto: ...`).
6. **Metadata Format:** Optional `"<unit>" "<label>"` (or `"<label>"`). Use `""` for unit when there is no unit (e.g., `string $1$f1 "" "Hall Light"`).
7. **Multi-Server & Multi-Delegate Clients:** `FN Delegate` (`DelegateAndroid`) connects to multiple delegates across one or more Forge Node servers simultaneously using `(Server Address, Delegate Name / MQTT Topic, Username, Password)`.
8. **No DELEGATE→DELEGATE:** A `DELEGATE` cannot reference another `DELEGATE`.

---

## 5. `[STREAM]` Node Syntax
```fn
20("Camera", "camStream", [STREAM]){
    <meta>
        user="camuser"
        password="<64-char-sha256-hex>"
        $snapControl once .jpg
        $liveControl continuous .mp4
    </meta>
}
```
Control variables default to `0`; a `DELEGATE` can write `int $<streamNode>$<var>` (`1` to trigger).

---

## 6. Complete Minimal Valid Example
```fn
1("Hallway", "hallway", [MASTER]){
    <variables>
        global int    $e1       = 10
        global float  $temp     = 0.0
        global int    $c1       = 0
        global string $f1       = ""
        global fun    $nightFun = 0
               string $start    = "19:00"
               string $end      = "06:00"
    </variables>

    <sensors>
        sensor("temp", 0, $e1, $temp)
    </sensors>

    <elements>
        switch("Hall Light", 0, $c1, $f1)
    </elements>

    <programs>
        $nightFun = valCondition(
            "Night light on",
            $nightFun == 1,
            $c1 = 1
        );
        valCondition(
            "Night light off",
            $nightFun == 0,
            $c1 = 0
        );
        timeLim($nightFun, $start, $end);
    </programs>
}

2("Phone Control", "phoneCtrl", [DELEGATE]){
    <meta>
        epoh=3
        username="homeuser"
        password="2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
    </meta>

    <reading>
        $1$temp "°C" "Hallway Temperature"
    </reading>

    <writing>
        string $1$f1 "" "Hall Light Override"
    </writing>
}
```

---

## 7. Pre-Output Validation Checklist for AI
Before outputting a `.fn` script, verify:
1. Every node has a unique integer index and space-free `<machine_topic>`.
2. Every `MASTER`/`SHUNT`/`BRIDGE`/`SLAVE` node contains `<variables>`, `<sensors>`, `<elements>`, `<programs>` in order.
3. Every cross-node reference `$<node>$<var>` (outside `DELEGATE` `<reading>`/`<writing>`) points to a `global` variable on `<node>`.
4. Every element's `$force` variable is type `string` initialized to `""`, and `<writing>` in `[DELEGATE]` (both single entries and `array [...]` groups) only writes to element **force** variables, `global fun`, or standalone variables (never element programmable variables); `trigger` values contain no spaces and are at most 40 characters.
5. No sensor `$epoh` variable is `0` or placed inside a `serial` array.
6. Every `counter` targets a `switch` variable (prog/force) or `fun` variable, with `$tick = 0`.
7. Every `valCondition` has `,` separating conditions from assignments and ends with `);`.
