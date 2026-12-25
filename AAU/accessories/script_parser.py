'''
*************** Name: AAU
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 25.05.2026.
*************** Location: Kragujevac, Serbia
*************** Description:
                    Holds code necassery for parsing kst script into programing objects.
'''

from accessories.ks_node import node
import re
from pathlib import Path
import sys, os
import support
from accessories.script_objects import *
from accessories.ks_logger import logit

def parseNodes(factory, __nodes, __globalVars):
    p = Path(support.scriptFile)
    file = None
    
    if p.exists():
        file = open(support.scriptFile, "r", encoding="utf-8")
        logit("Processing script", 0)
    else:
        logit("There is no existing kst script. Can't process with parsing!!!", 1)
        logit("AAU terminated!!!", 1)
        quit()
    
    content= file.read()
    file.close()
    x= content.split("}")

    __nodes.clear()
    __globalVars.clear()

    for unit in x:

        try:
            if not (unit.__contains__("MASTER")) and not (unit.__contains__("SLAVE")) and not (unit.__contains__("SHUNT")) and not (unit.__contains__("BRIDGE")) and not (unit.__contains__("DELEGATE")) and not (unit.__contains__("STREAM")):
                continue 
            brace_idx = unit.index("{")
            header_part = unit[:brace_idx].strip()
            header_match = re.match(
                r'^\s*([0-9]+)\s*\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*,\s*\[\s*(MASTER|SLAVE|SHUNT|BRIDGE|DELEGATE|STREAM)\s*\]\s*\)\s*$',
                header_part
            )
            if not header_match:
                raise Exception(f"Malformed node header: {header_part}")
            unitIndex = int(header_match.group(1))
            unitName = header_match.group(2)
            unitTopic = header_match.group(3)
            unitType = header_match.group(4)
            if not unitName.strip() or "{" in unitName or "}" in unitName or "\n" in unitName or "\r" in unitName:
                raise Exception(f"Invalid human-readable name in node {unitIndex}")
            if not re.match(r'^[A-Za-z0-9_-]+$', unitTopic):
                raise Exception(f"Invalid topic '{unitTopic}' in node {unitIndex}")
            slaveOf = None
            masterOf = list()
            delegateEpoh = 1
            delegateReading = list()
            delegateReadingMeta = dict()
            delegateWriting = list()
            delegateUsername = ""
            delegatePassword = ""
            delegateUsers = list()
            delegateSyncGroups = dict()
            streamUser = ""
            streamPassword = ""
            streamControls = list()
            mainEpoch = None

            if unitType == "SHUNT" or unitType == "BRIDGE" or unitType == "SLAVE" or unitType == "DELEGATE" or unitType == "STREAM" or str(unit).__contains__("<meta>"):
                if str(unit).__contains__("<meta>") and str(unit).__contains__("</meta>"):
                    b = str(unit).index("<meta>")
                    e = str(unit).index("</meta>")
                    meta = unit[b+6:e]
                    mm = meta.split("\n")
                    for m in mm:
                        m = m.strip()
                        if m != "":
                            if m.startswith("master"):
                                if "null" in m.lower():
                                    slaveOf = None
                                else:
                                    text = re.findall("[0-9]+", m)
                                    if len(text) > 0:
                                        slaveOf = int(text[0])
                            elif m.startswith("slaves"):
                                text = re.findall("[0-9]+", m)
                                for t in text:
                                    val = int(t)
                                    if val not in masterOf:
                                        masterOf.append(val)
                            elif m.startswith("epoh"):
                                text = re.findall("[0-9]+", m)
                                if len(text) > 0:
                                    delegateEpoh = int(text[0])
                            elif m.startswith("main_epoch") and "=" in m:
                                rawMainEp = m.split("=", 1)[1].strip()
                                if "null" in rawMainEp.lower():
                                    mainEpoch = None
                                else:
                                    nums = re.findall(r"[0-9]+(?:\.[0-9]+)?", rawMainEp)
                                    if len(nums) > 0:
                                        parsedMainEp = float(nums[0])
                                        if parsedMainEp > 0:
                                            mainEpoch = parsedMainEp
                            elif m.startswith("username") and "=" in m:
                                val = m.split("=", 1)[1].strip()
                                if len(val) >= 2 and val.startswith('"') and val.endswith('"'):
                                    val = val[1:-1]
                                delegateUsername = val
                            elif m.startswith("password") and "=" in m:
                                val = m.split("=", 1)[1].strip()
                                if len(val) >= 2 and val.startswith('"') and val.endswith('"'):
                                    val = val[1:-1]
                                delegatePassword = val
                                streamPassword = val
                            elif unitType == "DELEGATE" and m.startswith("user") and "=" not in m:
                                usrM = re.match(r'^user\s+"([^"]+)"\s+"([^"]*)"\s*$', m)
                                if usrM:
                                    delegateUsers.append((usrM.group(1).strip(), usrM.group(2).strip()))
                            elif m.startswith("user") and "=" in m:
                                val = m.split("=", 1)[1].strip()
                                if len(val) >= 2 and val.startswith('"') and val.endswith('"'):
                                    val = val[1:-1]
                                streamUser = val
                            elif unitType == "DELEGATE" and m.startswith("array"):
                                sgMatch = re.match(r'^array\s+(\$[A-Za-z0-9_]+)\s*=\s*\[([^\]]*)\](?:\s+"([^"]*)")?\s*$', m)
                                if sgMatch:
                                    sgName = sgMatch.group(1).strip()
                                    sgRefs = [r.strip() for r in sgMatch.group(2).split(",") if r.strip() != ""]
                                    delegateSyncGroups[sgName] = sgRefs
                            elif unitType == "STREAM" and m.startswith("$"):
                                parts = m.split()
                                if len(parts) >= 2:
                                    cVar = parts[0].strip()
                                    rawMode = parts[1].strip().lower()
                                    cMode = "continuous" if rawMode.startswith("continu") else "once"
                                    cExt = parts[2].strip() if len(parts) >= 3 else ".bin"
                                    streamControls.append({"varName": cVar, "mode": cMode, "extension": cExt})

        except Exception as e:
            logit("Script parsing error!!! Headers or meta, not formed properly!!!", 1)
            logit("AAU terminated!!!", 1)
            quit()

        if unitType == "STREAM":
            streamVars = list()
            for sc in streamControls:
                v = variable("int", sc["varName"], 0)
                streamVars.append(v)
                __globalVars.append(globalVariable("global int", sc["varName"], 0, unitIndex))
            __nodes.append(node(unitIndex, unitName, unitTopic, streamVars, list(), list(), list(),
                                list(), list(), list(), list(), list(), unitType, slaveOf, masterOf,
                                1, list(), list(), list(), list(),
                                "", "", dict(), streamUser, streamPassword, streamControls))
            continue

        if unitType == "DELEGATE":
            try:
                def extract_unit_label(raw_line):
                    quoted = re.findall(r'"([^"]*)"', raw_line)
                    stripped = re.sub(r'"[^"]*"', '', raw_line).strip()
                    u = ""
                    lbl = ""
                    if len(quoted) >= 2:
                        u = quoted[0]
                        lbl = quoted[1]
                    elif len(quoted) == 1:
                        lbl = quoted[0]
                    return stripped, u, lbl

                if str(unit).__contains__("<reading>") and str(unit).__contains__("</reading>"):
                    b = str(unit).index("<reading>")
                    e = str(unit).index("</reading>")
                    rawReading = unit[b+9:e]
                    for line in rawReading.splitlines():
                        line = line.strip()
                        if line != "":
                            stripped, u, lbl = extract_unit_label(line)
                            cleanRead = " ".join(stripped.split())
                            arrReadMatch = re.match(r"^array\s*\[([^\]]*)\]\s*$", cleanRead)
                            if arrReadMatch:
                                refs = [r.strip() for r in arrReadMatch.group(1).split(",") if r.strip() != ""]
                                if len(refs) > 0:
                                    normReadRef = "array [" + ", ".join(refs) + "]"
                                    delegateReading.append(normReadRef)
                                    if u or lbl:
                                        delegateReadingMeta[normReadRef] = {"unit": u, "label": lbl}
                                continue
                            toks = [t.strip() for t in stripped.split() if t.strip() != ""]
                            if len(toks) == 1:
                                ref = toks[0]
                                delegateReading.append(ref)
                                if u or lbl:
                                    delegateReadingMeta[ref] = {"unit": u, "label": lbl}
                            else:
                                for tok in toks:
                                    delegateReading.append(tok)
                else:
                    raise Exception("Missing <reading> section in DELEGATE node")

                def expand_sync_refs(raw_refs):
                    expanded = list()
                    for rr in raw_refs:
                        tok = str(rr).strip()
                        if not tok:
                            continue
                        if tok in delegateSyncGroups:
                            for mref in delegateSyncGroups[tok]:
                                if mref not in expanded:
                                    expanded.append(mref)
                        else:
                            if tok not in expanded:
                                expanded.append(tok)
                    return expanded

                if str(unit).__contains__("<writing>") and str(unit).__contains__("</writing>"):
                    b = str(unit).index("<writing>")
                    e = str(unit).index("</writing>")
                    rawWriting = unit[b+9:e]
                    for line in rawWriting.splitlines():
                        line = line.strip()
                        if line != "":
                            stripped, u, lbl = extract_unit_label(line)
                            clean = " ".join(stripped.split())
                            arrMatch = re.match(r"^array\s*\[([^\]]*)\]\s*$", clean)
                            if arrMatch:
                                refs = [r.strip() for r in arrMatch.group(1).split(",") if r.strip() != ""]
                                expanded = expand_sync_refs(refs)
                                if len(expanded) > 0:
                                    normRef = "[" + ", ".join(expanded) + "]"
                                    delegateWriting.append({"type": "array", "ref": normRef, "refs": expanded, "unit": u, "label": lbl})
                                continue
                            parts = clean.split(" ") if clean else []
                            if len(parts) >= 2:
                                wType = parts[0].strip()
                                wRef = parts[1].strip()
                                if wRef in delegateSyncGroups:
                                    expanded = expand_sync_refs([wRef])
                                    if len(expanded) > 0:
                                        normRef = "[" + ", ".join(expanded) + "]"
                                        delegateWriting.append({"type": "array", "ref": normRef, "refs": expanded, "unit": u, "label": lbl})
                                else:
                                    delegateWriting.append({"type": wType, "ref": wRef, "unit": u, "label": lbl})
                            elif len(parts) == 1 and parts[0].startswith("$"):
                                wRef = parts[0].strip()
                                if wRef in delegateSyncGroups:
                                    expanded = expand_sync_refs([wRef])
                                    if len(expanded) > 0:
                                        normRef = "[" + ", ".join(expanded) + "]"
                                        delegateWriting.append({"type": "array", "ref": normRef, "refs": expanded, "unit": u, "label": lbl})
                                else:
                                    delegateWriting.append({"type": "string", "ref": wRef, "unit": u, "label": lbl})
                else:
                    raise Exception("Missing <writing> section in DELEGATE node")
            except Exception as e:
                logit(f"Script parsing error!!! Delegate <reading> or <writing> not formed properly in node {unitIndex}!!!", 1)
                logit("AAU terminated!!!", 1)
                quit()

            __nodes.append(node(unitIndex, unitName, unitTopic, list(), list(), list(), list(),
                                list(), list(), list(), list(), list(), unitType, slaveOf, masterOf,
                                delegateEpoh, delegateReading, delegateWriting, list(), list(),
                                delegateUsername, delegatePassword, delegateReadingMeta,
                                delegateUsers=delegateUsers))
            continue

        try:
            b = str(unit).index("<variables>")
            e = str(unit).index("</variables>")
            variables = unit[b+11:e]
            variables = factory.clean(variables)
            b = str(unit).index("<sensors>")
            e = str(unit).index("</sensors>")
            sensors = unit[b+10:e]
            sensors = factory.clean(sensors)
            b = str(unit).index("<elements>")
            e = str(unit).index("</elements>")
            elements = unit[b+11:e]
            elements = factory.clean(elements)
            b = str(unit).index("<programs>")
            e = str(unit).index("</programs>")
            prog = unit[b+11:e]
            prog = factory.clean(prog)
        except Exception as e:
            logit(f"Script parsing error!!! Variables, sensors, elements or programs not splited properly in node {unitIndex}!!!", 1)
            logit("AAU terminated!!!", 1)
            quit()

        vars= list()
        sens= list()
        signals = list()
        elLists = list()
        elTrigger = list()
        elSwitch = list()
        valConditions = list()
        phases = list()
        serials = list()
        funNames= list()
        timeLims = list()
        counters = list()

        for var in variables.splitlines():

            try:
                type, name, value= parseVariables(var)
                var_= variable(type, name, value)
                if type.__contains__("global"):
                    gvar= globalVariable(type, name, value, unitIndex)
                    __globalVars.append(gvar)
                vars.append(var_)
            except Exception as e:
                logit(f"Variable parsing error in node {unitIndex}!!!", 1)
                logit("AAU terminated!!!", 1)
                quit()

        for sen in sensors.splitlines():

            try:
                if sen.startswith("signal"):
                    signals.append(parseSignal(sen))
                else:
                    sens.append(parseSensor(sen))
            except Exception as e:
                logit(f"Sensor/Signal parsing error in node {unitIndex}!!!", 1)
                logit("AAU terminated!!!", 1)
                quit()
        
        for el in elements.splitlines():

            try:
                if el.startswith("list"):
                    elLists.append(parseElList(el))
                elif el.startswith("trigger"):
                    elTrigger.append(parseTriggerOrSwitch(el, type = 0))
                elif el.startswith("switch"):
                    elSwitch.append(parseTriggerOrSwitch(el, type = 1))
            except Exception as e:
                logit(f"List, trigger or switch parsing error in node {unitIndex}!!!", 1)
                logit("AAU terminated!!!", 1)
                quit()
        
        try:
            l1 = prog.split(";")
            temp= list()
            for l in l1:
                if l.startswith("\n"):
                    temp.append(l[1:len(l)])
                elif l=="":
                    pass
                else:
                    temp.append(l) 
            l1= temp
            for p in l1:
                pStrip = p.strip()
                if p.__contains__("valCondition("):
                    a = parseValCondition(p)
                    if a.getFunName() != None:
                        funNames.append(a.getFunName())
                    valConditions.append(a)
                elif re.search(r'(?:^|[=\s])phase\s*\(', pStrip):
                    a = parsePhase(p)
                    if a.getFunName() != None:
                        funNames.append(a.getFunName())
                    phases.append(a)
                elif p.__contains__("serial("):
                    a = parseSerial(p, vars)
                    if a.getFunName() != None:
                        funNames.append(a.getFunName())
                    serials.append(a)
                elif p.__contains__("counter("):
                    a = parseCounter(p)
                    if a.getFunName() != None:
                        funNames.append(a.getFunName())
                    counters.append(a)
                elif p.__contains__("timeLim("):
                    timeLims.append(parseTimeLims(p))
        except Exception as e:
            logit(f"Program parsing error in node {unitIndex}!!!", 1)
            logit("AAU terminated!!!", 1)
            quit()

        __nodes.append(node(unitIndex, unitName, unitTopic, vars, sens, elLists, elTrigger,
                                 elSwitch, valConditions, serials, funNames, timeLims, unitType, slaveOf, masterOf,
                                 None, None, None, counters, signals, mainEpoch=mainEpoch, phases=phases))

