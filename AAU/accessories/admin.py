import base64
import support
import re
from accessories.ks_logger import logit
import sys
import script
import os
from accessories.script_objects import valCondition, phase, statement

'''
    This document processes administrative instructions

1     writeVar(index, name, value)
2     changeTriggerValue(index, triggerName, triggerValue)
3     changeListValue(index, listName, listValue)
4     turnSwitch(index, switchName)
5     createVariable(index, varName, globalVar, varType, varValue)
6     removeVariable(index, varName)
7     addValConditionProgram(index, progName, numOfConditions, numOfResults, 5 arguments for every condition, 5 arguments for every result, funVariableName)
8     removeValConditionProgram(index, name)
9     addTimeLimProgram(index, funName, start, end)
10    removeTimeLimProgram(index, funName)
11    addSerialProgram(index, name, listOfSwitches, epoh, lastIndex, functionName=None)
12    removeSerialProgram(index, name)
13    getSensorReadings(ind, sensorName)
14    readVar(ind, name)
15    readNodeCount()
16    readPrograms(ind)
17    readElements(ind)
18    readSensors(ind)
19    readVariables(ind)
20    readHeader(ind)
'''

def _extractAdminTokens(text, fallbackRegex):
    openIdx = text.find("(")
    closeIdx = text.rfind(")")
    if openIdx != -1 and closeIdx != -1 and closeIdx > openIdx:
        fnName = text[:openIdx].strip()
        inner = text[openIdx + 1:closeIdx].strip()
        if inner == "":
            return [fnName]
        if "," in inner:
            args = list()
            cur = ""
            depth = 0
            inQuote = False
            for ch in inner:
                if ch == '"':
                    inQuote = not inQuote
                    cur += ch
                elif not inQuote and ch == '[':
                    depth += 1
                    cur += ch
                elif not inQuote and ch == ']':
                    depth = max(0, depth - 1)
                    cur += ch
                elif not inQuote and depth == 0 and ch == ',':
                    arg = cur.strip()
                    if len(arg) >= 2 and arg.startswith('"') and arg.endswith('"'):
                        arg = arg[1:-1]
                    args.append(arg)
                    cur = ""
                else:
                    cur += ch
            arg = cur.strip()
            if len(arg) >= 2 and arg.startswith('"') and arg.endswith('"'):
                arg = arg[1:-1]
            args.append(arg)
            return [fnName] + args
    return re.findall(fallbackRegex, text)

