'''
*************** Name: AAU
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 26.11.2024.
*************** Location: Kragujevac, Serbia
*************** Description:
                    This is the main part of the project. This file should be executed in order for program to work.
'''

import re
import datetime
import time
import support
from pathlib import Path
import sys, os
from accessories.ks_node import node
from accessories.script_objects import *
from accessories.node_factory import nodeFactory
from accessories.ks_logger import logit
from accessories import monitor_tracker

# 📎 this function is called initially in order to process script and to create all of necessary objects
def buildAll():
    support.factory = None
    support.nodes = None
    support.factory = nodeFactory()
    support.factory.buildNodes()
    support.nodes = support.factory.getNodes()

# 📎 this function is called both initially and on every rerun in order to process messages for scheduled or due nodes
def refresh(targetNodes=None, now=None, emit_telemetry=True):
    nowTs = time.monotonic() if now is None else float(now)
    if targetNodes is None:
        pending = [n for n in support.nodes if n.getType() not in ("DELEGATE", "STREAM")]
    else:
        pending = [n for n in targetNodes if n is not None and n.getType() not in ("DELEGATE", "STREAM")]

    executed = list()
    executedIds = set()
    maxWaves = max(2, len(support.nodes) + 1)
    wave = 0

    while pending and wave < maxWaves:
        wave += 1
        waveNodes = list()
        for n in pending:
            if n.getNodeIndex() not in executedIds:
                waveNodes.append(n)
                executedIds.add(n.getNodeIndex())
        if not waveNodes:
            break

        remoteSnapshots = dict()
        for node in waveNodes:
            for s in node.getSerials():
                v = node.getVariableValueByName(s.getElements())
                if not isinstance(v, list):
                    continue
                for itemRef in v:
                    ind, _ = node.getGlobalPair(itemRef)
                    if ind is not None and itemRef not in remoteSnapshots:
                        remoteSnapshots[itemRef] = node.getVariableValueByName(itemRef)
                    node.setVariableValueByName(itemRef, 0, notify=False)

        for node in waveNodes:
            node.clearDueNow()
            node.processPrograms(now=nowTs)
            executed.append(node)

        for itemRef, oldVal in remoteSnapshots.items():
            ind, _ = waveNodes[0].getGlobalPair(itemRef)
            if ind is not None:
                newVal = waveNodes[0].getVariableValueByName(itemRef)
                if newVal != oldVal and support.factory is not None:
                    support.factory.markNodeDue(ind)

        pending = [
            n for n in support.nodes
            if n.getType() not in ("DELEGATE", "STREAM")
            and n.isDueNow()
            and n.getNodeIndex() not in executedIds
        ]

    for node in executed:
        node.processOutputs()
        candidateNext = nowTs + node.getNodeEpoh()
        if node.getNextRunAt() <= 0.0 or nowTs >= node.getNextRunAt() or candidateNext < node.getNextRunAt():
            node.setNextRunAt(candidateNext)

    if emit_telemetry and support.nodes is not None:
        monitor_tracker.check_element_changes(support.nodes)

    return executed

def writeNode(index, text):
    ind = str(text).index(",")
    text = str(text)[ind+1: str(text).__len__()]
    if text[0]==" ":
        text = text[1:str(text).__len__()]
    if not text.startswith(str(index)):
        return "FORMAT EXEPTION"
    
    text= text.replace("}", "")
    
    file = open(support.scriptFile, "r", encoding="utf-8")
    content = file.read()
    file.close()

    NODES = content.split("}")
    newContent = ""
    for i in range(0, NODES.__len__()):
        if not (NODES[i].__contains__("MASTER")) and not (NODES[i].__contains__("SLAVE")) and not (NODES[i].__contains__("SHUNT")) and not (NODES[i].__contains__("BRIDGE")) and not (NODES[i].__contains__("DELEGATE")) and not (NODES[i].__contains__("STREAM")):
            continue
        und = int(re.search("[0-9]+", NODES[i])[0])
        if und == int(index):
            NODES[i]= text
        if NODES[i].__contains__("}"):
            NODES[i]= NODES[i].replace("}","")
        newContent = f"{newContent}{NODES[i]}"
        newContent = newContent + "}"

    file = open(support.scriptFile, "w", encoding="utf-8")
    file.write(newContent)
    file.close()

    while support.START == True:
        time.sleep(0.1)

    with support.rerunLock:
        support.START = True
        buildAll()
        refresh()
        support.START = False

    return "UPDATED"