def parseVariables(line):
    varType= None
    varName= None
    varVal= None
    rawLine = line
    line = line.replace("=", " ")
    tokens = [t for t in line.split(" ") if t != ""]

    varType= tokens[0]
    offset = 0

    if str(varType).__contains__("global"):
        offset = 1
        varType = f"{tokens[0]} {tokens[1]}"

    varName= tokens[1 + offset]

    if varType != "array" and varType!= "global array":
        if varType == "string" or varType == "global string":
            qMatch = re.search(r"\"([^\"]*)\"", rawLine)
            if qMatch != None:
                varVal = qMatch.group(1)
            else:
                varVal = tokens[2 + offset] if len(tokens) > (2 + offset) else ""
        else:
            varVal= tokens[2 + offset] if len(tokens) > (2 + offset) else ""
    else:
        ind1 = rawLine.index("[")
        ind2 = rawLine.index("]")
        varVal = rawLine[ind1:ind2+1]

    if varType=="string" or varType=="global string":
        if varVal.__contains__("\""):
            varVal= varVal.replace("\"","")
        if varVal.lower() == "null":
            varVal = ""
    
    return varType, varName, varVal 

def parseSensor(text):
    name = re.search(r"\"[^\"]+\"", text)[0]
    name= name.replace("\"","")
    idx1 = str(text).index(",")
    idx2 = str(text).index(",", idx1+1)
    index= text[idx1:idx2]
    for i in range(0, len(index)):
        index = index.replace(",","")
        index = index.replace(" ", "")
        if not index.__contains__(" ") and not index.__contains__(","):
            break
    index= int(index)
    idx1= idx2 + 1
    idx2 = str(text).index(",", idx1)
    epoh= text[idx1:idx2]
    for i in range(0, len(epoh)):
        epoh = epoh.replace(",","")
        epoh = epoh.replace(" ", "")
        if not epoh.__contains__(" ") and not epoh.__contains__(","):
            break
    idx1= idx2 + 1
    idx2 = str(text).index(")", idx1)
    result= text[idx1:idx2]
    for i in range(0, len(result)):
        result = result.replace(",","")
        result = result.replace(" ", "")
        result = result.replace(" ", "")
        if not result.__contains__(" ") and not result.__contains__(",") and not result.__contains__(")"):
            break
        
    return sensor(name, index, epoh, result)  

