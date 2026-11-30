## How it works
Mosquitto MQTT server is used for entire communication exchange. Every node has access only to its own topic named after name of the node itself. Every node has to have its unique index that is used as identification in the script and in instructions. AAU has access to all topics + admin topic and it processes both incoming and outgoing messages according to rules set in .fn script.

Entire communication is encrypted. By default, self-signed certificate is used.

There are multiple types of nodes, although at the moment only one type is implemented (MASTER is implemented).

- **MASTER**; this type of node, has direct access to its own topic and its messages are processed directly by AAU.

- **SHUNT**; same as master type, but with additional functionality. In case when smart system has one or more remote groups of nodes, a single shunt can serve one or multiple `BRIDGE` nodes (listed in its `<meta>` `slaves = [...]`) as the communication gateway from the server side. All of messages for the shunt, its connected bridges, and their slave nodes are grouped into a single message on the AAU and sent to the shunt. The shunt executes instructions with its own index and forwards the downstream instructions to all bridges connecting to it, while aggregating confirmations from every bridge back to AAU.

- **BRIDGE**; is same as shunt just on the side of remote group. In standard mode (`master = <shuntIndex>` in `<meta>`), it receives message from the shunt, splits all of instructions by the index and reforms messages for slaves connected to it; responses from those slaves are grouped together and sent back to the shunt that passes that message from entire remote group to the AAU. When the remote location has direct internet/MQTT access, a `BRIDGE` can operate as a **Bridge Superior** by setting `master = null` in `<meta>` (along with `slaves = [...]`): in Bridge Superior mode, no `SHUNT` is needed — the `BRIDGE` connects directly to the MQTT server on its own topic, receives the grouped messages for itself and all of its `SLAVE` nodes directly from AAU, delegates instructions to its slaves, and publishes the combined confirmations back to AAU.

- **SLAVE**; slave is just an node in the remote group that has no direct access to the AAU but communicates with it through BRIDGE-SHUNT channel.

- **DELEGATE**; a node that periodically polls AAU every `epoh` seconds on its own MQTT topic using `TL_<nodeIndex>_<varName>` tokens and receives `RD_<nodeIndex>_<value>` responses for all variables listed in its `<reading>` and `<writing>` blocks, and can immediately write new type-checked values to variables listed in its `<writing>` block using `RI_<nodeIndex>_<varName>_<value>`.