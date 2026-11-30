help = '''
\tEntire administrative protocol has 19 functions. Argumens like index and name are common.
\tIndex is used for node index and name as name of the particular element.
\tArguments should follow function name like in example section.
\tKeep in mind that in most of casses, you can't pass value but variable name.
\tVariable that you want to affect with some function, must be already present in the script.
\tIf variable is not present, you have to create it before you use it in some function.

IMPORTANT
\tWhen providing arrays, no empty space in between elements is allowed

FUNCTIONS

\twrite-variable index name value
\t\tsets a new value to existing variable. with value arguments, a new value is provided
\t\t\t\tif variable is of type string, value must be provided within quotation marks
\t\t\t\tto reset a string force variable back to empty string (""), pass null as value

\tchange-trigger-value index name triggerValue
\t\twith triggerValue argument, a new value for trigger is provided

\tchange-list-value index name listValue
\t\twith listValue argument, new value from the list is selected.
\t\tIn here, you should not provide value for the trigger but index from the list

\tcreate-variable index name globalVar varType varValue
\t\tcreates new variable.
\t\tglobalVar is boolean argument that says whether variable is global or not.
\t\tvarType sets variable type and varValue, starting value for the new variable
\t\tif variable is of type string, value must be provided within quotation marks

\tremove-variable index name
\t\tremoves variable with provided name from the node with provided index

\tadd-value-condition-program index name numOfConditions numOfResults...
\t...5 arguments for every condition, 5 arguments for every result, funVariableName
\t\tthis is the most complicated case because num of results and num of conditions is not fix.
\t\tthere are 5 arguments for every condition and result.
\t\tleft side, left type, right side, right tyle and sign

\tremove-value-condition-program index name
\t\tremoves val condition program by provided name and from node with provided index

\tadd-time-limit-program index name start end
\t\tcreates new time limit program where start and end are the starting and ending time

\tremove-time-limit-program index name
\t\tremoves time limit program by privided name from node with provided index

\tadd-serial-program index name listOfSwitches epoh lastIndex functionName=None
\t\t creates new serial program.
\t\tArgument listOfSwitches must be array that holds all of switches that should be affected by this program.
\t\tepoh is time when change is commited.
\t\tfirst switch that is going to be activated is one after last index.
\t\tfunction name is name of function variable that could be connected to this program and used in later code

\tremove-serial-program index name
\t\tremoves serial program by provided name and from node with provided index

\tadd-counter-program index name direction epoh targetVar tick functionName=None
\t\tcreates new counter program (direction 1 turns 1 -> 0 after epoh seconds; direction 0 turns 0 -> 1 after epoh seconds).
\t\ttargetVar must be a switch control variable, switch force variable, or fun variable.
\t\ttick is an integer variable holding starting moment in milliseconds (initialized to 0).

\tremove-counter-program index name
\t\tremoves counter program by provided name from node with provided index

\tget-sensor-readings index name
\t\treturns readings from the sensor by provided name and from node by provided index

\tget-signal-readings index name
\t\treturns readings (up to 10-character no-space string) from the signal by provided name on node by provided index

\tadd-signal index name sigIndex readingsVar
\t\tadds a signal("name", sigIndex, readingsVar) inside <sensors> on node by provided index

\tremove-signal index name
\t\tremoves a signal by provided name from node by provided index

\tread-var index name
\t\treads variable by provided name and from node by provided index

\tread-node-count
\t\treturns number of existing nodes

\tread-programs index
\t\treads all of programs from the node-index

\tread-elements index
\t\treads all of elements from the node-index

\tread-sensors index
\t\treads all of sensors from the node-index

\tread-variables index
\t\treads all of variables from the node-index

\tread-header index
\t\treads header from the node-index

\tread-meta index
\t\treads <meta> section from the node-index (including epoh for DELEGATE nodes)

\tread-reading index
\t\treads <reading> section of tracked variables from a DELEGATE node

\tread-writing index
\t\treads <writing> section of writable variables from a DELEGATE node

\tset-delegate-epoh index epoh
\t\tsets reading epoh (in seconds) on a DELEGATE node

\tadd-delegate-reading index varRef
\t\tadds an existing variable reference (e.g. $2$eff1) to a DELEGATE node's <reading>

\tremove-delegate-reading index varRef
\t\tremoves a variable reference (e.g. $2$eff1) from a DELEGATE node's <reading>

\tadd-delegate-writing index varType varRef
\t\tadds a typed variable reference (e.g. string $3$arf) to a DELEGATE node's <writing>

\tremove-delegate-writing index varRef
\t\tremoves a variable reference (e.g. $3$arf) from a DELEGATE node's <writing>

Example:
\t add-serial-program 2 mySerialProgram $lst $eph $lstind None
\t read-programs 3
\t get-sensor-reading 2 sensor1
\t read-var 4 $opop
'''

arguments = '''
KS Administrative Unit provides two modes.
    1. CLI mode with stdin/stdout stream. Design to be used by user directly.
        - in order to use the app with this mode, provide argument 'cli'
    2. TCP mode limited only to local machine for the security reasons. Purpose of the second mode is to be used for an AI integration.
        - in order to use the app with this mode, provide the first argument 'tcp', and the second argument is port where the service is going to listen on
'''