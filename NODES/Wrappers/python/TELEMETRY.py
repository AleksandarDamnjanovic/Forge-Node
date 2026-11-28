'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 28.11.2026.
*************** Location: Kragujevac, Serbia
'''

import re
import threading


class TELEMETRY:
    def __init__(this, index: int, epoh: int = 1, variableRefs: list[str] = None):
        this.index = index
        this.epoh = epoh if epoh and epoh > 0 else 1
        this.lock = threading.Lock()
        this.variables = list()  # list of dicts: {"nodeIndex": int, "varName": str, "ref": str, "value": str}
        if variableRefs:
            for ref in variableRefs:
                this.addVariable(ref)

    def addVariable(this, varRef: str):
        if not varRef:
            return
        m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", str(varRef).strip())
        if not m:
            return
        targetNodeIdx = int(m.group(1))
        varName = m.group(2)
        this.addVariableByNode(targetNodeIdx, varName)

    def addVariableByNode(this, targetNodeIndex: int, varName: str):
        cleanName = str(varName).strip().lstrip("$")
        if targetNodeIndex <= 0 or not cleanName:
            return
        canonicalRef = f"${targetNodeIndex}${cleanName}"
        with this.lock:
            for item in this.variables:
                if item["ref"] == canonicalRef:
                    return
            this.variables.append({
                "nodeIndex": int(targetNodeIndex),
                "varName": cleanName,
                "ref": canonicalRef,
                "value": ""
            })

    def generateMessage(this) -> str:
        with this.lock:
            tokens = [f"TL_{item['nodeIndex']}_{item['varName']}" for item in this.variables]
            return " ".join(tokens)

    def processInstructions(this, message: str):
        if not message or not message.strip():
            return
        text = message.strip()
        if text.startswith("TL_"):
            return
        tokens = text.split()
        with this.lock:
            varPos = 0
            for tok in tokens:
                if not tok.startswith("RD_"):
                    continue
                parts = tok.split("_", 2)
                if len(parts) < 3:
                    continue
                try:
                    respNodeIdx = int(parts[1])
                except ValueError:
                    continue
                respVal = parts[2]
                if varPos < len(this.variables) and this.variables[varPos]["nodeIndex"] == respNodeIdx:
                    this.variables[varPos]["value"] = respVal
                    varPos += 1
                else:
                    for i in range(varPos, len(this.variables)):
                        if this.variables[i]["nodeIndex"] == respNodeIdx:
                            this.variables[i]["value"] = respVal
                            varPos = i + 1
                            break

    def getValue(this, varRef: str) -> str:
        ref = str(varRef).strip()
        with this.lock:
            for item in this.variables:
                if item["ref"] == ref:
                    return item["value"]
        return ""

    def getValueByNode(this, targetNodeIndex: int, varName: str) -> str:
        cleanName = str(varName).strip().lstrip("$")
        with this.lock:
            for item in this.variables:
                if item["nodeIndex"] == int(targetNodeIndex) and item["varName"] == cleanName:
                    return item["value"]
        return ""

    def getValueByIndex(this, index: int) -> str:
        with this.lock:
            if 0 <= index < len(this.variables):
                return this.variables[index]["value"]
        return ""

    def getValuesMap(this) -> dict[str, str]:
        with this.lock:
            return {item["ref"]: item["value"] for item in this.variables}