def parseSignal(text):
    name = re.search(r"\"[^\"]+\"", text)[0].replace("\"", "")
    idx1 = str(text).index(",")
    idx2 = str(text).index(",", idx1 + 1)
    index = int(text[idx1 + 1:idx2].replace(",", "").replace(" ", "").strip())
    idx3 = str(text).index(")", idx2 + 1)
    result = text[idx2 + 1:idx3].replace(",", "").replace(" ", "").strip()
    return signal(name, index, result)

def parseElList(text):
    if not str(text).startswith("list"):
        return
    idx1 = str(text).index("\"") + 1
    idx2 = str(text).index("\"", idx1)
    name= text[idx1:idx2]   
    idx1 = str(text).index("," , idx2 + 1)
    idx2 = str(text).index(",", idx1 + 1)
    index= text[idx1:idx2]
    for i in range(0, len(index)):
        index = index.replace(",","")
        index = index.replace(" ", "")
        if not index.__contains__(" ") and not index.__contains__(","):
            break
    index = int(index)
    text = text[idx1 :len(text)]
     
    variables = re.findall("\\$[a-zA-Z0-9\\_\\$]+", text)
    listValues = variables[0]
    listNames = variables[1]
    state = variables[2]
    force = variables[3]

    return elList(name, index, listValues, listNames, state, force)    

