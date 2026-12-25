from accessories.ks_node import node
from accessories.script_objects import *
import re
from pathlib import Path
import sys, os
import support
from accessories.script_parser import parseNodes
import time
import threading
import json
import urllib.request
from accessories.ks_logger import logit

class nodeFactory:
    def __init__(self):
        self.__nodes = list()
        self.__globalVars = list()
        self.__messages = list()
        self.__packedMessages = dict()
        self.__lastStreamStates = dict()
        self.restartEpoh()

    def appendToGlobalVariables(self, variable):
        self.__globalVars.append(variable)

    def removeGlobalVariable(self, index, varName):
        var = None
        for i in self.__globalVars:
            if i.getNodeIndex() == int(index) and i.getName() == varName:
                var = i
                break
        if var != None:
            support.lock.acquire()
            self.__globalVars.remove(var)
            support.lock.release()

    # 📎 default epoh is set to be 24 hours. whatever new epoh is going to be acrording to the script
    # 📎 this value is going to be shortened
    def restartEpoh(self):
        self.__factoryEpoh = 24 * 60 * 60

    # 📎 reads entire script from function readAll and then reads content of previous script and store it in
    # 📎 the backup-script file, while new content is stored into script.kst 
    def updateScript(self):
        content = self.readAll()
        f = open(support.scriptFile, "r", encoding="utf-8")
        old= f.read()
        f.close()
        if support.backupScriptFile != "":
            f = open(support.backupScriptFile, "w", encoding="utf-8")
            f.write(old)
            f.close()
        f = open(support.scriptFile, "w", encoding="utf-8")
        f.write(content)
        f.close()

    # 📎 gets variable objet's value, based on node index and variable name
    def readVar(self, ind, name):
        n= self.getNodeByIndex(ind)
        val = n.getVariableValueByName(name)
        return val

    # 📎 turns variable object into textual - script representation of it for the purpose of rebuilding the script
    # 📎 returns textual - script representation of all variables in the node
    def readVariables(self, index):
        n = self.getNodeByIndex(index)
        varText= ""
        for v in n.getVariables():
            v1 = v.getValue()
            if v1 == "":
                v1="\"\""
            if v.getType() == "string" or v.getType() == "global string":
                if v1.__contains__("\"") != True:
                    v1 = f"\"{v1}\""
            elif v.getType() == "array" or v.getType() == "global array":
                
                v2 = "["
                test = False
                
                try:
                    v11 = int(v1[0])
                    test= True
                except Exception as e:
                    pass
                
                if test and len(v1)>10:
                    v2 = f"{v2}{v1[0]}-{v1[len(v1)-1]}"
                else:
                    for i in range(0, len(v1)):
                        v11 = v1[i]
                        if v11.startswith("$"):
                            pass
                        else:
                            test = False
                            try:
                                v11 = int(v1[i])
                                test= True
                            except Exception as e:
                                pass
                            if test != True:
                                v11 = f"\"{v1[i]}\""
                        v2 = f"{v2}{v11}"
                        if i != len(v1) - 1:
                
                            v2 = f"{v2}, "
                v2 = f"{v2}]"
                v1 = v2
            
            varText = f"{varText}\t\t{v.getType()} {v.getName()} = {v1}\n" 
        
        return f"{varText}"

    # 📎 from objects, returns script - textual representation of node header for the purpose of rebuilding the script
    def readHeader(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() == index:
                return f"{n.getNodeIndex()}(\"{n.getNodeName()}\", \"{n.getTopic()}\", [{n.getType()}]"

    # 📎 returns textual - script representation of <meta> section for SHUNT, BRIDGE, SLAVE, or DELEGATE nodes
    def readMeta(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            varText = ""
            if n.getType() == "STREAM":
                if n.getStreamUser():
                    varText = f'{varText}\t\tuser="{n.getStreamUser()}"\n'
                if n.getStreamPassword():
                    varText = f'{varText}\t\tpassword="{n.getStreamPassword()}"\n'
                for sc in n.getStreamControls():
                    varText = f"{varText}\t\t{sc.get('varName')} {sc.get('mode', 'once')} {sc.get('extension', '.bin')}\n"
                return varText
            if n.getType() == "DELEGATE":
                varText = f"{varText}\t\tepoh={n.getDelegateEpoh()}\n"
                dUsers = n.getDelegateUsers() if hasattr(n, "getDelegateUsers") else []
                for du_name, du_pass in dUsers:
                    varText = f'{varText}\t\tuser "{du_name}" "{du_pass}"\n'
                if not dUsers:
                    if n.getDelegateUsername():
                        varText = f'{varText}\t\tusername="{n.getDelegateUsername()}"\n'
                    if n.getDelegatePassword():
                        varText = f'{varText}\t\tpassword="{n.getDelegatePassword()}"\n'
                return varText
            if n.getSlaveOf() != None:
                varText = f"{varText}\t\tmaster = {n.getSlaveOf()}\n"
            elif n.getType() == "BRIDGE":
                varText = f"{varText}\t\tmaster = null\n"
            if n.getMasterOf() != None and len(n.getMasterOf()) > 0:
                slavesStr = ", ".join(str(s) for s in n.getMasterOf())
                varText = f"{varText}\t\tslaves = [{slavesStr}]\n"
            if n.getMainEpoch() is not None:
                varText = f"{varText}\t\tmain_epoch = {n.getMainEpoch()}\n"
            return varText
        return ""

    # 📎 returns textual - script representation of <reading> section for DELEGATE nodes
    def readReading(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            varText = ""
            metaMap = n.getDelegateReadingMeta() if hasattr(n, "getDelegateReadingMeta") else {}
            for item in n.getDelegateReading():
                meta = metaMap.get(item, {})
                u = str(meta.get("unit", "")).strip()
                lbl = str(meta.get("label", "")).strip()
                if u or lbl:
                    varText = f'{varText}\t\t{item} "{u}" "{lbl}"\n'
                else:
                    varText = f"{varText}\t\t{item}\n"
            return varText
        return ""

    # 📎 returns textual - script representation of <writing> section for DELEGATE nodes
    def readWriting(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            varText = ""
            for item in n.getDelegateWriting():
                u = str(item.get("unit", "")).strip()
                lbl = str(item.get("label", "")).strip()
                base = f"{item.get('type', 'string')} {item.get('ref', '')}"
                if u or lbl:
                    varText = f'{varText}\t\t{base} "{u}" "{lbl}"\n'
                else:
                    varText = f"{varText}\t\t{base}\n"
            return varText
        return ""

    # 📎 returns all textual - script representation of all of sensors in the node
    def readSensors(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            varText = ""
            for s in n.getSensors():
                ep = s.getEpoh()
                if ep == None:
                    ep = "NULL"
                varText = f"{varText}\t\tsensor(\"{s.getName()}\", {s.getIndex()}, {ep}, {s.getReadings()});\n"
            for sig in n.getSignals():
                varText = f"{varText}\t\tsignal(\"{sig.getName()}\", {sig.getIndex()}, {sig.getReadings()});\n"
            return f"{varText}"
        
    # 📎 returns all of elements(lists, triggers and swithes) in textual - script form for the purpose of 
    # 📎 rebuilding the script
    def readElements(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            varText = ""

            for l in n.getElementLists():
                varText = f"{varText}\t\tlist(\"{l.getName()}\", {l.getIndex()}, {l.getListValues()}, {l.getListNames()}, {l.getState()}, {l.getForce()});\n"
            
            for l in n.getElementTriggers():
                varText = f"{varText}\t\ttrigger(\"{l.getName()}\", {l.getIndex()}, {l.getValue()}, {l.getForce()});\n"
            
            for l in n.getElementSwitches():
                varText = f"{varText}\t\tswitch(\"{l.getName()}\", {l.getIndex()}, {l.getValue()}, {l.getForce()});\n"
        
            return f"{varText}"
        
    # 📎 get number of nodes in the entire script
    def readNodeCount(self):
        return f"{str(support.factory.getNodes().__len__())}"
        
    # 📎 returns all of programs from the node in textual - script form for the purpose of reconstructing the scipt
    def readPrograms(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() != index:
                continue
            text = ""
            varText = ""
            for v in n.getValueConditions():
                if v.getFunName()!= None:
                    varText= f"\t\t{v.getFunName()} = valCondition(\n\t\t\t\"{v.getName()}\",\n"
                else:
                    varText= f"\t\tvalCondition(\n\t\t\t\"{v.getName()}\",\n"
                for i in range(0, len(v.getConditions())):
                    con = v.getConditions()[i]
                    varText = f"{varText}\t\t\t{con.getLeftSide()} {con.getCase()} {con.getRightSide()}"
                    if i == len(v.getConditions()) - 1:
                        varText = f"{varText},\n"
                    elif i < len(v.getConditions()) - 1:
                        varText = f"{varText}\n"
                for i in range(0, len(v.getResult())):
                    con = v.getResult()[i]
                    varText = f"{varText}\t\t\t{con.getLeftSide()} {con.getCase()} {con.getRightSide()}"
                    if i == len(v.getResult()) - 1:
                        varText = f"{varText});\n"
                    elif i < len(v.getResult()) - 1:
                        varText = f"{varText}\n"
                text = f"{text}{varText}"
                varText = ""
            varText = ""
            for v in n.getSerials():
                if v.getFunName()!= None:
                    varText= f"\t\t{v.getFunName()} = serial(\"{v.getName()}\", "
                else:
                    varText= f"\t\tserial(\"{v.getName()}\", "
                varText = f"{varText}{v.getElements()}, {v.getEpoh()}, {v.getSwitchTime()}, {v.getLastIndex()});"
                text = f"{text}{varText}\n"
                varText= ""
            varText = ""
            for v in n.getCounters():
                if v.getFunName() != None:
                    varText = f"\t\t{v.getFunName()} = counter(\"{v.getName()}\", {v.getDirection()}, {v.getEpoh()}, {v.getTargetVar()}, {v.getTick()});\n"
                else:
                    varText = f"\t\tcounter(\"{v.getName()}\", {v.getDirection()}, {v.getEpoh()}, {v.getTargetVar()}, {v.getTick()});\n"
                text = f"{text}{varText}"
                varText = ""
            varText = ""
            for ph in n.getPhases():
                varText = f"\t\t{ph.getFunName()} = phase(\n"
                stmts = ph.getStatements()
                if len(stmts) == 0:
                    varText = f"{varText}\t\t);\n"
                else:
                    for i in range(0, len(stmts)):
                        st = stmts[i]
                        if st.getCase() == "wait":
                            stmtLine = f"wait({st.getRightSide()})"
                        else:
                            stmtLine = f"{st.getLeftSide()} {st.getCase()} {st.getRightSide()}"
                        varText = f"{varText}\t\t\t{stmtLine}"
                        if i == len(stmts) - 1:
                            varText = f"{varText});\n"
                        else:
                            varText = f"{varText}\n"
                text = f"{text}{varText}"
                varText = ""
            varText = ""
            for v in n.getTimeLimits():
                varText= f"\t\ttimeLim({v.getFunction()}, {v.getStart()}, {v.getEnd()});\n"
                text = f"{text}{varText}"
                varText= ""

            return f"{text}"

    # 📎 reads entire script from the node factory
    def readAll(self):
        content = ""
        try:
            for nodeObj in self.__nodes:
                n = nodeObj.getNodeIndex()
                text= self.readHeader(n)
                text = text + "){\n"
                if nodeObj.getType() == "DELEGATE":
                    metaText = self.readMeta(n)
                    readingText = self.readReading(n)
                    writingText = self.readWriting(n)
                    text = f"{text}\t<meta>\n{metaText}\t</meta>\n\n\t<reading>\n{readingText}\t</reading>\n\n\t<writing>\n{writingText}\t</writing>\n}}\n"
                    content = f"{content}{text}\n"
                    text = ""
                    continue
                metaText = self.readMeta(n)
                if nodeObj.getType() in ("SHUNT", "BRIDGE", "SLAVE") or metaText != "":
                    text = f"{text}\t<meta>\n{metaText}\t</meta>\n\n"
                text = text + "\t<variables>\n"
                varText = ""
                varText = self.readVariables(n)
                text = f"{text}{varText}\t</variables>\n\n\t<sensors>\n"
                varText = ""
                varText = self.readSensors(n)
                text = f"{text}{varText}\t</sensors>\n\n\t<elements>\n"
                varText = ""
                varText = self.readElements(n)
                text = f"{text}{varText}\t</elements>\n\n\t<programs>\n"
                varText = ""
                varText = self.readPrograms(n)
                text = f"{text}{varText}\t</programs>\n"
                text = text + "}\n"

                content = f"{content}{text}\n"
                text= ""
        except Exception as e:
            logit(f"--onReadAll-- error message:{e}", 2)
            exc_type, exc_obj, exc_tb = sys.exc_info()
            fname = os.path.split(exc_tb.tb_frame.f_code.co_filename)[1]
            logit(f"{exc_type} {fname} {exc_tb.tb_lineno}", 2)

        return content
    
    # 📎 searches for the variable based on node index, element type, element index and force
    # 📎 and gets its value
    def getVariableByReference(self, nodeIndex, elType, elIndex, force= False):
        n = self.getNodeByIndex(nodeIndex)
        v = None
        v1 = None
        if elType == "C":
            vg = n.getElementSwitches()
            for vv in vg:
                if vv.getIndex() == elIndex:
                    if force==False:
                        v = vv.getValue()
                    else:
                        v = vv.getForce()
                    break
        elif elType == "T":
            vg= n.getElementTriggers()
            for vv in vg:
                if vv.getIndex() == elIndex:
                    if force==False:
                        v = vv.getValue()
                    else:
                        v = vv.getForce()
                    break
            if v == None:
                vg= n.getElementLists()
                for vv in vg:
                    if vv.getIndex() == elIndex:
                        if force==False:
                            v1= vv.getState()
                        else:
                            v1 = vv.getForce()
                        break
                v= v1
        elif elType == "S" or elType == "R":
            vg= n.getSensors()
            for vv in vg:
                if vv.getIndex() == elIndex:
                    v = vv.getReadings()
                    break
        elif elType == "SI":
            vg = n.getSignals()
            for vv in vg:
                if vv.getIndex() == elIndex:
                    v = vv.getReadings()
                    break
        return v

    # 📎 deals with presence varible per node
    def setNodePresenceByIndex(self, index, value):
        for n in self.__nodes:
            if n.getNodeIndex() == index:
                n.setPresence(value)
                return True
        return False

    # 📎 gets node object based on provided index
    def getNodeByIndex(self, index):
        for n in self.__nodes:
            if n.getNodeIndex() == index:
                return n







    #ova funkcija mi opasno bode oci, ovo mora da se ispita


    # 📎 checks validity of message returned from the microcontroller
    # 📎 if message is not valid, warning is going to be sent to the user
    def processConfirmation(self, text):
        valid = False
        demandUpdate = -1
        __tokens= text.split("_")
        __tokens= list(filter(None, __tokens))

        if len(__tokens) < 2 or __tokens[0]=="I" or __tokens[0]== "Q":
            return True, -1

        try:
            __nodeIndex = int(__tokens[1])
        except Exception:
            return True, -1
        presence= self.setNodePresenceByIndex(__nodeIndex , True)
        n = self.getNodeByIndex(__nodeIndex)
        if n != None:
            n.setPresenceTimeStamp(round(time.time()))
        else:
            return True, -1

        try:
            if (__tokens[0] == "Ci" or __tokens[0] == "Cr") and len(__tokens) >= 4 and __tokens[2] == "SI":
                sigIndex = int(__tokens[3])
                rawMsg = "_".join(__tokens[4:]) if len(__tokens) >= 5 else ""
                sigVal = str(rawMsg).replace("\"", "").replace(" ", "").strip()[:10]
                sigObj = n.getSignalByIndex(sigIndex)
                if sigObj != None:
                    sigObj.setValue(sigVal)
                varName = self.getVariableByReference(__nodeIndex, "SI", sigIndex)
                if varName != None:
                    previous = n.getVariableValueByName(varName)
                    prevStr = "" if previous is None else str(previous).replace("\"", "").strip()
                    if prevStr != sigVal:
                        n.setVariableValueByName(varName, sigVal)
                        demandUpdate = __nodeIndex
                valid = True
                return valid, demandUpdate

            if __tokens[0] == "Ci" or __tokens[0] == "Cr":

                value = self.getVariableByReference(__nodeIndex, __tokens[2], int(__tokens[3]))
                if value == None:
                    return True, -1
                varName = value
                varObj = n.getVariable(varName)
                value = n.getVariableValueByName(value)
                force = None
                if __tokens[2] == "C" or __tokens[2] == "T":
                    forceRef = self.getVariableByReference(__nodeIndex, __tokens[2], int(__tokens[3]), True)
                    if forceRef != None:
                        force = n.getVariableValueByName(forceRef)
                
                conf = None
                if __tokens[2] == "C":
                    conf = int(__tokens[4])
                elif __tokens[2] == "T":
                    conf = __tokens[4]
                elif __tokens[2] == "S" or __tokens[2] == "R":
                    if varObj != None and varObj.getType().__contains__("int"):
                        conf = int(float(__tokens[4]))
                    else:
                        conf = float(__tokens[4])    

                forceStr = "" if force is None else str(force).replace("\"", "").strip()
                if forceStr.lower() == "null":
                    forceStr = ""

                if __tokens[0] == "Ci":
                    if __tokens[2]== "C":
                        if forceStr != "" and str(conf) == forceStr:
                            valid = True
                        elif forceStr == "" and str(value) == str(conf):
                            valid = True
                    elif __tokens[2] == "T":
                        if forceStr != "" and str(conf) == forceStr:
                            valid = True
                        elif forceStr == "" and str(value) == str(conf):
                            valid = True
                elif __tokens[0] == "Cr":
                    if __tokens[2] == "S" or __tokens[2] == "R":
                        previous = n.getVariableValueByName(varName)
                        if conf == previous:
                            valid = True
                        else:
                            n.setVariableValueByName(varName, conf)
                            valid = False
                            demandUpdate = __nodeIndex
                    elif __tokens[2] == "C" or __tokens[2] == "T":
                        if forceStr != "":
                            valid = (str(conf) == forceStr)
                        else:
                            valid = (str(conf) == str(value))
            elif __tokens[0] == "Cq":
                valid = True
                demandUpdate = __nodeIndex
        except Exception as e:
            logit(f"--processing confirmation-- error message:{e}", 2)

        return valid, demandUpdate

    # 📎 processes delegate poll requests (TL_<nodeIndex>_<varName>) and returns RD_<nodeIndex>_<value> responses
    def _notifyStreamerAsync(self, payload_dict):
        def _send():
            ui_base = os.environ.get("FN_UI_URL", "http://127.0.0.1:10001").rstrip("/")
            url = f"{ui_base}/api/streamer/internal/channel"
            data = json.dumps(payload_dict).encode("utf-8")
            req = urllib.request.Request(
                url,
                data=data,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            try:
                with urllib.request.urlopen(req, timeout=3) as resp:
                    resp.read()
            except Exception as e:
                logit(f"Failed to notify UI/fn-streamer channel state: {e}", 2)
        threading.Thread(target=_send, daemon=True).start()

    def processStreamControls(self):
        for n in self.__nodes:
            if n.getType() != "STREAM":
                continue
            for sc in n.getStreamControls():
                varName = sc.get("varName")
                mode = sc.get("mode", "once")
                ext = sc.get("extension", ".bin")
                key = (n.getNodeIndex(), varName)
                prev = self.__lastStreamStates.get(key, 0)
                raw_val = n.getVariableValueByName(varName)
                try:
                    cur = int(raw_val) if raw_val is not None else 0
                except Exception:
                    cur = 0

                if prev == 0 and cur == 1:
                    logit(f"STREAM node {n.getNodeIndex()} ({n.getTopic()}) opening {varName} [{mode} {ext}]", 0)
                    self._notifyStreamerAsync({
                        "nodeIndex": n.getNodeIndex(),
                        "topic": n.getTopic(),
                        "varName": varName,
                        "state": 1,
                        "mode": mode,
                        "extension": ext,
                    })
                    if mode == "once":
                        n.setVariableValueByName(varName, 0)
                        self.__lastStreamStates[key] = 0
                    else:
                        self.__lastStreamStates[key] = 1
                elif prev == 1 and cur == 0:
                    logit(f"STREAM node {n.getNodeIndex()} ({n.getTopic()}) closing {varName}", 0)
                    self._notifyStreamerAsync({
                        "nodeIndex": n.getNodeIndex(),
                        "topic": n.getTopic(),
                        "varName": varName,
                        "state": 0,
                        "mode": mode,
                        "extension": ext,
                    })
                    self.__lastStreamStates[key] = 0

    def _iterWritingRefs(self, wItem):
        rawRefs = wItem.get("refs")
        if isinstance(rawRefs, list) and len(rawRefs) > 0:
            return [str(r).strip() for r in rawRefs if str(r).strip() != ""]
        refStr = str(wItem.get("ref", "")).strip()
        if refStr.startswith("[") and refStr.endswith("]"):
            inner = refStr[1:-1]
            return [r.strip() for r in inner.split(",") if r.strip() != ""]
        return [refStr] if refStr != "" else []

    def processTelemetry(self, text, topic=None):
        delegateNode = None
        if topic is not None:
            for n in self.__nodes:
                if n.getTopic() == topic and n.getType() == "DELEGATE":
                    delegateNode = n
                    n.setPresence(True)
                    n.setPresenceTimeStamp(round(time.time()))
                    break

        allowedReading = None
        if delegateNode is not None:
            allowedReading = set()
            for rItem in delegateNode.getDelegateReading():
                rText = str(rItem).strip()
                arrMatch = re.match(r"^array\s*\[([^\]]*)\]\s*$", rText)
                if arrMatch:
                    for member in arrMatch.group(1).split(","):
                        mClean = member.strip()
                        if mClean:
                            allowedReading.add(mClean)
                elif rText:
                    allowedReading.add(rText)
            for wItem in delegateNode.getDelegateWriting():
                for wRef in self._iterWritingRefs(wItem):
                    if wRef.startswith("$"):
                        allowedReading.add(wRef)
                        wParts = wRef[1:].split("$", 1)
                        if len(wParts) == 2 and wParts[0].isdigit():
                            tNode = self.getNodeByIndex(int(wParts[0]))
                            fVar = f"${wParts[1]}"
                            if tNode is not None:
                                for sw in tNode.getElementSwitches():
                                    if sw.getForce() == fVar and sw.getValue():
                                        pVar = sw.getValue() if str(sw.getValue()).startswith("$") else f"${sw.getValue()}"
                                        allowedReading.add(f"${wParts[0]}{pVar}")
                                for ls in tNode.getElementLists():
                                    if ls.getForce() == fVar and ls.getState():
                                        pVar = ls.getState() if str(ls.getState()).startswith("$") else f"${ls.getState()}"
                                        allowedReading.add(f"${wParts[0]}{pVar}")
                                for tr in tNode.getElementTriggers():
                                    if tr.getForce() == fVar and tr.getValue():
                                        pVar = tr.getValue() if str(tr.getValue()).startswith("$") else f"${tr.getValue()}"
                                        allowedReading.add(f"${wParts[0]}{pVar}")

        tokens = [t.strip() for t in str(text).split(" ") if t.strip() != ""]
        responses = list()
        for tok in tokens:
            if not tok.startswith("TL_"):
                continue
            parts = tok.split("_", 2)
            if len(parts) < 3:
                continue
            try:
                targetIdx = int(parts[1])
            except Exception:
                continue
            rawVarName = parts[2].strip()
            if rawVarName == "":
                continue
            varName = rawVarName if rawVarName.startswith("$") else f"${rawVarName}"
            if allowedReading is not None:
                expectedRef = f"${targetIdx}{varName}"
                if expectedRef not in allowedReading:
                    logit(f"Delegate node {delegateNode.getNodeIndex()} attempted unauthorized read: {tok}", 2)
                    continue
            targetNode = self.getNodeByIndex(targetIdx)
            val = None
            if targetNode is not None:
                val = targetNode.getVariableValueByName(varName)
            if val is None:
                valStr = "NULL"
            elif isinstance(val, list):
                valStr = "[" + ",".join(str(x).replace("\"", "") for x in val) + "]"
            else:
                valStr = str(val).replace("\"", "")
            responses.append(f"RD_{targetIdx}_{valStr}")

        return " ".join(responses)

    # 📎 processes delegate remote instructions (RI_<nodeIndex>_<varName>_<value>) for variables permitted in <writing>
    def processDelegateWrite(self, text, topic=None):
        delegateNode = None
        if topic is not None:
            for n in self.__nodes:
                if n.getTopic() == topic and n.getType() == "DELEGATE":
                    delegateNode = n
                    n.setPresence(True)
                    n.setPresenceTimeStamp(round(time.time()))
                    break

        tokens = [t.strip() for t in str(text).split(" ") if t.strip() != ""]
        updated = False
        touchedIds = set()

        for tok in tokens:
            if not tok.startswith("RI_"):
                continue
            headerParts = tok.split("_", 2)
            if len(headerParts) < 3:
                continue
            try:
                targetIdx = int(headerParts[1])
            except Exception:
                continue
            rest = headerParts[2]

            matchedVarName = None
            rawVal = None
            expectedType = None

            if delegateNode is not None:
                for wItem in delegateNode.getDelegateWriting():
                    isGroup = (str(wItem.get("type", "")).strip() == "array" and str(wItem.get("ref", "")).strip().startswith("["))
                    for ref in self._iterWritingRefs(wItem):
                        prefix = f"${targetIdx}$"
                        if ref.startswith(prefix):
                            candidateVar = ref[len(prefix):]
                            if rest.startswith(candidateVar + "_") or rest.startswith("$" + candidateVar + "_"):
                                matchedVarName = f"${candidateVar}"
                                prefixLen = len(candidateVar) + 1 if rest.startswith(candidateVar + "_") else len(candidateVar) + 2
                                rawVal = rest[prefixLen:]
                                expectedType = None if isGroup else str(wItem.get("type", "string")).strip()
                                break
                    if matchedVarName is not None:
                        break

            if matchedVarName is None:
                if delegateNode is not None:
                    logit(f"Delegate node {delegateNode.getNodeIndex()} attempted unauthorized or malformed write: {tok}", 2)
                    continue
                subParts = rest.split("_", 1)
                if len(subParts) < 2:
                    continue
                cleanVar = subParts[0].strip().lstrip("$")
                matchedVarName = f"${cleanVar}"
                rawVal = subParts[1]

            targetNode = self.getNodeByIndex(targetIdx)
            if delegateNode is not None and targetNode is not None:
                isReadOnlyTarget = False
                for sen in targetNode.getSensors():
                    if sen.getReadings() == matchedVarName:
                        isReadOnlyTarget = True
                        break
                if not isReadOnlyTarget and hasattr(targetNode, "getSignals"):
                    for sig in targetNode.getSignals():
                        if sig.getReadings() == matchedVarName:
                            isReadOnlyTarget = True
                            break
                if isReadOnlyTarget:
                    logit(f"Delegate node {delegateNode.getNodeIndex()} cannot write to read-only sensor/signal variable {matchedVarName}.", 2)
                    continue

                isElementProg = False
                for sw in targetNode.getElementSwitches():
                    if sw.getValue() == matchedVarName and sw.getForce() != matchedVarName:
                        isElementProg = True
                        break
                if not isElementProg:
                    for tr in targetNode.getElementTriggers():
                        if tr.getValue() == matchedVarName and tr.getForce() != matchedVarName:
                            isElementProg = True
                            break
                if not isElementProg:
                    for ls in targetNode.getElementLists():
                        if ls.getState() == matchedVarName and ls.getForce() != matchedVarName:
                            isElementProg = True
                            break
                if isElementProg:
                    logit(f"Delegate node {delegateNode.getNodeIndex()} cannot write to programmable variable {matchedVarName}; only force variables are writable.", 2)
                    continue

            targetNode = self.getNodeByIndex(targetIdx)
            if targetNode is None:
                continue
            varObj = targetNode.getVariable(matchedVarName)
            if varObj is None:
                continue

            checkType = expectedType if expectedType is not None else varObj.getType()
            try:
                if "int" in checkType or "fun" in checkType:
                    coercedVal = int(rawVal)
                elif "float" in checkType:
                    coercedVal = float(rawVal)
                elif "string" in checkType:
                    sVal = str(rawVal).replace("\"", "")
                    if sVal.lower() == "null":
                        sVal = ""
                    coercedVal = sVal
                else:
                    coercedVal = rawVal
                targetNode.setVariableValueByName(matchedVarName, coercedVal)
                targetNode.markDueNow()
                touchedIds.add(targetIdx)
                updated = True
            except Exception as e:
                logit(f"Delegate write type validation failed for {tok} (expected {checkType}): {e}", 2)

        return updated, touchedIds

    def _isScheduledNode(self, n):
        return n is not None and n.getType() not in ("DELEGATE", "STREAM")

    def markNodeDue(self, nodeIndex):
        n = self.getNodeByIndex(int(nodeIndex))
        if self._isScheduledNode(n):
            n.markDueNow()

    def _nodeReferencesRef(self, n, ref):
        for vc in n.getValueConditions():
            if vc.getFunName() == ref:
                return True
            for st in vc.getConditions():
                if st.getLeftSide() == ref or st.getRightSide() == ref:
                    return True
            for st in vc.getResult():
                if st.getLeftSide() == ref or st.getRightSide() == ref:
                    return True
        for ph in n.getPhases():
            if ph.getFunName() == ref:
                return True
            for st in ph.getStatements():
                if st.getCase() != "wait" and st.getLeftSide() == ref:
                    return True
                if st.getRightSide() == ref:
                    return True
        for c in n.getCounters():
            if ref in (c.getFunName(), c.getEpoh(), c.getTargetVar()):
                return True
        for s in n.getSerials():
            if ref in (s.getFunName(), s.getEpoh()):
                return True
            elems = n.getVariableValueByName(s.getElements())
            if isinstance(elems, list) and ref in elems:
                return True
        for tl in n.getTimeLimits():
            if ref in (tl.getFunction(), tl.getStart(), tl.getEnd()):
                return True
        for sw in n.getElementSwitches():
            if ref in (sw.getValue(), sw.getForce()):
                return True
        for tr in n.getElementTriggers():
            if ref in (tr.getValue(), tr.getForce()):
                return True
        for ls in n.getElementLists():
            if ref in (ls.getState(), ls.getForce()):
                return True
        return False

    def markNodesReferencingGlobal(self, srcNodeIndex, varName):
        cleanVar = varName if str(varName).startswith("$") else f"${varName}"
        ref = f"${int(srcNodeIndex)}{cleanVar}"
        for n in self.__nodes:
            if not self._isScheduledNode(n) or n.getNodeIndex() == int(srcNodeIndex):
                continue
            if self._nodeReferencesRef(n, ref):
                n.markDueNow()

    def getDueNodes(self, now):
        due = list()
        for n in self.__nodes:
            if not self._isScheduledNode(n):
                continue
            if n.isDueNow() or now >= n.getNextRunAt():
                due.append(n)
        return due

    def getNextSchedulerDelay(self, now):
        minDelay = None
        for n in self.__nodes:
            if not self._isScheduledNode(n):
                continue
            if n.isDueNow():
                return 0.005
            d = n.getNextRunAt() - now
            if d < 0.005:
                d = 0.005
            if minDelay is None or d < minDelay:
                minDelay = d
        return minDelay if minDelay is not None else 1.0

    # 📎 lists throught epoh of all scheduled nodes and takes the shorter epoh among them
    def calculateFactoryEpoh(self):
        self.restartEpoh()
        for n in self.getNodes():
            if not self._isScheduledNode(n):
                continue
            if self.__factoryEpoh > n.getNodeEpoh():
                self.__factoryEpoh = n.getNodeEpoh()

    # 📎 returns the shorter epoh from the entire node list
    def getFactoryEpoh(self):
        return self.__factoryEpoh

   # 📎 return messages from the single node
    def getMessagesByIndex(self, index):
        if index in self.__packedMessages:
            packed = self.__packedMessages[index]
            return [packed] if packed != "" else list()
        messages = list()
        for m in self.getMessages():
            mm = str(m).split("_")
            if len(mm) > 1:
                mm = int(mm[1])
                if mm == index:
                    messages.append(m)
        return messages

    # 📎 recursively resolves all downstream BRIDGE and SLAVE node indices under a SHUNT/BRIDGE node
    def getDownstreamNodeIndices(self, node, visited=None):
        if visited == None:
            visited = set()
        nodeIdx = node.getNodeIndex()
        if nodeIdx in visited:
            return visited
        visited.add(nodeIdx)

        directSlaves = node.getMasterOf() or list()
        for slaveIdx in directSlaves:
            if slaveIdx not in visited:
                childNode = self.getNodeByIndex(slaveIdx)
                if childNode != None:
                    self.getDownstreamNodeIndices(childNode, visited)
                else:
                    visited.add(slaveIdx)

        for otherNode in self.getNodes():
            if otherNode.getSlaveOf() == nodeIdx and otherNode.getNodeIndex() not in visited:
                self.getDownstreamNodeIndices(otherNode, visited)

        return visited

    # 📎 return messages from a single SHUNT node (including its downstream BRIDGE and SLAVE nodes)
    def getMessagesForShunt(self, node):
        messages = list()
        targetIndices = self.getDownstreamNodeIndices(node)
        for m in self.getMessages():
            mm = str(m).split("_")
            if len(mm) > 1:
                mm = int(mm[1])
                if mm in targetIndices:
                    messages.append(m)
        return messages

   # 📎 create entire pack of messages that are going to be sent to active clients
    def packMessages(self, executedNodes=None):
        temp = list()
        pubIds = list()
        self.__packedMessages.clear()
        execIds = {n.getNodeIndex() for n in executedNodes} if executedNodes is not None else None

        for n in self.getNodes():

            if n.getType() == "SLAVE" or n.getType() == "DELEGATE" or n.getType() == "STREAM" or (n.getType() == "BRIDGE" and not n.isBridgeSuperior()):
                continue

            ind = n.getNodeIndex()
            if execIds is not None:
                if n.getType() == "MASTER":
                    if ind not in execIds:
                        continue
                else:
                    if not (execIds & self.getDownstreamNodeIndices(n)):
                        continue

            message = ""
            if n.getType() == "MASTER":
                messages = self.getMessagesByIndex(ind)
            else:
                messages = self.getMessagesForShunt(n)
            delim = ""
            for m in messages:
                message = f"{message}{delim}{m}"
                if delim == "":
                    delim = " "
            self.__packedMessages[ind] = message
            temp.append(message)
            pubIds.append(ind)
        self.__messages = temp
        return pubIds

   # 📎 remove all of messages from the list of messages
    def clearMessages(self):
        self.__messages.clear()
        self.__packedMessages.clear()

   # 📎 get all of messages
    def getMessages(self):
        return self.__messages
    
   # 📎 set new message pack to a message list
    def setMessages(self, messages):
        self.__messages = messages

   # 📎 add one message to the message list
    def appendMessage(self, message):
        self.__messages.append(message)

   # 📎 gets all of global variables
    def getGlobalVars(self):
        return self.__globalVars

   # 📎 formats variable line from the script into text that is easy to parse 
    def clean(self, text):
        temp= ""
        lines= text.splitlines()
        for line in lines:  
            if line.strip():
                line = " ".join(line.split())
                if temp != "":
                    temp = temp + "\n" + line
                else:
                    temp = line

        return temp     

   # 📎 parse entire script and create nodes object list
    def buildNodes(self):
        parseNodes(self, self.__nodes, self.__globalVars)

   # 📎 return list of node objects
    def getNodes(self):
        return self.__nodes