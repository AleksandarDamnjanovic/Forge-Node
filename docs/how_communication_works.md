## How communication works
On every 10 seconds, by default, node sends its own updated state to the mosqutitto server on topic with the same name as node itself. It sends confirmations for all of its sensors and switches split by space. Message looks like: 

- **Cr_11_C_0_1 Cr_11_R_0_27.5 Cr_11_R_1_70 Ci_11_SI_0_complexmes**.

What are those? Pieces of data are separated by _. Cr (or Ci) stands for confirmation, number 11 is the index of node itself, C stands for switch, R stands for readings (from the sensor, real or virtual one), and SI stands for signal (a string of at most 10 characters with no spaces transmitted from the node to AAU only, e.g. `Ci_3_SI_0_complexmes`). Next number is index of element (switch, sensor, or signal) and final value is the reading or signal message from that element.

When some action is necessary, AAU sends instruction to all nodes at once. Command can look like:

- **I_11_C_0_0 I_11_S_0 I_11_S_1 I_11_T_0_70**

Once again, what is this? I stands for instruction, 11 is index of node that should accept that instruction, C stands for switch, S for sensor and T for transmitter. Next number represents index of the affected element and the last number is value that should be applied to that element. Of course, you can see that sensors doesn't have value to apply, because sensor is used only for reading.

You can see that there is no confirmation for transmitter's value. That is because, transmitter is used only to send value. If you want to get present value back, you can write the code on micro controller directly to copy value from the transmitter to virtual or dummy sensor, and therefore, that value will be read on every message exchange.

### Delegate Node Communication (`TL_` / `RD_` / `RI_`)
For `[DELEGATE]` nodes, communication combines a periodic reading poll cycle every `epoh` seconds (for all variables in `<reading>` and `<writing>`) with immediate remote instruction writes (for variables in `<writing>`) on the delegate node's MQTT topic:
- **Reading Request from DELEGATE node to AAU**:
  - **`TL_1_cr2 TL_12_blb TL_3_arf`**
  - `TL_<nodeIndex>_<varName>` requests the current value of variable `$<varName>` from the node with index `<nodeIndex>`. Every variable in `<reading>` and `<writing>` is polled on every `epoh`.
- **Reading Response from AAU to DELEGATE node**:
  - **`RD_1_12.4 RD_12_hahaha RD_3_tralala`**
  - `RD_<nodeIndex>_<value>` returns the current value of each requested variable in the same order, and the delegate node stores those values in its respective local variable slots.
- **Remote Instruction (Write) from DELEGATE node to AAU**:
  - **`RI_3_arf_tralala`**
  - `RI_<nodeIndex>_<varName>_<value>` immediately writes `<value>` to variable `$<varName>` on node `<nodeIndex>` if `$<nodeIndex>$<varName>` is listed in the delegate node's `<writing>` block and `<value>` conforms to the declared data type. No separate confirmation message is needed because AAU returns the updated value with readings (`RD_`).