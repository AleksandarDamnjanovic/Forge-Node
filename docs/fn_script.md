## FN Script

### Overview
As is said in previous paragraph, AAU functionalities are based on script that is called .fn script, and understanding of how this script works in necessary for agent to be able to operate with the entire system.
First of all, scrip is divided in nodes. Every node starts with header, than { opening swirly brackets, than variable section that is contained in between opening <variables> and closing </variables> tags, than sensors section that is contained in between opening <sensors> and closing </sensors> tags, than elements section that is contained in between opening <elements> and closing </elements> tag and finally programs section that is contained in between opening <programs> and closing </programs> tag. After closing programs tag, must be closing \} bracket in order to signalize the end of node.

> **Important — Per-Node Epoch & `main_epoch`:** AAU schedules each node (`MASTER`, `SLAVE`, `SHUNT`, `BRIDGE`) independently using its own deadline: by default `24 hours (86400s)`, shortened to the shortest active sensor (`sensor(...)`) or timed program (`serial`, `counter`, `timeLim`, or an active `phase` waiting on `wait(...)`) interval on **that** node (waking other nodes immediately if cross-node globals or `DELEGATE` `RI_` commands modify their state). Any scheduled node (including `MASTER`) can also include `<meta>` with `main_epoch = <seconds>` (fractional seconds supported, e.g., `main_epoch = 0.02` for 20 ms) to override sensor epochs for that node. `DELEGATE` nodes keep their own `<meta> epoh=...` polling interval, and `RI_` write orders from a `DELEGATE` execute immediately on the target node.
### Header
Header always starts with node index and then ( opening bracket, than in the form of argument wrapped with quotation marks is name of the node in human readable form (UTF-8 text supporting Latin, Cyrillic, and other national alphabets; cannot contain `"`, `{`, `}`, or line breaks), comma in between the arguments, than another argument also wrapped in quotation marks is name of the node that is going to be used for machine communication(Latin alphabet `[a-zA-Z0-9_-]+` only; this name can't contain empty spaces or special signs), comma again and at the end of header must be enclosed with angle brackets, a type of node(possible values are MASTER, SLAVE, SHUNT, BRIDGE, DELEGATE and STREAM)
EXAMPLE: `1("First floor", "1f", [MASTER])` so if user asks of agent to do something on the first floor by using Forge Node, agent should know that order is about this node.
As you can see, the first argument in the header is there to help agent to determine what node should be affected by command.

### Delegate Nodes (`[DELEGATE]`)
A `DELEGATE` node is a specialized node that reads variable values from AAU every `epoh` seconds and has delegated permission to write to specific variables on AAU. Instead of `<variables>`, `<sensors>`, `<elements>`, and `<programs>`, a `DELEGATE` node contains:
- `<meta>`: defines `epoh=<seconds>` (reading interval in seconds) and optional `username="..."` and `password="<sha256-hex>"` credentials for authenticating `FN Delegate` (`DelegateAndroid`) clients against the `/api/delegate` channel.
- `<reading>`: holds a newline-separated list of existing variable references from other nodes in `$<nodeIndex>$<varName>` format (with optional `"<unit>" "<label>"` or `"<label>"` display metadata for `FN Delegate`) to be read from AAU. AAU enforces this list on `TL_` telemetry requests so a delegate cannot read variables outside its `<reading>` scope.
- `<writing>`: holds a newline-separated list of variables (with optional `"<unit>" "<label>"` or `"<label>"` display metadata) that this delegate node has permission to write to:
  - Single entry: `<type> $<nodeIndex>$<varName>` where `<type>` is `int`, `float`, `string`, `array`, or `fun`.
  - Grouped entry: `array [$<nodeIndex>$<var1>, $<nodeIndex>$<var2>, ...]` to logically combine multiple related controls into a single card in `FN Delegate` (for example, 3 RGB `list` channels `[0-255]` or a group of switches).
  - For `<elements>` (`switch`, `trigger`, `list`), `<writing>` must strictly reference **force** variables (both individually and inside `array [...]` groups); writes to element programmable variables are rejected. Every variable listed in `<writing>` (including every member of an `array [...]` group) is **also** read on every `epoh`, just like the variables in `<reading>`.

Example of a `DELEGATE` node:
```
12("Temperature control", "tempControl", [DELEGATE]){
    <meta>
        epoh=3
        username="livingroom_user"
        password="2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
    </meta>
    <reading>
        $2$eff1 "°C" "Temperature in living room"
    </reading>
    <writing>
        string $3$f1 "" "Living room light"
        array [$3$rf, $3$gf, $3$bf] "" "RGB light"
    </writing>
}
```

### Stream Nodes (`[STREAM]`)
A `STREAM` node defines high-bandwidth media/data channels managed by the standalone `UI/fn-streamer` service. Its `<meta>` block contains:
- `user="..."` and `password="<sha256-hex>"`: credentials used by the stream node to authenticate to `UI/fn-streamer`.
- Control variable entries in `$<varName> <once|continuous> <extension>` format (defaulting to `0`). When an authorized `DELEGATE` sets a control variable to `1`, AAU instructs `UI/forge-node` -> `UI/fn-streamer` to open that channel (`/stream/<topic>/<varName>` for `once`, `/ws/ingest/<topic>/<varName>` & `/ws/feed/<topic>/<varName>` for `continuous`). For `once`, AAU immediately resets the control variable to `0`; for `continuous`, it stays `1` until set back to `0`.

Example of a `STREAM` node:
```
43("my video and pictures", "first_stream", [STREAM]){
    <meta>
        user="hahaha"
        password="2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
        $firstStreamControl once .jpg
        $secondStreamControl continuous .mp4
    </meta>
}
```
### Variables
The purpose of variables is to hold values that are going to be used by the system.
- **naming** Variable name always starts with $ dollar sign like `$hey`, `$iamvarname`, `$onemoreexample`. When global variable is called from another node, node index of called variable must be used; for example, if you want to refer some global variable(local name of that variable is let's say `$hey`) from another node(let's say that the variable that you want to refer is in node with index of 5) you are going to call it `$5$hey` which means variable `$hey` from node with index of 5. By the same logic, variable `$7$myint` would mean that this is variable with name of `$myint` from node with index of 7. Variable names can't hold empty spaces.
- **definition** there is a rule that says, one variable per one line like
```
    global int    $hey      = 10
           string $haha     = "haha"
           array  $nums     = [1, 2, 3]
```
- **global modifier** Variable can be local or global(if variable declaration has modifier "global", that is global variable. If variable doesn't have "global" modifier, that is local variable). Local variable can be used only in the same node, while global variable can be used from another node too. Example of global variable: `global int $op = 25`, Example of local variable: `int $op = 10`
- **types** .fn script supports multiple types of variables.
    1. int(integer, whole number) example `int $me = 50`
    2. float(number with decimal point) example `float $hey = 23.20`
    3. string(textual values), strings values must be wrapped with quotation marks like `string $bob = "bob the builder"`
    4. array can hold both, integers(`array $intarray = [0, 1, 2]`), strings(`array $stringarray = ["hi", "hey", "ho"]`) and other variable names(`array $varnames = [$c1, $c2, $d8]`). also, array can hold a range of integer values like `array $rangeexample = [0-255]`.
    5. fun, this is a special case variable that stores integer values (`0` or `1`). Variables of this type are used to enable/disable functions (`serial`, `valCondition`, `counter`, `phase`) or act as conditions in `valCondition`. They can also be marked `global` so they can be shared across nodes and delegated to `DELEGATE` nodes.
Example of entire Variables section
```
<variables>
    global int    $hey      = 10
           string $haha     = "haha"
           array  $nums     = [1, 2, 3]
           fun    $myfun    = 0
</variables>
```
### Sensors & Signals
Sensors and Signals are defined inside `<sensors>...</sensors>`, one per line:
- **sensor("temp", 0, $e1, $red)**: Values from sensors are used only for readings. First argument is the name of the sensor; agent is going to use this name as reference in its work; for example if client says **Give me the temperature in the dining room!**, agent should look for node that has `dining room` or some reference of it in its name and in it, the sensor with name of temperature of `temp`, `temperature` or some other reference. If you want to have multiple words in this name, you can use _ or - or capital and small letters to do so; example would be like `my_room`, `living-room`, `bathroomLight`. Next argument is index of this sensor on micro-controller or some other controlled unit(not in any interest of agent or user; system administrator should worry about this part). Next argument is epoch or name of integer variable that holds value in seconds of how long in between two readings. Note that if no sensor or timed program in the entire script has an active epoch below 24 hours (`86400s`), AAU defaults to a 24-hour pause between reruns — adding a dummy sensor with a low epoch (e.g. `1`–`10` seconds) keeps the pause short. And finally, name of variable where readings are stored. Basically when agent or user want to read value from sensor, this variable is read.
- **signal("name", 0, $sigVar)**: A `signal` is transmitted from the node to AAU only (`Ci_<nodeIndex>_SI_<sigIndex>_<message>`) and carries a string of at most 10 characters with no spaces. First argument is the human-readable name of the signal. Second argument is the signal index on the node (`0, 1, 2...`). Third argument is a `string` variable (`$sigVar`) where AAU stores the latest signal value on the node object. AAU does not process the signal directly unless a statement in `<programs>` (such as a `valCondition` comparing `$sigVar`) reacts to a specific value; `DELEGATE` nodes and administrators can also read `$sigVar` to recognize complex events reported by the node.

### Elements
Apart from sensors, elements are those members of the node that can be both read from and write to, and in here we have 3 different types of it.

- **switch("light", 0, $c1, $fc1)** switch function is logical representation of real life switch. It can have only two different states; on and off or in our case 1(ON) and 0(OFF). The first argument of this function is name in human readable form. Second argument is index of the switch on controlled unit. Third argument is variable that holds programmable value and fourth argument is variable that holds force value. And what is the difference in between the last two. Third argument is going to be changed by programs defined in the script, but force variable will be used by user or agent in order to overwrite instructions from the program. Basically force variable is dominant state.
- **trigger("ACswitch", 1, $t1, $ft1)** trigger is a value that is constantly transmitted to the controlled unit (you can call it a transmitter); it holds strings of up to 40 characters without spaces (matching hardware transmitter buffers). First argument is the name of the trigger in human readable form. Second is the index of the transmitter on the physical unit or micro controller. Third and fourth arguments are programmable value and forced value.
- **list("ACmodes", 0, $acModes, $acModeNames, $ACselectedMode, $fl1)** list is basically the same as trigger but with one difference: while the value from trigger is taken directly on the controlled unit, the value of list is taken as an index. For example, with trigger you send a value directly to the transmitter; with list you define selectable modes like `[off, heating, cooling]` or a range array like `[0-255]`, and sending index `0` selects `off`. First argument is the name of the list in human readable form. Second argument is the index of this transmitter on the controlled unit. Third is the list of selectable elements as integers (e.g. `[0, 1, 2]` or `[0-255]`); fourth is the matching list of display strings (e.g. `["off", "heating", "cooling"]` or `[0-255]`). Fifth and sixth arguments are selected index in programmable mode and in force mode. In `FN Delegate`, lists with more than 10 options (such as `0–255` channels) render as a slider instead of individual option buttons.

### Programs
Programs are where true power of .fn lies. At the moment, there are five types of programs: `valCondition`, `phase`, `serial`, `counter`, and `timeLim`. `valCondition`, `serial`, and `counter` can optionally be named with a `fun` variable, `phase` **requires** a functional variable (`$funVar = phase(...)`), while `timeLim` takes an existing `fun` variable as its first argument. Type of variable that is used to name a program is `fun`.

- **valCondition(textName, conditions, result)**;
```
$example = valCondition(
    "temp on",
    $res01 < $tempLimDown
    $c1 == 0, 
    $c1 = 1
    $tempState = 1
);
```
In this case $example is name of this functions. Type of variable is fun and type of function is `valCondition`. If you don't need named function, simply don't name it; just write `valCondition(` without `$example` = part.
`valCondition` function has three arguments, or better to say three groups of arguments. First argument is function name in human readable form. Second argument is one or more conditions separated by new line; all of conditions must be true in order result to be executed. Result can also have one or more statements separated by new line.

- **$funVar = phase(...);**
        The `phase` program works like a sequential routine or function. It **must** begin with its functional variable assignment (`$ff = phase(`), followed inside parentheses by one statement per line, ending with `);`:
  - **Assignment statements (`$var = <value | $otherVar>`):** Executed strictly one row after another in exact top-to-bottom order. Local variables, quoted strings, numbers, variable-to-variable copies (including reading values updated by earlier lines in the same `phase`), and cross-node global references (`$<nodeIndex>$<varName>`) are all supported.
  - **`wait(<seconds>)` function:** Inserts a non-blocking floating-point delay (e.g. `wait(2.5)` or variable `wait($delay)`) between statements. AAU immediately emits MQTT updates produced by statements before `wait(...)`, shortens the node's next scheduled wakeup to the `wait` deadline without blocking other nodes, and resumes at the statement immediately after `wait(...)` once the interval elapses.
  - **Lifecycle (`0` → `1` → `0`):** The functional variable defaults to `0`. Setting it to `1` (by another program, `DELEGATE`, or `writeVar`) starts execution from step 1; resetting it to `0` mid-wait aborts execution back to step 1, and once the final statement completes, AAU automatically sets the functional variable back to `0`.
```fn
$ff = phase(
    $a = 1
    wait(2.5)
    $b = 10
);
```
```fn
$eveningScene = phase(
    $c1 = 1
    wait(1.0)
    $2$c1 = 1
    wait($stepDelay)
    $statusText = "ready"
);
```

- **serial(textName, listOfSwitches, epoh, timeStamp, lastIndex);**
        Program serial have purpose to turn on one switch from provided list of switches, when time comes. Program starts from switch with index provided in fifth argument, and keeps it on till the epoch provided in third argument in seconds ends. Then `timeStamp` provided in forth argument changes to current time and the new epoch starts from the beginning turning on next switch from the list... so on till the end of the list. When list ends, it starts from the beginning in the same fashion. Timestamp default value is 0, so always when you define `timeStamp` variable, you are going to set it with value of 0;
```
$fun01= serial("two switches", $listOfSwitches, $switchEp, $sTime, $lastIndex);
```
Function naming applies here too. Function of type serial is written in a single line with ; at the end.

- **counter(textName, direction, epoh, targetVar, tick);**
        The `counter` program affects switch variables (control and force variables for switches) and `fun` variables. First argument is the program name in human readable form. Second argument is direction (`1` or `0`): `1` (true) means from `1` to `0` (turning off after `$epoh` seconds whenever `$targetVar` becomes `1`), while `0` (false / reversed) means from `0` to `1` (turning on after `$epoh` seconds whenever `$targetVar` becomes `0`). When `$targetVar` is a switch's force variable (a `string`), expiration clears it back to `""` (empty string) to release the force override. Third argument is the pause in seconds (`$epoh`) that the system waits before executing. Fourth argument is the target variable (`$targetVar`) to be affected. Fifth argument (`$tick`) is an integer variable (initialized to `0`) that records the starting moment in system milliseconds when `$targetVar` enters the trigger state. `counter` can also be named with a `fun` variable so it can be controlled in totality by `timeLim` or `valCondition`:
```
$funCounter = counter("auto off light", 1, $epoch, $c1, $tick);
```

- **timeLim(function, start, end);**
```
timeLim($fun01, $start, $end);
```
With function `timeLim`, you are able to define execution time of some other function. For example, if you want your serial program or conditional program to be executed only between 12:00 and 14:00, as a first argument to the `timeLim` function, you are going to provide function name of the function you want to limit by time, as second argument you are going to provide string variable that hold value of "12:00" and as third argument, string variable that holds value of "14:00".
Therefore default value of variable of type fun that hold function name of the function you want to limit by time is 1. That means that function is going to be executed by default except if it is provided to `timeLim` function. `timeLim` function keeps value of fun variable to 1 only in selected time; in other case, it keeps it to 0. If value of naming variable is 0 that means that that function is going to be ignored; if is 1 it is going to be executed.

Exampe of entire node:
```
1("First floor", "1f", [MASTER]){
    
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
```