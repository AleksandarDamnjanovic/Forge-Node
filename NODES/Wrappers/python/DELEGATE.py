'''
*************** Name: Forge Node
*************** Part of: Python Wrapper libraries
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 29.11.2026.
*************** Location: Kragujevac, Serbia
'''

import re
import threading


class DELEGATE:
    def __init__(this, index: int, epoh: int = 1, readingRefs: list[str] = None, writingDefs: list[tuple[str, str]] = None):
        this.index = index
        this.epoh = epoh if epoh and epoh > 0 else 1
        this.lock = threading.Lock()
        # list of dicts: {"nodeIndex": int, "varName": str, "ref": str, "type": str, "writable": bool, "value": str}
        this.variables = list()
        if readingRefs:
            for ref in readingRefs:
                this.addReadingVariable(ref)
        if writingDefs:
            for item in writingDefs:
                if isinstance(item, (list, tuple)) and len(item) >= 2:
                    this.addWritingVariable(item[0], item[1])
                elif isinstance(item, dict):
                    this.addWritingVariable(item.get("type", "string"), item.get("ref", ""))

    @staticmethod
    def _validateType(varType: str, value: str) -> bool:
        vt = str(varType).strip()
        val = str(value).strip()
        if vt in ("int", "fun"):
            try:
                int(val)
                return True
            except ValueError:
                return False
        elif vt == "float":
            try:
                float(val)
                return True
            except ValueError:
                return False
        return True

    def addReadingVariable(this, varRef: str):
        if not varRef:
            return
        m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", str(varRef).strip())
        if not m:
            return
        this.addReadingVariableByNode(int(m.group(1)), m.group(2))

    def addReadingVariableByNode(this, targetNodeIndex: int, varName: str):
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
                "type": "auto",
                "writable": False,
                "value": ""
            })

    def addWritingVariable(this, varType: str, varRef: str):
        if not varRef:
            return
        m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", str(varRef).strip())
        if not m:
            return
        this.addWritingVariableByNode(varType, int(m.group(1)), m.group(2))

    def addWritingVariableByNode(this, varType: str, targetNodeIndex: int, varName: str):
        cleanName = str(varName).strip().lstrip("$")
        cleanType = str(varType or "string").strip()
        if targetNodeIndex <= 0 or not cleanName:
            return
        canonicalRef = f"${targetNodeIndex}${cleanName}"
        with this.lock:
            for item in this.variables:
                if item["ref"] == canonicalRef:
                    item["type"] = cleanType
                    item["writable"] = True
                    return
            this.variables.append({
                "nodeIndex": int(targetNodeIndex),
                "varName": cleanName,
                "ref": canonicalRef,
                "type": cleanType,
                "writable": True,
                "value": ""
            })

    def generateMessage(this) -> str:
        with this.lock:
            tokens = [f"TL_{item['nodeIndex']}_{item['varName']}" for item in this.variables]
            return " ".join(tokens)

    def writeValue(this, varRef: str, newValue) -> str:
        ref = str(varRef).strip()
        valStr = str(newValue)
        with this.lock:
            for item in this.variables:
                if item["ref"] == ref:
                    if not item.get("writable"):
                        raise PermissionError(f"Variable {ref} is not declared in <writing> for DELEGATE node {this.index}")
                    if not this._validateType(item.get("type", "string"), valStr):
                        raise ValueError(f"Value '{valStr}' is invalid for type '{item.get('type')}' on {ref}")
                    item["value"] = valStr
                    return f"RI_{item['nodeIndex']}_{item['varName']}_{valStr}"
        raise KeyError(f"Variable {ref} not found on DELEGATE node {this.index}")

    def writeValueByNode(this, targetNodeIndex: int, varName: str, newValue) -> str:
        cleanName = str(varName).strip().lstrip("$")
        return this.writeValue(f"${int(targetNodeIndex)}${cleanName}", newValue)

    def processInstructions(this, message: str):
        if not message or not message.strip():
            return
        text = message.strip()
        if text.startswith("TL_") or text.startswith("RI_"):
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
