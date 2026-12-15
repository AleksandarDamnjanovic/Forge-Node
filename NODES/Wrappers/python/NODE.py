'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 22.8.2026.
*************** Location: Kragujevac, Serbia
'''

class NODE:
    def __init__(this, index, numOfSwitches, numOfSensors, numOfTransmitters, 
            switches: list[bool], sensors: list[float], transmitters: list[str],
            numOfSignals: int = 0, signals: list[str] = None):
        this.index = index
        this.numOfSensors = numOfSensors
        this.numOfSwitches = numOfSwitches
        this.numOfTransmitters = numOfTransmitters
        this.switches = switches
        this.sensors = sensors
        this.transmitters = transmitters
        if signals is not None:
            this.signals = [this._sanitizeSignal(s) for s in signals]
            this.numOfSignals = numOfSignals if numOfSignals > 0 else len(this.signals)
        else:
            this.numOfSignals = max(0, int(numOfSignals or 0))
            this.signals = [""] * this.numOfSignals
        this._sensors_handler = None
        this._transmitters_handler = None

    def setSensorsHandler(this, handler):
        this._sensors_handler = handler

    def setTransmittersHandler(this, handler):
        this._transmitters_handler = handler

    def setHandlers(this, sensors_and_signals_fn=None, handle_transmitters_fn=None):
        this._sensors_handler = sensors_and_signals_fn
        this._transmitters_handler = handle_transmitters_fn

    def processSensors(this) -> bool:
        if this._sensors_handler is not None:
            this._sensors_handler(this)
        return True

    def validate(this) -> bool:
        if this._transmitters_handler is not None:
            this._transmitters_handler(this)
        return True

    @staticmethod
    def _sanitizeSignal(value) -> str:
        clean = "" if value is None else str(value).replace("\"", "").replace(" ", "").strip()
        return clean[:10]

    def generateMessage(this):
        message = ""
        for i in range(0, this.numOfSwitches):
            val = 0
            if this.switches[i]:
                val = 1
            message = f"{message}Cr_{this.index}_C_{str(i)}_{str(val)} "

        for i in range(0, this.numOfSensors):
            message = f"{message}Cr_{this.index}_R_{str(i)}_{str(this.sensors[i])} "

        for i in range(0, min(this.numOfSignals, len(this.signals))):
            sigVal = this._sanitizeSignal(this.signals[i])
            if sigVal != "":
                message = f"{message}Ci_{this.index}_SI_{str(i)}_{sigVal} "

        return message

    def processInstructions(this, instructions: str):
        if not instructions or not instructions.strip():
            return
        tokens = instructions.strip().split()

        for t in tokens:
            if not t:
                continue
            e = t.split("_")
            if len(e) < 4:
                print(f"Instruction {t}, not properly formated\n")
                continue

            if e[0] != 'I':
                print(f"Instruction {t}, not properly formated\n")
                continue

            if e[1] != str(this.index):
                continue

            try:
                el_idx = int(e[3])
            except ValueError:
                continue

            if e[2] == 'S':
                continue
            elif e[2] == 'C' and len(e) >= 5:
                if 0 <= el_idx < this.numOfSwitches:
                    val = (str(e[4]).strip() == "1" or str(e[4]).strip().lower() == "true")
                    this.switches[el_idx] = val
            elif e[2] == 'T' and len(e) >= 5:
                if 0 <= el_idx < this.numOfTransmitters:
                    this.transmitters[el_idx] = "_".join(e[4:])

        this.processSensors()
        this.validate()

    def getSwitchValue(this, elIndex):
        if 0 <= elIndex < this.numOfSwitches:
            return this.switches[elIndex]
        return False

    def getSensorValue(this, elIndex):
        if 0 <= elIndex < this.numOfSensors:
            return this.sensors[elIndex]
        return -1.0

    def getTransmitterValue(this, elIndex):
        if 0 <= elIndex < this.numOfTransmitters:
            return this.transmitters[elIndex]
        return ""

    def setSensorValue(this, elIndex, value: float):
        if 0 <= elIndex < this.numOfSensors:
            this.sensors[elIndex] = float(value)

    def getSignalValue(this, elIndex) -> str:
        if 0 <= elIndex < min(this.numOfSignals, len(this.signals)):
            return this.signals[elIndex]
        return ""

    def setSignalValue(this, elIndex, value: str):
        if 0 <= elIndex < min(this.numOfSignals, len(this.signals)):
            this.signals[elIndex] = this._sanitizeSignal(value)