def parseTriggerOrSwitch(text, type= 0):
    ln= str(text).__len__()
    start = str(text).find("\"")
    end = str(text).find("\"", start + 1, ln)
    name = str(text)[start+1:end]
    start = str(text).find(",", end + 1, ln)
    end = str(text).find(",", start + 1, ln)
    index = str(text)[start+1:end]
    index = str(index).replace(" ", "")
    index = int(index)
    variables = re.findall("\\$[a-zA-Z0-9\\_\\$]+", text)
    value = variables[0]
    force = variables[1]

    if type==0:
        return trigger(name, index, value, force)
    else:
        return switch(name, index, value, force) 

def parseValCondition(text):    
    fn = re.search( "=[\\s]*valCondition", text)
    
    if fn != None:
        fn= True    
    funName= None
    
    if fn==True:
        funName = re.search( "\\$[a-zA-Z0-9\\_]+", text)
        if funName != None:
            funName = funName[0]    
    
    index= text.index("valCondition(") + 13 
    text = text[index:len(text)]
    
    if text.startswith("\n"):
        text = text[1:len(text)]
    
    if text.endswith("\n"):
        text = text[0: len(text) - 1]
    
    ind1 = text.index("\"")
    ind2 = text.index("\"", ind1 + 1)
    name = text[ind1 + 1: ind2]
    text = text[ind2: len(text)]
    ind1 = text.index(",")
    ind2 = text.index(",", ind1 + 1)
    parsing = text[ind1: ind2]
    parsing = parsing.splitlines()
    conditions = list()
    parseStatements(parsing, conditions)
    ind1 = ind2 + 1
    ind2 = len(text)
    parsing = text[ind1: ind2]
    parsing = parsing.splitlines()
    results = list()
    parseStatements(parsing, results)
    
    return valCondition(name, conditions, results , funName)

