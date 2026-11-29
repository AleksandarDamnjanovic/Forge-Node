/*
*************** Name: KS Node - DELEGATE
*************** Part of: Forge Node
*************** Author: Aleksandar Damnjanovic AKA Kind Spirit
*************** YouTube channel: Kind Spirit Technology
*************** Date: 29.11.2026.
*************** Location: Kragujevac, Serbia
*/

#include "delegate.hpp"

DELEGATE::DELEGATE(int nodeIndex, int epohSeconds) {
    this->nodeIndex = nodeIndex;
    this->epohSeconds = epohSeconds > 0 ? epohSeconds : 1;
}

String DELEGATE::stripLeadingDollar(String name) {
    name.trim();
    while (name.startsWith("$")) {
        name = name.substring(1);
    }
    return name;
}

bool DELEGATE::validateValueForType(String varType, String value) {
    varType.trim();
    value.trim();
    if (varType == "int" || varType == "fun") {
        if (value.length() == 0)
            return false;
        for (unsigned int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (i == 0 && (c == '-' || c == '+') && value.length() > 1)
                continue;
            if (c < '0' || c > '9')
                return false;
        }
        return true;
    } else if (varType == "float") {
        if (value.length() == 0)
            return false;
        bool seenDot = false;
        for (unsigned int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (i == 0 && (c == '-' || c == '+') && value.length() > 1)
                continue;
            if (c == '.' && !seenDot) {
                seenDot = true;
                continue;
            }
            if (c < '0' || c > '9')
                return false;
        }
        return true;
    }
    return true;
}

void DELEGATE::addReadingVariable(int targetNodeIndex, String varName) {
    String cleanName = stripLeadingDollar(varName);
    if (targetNodeIndex <= 0 || cleanName.length() == 0)
        return;

    String canonicalRef = "$" + String(targetNodeIndex) + "$" + cleanName;
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == canonicalRef)
            return;
    }

    DELEGATE_VARIABLE dv;
    dv.targetNodeIndex = targetNodeIndex;
    dv.varName = cleanName;
    dv.ref = canonicalRef;
    dv.varType = "auto";
    dv.writable = false;
    dv.value = "";
    this->variables.push_back(dv);
}

void DELEGATE::addReadingVariable(String varRef) {
    varRef.trim();
    if (!varRef.startsWith("$"))
        return;
    int secondDollar = varRef.indexOf('$', 1);
    if (secondDollar <= 1)
        return;
    int targetIdx = varRef.substring(1, secondDollar).toInt();
    String name = varRef.substring(secondDollar + 1);
    addReadingVariable(targetIdx, name);
}

void DELEGATE::addWritingVariable(String varType, int targetNodeIndex, String varName) {
    String cleanName = stripLeadingDollar(varName);
    varType.trim();
    if (targetNodeIndex <= 0 || cleanName.length() == 0)
        return;
    if (varType.length() == 0)
        varType = "string";

    String canonicalRef = "$" + String(targetNodeIndex) + "$" + cleanName;
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == canonicalRef) {
            this->variables[i].varType = varType;
            this->variables[i].writable = true;
            return;
        }
    }

    DELEGATE_VARIABLE dv;
    dv.targetNodeIndex = targetNodeIndex;
    dv.varName = cleanName;
    dv.ref = canonicalRef;
    dv.varType = varType;
    dv.writable = true;
    dv.value = "";
    this->variables.push_back(dv);
}

void DELEGATE::addWritingVariable(String varType, String varRef) {
    varRef.trim();
    if (!varRef.startsWith("$"))
        return;
    int secondDollar = varRef.indexOf('$', 1);
    if (secondDollar <= 1)
        return;
    int targetIdx = varRef.substring(1, secondDollar).toInt();
    String name = varRef.substring(secondDollar + 1);
    addWritingVariable(varType, targetIdx, name);
}

String DELEGATE::getRequest() const {
    String req = "";
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (i > 0)
            req += " ";
        req += "TL_" + String(this->variables[i].targetNodeIndex) + "_" + this->variables[i].varName;
    }
    return req;
}

String DELEGATE::getResponse() const {
    return getRequest();
}

void DELEGATE::processMessage(String rawMessage) {
    rawMessage.trim();
    if (rawMessage.length() == 0 || rawMessage.startsWith("TL_") || rawMessage.startsWith("RI_"))
        return;

    size_t varPos = 0;
    int start = 0;
    int len = rawMessage.length();

    while (start < len) {
        while (start < len && rawMessage.charAt(start) == ' ')
            start++;
        if (start >= len)
            break;
        int end = rawMessage.indexOf(' ', start);
        if (end == -1)
            end = len;

        String token = rawMessage.substring(start, end);
        start = end + 1;

        if (!token.startsWith("RD_"))
            continue;

        int secondUnderscore = token.indexOf('_', 3);
        if (secondUnderscore == -1)
            continue;

        int respNodeIdx = token.substring(3, secondUnderscore).toInt();
        String respValue = token.substring(secondUnderscore + 1);

        if (varPos < this->variables.size() && this->variables[varPos].targetNodeIndex == respNodeIdx) {
            this->variables[varPos].value = respValue;
            varPos++;
        } else {
            for (size_t i = varPos; i < this->variables.size(); i++) {
                if (this->variables[i].targetNodeIndex == respNodeIdx) {
                    this->variables[i].value = respValue;
                    varPos = i + 1;
                    break;
                }
            }
        }
    }
}

String DELEGATE::writeValue(String varRef, String newValue) {
    varRef.trim();
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == varRef) {
            if (!this->variables[i].writable)
                return "";
            if (!validateValueForType(this->variables[i].varType, newValue))
                return "";
            this->variables[i].value = newValue;
            return "RI_" + String(this->variables[i].targetNodeIndex) + "_" + this->variables[i].varName + "_" + newValue;
        }
    }
    return "";
}

String DELEGATE::writeValue(int targetNodeIndex, String varName, String newValue) {
    String cleanName = stripLeadingDollar(varName);
    return writeValue("$" + String(targetNodeIndex) + "$" + cleanName, newValue);
}

int DELEGATE::getNodeIndex() const {
    return this->nodeIndex;
}

int DELEGATE::getEpoh() const {
    return this->epohSeconds;
}

void DELEGATE::setEpoh(int epohSeconds) {
    if (epohSeconds > 0)
        this->epohSeconds = epohSeconds;
}

int DELEGATE::getVariableCount() const {
    return (int)this->variables.size();
}

String DELEGATE::getValueByIndex(int index) const {
    if (index >= 0 && index < (int)this->variables.size())
        return this->variables[index].value;
    return "";
}

String DELEGATE::getValue(int targetNodeIndex, String varName) const {
    String cleanName = stripLeadingDollar(varName);
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].targetNodeIndex == targetNodeIndex && this->variables[i].varName == cleanName)
            return this->variables[i].value;
    }
    return "";
}

String DELEGATE::getValue(String varRef) const {
    varRef.trim();
    for (size_t i = 0; i < this->variables.size(); i++) {
        if (this->variables[i].ref == varRef)
            return this->variables[i].value;
    }
    return "";
}

float DELEGATE::getFloatValue(String varRef) const {
    return getValue(varRef).toFloat();
}

int DELEGATE::getIntValue(String varRef) const {
    return getValue(varRef).toInt();
}

const std::vector<DELEGATE_VARIABLE>& DELEGATE::getVariables() const {
    return this->variables;
}