def processAdmin(text):
    message = ""

    try:
        # 📎 reads header data from node by providing index of the node throught the function
        if text.__contains__("readHeader("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readHeader(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns entire <meta> section from the node by providing the node index
        elif text.__contains__("readMeta("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readMeta(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns entire <reading> section from a DELEGATE node by providing the node index
        elif text.__contains__("readReading("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readReading(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns entire <writing> section from a DELEGATE node by providing the node index
        elif text.__contains__("readWriting("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readWriting(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 sets epoh on a DELEGATE node
        elif text.__contains__("setDelegateEpoh"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function setDelegateEpoh, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            epoh = tokens[2]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.setDelegateEpoh(ind, epoh)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 sets or clears main_epoch on a scheduled node
        elif text.__contains__("setMainEpoch"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function setMainEpoch, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            epoh = tokens[2]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.setMainEpoch(ind, epoh)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 adds a variable reference ($<nodeIdx>$<varName>) to a DELEGATE node's <reading>
        elif text.__contains__("addDelegateReading"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function addDelegateReading, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            varRef = tokens[2]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addDelegateReading(ind, varRef)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 removes a variable reference ($<nodeIdx>$<varName>) from a DELEGATE node's <reading>
        elif text.__contains__("removeDelegateReading"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function removeDelegateReading, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            varRef = tokens[2]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeDelegateReading(ind, varRef)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 adds a typed variable reference (varType, $<nodeIdx>$<varName>) to a DELEGATE node's <writing>
        elif text.__contains__("addDelegateWriting"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 4:
                logit(f"received message {text} in function addDelegateWriting, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            varType = tokens[2]
            varRef = tokens[3]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addDelegateWriting(ind, varType, varRef)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 removes a variable reference ($<nodeIdx>$<varName>) from a DELEGATE node's <writing>
        elif text.__contains__("removeDelegateWriting"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function removeDelegateWriting, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            varRef = tokens[2]
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeDelegateWriting(ind, varRef)
            else:
                logit(f"index {ind} received by querry, is out of limits", 2)
                message = "--no result--"
        
        # 📎 returns entire <variable> section from the node by providing the node index
        elif text.__contains__("readVariables"):
            tokens = re.findall(r"[0-9]+", text)
            ind = int(tokens[0])
            if ind != None:
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readVariables(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"
        
        # 📎 returns entire <sensors> section from the node by providing the node index
        elif text.__contains__("readSensors("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readSensors(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns entire <elements> section from the node by providing the node index
        elif text.__contains__("readElements("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readElements(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns entire <programs> section from the node by providing the node index
        elif text.__contains__("readPrograms("):
            ind = re.findall(r"[0-9]+", text)
            if ind:
                ind = int(ind[0])
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readPrograms(ind)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 returns number of nodes present in the script
        elif text.__contains__("readNodeCount("):
            message = support.factory.readNodeCount()

        # 📎 returns variable value by providing node index and variable name
        elif text.__contains__("readVar("): 
            ind = int(re.findall(r"[0-9]+", text)[0])
            if ind != None:
                name = re.findall(r"\$[a-z0-9A-Z\_\$]+", text)
                name = name[0]
                if support.factory.getNodeByIndex(ind) != None:
                    message = support.factory.readVar(ind, name)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 this command requests two arguments, node index and sensor name
        # 📎 both arguments are forwarded to getSensorReadings function in script.py
        # 📎 the point is to get value from the particular sensor directly             
        elif text.__contains__("getSensorReadings"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function getSensorReadings, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if ind != None:
                sensorName = tokens[2]
                if support.factory.getNodeByIndex(ind) != None:
                    message = script.getSensorReadings(ind, sensorName)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 this function needs only two arguments. first is node index and second is name of serial program to be remvoed
        elif text.__contains__("removeSerialProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")

            try:
                if tokens.__len__() != 3:
                    raise Exception("incorect number of arguments")

                index = int(tokens[1])
                name = tokens[2]

                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.removeSerialProgram(index, name)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"

            except Exception as e:
                logit(f"received message {text} in function removeSerialProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        # 📎 this function adds serial program to program list in particular node
        # 📎 necessary arguments are node index, name, list of switches, switch epoh, last index and function name
        # 📎 time stamp is not provided as argument. it is presumed to be 0
        elif text.__contains__("addSerialProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")

            try:
                if tokens.__len__() != 7 and tokens.__len__() != 8:
                    raise Exception("incorect number of arguments")

                index = int(tokens[1])
                name = tokens[2]
                listOfSwitches = tokens[3]
                epoh = tokens[4]
                switchTime = None
                if tokens.__len__() == 8:
                    switchTime = tokens[5]
                    lastIndex = tokens[6]
                    funName = tokens[7]
                else:
                    lastIndex = tokens[5]
                    funName = tokens[6]
                if funName == "None":
                    funName = None

                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.addSerialProgram(index, name, listOfSwitches, epoh, lastIndex, functionName=funName, switchTime=switchTime)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"

            except Exception as e:
                logit(f"received message {text} in function addSerialProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        # 📎 this function calls removeTimeLimProgram from script.py
        # 📎 necessary arguments are node index and function variable name
        elif text.__contains__("removeTimeLimProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")

            try:
                if tokens.__len__() != 3:
                    raise Exception("incorect number of arguments")

                index = int(tokens[1])
                funName = tokens[2]

                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.removeTimeLimProgram(index, funName)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"

            except Exception as e:
                logit(f"received message {text} in function removeTimeLimProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        # 📎 this function calls functon with the same name from script.py and passes all of arguments
        # 📎 function name variable must be already existing in order for this program to work
        # 📎 therefore is recomended to call variable creating function or manually changing the script before
        # 📎 calling addTimeLimProgram function
        elif text.__contains__("addTimeLimProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")

            try:
                if tokens.__len__() != 5:
                    raise Exception("incorect number of arguments")

                index = int(tokens[1])
                funName = tokens[2]
                start = tokens[3]
                end = tokens[4]

                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.addTimeLimProgram(index, funName, start, end)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"

            except Exception as e:
                logit(f"received message {text} in function addTimeLimProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        elif text.__contains__("removeCounterProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")
            try:
                if tokens.__len__() != 3:
                    raise Exception("incorect number of arguments")
                index = int(tokens[1])
                name = tokens[2]
                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.removeCounterProgram(index, name)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"
            except Exception as e:
                logit(f"received message {text} in function removeCounterProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        elif text.__contains__("addCounterProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\_\-\+]+")
            try:
                if tokens.__len__() != 7 and tokens.__len__() != 8:
                    raise Exception("incorect number of arguments")
                index = int(tokens[1])
                name = tokens[2]
                direction = int(tokens[3])
                epoh = tokens[4]
                targetVar = tokens[5]
                tick = tokens[6]
                funName = tokens[7] if tokens.__len__() == 8 else None
                if funName == "None" or funName == "":
                    funName = None
                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.addCounterProgram(index, name, direction, epoh, targetVar, tick, functionName=funName)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"
            except Exception as e:
                logit(f"received message {text} in function addCounterProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        # 📎 this function removes val condition program from the node with provided index by function name
        # 📎 first argument is node index and second argument is val condition program name that should be removed
        elif text.__contains__("removeValConditionProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            
            try:
                index = int(tokens[1])
                name = tokens[2]

                if index != None:
                    if support.factory.getNodeByIndex(index) != None:
                        message = script.removeValConditionProgram(index, name)
                    else:
                        logit(f"index {index} received by querry, is out of limits", 2)
                        message = "--no result--"

            except Exception as e:
                logit(f"received message {text} in function removeValConditionProgram is not properly formated", 2)
                message = "--message not properly formated--"
                return message

        # 📎 provided arguments are node index and variable name, number of conditions and number of results
        # 📎 then for every condition we are going to have 5 arguments= left variable, left variable type,
        # 📎 right side variable, right side variable type and sign
        # 📎 those 5 arguments are going to represent condition in script like $a, ==, $b (in script $a == $b) 
        # 📎 for every result, we are also going to have 5 arguments in the same fashion like in previous case
        # 📎 the last argument is function name. if you don't want function name, you will have to pass None
        # 📎 at the end, with all arguments reformed, function addValConditionProgran from script.py will be called
        elif text.__contains__("addValConditionProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.=!><\-\_\+]+")
            
            try:
                index = int(tokens[1])
                varName = str(tokens[2])
                conditions = int(tokens[3])
                results = int(tokens[4])
                aditional = (conditions + results) * 5
            except Exception as e:
                logit(f"received message {text} in function addValConditionProgram, not properly formated", 2)
                message = "--message not properly formated--"
                return message

            if tokens.__len__() != 6 + aditional:
                logit(f"received message {text} in function addValConditionProgram, not properly formated", 2)
                message = "--message not properly formated--"
                return message

            validTypes = ("int", "integer", "string", "fun", "float", "var", "value", "array")
            cnd = list()
            res = list()
            last = 0
            for i in range(conditions):
                a = i * 5
                leftVar = tokens[5 + a]
                if not leftVar.startswith("$"):
                    raise Exception("Condition variable name not properly formated!")
                leftType = tokens[6 + a]
                if leftType not in validTypes:
                    raise Exception("Condition, variable type not properly formated")
                rightVar = tokens[7 + a]
                rightType = tokens[8 + a]
                if rightType not in validTypes:
                    raise Exception("Condition, variable type not properly formated")
                cs = tokens[9 + a]
                if cs not in ("==", "=", "!=", ">", "<", ">=", "<="):
                    raise Exception("Condition, sign of comparison not properly formated")
                last = 9 + a + 1
                s = statement(leftVar, "var" if leftVar.startswith("$") else leftType, rightVar, "var" if rightVar.startswith("$") else rightType, cs)
                cnd.append(s)

            last1 = 0
            for i in range(results):
                a = i * 5
                leftVar = tokens[last + a]
                if not leftVar.startswith("$"):
                    raise Exception("Result variable name not properly formated!")
                leftType = tokens[last + 1 + a]
                if leftType not in validTypes:
                    raise Exception("Result, variable type not properly formated")
                rightVar = tokens[last + 2 + a]
                rightType = tokens[last + 3 + a]
                if rightType not in validTypes:
                    raise Exception("Result, variable type not properly formated")
                cs = tokens[last + 4 + a]
                if cs != "=" and cs != ">" and cs != "<":
                    raise Exception("Result, sign of comparison not properly formated")
                last1 = last + 5 + a
                s = statement(leftVar, "var" if leftVar.startswith("$") else leftType, rightVar, "var" if rightVar.startswith("$") else rightType, cs)
                res.append(s)

            funName = ""
            if tokens[last1]=="None":
                funName = None
            else:
                funName = tokens[last1]

            vc = valCondition(varName, cnd, res, funName= funName)
            
            if index != None:
                if support.factory.getNodeByIndex(index) != None:
                    message = script.addValConditionProgram(index, vc)
                else:
                    logit(f"index {index} received by querry, is out of limits", 2)
                    message = "--no result--"

        elif text.__contains__("removePhaseProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            try:
                if tokens.__len__() != 3:
                    raise Exception("incorrect number of arguments")
                index = int(tokens[1])
                funName = tokens[2]
                if support.factory.getNodeByIndex(index) != None:
                    message = script.removePhaseProgram(index, funName)
                else:
                    logit(f"index {index} received by querry, is out of limits", 2)
                    message = "--no result--"
            except Exception as e:
                logit(f"received message {text} in function removePhaseProgram is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        elif text.__contains__("addPhaseProgram"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.=!><\-\_\+\"\"]+")
            try:
                index = int(tokens[1])
                funName = str(tokens[2])
                stmtCount = int(tokens[3])
                if not funName.startswith("$") or stmtCount < 1:
                    raise Exception("phase requires $funName and at least one statement")
            except Exception:
                logit(f"received message {text} in function addPhaseProgram, not properly formated", 2)
                message = "--message not properly formated--"
                return message

            if tokens.__len__() != 4 + (stmtCount * 5):
                logit(f"received message {text} in function addPhaseProgram, not properly formated", 2)
                message = "--message not properly formated--"
                return message

            stmts = list()
            for i in range(stmtCount):
                a = i * 5
                leftVar = tokens[4 + a]
                leftType = tokens[5 + a]
                rightVal = tokens[6 + a]
                rightType = tokens[7 + a]
                op = tokens[8 + a]
                if op == "wait":
                    stmts.append(statement("wait", "wait", rightVal, "var" if str(rightVal).startswith("$") else "value", "wait"))
                    continue
                if not leftVar.startswith("$"):
                    raise Exception("Phase left variable name not properly formated!")
                if op != "=":
                    raise Exception("Phase statement operator must be '='")
                if rightType == "string" and not (len(rightVal) >= 2 and rightVal.startswith('"') and rightVal.endswith('"')):
                    rightVal = f'"{rightVal}"'
                stmts.append(statement(leftVar, "var" if leftVar.startswith("$") else leftType,
                                       rightVal, "var" if str(rightVal).startswith("$") else rightType, "="))

            ph = phase(funName, stmts)
            if support.factory.getNodeByIndex(index) != None:
                message = script.addPhaseProgram(index, ph)
            else:
                logit(f"index {index} received by querry, is out of limits", 2)
                message = "--no result--"

        # 📎 provided arguments are node index and variable name
        # 📎 both arguments are forwarded to removeVariable function in script.py
        elif text.__contains__("removeVariable"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 3:
                logit(f"received message {text} in function removeVariable, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            index = int(tokens[1])
            varName = str(tokens[2])
            if index != None:
                if support.factory.getNodeByIndex(index) != None:
                    message = script.removeVariable(index, varName)
                else:
                    logit(f"index {index} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 provided arguments are node index, variable name, boolean that defines whether variable is global or not
        # 📎 variable type and variable value
        # 📎 both arguments are forwarded to createVariable function in script.py
        elif text.__contains__("createVariable"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\,\-\_\+]+")
            if tokens.__len__() != 6:
                logit(f"received message {text} in function createVariable, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            index = int(tokens[1])
            varName = str(tokens[2]).replace(",", "")
            globalVar = False
            if tokens[3] == "True" or tokens[3]=="true":
                globalVar = True
            varType = str(tokens[4])
            varValue = str(tokens[5])
            if index != None:
                if support.factory.getNodeByIndex(index) != None:
                    message = script.createVariable(index, varName, globalVar, varType, varValue)
                else:
                    logit(f"index {index} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 this command requests three arguments, node index, list name and index of value to be selected
        # 📎 all arguments are forwarded to changeListValue function in script.py
        elif text.__contains__("changeListValue"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\-\_\+]+")
            if tokens.__len__() != 4:
                logit(f"received message {text} in function changeListValue, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if ind != None:
                listName = tokens[2]
                listValue = tokens[3]
                if support.factory.getNodeByIndex(ind) != None:
                    message = script.changeListValue(ind, listName, listValue)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 this command requests three arguments, node index and trigger name, and a new value to be set
        # 📎 all of arguments are forwarded to changeTriggerValue function in script.py
        elif text.__contains__("changeTriggerValue"):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 4:
                logit(f"received message {text} in function changeTriggerValue, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if ind != None:
                triggerName = tokens[2]
                triggerValue = tokens[3]
                if support.factory.getNodeByIndex(ind) != None:
                    message = script.changeTriggerValue(ind, triggerName, triggerValue)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"

        # 📎 gets message that contains writeVar with 3 arguments.
        # 📎 first argument is index of the node, second is variable name and third is variable value
        # 📎 all of 3 arguments are sent to function writeVar in script.py            
        elif text.__contains__("writeVar("): 
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\,\-\_\+]+")
            if tokens.__len__() != 4:
                logit(f"received message {text} in function writeVar, not properly formated", 2)
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if ind != None:
                vn = tokens[2].replace(",", "")
                vv = tokens[3]
                if support.factory.getNodeByIndex(ind) != None:
                    message = script.writeVar(ind, vn, vv)
                else:
                    logit(f"index {ind} received by querry, is out of limits", 2)
                    message = "--no result--"
        elif text.__contains__("readAll("):
            message = support.factory.readAll()

        elif text.__contains__("addSensor("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 6:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addSensor(ind, tokens[2], tokens[3], tokens[4], tokens[5])
            else:
                message = "--no result--"

        elif text.__contains__("removeSensor("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 3:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeSensor(ind, tokens[2])
            else:
                message = "--no result--"

        elif text.__contains__("addSignal("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 5:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addSignal(ind, tokens[2], tokens[3], tokens[4])
            else:
                message = "--no result--"

        elif text.__contains__("removeSignal("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 3:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeSignal(ind, tokens[2])
            else:
                message = "--no result--"

        elif text.__contains__("getSignalReadings"):
            tokens = _extractAdminTokens(text, r"[0-9a-zA-Z\.\_\-\+]+")
            try:
                if tokens.__len__() != 3:
                    raise Exception("Incorect number of arguments")
                index = int(tokens[1])
                signalName = tokens[2]
                if support.factory.getNodeByIndex(index) != None:
                    message = script.getSignalReadings(index, signalName)
                else:
                    message = "--no result--"
            except Exception as e:
                logit(f"received message {text} in function getSignalReadings is not properly formated\r\n\t{e}", 2)
                message = "--message not properly formated--"
                return message

        elif text.__contains__("addSwitch("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 6:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addSwitch(ind, tokens[2], tokens[3], tokens[4], tokens[5])
            else:
                message = "--no result--"

        elif text.__contains__("removeSwitch("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 3:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeSwitch(ind, tokens[2])
            else:
                message = "--no result--"

        elif text.__contains__("addTrigger("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 6:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addTrigger(ind, tokens[2], tokens[3], tokens[4], tokens[5])
            else:
                message = "--no result--"

        elif text.__contains__("removeTrigger("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 3:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeTrigger(ind, tokens[2])
            else:
                message = "--no result--"

        elif text.__contains__("addList("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 8:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.addList(ind, tokens[2], tokens[3], tokens[4], tokens[5], tokens[6], tokens[7])
            else:
                message = "--no result--"

        elif text.__contains__("removeList("):
            tokens = _extractAdminTokens(text, r"[\$a-z0-9A-Z\.\"\'\-\_\+]+")
            if tokens.__len__() != 3:
                message = "--message not properly formated--"
                return message
            ind = int(tokens[1])
            if support.factory.getNodeByIndex(ind) != None:
                message = script.removeList(ind, tokens[2])
            else:
                message = "--no result--"

        elif text.__contains__("applyScriptAndRestart("):
            tokens = _extractAdminTokens(text, r"[A-Za-z0-9+/=_-]+")
            if len(tokens) != 2 or not str(tokens[1]).strip():
                message = "--message not properly formated--"
                return message
            try:
                raw_bytes = base64.b64decode(str(tokens[1]).strip().encode("ascii"), validate=True)
                script_text = raw_bytes.decode("utf-8")
                if not script_text.strip():
                    message = "ERROR"
                else:
                    if getattr(support, "backupScriptFile", "") and os.path.isfile(support.scriptFile):
                        try:
                            with open(support.scriptFile, "r", encoding="utf-8") as src_f:
                                old_text = src_f.read()
                            with open(support.backupScriptFile, "w", encoding="utf-8") as bkp_f:
                                bkp_f.write(old_text)
                        except Exception:
                            pass
                    target_dir = os.path.dirname(os.path.abspath(support.scriptFile))
                    if target_dir:
                        os.makedirs(target_dir, exist_ok=True)
                    tmp_path = support.scriptFile + ".tmp"
                    with open(tmp_path, "w", encoding="utf-8") as out_f:
                        out_f.write(script_text)
                    os.replace(tmp_path, support.scriptFile)
                    logit("Script updated via admin channel; restarting AAU...", 0)
                    message = "RESTARTING"
            except Exception as e:
                logit(f"applyScriptAndRestart failed: {e}", 2)
                message = "ERROR"

        elif text.__contains__("restartAAU("):
            logit("Restart requested via admin channel; restarting AAU...", 0)
            message = "RESTARTING"

        if message != "--no result--":
            message = f"--response--\n{message}\n--end response--"

    except Exception as e:
        logit(f"--onProcessAdmin-- error message:{e}", 2)
        exc_type, exc_obj, exc_tb = sys.exc_info()
        fname = os.path.split(exc_tb.tb_frame.f_code.co_filename)[1]
        print(exc_type, fname, exc_tb.tb_lineno)

    return message