def parsePhase(text):
    fnMatch = re.search(r'(\$[a-zA-Z0-9_]+)\s*=\s*phase\s*\(', text)
    if fnMatch is None:
        raise Exception("phase program requires functional variable syntax: $funVar = phase(...)")
    funName = fnMatch.group(1)
    openIdx = text.index("phase(", fnMatch.start()) + 6
    body = text[openIdx:]
    closeIdx = body.rfind(")")
    if closeIdx != -1:
        body = body[:closeIdx]
    lines = [ln.strip() for ln in body.splitlines() if ln.strip() != ""]
    statements = list()
    for ln in lines:
        waitMatch = re.match(r'^wait\s*\(\s*([0-9]+(?:\.[0-9]+)?|\$[a-zA-Z0-9_\$]+)\s*\)$', ln)
        if waitMatch is not None:
            durArg = waitMatch.group(1).strip()
            durType = "var" if durArg.startswith("$") else "value"
            statements.append(statement("wait", "wait", durArg, durType, "wait"))
            continue
        beforeCount = len(statements)
        parseStatements([ln], statements)
        if len(statements) == beforeCount:
            raise Exception(f"Malformed statement inside phase program {funName}: {ln}")
        if statements[-1].getCase() != "=":
            raise Exception(f"phase program {funName} statements must use '=' assignment (found '{statements[-1].getCase()}')")
    if len(statements) == 0:
        raise Exception(f"phase program {funName} must contain at least one statement")
    return phase(funName, statements)    

