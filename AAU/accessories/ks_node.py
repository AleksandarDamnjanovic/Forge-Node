import re
import support
import datetime
import time
import math
from accessories.ks_logger import logit

class node:
    def __init__(self, nodeIndex, nodeName, unitTopic, variables, sensors, elementLists, elementTriggers,  
                elementSwitches, valConditions, serials, funNames, timeLimits, unitType, slaveOf, masterOf: list,
                delegateEpoh = None, delegateReading = None, delegateWriting = None, counters = None, signals = None,
                delegateUsername = "", delegatePassword = "", delegateReadingMeta = None,
                streamUser = "", streamPassword = "", streamControls = None, mainEpoch = None, phases = None,
                delegateUsers = None):
        self.__nodeIdex = nodeIndex
        self.__nodeName = nodeName
        self.__unitTopic = unitTopic
        self.__vars= variables
        self.__sens= sensors
        self.__signals = signals if signals is not None else list()
        self.__elLists = elementLists
        self.__elTrigger = elementTriggers
        self.__elSwitch = elementSwitches
        self.__valConditions = valConditions
        self.__serials = serials
        self.__funNames= funNames
        self.__timeLims = timeLimits
        self.__counters = counters if counters is not None else list()
        self.__phases = phases if phases is not None else list()
        self.__unitType = unitType
        self.__slaveOf = slaveOf
        self.__masterOf = masterOf
        self.__delegateEpoh = delegateEpoh if delegateEpoh is not None else 1
        self.__delegateReading = delegateReading if delegateReading is not None else list()
        self.__delegateReadingMeta = delegateReadingMeta if delegateReadingMeta is not None else dict()
        self.__delegateWriting = delegateWriting if delegateWriting is not None else list()
        self.__delegateUsername = delegateUsername if delegateUsername is not None else ""
        self.__delegatePassword = delegatePassword if delegatePassword is not None else ""
        self.__delegateUsers = list(delegateUsers) if delegateUsers is not None else list()
        self.__streamUser = streamUser if streamUser is not None else ""
        self.__streamPassword = streamPassword if streamPassword is not None else ""
        self.__streamControls = streamControls if streamControls is not None else list()
        try:
            self.__mainEpoch = float(mainEpoch) if (mainEpoch is not None and float(mainEpoch) > 0) else None
        except Exception:
            self.__mainEpoch = None
        self.__nextRunAt = 0.0
        self.__dueNow = True
        self.__presence = False
        self.__presenceTimeStamp = 0
        self.resetEpoh()

   # 📎 return epoh to node main_epoch (when configured) or default 24 hours
    def resetEpoh(self):
        if self.__mainEpoch is not None and self.__mainEpoch > 0:
            self.__nodeEpoh = float(self.__mainEpoch)
        else:
            self.__nodeEpoh = 24 * 60 * 60

   # 📎 returns MQTT topic for the node
    def getTopic(self):
        return self.__unitTopic

   # 📎 sets presence time stamp(time in the moment of execution)
    def setPresenceTimeStamp(self, value):
        self.__presenceTimeStamp = value

   # 📎 gets presence time stamp
    def getPresenceTimeStamp(self):
        return self.__presenceTimeStamp

   # 📎 presence is variable that defines wetheather presence time stamp is going to be taken ********
    def getPresence(self):
        return self.__presence
    
    def setPresence(self, value):
        self.__presence = value
        if value== True:
            self.setPresenceTimeStamp(round(time.time()))
    # ************************************************************************************************
    
    # 📎 getters and setters for the main object variables *******************************************
    def getMasterOf(self):
        return self.__masterOf

    def setMasterOf(self, masterOf: list):
        self.__masterOf = masterOf
    
    def getType(self):
        return self.__unitType
    
    def getSlaveOf(self):
        return self.__slaveOf

    def setSlaveOf(self, slaveOf):
        self.__slaveOf = slaveOf

    def isBridgeSuperior(self):
        return self.__unitType == "BRIDGE" and self.__slaveOf == None

    def getDelegateEpoh(self):
        return self.__delegateEpoh

    def setDelegateEpoh(self, epoh):
        self.__delegateEpoh = int(epoh)

    def getDelegateUsername(self):
        return self.__delegateUsername

    def setDelegateUsername(self, username):
        self.__delegateUsername = "" if username is None else str(username)

    def getDelegatePassword(self):
        return self.__delegatePassword

    def setDelegatePassword(self, password):
        self.__delegatePassword = "" if password is None else str(password)

    def getDelegateUsers(self):
        return self.__delegateUsers

    def setDelegateUsers(self, users):
        self.__delegateUsers = list(users) if users is not None else list()

    def getStreamUser(self):
        return self.__streamUser

    def setStreamUser(self, user):
        self.__streamUser = "" if user is None else str(user)

    def getStreamPassword(self):
        return self.__streamPassword

    def setStreamPassword(self, password):
        self.__streamPassword = "" if password is None else str(password)

    def getStreamControls(self):
        return self.__streamControls

    def setStreamControls(self, controls):
        self.__streamControls = controls if controls is not None else list()

    def getDelegateReading(self):
        return self.__delegateReading

    def setDelegateReading(self, readingList: list):
        self.__delegateReading = readingList

    def getDelegateReadingMeta(self):
        return self.__delegateReadingMeta

    def setDelegateReadingMeta(self, readingMeta: dict):
        self.__delegateReadingMeta = readingMeta if readingMeta is not None else dict()

    def addDelegateReading(self, varRef):
        if varRef not in self.__delegateReading:
            support.lock.acquire()
            self.__delegateReading.append(varRef)
            support.lock.release()
            return True
        return False

    def removeDelegateReading(self, varRef):
        if varRef in self.__delegateReading:
            support.lock.acquire()
            self.__delegateReading.remove(varRef)
            support.lock.release()
            return True
        return False

    def getDelegateWriting(self):
        return self.__delegateWriting

    def setDelegateWriting(self, writingList: list):
        self.__delegateWriting = writingList

    def getDelegateWritingItem(self, varRef):
        for item in self.__delegateWriting:
            if item.get("ref") == varRef:
                return item
        return None

    def addDelegateWriting(self, varType, varRef, refs=None):
        support.lock.acquire()
        try:
            for item in self.__delegateWriting:
                if item.get("ref") == varRef:
                    item["type"] = varType
                    if refs is not None:
                        item["refs"] = list(refs)
                    return True
            entry = {"type": varType, "ref": varRef}
            if refs is not None:
                entry["refs"] = list(refs)
            self.__delegateWriting.append(entry)
            return True
        finally:
            support.lock.release()

    def removeDelegateWriting(self, varRef):
        target = None
        for item in self.__delegateWriting:
            if item.get("ref") == varRef:
                target = item
                break
        if target != None:
            support.lock.acquire()
            self.__delegateWriting.remove(target)
            support.lock.release()
            return True
        return False

    def getNodeEpoh(self):
        return self.__nodeEpoh

    def getMainEpoch(self):
        return self.__mainEpoch

    def setMainEpoch(self, mainEpoch):
        if mainEpoch is None or str(mainEpoch).strip() == "" or str(mainEpoch).strip().lower() == "null":
            self.__mainEpoch = None
            return
        val = float(mainEpoch)
        self.__mainEpoch = val if val > 0 else None

    def getNextRunAt(self):
        return self.__nextRunAt

    def setNextRunAt(self, ts):
        self.__nextRunAt = float(ts)

    def isDueNow(self):
        return self.__dueNow

    def markDueNow(self):
        self.__dueNow = True

    def clearDueNow(self):
        self.__dueNow = False

    def getGlobalVariables(self):
        return self.__globalVariables

    def getNodeName(self):
        return self.__nodeName
    
    def getNodeIndex(self):
        return self.__nodeIdex

    def getVariables(self):
        return self.__vars

    def getVariable(self, varName):
        for i in self.__vars:
            if(i.getName()==varName):
                return i

    def appendVariableToTheNode(self, variable):
        for idx, existing in enumerate(self.__vars):
            if existing.getName() == variable.getName():
                self.__vars[idx] = variable
                return
        self.__vars.append(variable)

    def removeVariableByName(self, varName):
        var = None
        for i in self.__vars:
            if i.getName() == varName:
                var = i
                break
        if var != None:
            support.lock.acquire()
            self.__vars.remove(i)
            support.lock.release()
            return True
        else:
            return False

    def getSensors(self):
        return self.__sens

    def getSensorByName(self, sensorName):
        for i in self.__sens:
            if i.getName() == sensorName:
                return i

    def addSensor(self, sen):
        support.lock.acquire()
        self.__sens.append(sen)
        support.lock.release()
        return True

    def removeSensorByName(self, sensorName):
        target = None
        for i in self.__sens:
            if i.getName() == sensorName:
                target = i
                break
        if target != None:
            support.lock.acquire()
            self.__sens.remove(target)
            support.lock.release()
            return True
        return False

    def getSignals(self):
        return self.__signals

    def getSignalByName(self, signalName):
        for i in self.__signals:
            if i.getName() == signalName:
                return i

    def getSignalByIndex(self, sigIndex):
        for i in self.__signals:
            if i.getIndex() == int(sigIndex):
                return i

    def addSignal(self, sig):
        support.lock.acquire()
        self.__signals.append(sig)
        support.lock.release()
        return True

    def removeSignalByName(self, signalName):
        target = None
        for i in self.__signals:
            if i.getName() == signalName:
                target = i
                break
        if target != None:
            support.lock.acquire()
            self.__signals.remove(target)
            support.lock.release()
            return True
        return False

    def getElementLists(self):
        return self.__elLists

    def getListByName(self, listName):
        for i in self.__elLists:
            if i.getName() == listName:
                return i

    def addElementList(self, el):
        support.lock.acquire()
        self.__elLists.append(el)
        support.lock.release()
        return True

    def removeListByName(self, listName):
        target = None
        for i in self.__elLists:
            if i.getName() == listName:
                target = i
                break
        if target != None:
            support.lock.acquire()
            self.__elLists.remove(target)
            support.lock.release()
            return True
        return False
    
    def getElementTriggers(self):
        return self.__elTrigger

    def getTriggerByName(self, triggerName):
        for i in self.__elTrigger:
            if i.getName()== triggerName:
                return i

    def addElementTrigger(self, tr):
        support.lock.acquire()
        self.__elTrigger.append(tr)
        support.lock.release()
        return True

    def removeTriggerByName(self, triggerName):
        target = None
        for i in self.__elTrigger:
            if i.getName() == triggerName:
                target = i
                break
        if target != None:
            support.lock.acquire()
            self.__elTrigger.remove(target)
            support.lock.release()
            return True
        return False
    
    def getElementSwitches(self):
        return self.__elSwitch

    def getSwitchByName(self, switchName):
        for i in self.__elSwitch:
            if i.getName() == switchName:
                return i

    def addElementSwitch(self, sw):
        support.lock.acquire()
        self.__elSwitch.append(sw)
        support.lock.release()
        return True

    def removeSwitchByName(self, switchName):
        target = None
        for i in self.__elSwitch:
            if i.getName() == switchName:
                target = i
                break
        if target != None:
            support.lock.acquire()
            self.__elSwitch.remove(target)
            support.lock.release()
            return True
        return False
    
    def getValueConditions(self):
        return self.__valConditions

    def addValueCondition(self, vc):
        self.__valConditions.append(vc)

    def removeValueCondition(self, name):
        var = None
        for i in self.__valConditions:
            if i.getName() == name:
                var = i
                break
        if var != None:
            support.lock.acquire()
            self.__valConditions.remove(i)
            support.lock.release()
            return True
        else:
            return False

    def getSerials(self):
        return self.__serials

    def removeSerialProgram(self, name):
        var = None
        for i in self.__serials:
            if i.getName() == name:
                var = i
                break
        if var != None:
            support.lock.acquire()
            self.__serials.remove(i)
            support.lock.release()
            return True
        else:
            return False

    def addSerialProgram(self, s):
        try:
            support.lock.acquire()
            self.__serials.append(s)
            support.lock.release()
            return True
        except Exception as e:
            logit("Problem, appending serial program to node {getNodeIndex()}")
            return False

    def getFunctionNames(self):
        return self.__funNames

    def removeFunctionNames(self, name):
        var = None
        for i in self.__funNames:
            itemName = i.getName() if hasattr(i, "getName") else i
            if itemName == name:
                var = i
                break
        if var != None:
            support.lock.acquire()
            self.__funNames.remove(var)
            support.lock.release()
            return True
        else:
            return False

    def addFunctionName(self, name):
        self.__funNames.append(name)
    
    def getTimeLimits(self):
        return self.__timeLims

    def addTimeLimit(self, tl):
        try:
            support.lock.acquire()
            self.__timeLims.append(tl)
            support.lock.release()
            return True
        except Exception as e:
            logit(f"timeLim program unable to add to the list\r\n\t{e}", 2)
            return False

    def removeTimeLimit(self, funName):
        try:
            p = None
            for i in self.__timeLims:
                if i.getFunction() == funName:
                    p = i
                    break
            if p==None:
                raise Exception(f"there is no {funName} in the list of timeLim programs")
            else:
                support.lock.acquire()
                self.__timeLims.remove(p)
                support.lock.release()
                return True
        except Exception as e:
            logit(f"unable to remove time lim program from the list\r\n\t{e}", 2)
            return False   

    def getCounters(self):
        return self.__counters

    def getPhases(self):
        return self.__phases

    def addPhaseProgram(self, p):
        try:
            support.lock.acquire()
            self.__phases.append(p)
            support.lock.release()
            return True
        except Exception as e:
            logit(f"phase program unable to add to the list\r\n\t{e}", 2)
            return False

    def removePhaseProgram(self, funName):
        try:
            target = None
            for i in self.__phases:
                if i.getFunName() == funName:
                    target = i
                    break
            if target != None:
                support.lock.acquire()
                self.__phases.remove(target)
                support.lock.release()
                return True
            return False
        except Exception as e:
            logit(f"unable to remove phase program from the list\r\n\t{e}", 2)
            return False

    def addCounterProgram(self, c):
        try:
            support.lock.acquire()
            self.__counters.append(c)
            support.lock.release()
            return True
        except Exception as e:
            logit(f"counter program unable to add to the list\r\n\t{e}", 2)
            return False

    def removeCounterProgram(self, name):
        try:
            target = None
            for i in self.__counters:
                if i.getName() == name:
                    target = i
                    break
            if target != None:
                support.lock.acquire()
                self.__counters.remove(target)
                support.lock.release()
                return True
            return False
        except Exception as e:
            logit(f"unable to remove counter program from the list\r\n\t{e}", 2)
            return False
    # **************************************************************************************************

    # 📎 returns global index and variable name for global variable
    def getGlobalPair(self, varName):
        index = None
        name = None

        res = re.findall("\\$[0-9]+\\$", varName)
        if len(res) > 0:
            res = varName.split("$")
            for i in range(0, len(res)):
                if list(res).__contains__(""):
                    res.remove("")
                if list(res).__contains__(" "):
                    res.remove(" ")
            index = int(res[0])
            name = res[1]

        return index, name

    # 📎 gets value of variable by provided variable name
    # 📎 If returns None, it means that variable name doesn't exist
    def getVariableValueByName(self, name):
        ind, nm = self.getGlobalPair(name)
        
        if ind == None:
            for v in self.__vars:
                if v.getName() == name:
                    return v.getValue()
        else:
            targetName = nm if str(nm).startswith("$") else f"${nm}"
            for v in support.factory.getGlobalVars():
                if v.getNodeIndex() == ind and v.getName() == targetName:
                    return v.getValue()
            for n in support.factory.getNodes():
                if n.getNodeIndex() == ind:
                    for v in n.getVariables():
                        if v.getName() == targetName:
                            return v.getValue()
        return None

   # 📎 sets value for variable with the given name
    def setVariableValueByName(self, name, value, notify=True):

        ind, nm = self.getGlobalPair(name)
        prevVal = self.getVariableValueByName(name) if notify else None
        isOwnGlobal = False

        if ind == None:
            for v in self.__vars:
                if v.getName() == name:
                    v.setValue(value)
                    break
            for v in support.factory.getGlobalVars():
                if v.getNodeIndex()== self.getNodeIndex():
                    if v.getName() == name:
                        v.setValue(value)
                        isOwnGlobal = True
                        break
        else:
            name = f"${nm}"
            for v in support.factory.getGlobalVars():
                a = v.getNodeIndex()
                if v.getNodeIndex() == ind and v.getName() == name:
                    v.setValue(value)
                    break
            for n in support.factory.getNodes():
                if n.getNodeIndex() == ind:
                    for v in n.getVariables():
                        if v.getName() == name:
                            v.setValue(value)
                            break

        if notify and support.factory is not None:
            newVal = self.getVariableValueByName(f"${ind}{name}" if ind is not None else name)
            if newVal != prevVal:
                if ind is not None:
                    support.factory.markNodeDue(ind)
                elif isOwnGlobal:
                    support.factory.markNodesReferencingGlobal(self.__nodeIdex, name)

   # 📎 processes messages for switches
    def processSwitches(self):
        for s in self.getElementSwitches():
            val = self.getVariableValueByName(s.getValue())
            rawForce = self.getVariableValueByName(s.getForce())
            force = "" if rawForce is None else str(rawForce).replace("\"", "").strip()
            v = None
            if force != "" and force.lower() != "null":
                v = force
            else:
                v = val
            message = f"I_{self.getNodeIndex()}_C_{s.getIndex()}_{v}"
            support.factory.appendMessage(message)

   # 📎 processes messages for triggers
    def processTriggers(self):
        for s in self.getElementTriggers():
            val = str(self.getVariableValueByName(s.getValue())).replace("\"", "")
            rawForce = self.getVariableValueByName(s.getForce())
            force = "" if rawForce is None else str(rawForce).replace("\"", "").strip()
            v= None
            if force != "" and force.lower() != "null":
                v = force
            else:
                v = val
            message = f"I_{self.getNodeIndex()}_T_{s.getIndex()}_{v}"
            support.factory.appendMessage(message)

   # 📎 processes messages for lists
    def processLists(self):
        for s in self.getElementLists():
            val = self.getVariableValueByName(s.getState())
            rawForce = self.getVariableValueByName(s.getForce())
            force = "" if rawForce is None else str(rawForce).replace("\"", "").strip()
            elements = self.getVariableValueByName(s.getListValues())
            v= None
            try:
                if force != "" and force.lower() != "null":
                    v = int(force)
                else:
                    v = int(val) if val is not None else 0
            except Exception:
                v = val
            if elements is not None and isinstance(v, int) and not isinstance(v, bool) and 0 <= v < len(elements):
                message = f"I_{self.getNodeIndex()}_T_{s.getIndex()}_{v}"
                support.factory.appendMessage(message)

   # 📎 processes messages for sensors
    def processSensors(self):
        for s in self.getSensors():
            if s.getEpoh() != None:
                epVal = self.getVariableValueByName(s.getEpoh())
                if epVal == None:
                    try:
                        epVal = float(s.getEpoh())
                    except Exception:
                        epVal = None
                else:
                    try:
                        epVal = float(epVal)
                    except Exception:
                        epVal = None
                if self.__mainEpoch is None and epVal != None and epVal > 0 and self.__nodeEpoh > epVal:
                    self.__nodeEpoh = epVal
                message = f"I_{self.getNodeIndex()}_S_{s.getIndex()}"
                support.factory.appendMessage(message)

   # 📎 Phase 1: evaluate programs and update variables for this node
    def processPrograms(self, now=None):
        self.resetEpoh()
        if self.__unitType == "DELEGATE" or self.__unitType == "STREAM":
            return

        for tl in self.__timeLims:
            self.setFunNameValue(tl.getFunction(), 1)

        self.processTimeLimits()
        self.processCounters()
        self.processValConditions()
        self.processPhases(now=now)
        self.processSerial()
        self.processCounters()

   # 📎 Phase 2: build MQTT output messages after all nodes' programs have run
    def processOutputs(self):
        if self.__unitType == "DELEGATE" or self.__unitType == "STREAM":
            return

        self.processSwitches()
        self.processTriggers()
        self.processLists()
        self.processSensors()

   # 📎 processes messages for entire node
    def processNode(self):
        self.processPrograms()
        self.processOutputs()

    def isSwitchForceVariable(self, varName):
        ind, nm = self.getGlobalPair(varName)
        if ind == None:
            for sw in self.getElementSwitches():
                if sw.getForce() == varName:
                    return True
        else:
            targetName = nm if str(nm).startswith("$") else f"${nm}"
            for n in support.factory.getNodes():
                if n.getNodeIndex() == ind:
                    for sw in n.getElementSwitches():
                        if sw.getForce() == targetName:
                            return True
        return False

    def processCounters(self):
        nowMs = round(time.time() * 1000)
        for c in self.__counters:
            if c.getFunName() != None:
                if self.getVariableValueByName(c.getFunName()) != 1:
                    continue

            direction = int(c.getDirection())
            epohRef = c.getEpoh()
            if str(epohRef).startswith("$"):
                epohVal = self.getVariableValueByName(epohRef)
            else:
                epohVal = epohRef
            try:
                epohSec = float(epohVal) if epohVal is not None else 0.0
            except Exception:
                epohSec = 0.0
            epohMs = max(0, int(epohSec * 1000))

            targetVar = c.getTargetVar()
            tickVar = c.getTick()
            rawVal = self.getVariableValueByName(targetVar)
            rawTick = self.getVariableValueByName(tickVar)
            try:
                tickVal = int(rawTick) if rawTick is not None else 0
            except Exception:
                tickVal = 0

            isForceVar = self.isSwitchForceVariable(targetVar)
            inTriggerState = False
            if isForceVar:
                valStr = "" if rawVal is None else str(rawVal).replace("\"", "").strip()
                if direction == 1:
                    inTriggerState = (valStr == "1")
                else:
                    inTriggerState = (valStr == "0")
            else:
                try:
                    numVal = int(rawVal) if rawVal is not None and str(rawVal).strip() != "" else 0
                except Exception:
                    numVal = 0
                if direction == 1:
                    inTriggerState = (numVal == 1)
                else:
                    inTriggerState = (numVal == 0)

            if not inTriggerState:
                if tickVal != 0:
                    self.setVariableValueByName(tickVar, 0)
                continue

            if tickVal <= 0 or tickVal > nowMs:
                self.setVariableValueByName(tickVar, nowMs)
                remSec = max(0.005, epohMs / 1000.0) if epohMs > 0 else 0.005
                if self.__nodeEpoh > remSec:
                    self.__nodeEpoh = remSec
            else:
                elapsedMs = nowMs - tickVal
                if elapsedMs >= epohMs:
                    if isForceVar:
                        self.setVariableValueByName(targetVar, "")
                    else:
                        newTargetVal = 0 if direction == 1 else 1
                        self.setVariableValueByName(targetVar, newTargetVal)
                    self.setVariableValueByName(tickVar, 0)
                else:
                    remMs = epohMs - elapsedMs
                    remSec = max(0.005, remMs / 1000.0)
                    if self.__nodeEpoh > remSec:
                        self.__nodeEpoh = remSec

    # 📎 function for processing program for serial swithcing and function change switch that actually checks 
    # 📎 conditions necessary for next switch to be turned on ***********************************************
    def changeSwitch(self, s):
        rawSt = self.getVariableValueByName(s.getSwitchTime())
        try:
            st = int(rawSt) if rawSt is not None else 0
        except Exception:
            st = 0

        epRef = s.getEpoh()
        if str(epRef).startswith("$"):
            epRaw = self.getVariableValueByName(epRef)
        else:
            epRaw = epRef
        try:
            ep = max(1, int(epRaw)) if epRaw is not None else 1
        except Exception:
            ep = 1

        b = round(time.time())
        if st <= 0 or st > b:
            st = b
            self.setVariableValueByName(s.getSwitchTime(), st)

        a = st + ep
        newVal = a - b

        if a > b:
            if self.__nodeEpoh > newVal:
                self.__nodeEpoh = max(1, newVal)

        if b >= a:
            self.setVariableValueByName(s.getSwitchTime(), b)
            if self.__nodeEpoh > ep:
                self.__nodeEpoh = ep
            elementsList = self.getVariableValueByName(s.getElements())
            if not isinstance(elementsList, list) or len(elementsList) == 0:
                return
            rawIdx = self.getVariableValueByName(s.getLastIndex())
            try:
                i = int(rawIdx) if rawIdx is not None else 0
            except Exception:
                i = 0
            l = len(elementsList)
            if i < 0 or i >= l - 1:
                self.setVariableValueByName(s.getLastIndex(), 0)
            else:
                self.setVariableValueByName(s.getLastIndex(), i + 1)

        elementsList = self.getVariableValueByName(s.getElements())
        if not isinstance(elementsList, list) or len(elementsList) == 0:
            return
        rawInd = self.getVariableValueByName(s.getLastIndex())
        try:
            ind = int(rawInd) if rawInd is not None else 0
        except Exception:
            ind = 0
        if ind < 0 or ind >= len(elementsList):
            ind = 0
            self.setVariableValueByName(s.getLastIndex(), 0)
        working = elementsList[ind]

        self.setVariableValueByName(working, 1)
    
    def processSerial(self):
        t = round(time.time())
        for s in self.__serials:
            funName = s.getFunName()
            if funName != None and self.getVariableValueByName(funName) != 1:
                if self.getVariableValueByName(s.getSwitchTime()) != 0:
                    self.setVariableValueByName(s.getSwitchTime(), 0)
                continue
            rawSt = self.getVariableValueByName(s.getSwitchTime())
            try:
                stVal = int(rawSt) if rawSt is not None else 0
            except Exception:
                stVal = 0
            if stVal <= 0 or stVal > t:
                self.setVariableValueByName(s.getSwitchTime(), t)
            self.changeSwitch(s)
    # **********************************************************************************************************

    # 📎 three function that deal with val condition program
    # 📎 first is getting values from provided variables, second is actually processing the program and third
    # 📎 is setting a new value for fun variable ***************************************************************
    def parseValueFromStatement(self, value, type):
        val = None
        if type == "var" or str(value).startswith("$"):
            val = self.getVariableValueByName(value)
        else:
            rawStr = str(value).strip()
            if len(rawStr) >= 2 and rawStr.startswith('"') and rawStr.endswith('"'):
                return rawStr[1:-1]
            testFloat = re.findall("^-?[0-9]+\\.[0-9]+$", rawStr)
            testInt = re.findall("^-?[0-9]+$", rawStr)
            if len(testFloat)>0:
                val = float(testFloat[0])
            elif len(testInt)>0:
                val = int(testInt[0])
            else:
                val = rawStr.replace("\"", "")
        return val

    def processPhases(self, now=None):
        nowTs = time.monotonic() if now is None else float(now)
        for ph in self.getPhases():
            funName = ph.getFunName()
            if funName is None or funName == "":
                continue
            funVal = self.getVariableValueByName(funName)
            try:
                isActive = (int(funVal) == 1)
            except Exception:
                isActive = (funVal == 1)
            if not isActive:
                ph.resetExecution()
                continue

            stmts = ph.getStatements()
            idx = ph.getStepIndex()
            while idx < len(stmts):
                st = stmts[idx]
                if st.getCase() == "wait":
                    waitUntil = ph.getWaitUntil()
                    if waitUntil is None:
                        rawDur = self.parseValueFromStatement(st.getRightSide(), st.getRightType())
                        try:
                            durSec = float(rawDur) if rawDur is not None else 0.0
                        except Exception:
                            durSec = 0.0
                        if durSec > 0.0:
                            ph.setWaitUntil(nowTs + durSec)
                            rem = max(0.005, durSec)
                            if self.__nodeEpoh > rem:
                                self.__nodeEpoh = rem
                            break
                        idx += 1
                        ph.setStepIndex(idx)
                        continue
                    if nowTs < waitUntil:
                        rem = max(0.005, waitUntil - nowTs)
                        if self.__nodeEpoh > rem:
                            self.__nodeEpoh = rem
                        break
                    ph.setWaitUntil(None)
                    idx += 1
                    ph.setStepIndex(idx)
                    continue

                right = self.parseValueFromStatement(st.getRightSide(), st.getRightType())
                if st.getCase() == "=" or st.getCase() == "==":
                    self.setVariableValueByName(st.getLeftSide(), right)
                else:
                    logit(f"Syntax error in phase {funName}: expected '=' operator", 2)
                idx += 1
                ph.setStepIndex(idx)

            if ph.getStepIndex() >= len(stmts) and ph.getWaitUntil() is None:
                ph.resetExecution()
                self.setVariableValueByName(funName, 0)

    def processValConditions(self):
        
        for v in self.getValueConditions():
            condition = True

            if v.getFunName() != None:
                if self.getVariableValueByName(v.getFunName()) != 1:
                    continue
            
            for s in v.getConditions():
                left = self.parseValueFromStatement(s.getLeftSide(), s.getLeftType())
                right = self.parseValueFromStatement(s.getRightSide(), s.getRightType())

                if s.getCase() == "=" or s.getCase()== "==":
                    if left != right:
                        condition = False
                        break
                elif s.getCase() == "!=":
                    if left == right:
                        condition = False
                        break
                elif s.getCase() == ">":
                    if left is None or right is None or left <= right:
                        condition = False
                        break
                elif s.getCase() == "<":
                    if left is None or right is None or left >= right:
                        condition = False
                        break
                elif s.getCase() == ">=":
                    if left is None or right is None or left < right:
                        condition = False
                        break
                elif s.getCase() == "<=":
                    if left is None or right is None or left > right:
                        condition = False
                        break

            if condition == False:
                continue
            else:
                for r in v.getResult():
                    right = self.parseValueFromStatement(r.getRightSide(), r.getRightType())
                    if r.getCase() == "=" or r.getCase()== "==":
                        self.setVariableValueByName(r.getLeftSide(), right)
                    else:
                        print(f"Sintax error function {v.getName()}")

    def setFunNameValue(self, funName, newValue):
        self.setVariableValueByName(funName, newValue)
    # **************************************************************************************************************

    # 📎 two functions that deal with time limit programs. process time limits checks conditions in every time limit 
    # 📎 program, and function time test processes actual time limitation ******************************************
    def testTime(self, timeLimFun):
        s= timeLimFun.getStart()
        s= self.getVariableValueByName(s)
        e= timeLimFun.getEnd()
        e= self.getVariableValueByName(e)
        
        s= str(s).replace("\"", "")
        e= str(e).replace("\"", "")
        s = s.split(":")
        e = e.split(":") 
        
        s_hour= int(s[0])
        s_min = int(s[1]) 
        e_hour= int(e[0])
        e_min = int(e[1])

        start = datetime.datetime(2000, 1, 1, hour=s_hour, minute= s_min)
        end = datetime.datetime(2000, 1, 1, hour=e_hour, minute= e_min)
        st= start.hour *60*60 + start.minute *60
        en= end.hour *60*60 + end.minute *60
        n= datetime.datetime.now()
        nowTime= n.hour *60*60 + n.minute *60 + n.second
        condition= False
        epoh= 0
        if st<=en:
            if nowTime == en:
                epoh = 24*60*60 - nowTime + st
            elif nowTime>=st and nowTime < en:
                condition = True
                epoh = en - nowTime
            else:
                if nowTime < st:
                    epoh = st - nowTime
                if nowTime > en:
                    epoh = 24*60*60 - nowTime + st
        else:
            if nowTime == st:
                condition = True
                epoh = 24*60*60 - nowTime + en
            elif nowTime > st or nowTime < en:
                condition = True
                if nowTime > st:
                    epoh = 24*60*60 - nowTime + en
                if nowTime < en:
                    epoh = en - nowTime
            else:
                epoh= st - nowTime

        if epoh < self.__nodeEpoh:
            self.__nodeEpoh = epoh

        return condition

    def processTimeLimits(self):
        for tl in self.__timeLims:
            if(self.testTime(tl)==False):
                self.setFunNameValue(tl.getFunction(), 0)
# ******************************************************************************************************************