# 📎 this function removes serial program by provided name from node with provided index
def removeSerialProgram(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        result = n.removeSerialProgram(name)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function removeSerialProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this function creates serial program out of provided arguments and adds it to
# 📎 the program list of the node with provided index
def addSerialProgram(index, name, listOfSwitches, epoh, lastIndex, functionName = None, switchTime = None):
    try:
        n = support.factory.getNodeByIndex(int(index))
        stVar = switchTime if switchTime != None else "$opop"
        if n.getVariable(stVar) == None:
            n.appendVariableToTheNode(variable("int", stVar, 0))
        s= serial(name, listOfSwitches, epoh, stVar, lastIndex, funName= functionName)
        result= n.addSerialProgram(s)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function addSerialProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this function removes time lim program from provided node index with provided fun variable name
def removeTimeLimProgram(index, funName):
    try:
        n = support.factory.getNodeByIndex(int(index))
        result = n.removeTimeLimit(funName)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function removeTimeLimProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this function creates a new timeLim program. it needs node index, function variable name, start and end time string variables
def addTimeLimProgram(index, funName, start, end):
    try:
        n = support.factory.getNodeByIndex(int(index))
        tl = timeLim(funName, start, end)
        result = n.addTimeLimit(tl)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function addTimeLimProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this function removes counter program by provided name from node with provided index
def removeCounterProgram(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        result = n.removeCounterProgram(name)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function removeCounterProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this function creates a new counter program and adds it to the node with provided index
def addCounterProgram(index, name, direction, epoh, targetVar, tick, functionName = None):
    try:
        n = support.factory.getNodeByIndex(int(index))
        c = counter(name, int(direction), epoh, targetVar, tick, funName=functionName)
        result = n.addCounterProgram(c)
        if result:
            if functionName != None:
                n.addFunctionName(functionName)
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function addCounterProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 this functon needs 2 arguments; index of the node and name of val condtion program
def removeValConditionProgram(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if name in n.getFunctionNames():
            n.removeFunctionNames(name)
        result = n.removeValueCondition(name)
        if result:
            return "UPDATED"
        else:
            raise Exception("Nothing is deleted")
    except Exception as e:
        text= f"Error with deleting val condition program {name} in node with index {index}"
        logit(text, 2)
        return "ERROR"

# 📎 this function adds provided val condition program to the val condition program list of the node with provided index
# 📎 if function name is present, that variable is going to be added to function name variable list of the provided node
def addValConditionProgram(index, valConditionProgram): 
    try:
        n = support.factory.getNodeByIndex(int(index))
        n.addValueCondition(valConditionProgram)
        if valConditionProgram.getFunName() != None:
            n.addFunctionName(valConditionProgram.getFunName())
        return "UPDATED"
    except Exception as e:
        text= f"Error with updating value condition program {valConditionProgram.getName()} in node with index {index}"
        logit(text, 2)
        return "ERROR"

# 📎 removes phase program by its functional variable name ($ff) from node with provided index
def removePhaseProgram(index, funName):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if funName in n.getFunctionNames():
            n.removeFunctionNames(funName)
        result = n.removePhaseProgram(funName)
        if result:
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error in function removePhaseProgram in script.py. Error text: {e}", 2)
        return "ERROR"

# 📎 adds provided phase program to the node with provided index and registers its functional variable
def addPhaseProgram(index, phaseProgram):
    try:
        n = support.factory.getNodeByIndex(int(index))
        result = n.addPhaseProgram(phaseProgram)
        if result:
            if phaseProgram.getFunName() != None:
                n.addFunctionName(phaseProgram.getFunName())
            return "UPDATED"
        else:
            return "ERROR"
    except Exception as e:
        logit(f"Error with updating phase program in node with index {index}: {e}", 2)
        return "ERROR"

# 📎 this function removes variable in node with provided index
# 📎 provided arguments are node index and variable name
def removeVariable(index, varName):
    text= f"There is no variable {varName} in node with index {index}"
    try:
        n = support.factory.getNodeByIndex(int(index))
        result = n.removeVariableByName(varName)

        if not result:
            raise Exception(text)

        support.factory.removeGlobalVariable(index, varName)
        return "UPDATED"
    except Exception as e:
        logit(text, 2)
        return "ERROR"

# 📎 this function creates new variable in node with provided index
# 📎 provided arguments are node index, variable name, boolean that defines whether variable is global or not
# 📎 variable type and variable value
def createVariable(index, varName, globalVar, varType, varValue):
    try:
        n = support.factory.getNodeByIndex(int(index))
        gVar = None
        if globalVar:
            varType = f"global {varType}"
            gVar = globalVariable(varType, varName, varValue, index)
            support.factory.appendToGlobalVariables(gVar)
        var= variable(varType, varName, varValue)
        n = support.factory.getNodeByIndex(int(index))
        n.appendVariableToTheNode(var)
        return "UPDATED"
    except Exception as e:
        text= f"unsuccessfull creation of variable {varName} on node with index {index}"
        logit(text, 2)
        return "ERROR"

# 📎 this function affects only LISTS. when called, it changes selected value from the list
# 📎 then, newly selected value is going to be transmitter to the node
def changeListValue(index, listName, listValue):
    n = support.factory.getNodeByIndex(int(index))
    LIST = n.getListByName(listName) if n != None else None

    if(LIST==None):
        text= f"list with name of {listName} on node with index {index} not existing"
        logit(text, 2)
        return text

    var = LIST.getState()
    val = n.getVariableValueByName(var)

    writeVar(index, var, listValue)
    val1 = n.getVariableValueByName(var)

    if str(listValue) == str(val1):
        return "UPDATED"
    else:
        return "ERROR"

# 📎 this function affects only SENSORS. when called it returns value from memory variable of the named sensor
def getSensorReadings(index, sensorName):
    n = support.factory.getNodeByIndex(int(index))
    sensor = n.getSensorByName(sensorName) if n != None else None
    if sensor == None:
        text= f"sensor with name of {sensorName} on node with index {index} not existing"
        logit(text, 2)
        return text
    readings = sensor.getReadings()
    val = n.getVariableValueByName(readings)

    if(readings==None or readings==""):
        text= f"sensor with name of {sensorName} on node with index {index} not existing"
        logit(text, 2)
        return text

    return val

# 📎 this function affects only TRIGGERS. when called, it changes value of its regular variable
def changeTriggerValue(index, triggerName, triggerValue):
    n = support.factory.getNodeByIndex(int(index))
    trigger = n.getTriggerByName(triggerName) if n != None else None

    if(trigger==None):
        text= f"trigger with name of {triggerName} on node with index {index} not existing"
        logit(text, 2)
        return text

    var = trigger.getValue()
    val = n.getVariableValueByName(var)

    writeVar(index, var, triggerValue)
    val1 = n.getVariableValueByName(var)

    if str(triggerValue) == str(val1):
        return "UPDATED"
    else:
        return "ERROR"

# 📎 this function updates value of variable by providing node index, variable name and the new value
def writeVar(index, varName, varValue):
    n = support.factory.getNodeByIndex(int(index))
    if n == None:
        return "ERROR"
    variable = n.getVariable(varName)
    if variable == None:
        return "ERROR"
    type= variable.getType()
    try:
        if (type.__contains__("string")):
            varValue = str(varValue).replace("\"", "")
            if varValue.lower() == "null":
                varValue = ""
        elif (type.__contains__("int")):
            varValue = int(varValue)
        elif (type.__contains__("float")):
            varValue = float(varValue)
    except Exception as e:
        errorText= f"for node with index {index}, variable name {varName}, provided value {varValue} is not of proper data type"
        logit(errorText, 2)
        return errorText
    n.setVariableValueByName(varName, varValue)
    val = n.getVariableValueByName(varName)
    if variable.getType().__contains__("array"):
        rawCheck = str(varValue).strip()
        if rawCheck.startswith("[") and rawCheck.endswith("]"):
            rawCheck = rawCheck[1:-1].strip()
        if rawCheck == "":
            return "ARRAY UPDATED" if len(val) == 0 else "ARRAY ERROR"
        rangeMatch = re.match(r"^\s*([0-9]+)\s*-\s*([0-9]+)\s*$", rawCheck)
        if rangeMatch:
            expectedLen = int(rangeMatch.group(2)) - int(rangeMatch.group(1)) + 1
            return "ARRAY UPDATED" if len(val) == expectedLen else "ARRAY ERROR"
        tokens = [t.strip().replace("\"", "") for t in rawCheck.split(",") if t.strip() != ""]
        if len(val) != len(tokens):
            return "ARRAY ERROR"
        for i in range(0, len(val)):
            if str(val[i]) != str(tokens[i]):
                return "ARRAY ERROR"
        return "ARRAY UPDATED"
    if str(val) == str(varValue):
        return "UPDATED"
    else:
        return "ERROR"

# 📎 updates epoh on a DELEGATE node
def setDelegateEpoh(index, epoh):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() != "DELEGATE":
            return "ERROR"
        epVal = int(epoh)
        if epVal <= 0:
            return "ERROR"
        n.setDelegateEpoh(epVal)
        return "UPDATED"
    except Exception as e:
        logit(f"Error in setDelegateEpoh on node {index}: {e}", 2)
        return "ERROR"

# 📎 updates optional main_epoch on a scheduled node (MASTER/SHUNT/BRIDGE/SLAVE)
def setMainEpoch(index, epoh):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() in ("DELEGATE", "STREAM"):
            return "ERROR"
        raw = str(epoh).strip()
        if raw == "" or raw.lower() == "null" or raw.lower() == "none":
            n.setMainEpoch(None)
        else:
            epVal = float(raw)
            if epVal <= 0:
                return "ERROR"
            n.setMainEpoch(epVal)
        n.setNextRunAt(0.0)
        n.markDueNow()
        return "UPDATED"
    except Exception as e:
        logit(f"Error in setMainEpoch on node {index}: {e}", 2)
        return "ERROR"

# 📎 adds a variable reference ($<nodeIdx>$<varName>) to a DELEGATE node's <reading>
def addDelegateReading(index, varRef):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() != "DELEGATE":
            return "ERROR"
        varRef = str(varRef).strip()
        m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", varRef)
        if not m:
            return "ERROR"
        targetIdx = int(m.group(1))
        targetVar = f"${m.group(2)}"
        targetNode = support.factory.getNodeByIndex(targetIdx)
        if targetNode == None or targetNode.getVariable(targetVar) == None:
            return "ERROR"
        if n.addDelegateReading(varRef):
            return "UPDATED"
        return "ERROR"
    except Exception as e:
        logit(f"Error in addDelegateReading on node {index}: {e}", 2)
        return "ERROR"

# 📎 removes a variable reference ($<nodeIdx>$<varName>) from a DELEGATE node's <reading>
def removeDelegateReading(index, varRef):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() != "DELEGATE":
            return "ERROR"
        varRef = str(varRef).strip()
        if n.removeDelegateReading(varRef):
            return "UPDATED"
        return "ERROR"
    except Exception as e:
        logit(f"Error in removeDelegateReading on node {index}: {e}", 2)
        return "ERROR"

# 📎 adds a typed variable reference (varType, $<nodeIdx>$<varName>) to a DELEGATE node's <writing>
def addDelegateWriting(index, varType, varRef):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() != "DELEGATE":
            return "ERROR"
        varType = str(varType).strip()
        varRef = str(varRef).strip()
        if varType not in ("int", "float", "string", "array", "fun"):
            return "ERROR"
        if varType == "array" and varRef.startswith("[") and varRef.endswith("]"):
            rawRefs = [r.strip() for r in varRef[1:-1].split(",") if r.strip() != ""]
            if len(rawRefs) == 0:
                return "ERROR"
            for rr in rawRefs:
                m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", rr)
                if not m:
                    return "ERROR"
                tIdx = int(m.group(1))
                tVar = f"${m.group(2)}"
                tNode = support.factory.getNodeByIndex(tIdx)
                if tNode == None or tNode.getVariable(tVar) == None:
                    return "ERROR"
            normRef = "[" + ", ".join(rawRefs) + "]"
            if n.addDelegateWriting(varType, normRef, rawRefs):
                return "UPDATED"
            return "ERROR"
        m = re.match(r"^\$([0-9]+)\$([a-zA-Z0-9_]+)$", varRef)
        if not m:
            return "ERROR"
        targetIdx = int(m.group(1))
        targetVar = f"${m.group(2)}"
        targetNode = support.factory.getNodeByIndex(targetIdx)
        if targetNode == None or targetNode.getVariable(targetVar) == None:
            return "ERROR"
        if n.addDelegateWriting(varType, varRef):
            return "UPDATED"
        return "ERROR"
    except Exception as e:
        logit(f"Error in addDelegateWriting on node {index}: {e}", 2)
        return "ERROR"

# 📎 removes a variable reference ($<nodeIdx>$<varName>) from a DELEGATE node's <writing>
def removeDelegateWriting(index, varRef):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None or n.getType() != "DELEGATE":
            return "ERROR"
        varRef = str(varRef).strip()
        if n.removeDelegateWriting(varRef):
            return "UPDATED"
        return "ERROR"
    except Exception as e:
        logit(f"Error in removeDelegateWriting on node {index}: {e}", 2)
        return "ERROR"

def addSensor(index, name, hwIndex, epoh, readings):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        epVal = None if str(epoh).strip() == "" or str(epoh).strip().upper() == "NULL" else str(epoh).strip()
        sen = sensor(str(name), int(hwIndex), epVal, str(readings).strip())
        return "UPDATED" if n.addSensor(sen) else "ERROR"
    except Exception as e:
        logit(f"Error in addSensor on node {index}: {e}", 2)
        return "ERROR"

def removeSensor(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        return "UPDATED" if n.removeSensorByName(str(name)) else "ERROR"
    except Exception as e:
        logit(f"Error in removeSensor on node {index}: {e}", 2)
        return "ERROR"

def addSignal(index, name, hwIndex, readings):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        sig = signal(str(name), int(hwIndex), str(readings).strip())
        return "UPDATED" if n.addSignal(sig) else "ERROR"
    except Exception as e:
        logit(f"Error in addSignal on node {index}: {e}", 2)
        return "ERROR"

def removeSignal(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        return "UPDATED" if n.removeSignalByName(str(name)) else "ERROR"
    except Exception as e:
        logit(f"Error in removeSignal on node {index}: {e}", 2)
        return "ERROR"

def getSignalReadings(index, signalName):
    n = support.factory.getNodeByIndex(int(index))
    sig = n.getSignalByName(signalName) if n != None else None
    if sig == None:
        text = f"signal with name of {signalName} on node with index {index} not existing"
        logit(text, 2)
        return text
    readings = sig.getReadings()
    val = n.getVariableValueByName(readings)
    if val is None:
        return sig.getValue()
    return val

def addSwitch(index, name, hwIndex, valueVar, forceVar):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        sw = switch(str(name), int(hwIndex), str(valueVar).strip(), str(forceVar).strip())
        return "UPDATED" if n.addElementSwitch(sw) else "ERROR"
    except Exception as e:
        logit(f"Error in addSwitch on node {index}: {e}", 2)
        return "ERROR"

def removeSwitch(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        return "UPDATED" if n.removeSwitchByName(str(name)) else "ERROR"
    except Exception as e:
        logit(f"Error in removeSwitch on node {index}: {e}", 2)
        return "ERROR"

def addTrigger(index, name, hwIndex, valueVar, forceVar):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        tr = trigger(str(name), int(hwIndex), str(valueVar).strip(), str(forceVar).strip())
        return "UPDATED" if n.addElementTrigger(tr) else "ERROR"
    except Exception as e:
        logit(f"Error in addTrigger on node {index}: {e}", 2)
        return "ERROR"

def removeTrigger(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        return "UPDATED" if n.removeTriggerByName(str(name)) else "ERROR"
    except Exception as e:
        logit(f"Error in removeTrigger on node {index}: {e}", 2)
        return "ERROR"

def addList(index, name, hwIndex, listValuesVar, listNamesVar, stateVar, forceVar):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        el = elList(str(name), int(hwIndex), str(listValuesVar).strip(), str(listNamesVar).strip(), str(stateVar).strip(), str(forceVar).strip())
        return "UPDATED" if n.addElementList(el) else "ERROR"
    except Exception as e:
        logit(f"Error in addList on node {index}: {e}", 2)
        return "ERROR"

def removeList(index, name):
    try:
        n = support.factory.getNodeByIndex(int(index))
        if n == None:
            return "ERROR"
        return "UPDATED" if n.removeListByName(str(name)) else "ERROR"
    except Exception as e:
        logit(f"Error in removeList on node {index}: {e}", 2)
        return "ERROR"