def parseStatements(parsing, conditions):
    for l in parsing:
        condition = re.search("\\$[a-zA-Z0-9\\_\\$]+[\\s]*[=!><]+[\\s]*(\\$[a-zA-Z0-9\\_\\$]+|[0-9\\.\\-]+|\"[^\"]*\"|[a-zA-Z0-9\\_\\.\\-]+)", l)
        if condition != None:
            condition = condition[0]
            cs = re.search("[!<>=]+", condition)[0]
            id = condition.index(cs)
            left = condition[0:id]
            if left.__contains__(" "):
                left = left.replace(" ", "")
            leftType = "var"
            if not left.startswith("$"):
                leftType = "value"
            right = condition[id+ len(cs):len(condition)]
            if right.__contains__(" "):
                right = right.replace(" ", "")
            rightType = "var"
            if not right.startswith("$"):
                rightType = "value"
            conditions.append(statement(left, leftType, right, rightType, cs))  

def parseSerial(text, vars):
    fn = re.search( "=[\\s]*serial", text)
    if fn != None:
        fn= True    
    funName= None

    if fn==True:
        funName = re.search( "\\$[a-zA-Z0-9\\_]+", text)
        if funName != None:
            funName = funName[0]    
    
    index= text.index("serial(") + 7    
    text = text[index:len(text)]
    
    if text.startswith("\n"):
        text = text[1:len(text)]
    
    if text.endswith("\n"):
        text = text[0: len(text) - 1]
    
    ind1 = text.index(",")
    ind2 = 0
    value = text[0: ind1]
    name = None
    
    if value.__contains__("\""):
        name = re.search(r"\"[^\"]+\"", value)
        if name != None:
            name = name[0].replace("\"", "")
    else:
        name = re.search("\\$[a-zA-Z0-9\\_]+", value)
        if name != None:
            name = name[0]
    
    ind1 = text.index(name) + len(name)
    text = text[ind1: len(text)]
    switches = re.search("\\$[a-zA-Z0-9\\_\\-]+", text)
    
    if switches != None:
        switches = switches[0]
    
    ind1 = text.index(switches) + len(switches)
    text = text[ind1: len(text)]
    swe = re.search("([\\d]+)|(\\$[a-zA-Z0-9\\_]+)", text)
    
    if swe != None:
        swe = swe[0]    
    
    ind1 = text.index(swe) + len(swe)
    text = text[ind1: len(text)]    
    stime = re.search("([\\d]+)|(\\$[a-zA-Z0-9\\_]+)", text)
    
    if stime != None:
        stime = stime[0]    
    
    ind1 = text.index(stime) + len(stime)
    text = text[ind1: len(text)]    
    lastIndex = re.search("([\\d]+)|(\\$[a-zA-Z0-9\\_]+)", text)
    
    if lastIndex != None:
        lastIndex = lastIndex[0]    
    
    return serial(name, switches, swe, stime, lastIndex, funName)  

def parseTimeLims(text):
    allVars = re.findall(r"\$[a-zA-Z0-9_]+", text)
    fun = allVars[0] if len(allVars) > 0 else None
    start = allVars[1] if len(allVars) > 1 else None
    end = allVars[2] if len(allVars) > 2 else None
    return timeLim(fun, start, end)

def parseCounter(text):
    fn = re.search(r"=[\s]*counter", text)
    funName = None
    if fn != None:
        fnMatch = re.search(r"\$[a-zA-Z0-9_]+", text[:fn.start()])
        if fnMatch != None:
            funName = fnMatch[0]

    index = text.index("counter(") + 8
    body = text[index:]
    closeIdx = body.rfind(")")
    if closeIdx != -1:
        body = body[:closeIdx]
    body = body.strip()

    firstComma = body.index(",")
    firstArg = body[:firstComma].strip()
    if firstArg.startswith("\"") and firstArg.endswith("\"") and len(firstArg) >= 2:
        name = firstArg[1:-1]
    elif "\"" in firstArg:
        q = re.search(r"\"([^\"]+)\"", firstArg)
        name = q.group(1) if q else firstArg.replace("\"", "")
    else:
        name = firstArg

    rest = [part.strip() for part in body[firstComma + 1:].split(",") if part.strip() != ""]
    direction = int(rest[0])
    epoh = rest[1]
    targetVar = rest[2]
    tick = rest[3]
    return counter(name, direction, epoh, targetVar, tick, funName)